package com.gorhomehub.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class RefreshPack(
    val tasks: List<TaskDto>,
    val users: List<UserDto>,
    val events: List<EventDto>,
    val presence: PresenceDto?,
)

data class HubUiState(
    val loggedIn: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val homeUrl: String = SessionStore.DEFAULT_HOME_URL,
    val remoteUrl: String = "",
    val routeLabel: String = "",
    val login: String = "",
    val password: String = "",
    val displayName: String = "",
    val tasks: List<TaskDto> = emptyList(),
    val users: List<UserDto> = emptyList(),
    val newTitle: String = "",
    val tab: String = "tasks",
    val settingsSaved: Boolean = false,
    val hubSleeping: Boolean = false,
    val events: List<EventDto> = emptyList(),
    val presence: PresenceDto? = null,
    val role: String = "",
    val canSeeFamily: Boolean = false,
)

class HubViewModel(
    private val session: SessionStore,
    private val api: HubApi,
    private val app: GorHomeHubApp,
) : ViewModel() {

    var state by mutableStateOf(
        HubUiState(
            loggedIn = session.isLoggedIn,
            homeUrl = session.homeUrl,
            remoteUrl = session.remoteUrl,
            routeLabel = session.routeLabel(),
            displayName = session.displayName,
            role = session.role,
            canSeeFamily = session.canSeeFamily,
        ),
    )
        private set

    init {
        if (session.isLoggedIn) {
            refresh()
        }
    }

    fun onHomeUrl(value: String) {
        state = state.copy(homeUrl = value)
    }

    fun onRemoteUrl(value: String) {
        state = state.copy(remoteUrl = value)
    }

    fun onLogin(value: String) {
        state = state.copy(login = value)
    }

    fun onPassword(value: String) {
        state = state.copy(password = value)
    }

    fun onNewTitle(value: String) {
        state = state.copy(newTitle = value)
    }

    fun openTab(tab: String) {
        val next = if (tab == "family" && !state.canSeeFamily) "tasks" else tab
        state = state.copy(tab = next, settingsSaved = false, error = null)
    }

    fun saveConnection() {
        session.homeUrl = state.homeUrl
        session.remoteUrl = state.remoteUrl
        state = state.copy(settingsSaved = true, error = null, routeLabel = session.routeLabel())
    }

    fun signIn() {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            session.homeUrl = state.homeUrl
            session.remoteUrl = state.remoteUrl
            runCatching {
                withContext(Dispatchers.IO) { api.login(state.login.trim(), state.password) }
            }.onSuccess { result ->
                session.token = result.token
                session.displayName = result.user.display_name
                session.userId = result.user.id
                session.role = result.user.role
                state = state.copy(
                    loggedIn = true,
                    loading = false,
                    displayName = result.user.display_name,
                    password = "",
                    routeLabel = session.routeLabel(),
                    role = result.user.role,
                    canSeeFamily = session.canSeeFamily,
                )
                markHub(online = true)
                PresenceWatchService.start(app)
                refresh()
            }.onFailure { err ->
                val sleeping = err is HubOfflineException
                markHub(online = !sleeping)
                state = state.copy(
                    loading = false,
                    hubSleeping = sleeping,
                    error = human(err),
                )
            }
        }
    }

    fun signOut() {
        PresenceWatchService.stop(app)
        session.clearSession()
        state = HubUiState(
            homeUrl = session.homeUrl,
            remoteUrl = session.remoteUrl,
            tab = "tasks",
        )
    }

    fun refresh() {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching {
                withContext(Dispatchers.IO) {
                    val tasks = api.tasks()
                    val users = api.users()
                    val events = runCatching { api.events() }.getOrDefault(emptyList())
                    val presence = runCatching { api.presence() }.getOrNull()
                    RefreshPack(tasks, users, events, presence)
                }
            }.onSuccess { pack ->
                markHub(online = true)
                state = state.copy(
                    loading = false,
                    hubSleeping = false,
                    tasks = pack.tasks,
                    users = pack.users,
                    events = pack.events,
                    presence = pack.presence,
                    routeLabel = session.routeLabel(),
                    error = null,
                )
            }.onFailure { err ->
                val sleeping = err is HubOfflineException
                markHub(online = !sleeping)
                state = state.copy(
                    loading = false,
                    hubSleeping = sleeping,
                    error = human(err),
                )
            }
        }
    }

    fun toggle(task: TaskDto) {
        val next = if (task.status == "open") "done" else "open"
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { api.setStatus(task.id, next) }
            }.onSuccess { updated ->
                state = state.copy(
                    tasks = state.tasks.map { if (it.id == updated.id) updated else it },
                    routeLabel = session.routeLabel(),
                )
            }.onFailure { err ->
                val sleeping = err is HubOfflineException
                markHub(online = !sleeping)
                state = state.copy(error = human(err), hubSleeping = sleeping)
            }
        }
    }

    fun addTask() {
        val title = state.newTitle.trim()
        if (title.isEmpty()) {
            state = state.copy(error = "Напишите, что нужно сделать")
            return
        }
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching {
                withContext(Dispatchers.IO) { api.createTask(title, session.userId.takeIf { it > 0 }) }
            }.onSuccess { created ->
                state = state.copy(
                    loading = false,
                    newTitle = "",
                    tasks = listOf(created) + state.tasks,
                    routeLabel = session.routeLabel(),
                )
            }.onFailure { err ->
                val sleeping = err is HubOfflineException
                markHub(online = !sleeping)
                state = state.copy(loading = false, error = human(err), hubSleeping = sleeping)
            }
        }
    }

    private fun markHub(online: Boolean) {
        LauncherIcon.setOnline(app, online)
    }

    private fun human(err: Throwable): String {
        val text = err.message.orEmpty()
        return when {
            err is HubOfflineException ->
                "Дом спит. Компьютер выключен или нет сети (Wi‑Fi / Tailscale)."
            err is ApiException -> text
            text.contains("Failed to connect", ignoreCase = true) ->
                "Дом спит. Нет связи с хабом."
            text.contains("timeout", ignoreCase = true) -> "Дом спит. Сервер не ответил."
            else -> text.ifBlank { "Неизвестная ошибка" }
        }
    }

    companion object {
        fun factory(app: GorHomeHubApp): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HubViewModel(app.session, app.api, app) as T
                }
            }
        }
    }
}
