package com.gorhomehub.app

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class RoleDto(
    val code: String,
    val title: String,
    val admin: Boolean = false,
    val see_family: Boolean = false,
    val system: Boolean = false,
)

@Serializable
data class RoleWrite(
    val code: String? = null,
    val title: String,
    val admin: Boolean = false,
    val see_family: Boolean = false,
)

@Serializable
data class TaskTypeDto(
    val id: Int,
    val title: String,
    val color: String,
    val sort_order: Int = 0,
)

@Serializable
data class TaskTypeWrite(
    val title: String,
    val color: String,
)

@Serializable
data class HouseholdDto(
    val id: Int,
    val name: String,
)

@Serializable
data class RouterDto(
    val kind: String = "auto",
    val url: String = "",
    val login: String = "",
)

@Serializable
data class RouterWrite(
    val kind: String,
    val url: String,
    val login: String,
    val password: String,
)

@Serializable
data class PresenceSetupDto(
    val enabled: Boolean = true,
)

@Serializable
data class PresenceSetupWrite(
    val enabled: Boolean,
)

@Serializable
data class NameWrite(val name: String)

@Serializable
data class MacWrite(val user_id: Int, val wifi_mac: String)

@Serializable
data class UserCreateBody(
    val login: String,
    val display_name: String,
    val role: String,
    val password: String,
)

@Serializable
data class UserWrite(
    val display_name: String,
    val login: String,
    val role: String,
    val password: String = "",
    val wifi_mac: String = "",
)

@Serializable
data class AccountWrite(
    val display_name: String,
    val login: String,
    val password: String = "",
)

@Serializable
data class UserDto(
    val id: Int,
    val household_id: Int,
    val login: String,
    val display_name: String,
    val role: String,
    val wifi_mac: String? = null,
    val created_at: String = "",
)

@Serializable
data class LoginRequest(
    val login: String,
    val password: String,
)

@Serializable
data class LoginResponse(
    val token: String,
    val user: UserDto,
)

@Serializable
data class TaskDto(
    val id: Int,
    val household_id: Int,
    val title: String,
    val description: String? = null,
    val assignee_id: Int? = null,
    val created_by_id: Int? = null,
    val created_by_name: String? = null,
    val status: String,
    val importance: String = "normal",
    val needs_control: Boolean = false,
    val repeat_rule: String = "",
    val repeat_days: String = "",
    val archived: Boolean = false,
    val type_id: Int? = null,
    val due_at: String? = null,
    val created_at: String = "",
    val updated_at: String = "",
)

@Serializable
data class TaskCreateBody(
    val title: String,
    val description: String? = null,
    val assignee_id: Int? = null,
    val due_at: String? = null,
    val importance: String = "normal",
    val needs_control: Boolean = false,
    val repeat_rule: String = "",
    val repeat_days: String = "",
    val type_id: Int? = null,
)

@Serializable
data class EventCreateBody(
    val title: String,
    val start_date: String,
    val notes: String? = null,
    val kind: String = "other",
    val person_id: Int? = null,
)

@Serializable
data class TaskStatusBody(
    val status: String,
)

@Serializable
data class ReminderDto(
    val id: Int,
    val task_id: Int,
    val assignee_id: Int,
    val title: String = "",
    val from_name: String = "",
)

@Serializable
data class RemindersDto(
    val items: List<ReminderDto> = emptyList(),
    val last_id: Int = 0,
)

@Serializable
data class NoticeDto(
    val id: Int,
    val task_id: Int,
    val title: String = "",
    val from_name: String = "",
    val kind: String = "done",
)

@Serializable
data class NoticesDto(
    val items: List<NoticeDto> = emptyList(),
    val last_id: Int = 0,
)

@Serializable
data class ErrorBody(
    val detail: String? = null,
)

const val FEED_PAGE = 50

class ApiException(message: String, val code: Int = 0) : Exception(message)

