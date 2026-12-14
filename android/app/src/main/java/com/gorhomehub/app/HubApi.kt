package com.gorhomehub.app

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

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
    val status: String,
    val due_at: String? = null,
    val created_at: String = "",
    val updated_at: String = "",
)

@Serializable
data class TaskCreateBody(
    val title: String,
    val assignee_id: Int? = null,
)

@Serializable
data class TaskStatusBody(
    val status: String,
)

@Serializable
data class ErrorBody(
    val detail: String? = null,
)

class ApiException(message: String) : Exception(message)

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
data class StatusDto(
    val status: String = "ok",
    val tailscale_ipv4: String? = null,
    val tailscale_url: String? = null,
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

    fun events(): List<EventDto> {
        return parse { authGet(it, "/events") }
    }

    fun presence(): PresenceDto {
        return parse { authGet(it, "/presence") }
    }

    fun arrivals(afterId: Int): ArrivalsDto {
        return parse { authGet(it, "/presence/arrivals?after_id=$afterId") }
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

    fun createTask(title: String, assigneeId: Int?): TaskDto {
        val body = json.encodeToString(TaskCreateBody(title, assigneeId))
        return parse { base ->
            request(base, "/tasks", body.toRequestBody(media), "POST")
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
                throw ApiException(detail ?: "Ошибка ${response.code}")
            }
            return json.decodeFromString(raw)
        }
    }
}
