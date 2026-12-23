package com.gorhomehub.app

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

@Serializable
data class OutboxEntry(
    val localId: Int,
    val kind: String,
    val title: String = "",
    val description: String? = null,
    val assigneeId: Int? = null,
    val dueAt: String? = null,
    val importance: String = "normal",
    val needsControl: Boolean = false,
    val repeatRule: String = "",
    val repeatDays: String = "",
    val typeId: Int? = null,
    val yearly: Boolean = false,
    val personId: Int? = null,
    val taskId: Int? = null,
    val taskLocalId: Int? = null,
    val startDate: String = "",
    val notes: String? = null,
    val eventId: Int? = null,
    val eventLocalId: Int? = null,
)

data class FlushOutcome(
    val sent: Boolean = false,
    val offline: Boolean = false,
    val rejected: String? = null,
)

class Outbox(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ghh-outbox", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    fun list(): List<OutboxEntry> = synchronized(lock) { read() }

    fun nextId(): Int = synchronized(lock) {
        val id = prefs.getInt(SEQ, 1)
        prefs.edit().putInt(SEQ, id + 1).apply()
        id
    }

    fun add(entry: OutboxEntry) = synchronized(lock) {
        val rows = read()
        rows.add(entry)
        write(rows)
    }

    fun replaceCreate(
        localId: Int,
        title: String,
        description: String?,
        assigneeId: Int?,
        dueAt: String?,
        importance: String,
        needsControl: Boolean,
        repeatRule: String,
        repeatDays: String,
        typeId: Int?,
    ): Boolean = synchronized(lock) {
        val rows = read()
        val index = rows.indexOfFirst { it.kind == TASK_CREATE && it.localId == localId }
        if (index < 0) return false
        rows[index] = rows[index].copy(
            title = title,
            description = description,
            assigneeId = assigneeId,
            dueAt = dueAt,
            importance = importance,
            needsControl = needsControl,
            repeatRule = repeatRule,
            repeatDays = repeatDays,
            typeId = typeId,
        )
        write(rows)
        true
    }

    fun upsertTaskUpdate(entry: OutboxEntry) = synchronized(lock) {
        val rows = read()
        rows.removeAll {
            it.kind == TASK_UPDATE && (
                (entry.taskId != null && it.taskId == entry.taskId) ||
                    (entry.taskLocalId != null && it.taskLocalId == entry.taskLocalId)
                )
        }
        rows.add(entry)
        write(rows)
    }

    fun remove(localId: Int) = synchronized(lock) {
        write(read().filter { it.localId != localId })
    }

    fun clear() = synchronized(lock) {
        prefs.edit().remove(ITEMS).apply()
    }

    suspend fun flush(api: HubApi): FlushOutcome {
        var sent = false
        val taskIds = mutableMapOf<Int, Int>()
        val eventIds = mutableMapOf<Int, Int>()
        while (true) {
            val item = list().firstOrNull() ?: return FlushOutcome(sent = sent)
            try {
                when (item.kind) {
                    TASK_CREATE -> {
                        val created = api.createTask(
                            item.title,
                            item.description,
                            item.assigneeId,
                            item.dueAt,
                            item.importance,
                            item.needsControl,
                            item.repeatRule,
                            item.repeatDays,
                            item.typeId,
                        )
                        taskIds[item.localId] = created.id
                    }
                    TASK_DONE -> {
                        val id = item.taskId ?: taskIds[item.taskLocalId ?: -1]
                        if (id != null) api.setStatus(id, "done")
                    }
                    TASK_REVIEW -> {
                        val id = item.taskId ?: taskIds[item.taskLocalId ?: -1]
                        if (id != null) api.setStatus(id, "review")
                    }
                    TASK_REMIND -> {
                        val id = item.taskId ?: taskIds[item.taskLocalId ?: -1]
                        if (id != null) api.remind(id)
                    }
                    TASK_DELETE -> {
                        val id = item.taskId ?: taskIds[item.taskLocalId ?: -1]
                        if (id != null) api.deleteTask(id)
                    }
                    TASK_UPDATE -> {
                        val id = item.taskId ?: taskIds[item.taskLocalId ?: -1]
                        if (id != null) {
                            api.updateTask(
                                id,
                                item.title,
                                item.description,
                                item.assigneeId,
                                item.dueAt,
                                item.importance,
                                item.needsControl,
                                item.repeatRule,
                                item.repeatDays,
                                item.typeId,
                            )
                        }
                    }
                    EVENT_CREATE -> {
                        val created = api.createEvent(item.title, item.startDate, item.notes, item.yearly, item.personId)
                        eventIds[item.localId] = created.id
                    }
                    EVENT_DELETE -> {
                        val id = item.eventId ?: eventIds[item.eventLocalId ?: -1]
                        if (id != null) api.deleteEvent(id)
                    }
                }
                remove(item.localId)
                sent = true
            } catch (err: HubOfflineException) {
                return FlushOutcome(sent = sent, offline = true)
            } catch (err: IOException) {
                return FlushOutcome(sent = sent, offline = true)
            } catch (err: ApiException) {
                if (err.code == 404) {
                    remove(item.localId)
                    sent = true
                    continue
                }
                return FlushOutcome(
                    sent = sent,
                    rejected = err.message ?: "Не удалось отправить",
                )
            }
        }
    }

    fun pendingTasks(): List<TaskDto> {
        val rows = list()
        val droppedLocals = rows.filter { it.kind == TASK_DELETE }.mapNotNull { it.taskLocalId }.toSet()
        val doneLocals = rows.filter { it.kind == TASK_DONE }.mapNotNull { it.taskLocalId }.toSet()
        val reviewLocals = rows.filter { it.kind == TASK_REVIEW }.mapNotNull { it.taskLocalId }.toSet()
        val updates = rows.filter { it.kind == TASK_UPDATE }
        return rows.filter { it.kind == TASK_CREATE && it.localId !in droppedLocals }.map { entry ->
            val done = entry.localId in doneLocals
            val review = entry.localId in reviewLocals
            val edited = updates.lastOrNull { it.taskLocalId == entry.localId }
            TaskDto(
                id = -entry.localId,
                household_id = 0,
                title = edited?.title ?: entry.title,
                description = if (edited != null) edited.description else entry.description,
                assignee_id = if (edited != null) edited.assigneeId else entry.assigneeId,
                status = when {
                    done -> "done"
                    review -> "review"
                    else -> "open"
                },
                importance = edited?.importance ?: entry.importance,
                needs_control = edited?.needsControl ?: entry.needsControl,
                repeat_rule = edited?.repeatRule ?: entry.repeatRule,
                repeat_days = edited?.repeatDays ?: entry.repeatDays,
                archived = done,
                type_id = if (edited != null) edited.typeId else entry.typeId,
                due_at = if (edited != null) edited.dueAt else entry.dueAt,
            )
        }
    }

    fun pendingServerTaskUpdates(): Map<Int, OutboxEntry> {
        val latest = linkedMapOf<Int, OutboxEntry>()
        for (item in list()) {
            val taskId = item.taskId
            if (item.kind == TASK_UPDATE && taskId != null) latest[taskId] = item
        }
        return latest
    }

    fun pendingServerTaskDones(): Set<Int> {
        return list().filter { it.kind == TASK_DONE }.mapNotNull { it.taskId }.toSet()
    }

    fun pendingServerTaskDeletes(): Set<Int> {
        return list().filter { it.kind == TASK_DELETE }.mapNotNull { it.taskId }.toSet()
    }

    fun pendingServerTaskReviews(): Set<Int> {
        val done = pendingServerTaskDones()
        return list().filter { it.kind == TASK_REVIEW }.mapNotNull { it.taskId }.filter { it !in done }.toSet()
    }

    fun pendingEvents(): List<EventDto> {
        val rows = list()
        val dropped = rows.filter { it.kind == EVENT_DELETE }.mapNotNull { it.eventLocalId }.toSet()
        return rows.filter { it.kind == EVENT_CREATE && it.localId !in dropped }.map { entry ->
            EventDto(
                id = -entry.localId,
                title = entry.title,
                kind = if (entry.yearly) "birthday" else "other",
                yearly = entry.yearly,
                person_id = entry.personId,
                start_date = entry.startDate,
                notes = entry.notes,
                next_date = entry.startDate,
            )
        }
    }

    fun pendingServerEventDeletes(): Set<Int> {
        return list().filter { it.kind == EVENT_DELETE }.mapNotNull { it.eventId }.toSet()
    }

    private fun read(): MutableList<OutboxEntry> {
        val raw = prefs.getString(ITEMS, null) ?: return mutableListOf()
        return json.decodeFromString<List<OutboxEntry>>(raw).toMutableList()
    }

    private fun write(rows: List<OutboxEntry>) {
        prefs.edit().putString(ITEMS, json.encodeToString(rows)).apply()
    }

    companion object {
        const val TASK_CREATE = "task_create"
        const val TASK_DONE = "task_done"
        const val TASK_REVIEW = "task_review"
        const val TASK_REMIND = "task_remind"
        const val TASK_DELETE = "task_delete"
        const val TASK_UPDATE = "task_update"
        const val EVENT_CREATE = "event_create"
        const val EVENT_DELETE = "event_delete"
        private const val ITEMS = "items"
        private const val SEQ = "seq"
    }
}