class HubOfflineException : IOException("дом спит")

@Serializable
data class EventDto(
    val id: Int,
    val title: String,
    val kind: String,
    val start_date: String = "",
    val end_date: String? = null,
    val yearly: Boolean = false,
    val person_id: Int? = null,
    val notes: String? = null,
    val next_date: String = "",
)

@Serializable
data class MemberPresenceDto(
    val user_id: Int,
    val display_name: String,
    val wifi_mac: String? = null,
    val home: Boolean = false,
    val ip: String? = null,
)

@Serializable
data class UnknownHostDto(
    val mac: String = "",
    val name: String = "",
    val ip: String = "",
    val active: Boolean = false,
)

@Serializable
data class PresenceDto(
    val enabled: Boolean = true,
    val router_ok: Boolean = false,
    val error: String? = null,
    val members: List<MemberPresenceDto> = emptyList(),
    val unknown_hosts: List<UnknownHostDto> = emptyList(),
)

@Serializable
data class ArrivalDto(
    val id: Int,
    val user_id: Int,
    val display_name: String,
    val created_at: String = "",
)

@Serializable
data class ArrivalsDto(
    val items: List<ArrivalDto> = emptyList(),
    val last_id: Int = 0,
)

@Serializable
data class AppVersionDto(
    val version_code: Int = 0,
    val version_name: String = "",
    val size: Long = 0,
)

@Serializable
data class StatusDto(
    val status: String = "ok",
    val tailscale_ipv4: String? = null,
    val tailscale_url: String? = null,
    val presence_enabled: Boolean = true,
)

class HubApi(private val session: SessionStore) {
    private val json = Json { ignoreUnknownKeys = true }
    private val media = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun login(login: String, password: String): LoginResponse {
        val body = json.encodeToString(LoginRequest(login, password))
        return parse { base ->
            Request.Builder()
                .url("$base/auth/login")
                .post(body.toRequestBody(media))
                .build()
        }
    }

    fun tasks(): List<TaskDto> {
        return parse { authGet(it, "/tasks") }
    }

    fun users(): List<UserDto> {
        return parse { authGet(it, "/users") }
    }

    fun roles(): List<RoleDto> {
        return parse { authGet(it, "/roles") }
    }

    fun taskTypes(): List<TaskTypeDto> {
        return parse { authGet(it, "/task-types") }
    }

    fun createTaskType(title: String, color: String): TaskTypeDto {
        val body = json.encodeToString(TaskTypeWrite(title, color))
        return parse { base -> request(base, "/task-types", body.toRequestBody(media), "POST") }
    }

    fun updateTaskType(id: Int, title: String, color: String): TaskTypeDto {
        val body = json.encodeToString(TaskTypeWrite(title, color))
        return parse { base -> request(base, "/task-types/$id", body.toRequestBody(media), "PATCH") }
    }

    fun deleteTaskType(id: Int) {
        parse<StatusDto> { base ->
            Request.Builder()
                .url("$base/task-types/$id")
                .delete()
                .header("Authorization", "Bearer ${session.token}")
                .build()
        }
    }

    fun households(): List<HouseholdDto> {
        return parse { authGet(it, "/households") }
    }

    fun router(): RouterDto {
        return parse { authGet(it, "/setup/router") }
    }

    fun saveRouter(kind: String, url: String, login: String, password: String): RouterDto {
        val body = json.encodeToString(RouterWrite(kind, url, login, password))
        return parse { base -> request(base, "/setup/router", body.toRequestBody(media), "PUT") }
    }

    fun savePresence(enabled: Boolean): PresenceSetupDto {
        val body = json.encodeToString(PresenceSetupWrite(enabled))
        return parse { base -> request(base, "/setup/presence", body.toRequestBody(media), "PUT") }
    }

    fun renameHousehold(id: Int, name: String): HouseholdDto {
        val body = json.encodeToString(NameWrite(name))
        return parse { base -> request(base, "/households/$id", body.toRequestBody(media), "PATCH") }
    }

