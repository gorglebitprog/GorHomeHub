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
    val taskId: Int? = null,
    val taskLocalId: Int? = null,
    val startDate: String = "",
    val notes: String? = null,
    val eventId: Int? = null,
    val eventLocalId: Int? = null,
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

    fun remove(localId: Int) = synchronized(lock) {
        write(read().filter { it.localId != localId })
    }

    fun clear() = synchronized(lock) {
        prefs.edit().remove(ITEMS).apply()
    }

    suspend fun flush(api: HubApi): Boolean {
        var sent = false
        val taskIds = mutableMapOf<Int, Int>()
        val eventIds = mutableMapOf<Int, Int>()
        while (true) {
            val item = list().firstOrNull() ?: break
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
                    EVENT_CREATE -> {
                        val created = api.createEvent(item.title, item.startDate, item.notes)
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
                return sent
            } catch (err: IOException) {
                return sent
            } catch (err: ApiException) {
                remove(item.localId)
                sent = true
            }
        }
        return sent
    }

    fun pendingTasks(): List<TaskDto> {
        val rows = list()
        val doneLocals = rows.filter { it.kind == TASK_DONE }.mapNotNull { it.taskLocalId }.toSet()
        val reviewLocals = rows.filter { it.kind == TASK_REVIEW }.mapNotNull { it.taskLocalId }.toSet()
        return rows.filter { it.kind == TASK_CREATE }.map { entry ->
            val done = entry.localId in doneLocals
            val review = entry.localId in reviewLocals
            TaskDto(
                id = -entry.localId,
                household_id = 0,
                title = entry.title,
                description = entry.description,
                assignee_id = entry.assigneeId,
                status = when {
                    done -> "done"
                    review -> "review"
                    else -> "open"
                },
                importance = entry.importance,
                needs_control = entry.needsControl,
                archived = done,
                due_at = entry.dueAt,
            )
        }
    }

    fun pendingServerTaskDones(): Set<Int> {
        return list().filter { it.kind == TASK_DONE }.mapNotNull { it.taskId }.toSet()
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
                kind = "other",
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
        const val EVENT_CREATE = "event_create"
        const val EVENT_DELETE = "event_delete"
        private const val ITEMS = "items"
        private const val SEQ = "seq"
    }
}