    fun saveMacs(items: List<MacWrite>) {
        val body = json.encodeToString(items)
        parse<StatusDto> { base -> request(base, "/users/macs", body.toRequestBody(media), "POST") }
    }

    fun createUser(displayName: String, login: String, role: String, password: String): UserDto {
        val body = json.encodeToString(UserCreateBody(login, displayName, role, password))
        return parse { base -> request(base, "/users", body.toRequestBody(media), "POST") }
    }

    fun updateUser(id: Int, displayName: String, login: String, role: String, password: String, mac: String): UserDto {
        val body = json.encodeToString(UserWrite(displayName, login, role, password, mac))
        return parse { base -> request(base, "/users/$id", body.toRequestBody(media), "PATCH") }
    }

    fun deleteUser(id: Int) {
        parse<StatusDto> { base ->
            Request.Builder()
                .url("$base/users/$id")
                .delete()
                .header("Authorization", "Bearer ${session.token}")
                .build()
        }
    }

    fun updateAccount(displayName: String, login: String, password: String): UserDto {
        val body = json.encodeToString(AccountWrite(displayName, login, password))
        return parse { base -> request(base, "/auth/me", body.toRequestBody(media), "PATCH") }
    }

    fun createRole(code: String, title: String, admin: Boolean, seeFamily: Boolean): RoleDto {
        val body = json.encodeToString(RoleWrite(code, title, admin, seeFamily))
        return parse { base -> request(base, "/roles", body.toRequestBody(media), "POST") }
    }

    fun updateRole(code: String, title: String, admin: Boolean, seeFamily: Boolean): RoleDto {
        val body = json.encodeToString(RoleWrite(title = title, admin = admin, see_family = seeFamily))
        return parse { base -> request(base, "/roles/$code", body.toRequestBody(media), "PATCH") }
    }

    fun deleteRole(code: String) {
        parse<StatusDto> { base ->
            Request.Builder()
                .url("$base/roles/$code")
                .delete()
                .header("Authorization", "Bearer ${session.token}")
                .build()
        }
    }

    fun events(): List<EventDto> {
        return parse { authGet(it, "/events") }
    }

    fun presence(): PresenceDto {
        return parse { authGet(it, "/presence") }
    }

    fun arrivals(afterId: Int): ArrivalsDto {
        return parse { authGet(it, "/presence/arrivals?after_id=$afterId") }
    }

    fun reminders(afterId: Int): RemindersDto {
        return parse { authGet(it, "/tasks/reminders?after_id=$afterId") }
    }

    fun notices(afterId: Int): NoticesDto {
        return parse { authGet(it, "/tasks/notices?after_id=$afterId") }
    }

    fun remind(taskId: Int) {
        parse<StatusDto> { base ->
            request(base, "/tasks/$taskId/remind", "".toRequestBody(media), "POST")
        }
    }

    fun appVersion(): AppVersionDto {
        return parse { authGet(it, "/app/version") }
    }

    fun downloadApk(dest: File) {
        val base = session.lastBaseUrl.ifBlank {
            session.candidateUrls().firstOrNull() ?: throw HubOfflineException()
        }
        val slow = http.newBuilder().readTimeout(3, TimeUnit.MINUTES).build()
        slow.newCall(authGet(base, "/app/gorhomehub.apk")).execute().use { response ->
            if (!response.isSuccessful) {
                throw ApiException("Не удалось скачать сборку (${response.code})")
            }
            val body = response.body ?: throw ApiException("Пустой файл сборки")
            dest.parentFile?.mkdirs()
            dest.outputStream().use { out -> body.byteStream().copyTo(out) }
        }
    }

    fun ping(): StatusDto {
        return parse { base ->
            Request.Builder().url("$base/status").get().build()
        }
    }

    fun setStatus(taskId: Int, status: String): TaskDto {
        val body = json.encodeToString(TaskStatusBody(status))
        return parse { base ->
            request(base, "/tasks/$taskId", body.toRequestBody(media), "PATCH")
        }
    }

    fun createTask(
        title: String,
        description: String?,
        assigneeId: Int?,
        dueAt: String?,
        importance: String = "normal",
        needsControl: Boolean = false,
        repeatRule: String = "",
        repeatDays: String = "",
        typeId: Int? = null,
    ): TaskDto {
        val body = json.encodeToString(
            TaskCreateBody(title, description, assigneeId, dueAt, importance, needsControl, repeatRule, repeatDays, typeId),
        )
        return parse { base ->
            request(base, "/tasks", body.toRequestBody(media), "POST")
        }
    }

    fun updateTask(
        taskId: Int,
        title: String,
        description: String?,
        assigneeId: Int?,
        dueAt: String?,
        importance: String,
        needsControl: Boolean,
        repeatRule: String,
        repeatDays: String,
        typeId: Int? = null,
    ): TaskDto {
        val body = buildJsonObject {
            put("title", title)
            if (description == null) put("description", JsonNull) else put("description", description)
            if (assigneeId == null) put("assignee_id", JsonNull) else put("assignee_id", assigneeId)
            if (dueAt == null) put("due_at", JsonNull) else put("due_at", dueAt)
            put("importance", importance)
            put("needs_control", needsControl)
            put("repeat_rule", repeatRule)
            put("repeat_days", repeatDays)
            if (typeId == null) put("type_id", JsonNull) else put("type_id", typeId)
        }.toString()
        return parse { base ->
            request(base, "/tasks/$taskId", body.toRequestBody(media), "PATCH")
        }
    }

    fun createEvent(
        title: String,
        startDate: String,
        notes: String?,
        birthday: Boolean = false,
        personId: Int? = null,
    ): EventDto {
        val body = json.encodeToString(
            EventCreateBody(
                title,
                startDate,
                notes,
                kind = if (birthday) "birthday" else "other",
                person_id = personId,
            ),
        )
        return parse { base ->
            request(base, "/events", body.toRequestBody(media), "POST")
        }
    }

    fun deleteEvent(eventId: Int) {
        parse<StatusDto> { base ->
            Request.Builder()
                .url("$base/events/$eventId")
                .delete()
                .header("Authorization", "Bearer ${session.token}")
                .build()
        }
    }

    fun deleteTask(taskId: Int) {
        parse<StatusDto> { base ->
            Request.Builder()
                .url("$base/tasks/$taskId")
                .delete()
                .header("Authorization", "Bearer ${session.token}")
                .build()
        }
    }

    private fun authGet(base: String, path: String): Request {
        return Request.Builder()
            .url("$base$path")
            .get()
            .header("Authorization", "Bearer ${session.token}")
            .build()
    }

    private fun request(base: String, path: String, body: RequestBody, method: String): Request {
        return Request.Builder()
            .url("$base$path")
            .method(method, body)
            .header("Authorization", "Bearer ${session.token}")
            .build()
    }

    private inline fun <reified T> parse(build: (String) -> Request): T {
        val urls = session.candidateUrls()
        if (urls.isEmpty()) {
            throw ApiException("Укажите домашний адрес или Tailscale")
        }
        var lastNetwork: IOException? = null
        for (base in urls) {
            try {
                return parseOnce<T>(build(base)).also { session.lastBaseUrl = base }
            } catch (err: ApiException) {
                throw err
            } catch (err: IOException) {
                lastNetwork = err
            }
        }
        throw HubOfflineException()
    }

    private inline fun <reified T> parseOnce(request: Request): T {
        http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching { json.decodeFromString<ErrorBody>(raw).detail }.getOrNull()
                throw ApiException(detail ?: "Ошибка ${response.code}", response.code)
            }
            return json.decodeFromString(raw)
        }
    }
}
