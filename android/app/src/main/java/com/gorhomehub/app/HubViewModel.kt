package com.gorhomehub.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

private data class RefreshPack(
    val tasks: List<TaskDto>,
    val users: List<UserDto>,
    val types: List<TaskTypeDto>,
    val events: List<EventDto>,
    val presence: PresenceDto?,
    val roles: List<RoleDto>,
    val householdId: Int,
    val householdName: String,
    val isAdmin: Boolean,
    val canSeeFamily: Boolean,
    val router: RouterDto?,
    val tailscaleUrl: String,
    val presenceEnabled: Boolean,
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
    val taskTypes: List<TaskTypeDto> = emptyList(),
    val newTypeTitle: String = "",
    val newTypeColor: String = "#9A3B12",
    val newRoleCode: String = "",
    val newRoleTitle: String = "",
    val newRoleAdmin: Boolean = false,
    val newRoleSeeFamily: Boolean = false,
    val newTitle: String = "",
    val taskAssigneeId: Int? = null,
    val taskDue: String = LocalDate.now().toString(),
    val taskNote: String = "",
    val taskImportance: String = "normal",
    val taskTypeId: Int? = null,
    val taskNeedsControl: Boolean = false,
    val taskRepeat: String = "",
    val taskRepeatDays: String = "",
    val taskComposerOpen: Boolean = false,
    val editTaskId: Int? = null,
    val editTitle: String = "",
    val editAssigneeId: Int? = null,
    val editDue: String = "",
    val editNote: String = "",
    val editImportance: String = "normal",
    val editTypeId: Int? = null,
    val editNeedsControl: Boolean = false,
    val editRepeat: String = "",
    val editRepeatDays: String = "",
    val personComposerOpen: Boolean = false,
    val taskScopes: Set<String> = setOf("active"),
    val taskWhos: Set<String> = emptySet(),
    val taskImportances: Set<String> = emptySet(),
    val taskKindIds: Set<Int> = emptySet(),
    val userId: Int = 0,
    val calYear: Int = 0,
    val calMonth: Int = 0,
    val pickedDay: String = "",
    val eventTitle: String = "",
    val eventDate: String = "",
    val eventNote: String = "",
    val eventBirthday: Boolean = false,
    val eventPersonId: Int? = null,
    val tab: String = "tasks",
    val settingsSaved: Boolean = false,
    val hubSleeping: Boolean = false,
    val updateAvailable: Boolean = false,
    val updateName: String = "",
    val updateBusy: Boolean = false,
    val pendingCount: Int = 0,
    val events: List<EventDto> = emptyList(),
    val presence: PresenceDto? = null,
    val role: String = "",
    val canSeeFamily: Boolean = false,
    val isAdmin: Boolean = false,
    val presenceEnabled: Boolean = true,
    val roles: List<RoleDto> = emptyList(),
    val householdId: Int = 0,
    val householdName: String = "",
    val routerKind: String = "auto",
    val routerUrl: String = "",
    val routerLogin: String = "",
    val routerPassword: String = "",
    val accountName: String = "",
    val accountLogin: String = "",
    val accountPassword: String = "",
    val tailscaleUrl: String = "",
    val outboxError: String? = null,
    val editUserId: Int? = null,
    val editName: String = "",
    val editLogin: String = "",
    val editRole: String = "",
    val editMac: String = "",
    val editPassword: String = "",
    val macs: Map<Int, String> = emptyMap(),
    val personName: String = "",
    val personLogin: String = "",
    val personRole: String = "member",
    val personPassword: String = "",
    val darkTheme: Boolean = false,
)

class HubViewModel(
    private val session: SessionStore,
    private val api: HubApi,
    private val app: GorHomeHubApp,
) : ViewModel() {

    private var watchJob: Job? = null
    private val outbox = Outbox(app)
    private val taskCache = TaskCache(app)

    var state by mutableStateOf(
        HubUiState(
            loggedIn = session.isLoggedIn,
            presenceEnabled = session.presenceEnabled,
            homeUrl = session.homeUrl,
            remoteUrl = session.remoteUrl,
            routeLabel = session.routeLabel(),
            displayName = session.displayName,
            userId = session.userId,
            role = session.role,
            canSeeFamily = session.canSeeFamily,
            isAdmin = session.adminUser,
            darkTheme = session.darkTheme,
        ),
    )
        private set

    init {
        if (session.isLoggedIn) {
            restoreCachedTasks()
        } else if (outbox.list().isNotEmpty()) {
            state = state.copy(
                tasks = mergeTasks(emptyList()),
                events = mergeEvents(emptyList()),
                pendingCount = outbox.list().size,
            )
        }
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

    fun setDarkTheme(value: Boolean) {
        session.darkTheme = value
        state = state.copy(darkTheme = value)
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

    fun onTaskAssignee(id: Int?) {
        state = state.copy(taskAssigneeId = id)
    }

    fun onTaskDue(value: String) {
        state = state.copy(taskDue = value)
    }

    fun onTaskNote(value: String) {
        state = state.copy(taskNote = value)
    }

    fun onTaskImportance(value: String) {
        state = state.copy(taskImportance = value)
    }

    fun onTaskType(id: Int?) {
        state = state.copy(taskTypeId = id)
    }

    fun toggleTaskKind(id: Int) {
        val next = state.taskKindIds.toMutableSet()
        if (!next.add(id)) next.remove(id)
        state = state.copy(taskKindIds = next)
    }

    fun onNewTypeTitle(value: String) {
        state = state.copy(newTypeTitle = value)
    }

    fun onNewTypeColor(value: String) {
        state = state.copy(newTypeColor = value)
    }

    fun onTaskNeedsControl(value: Boolean) {
        state = state.copy(taskNeedsControl = value)
    }

    fun onTaskRepeat(value: String) {
        state = state.copy(taskRepeat = value)
    }

    fun toggleTaskComposer() {
        state = state.copy(taskComposerOpen = !state.taskComposerOpen, editTaskId = null)
    }

    fun onEditTitle(value: String) {
        state = state.copy(editTitle = value)
    }

    fun onEditAssignee(id: Int?) {
        state = state.copy(editAssigneeId = id)
    }

    fun onEditDue(value: String) {
        state = state.copy(editDue = value)
    }

    fun onEditNote(value: String) {
        state = state.copy(editNote = value)
    }

    fun onEditImportance(value: String) {
        state = state.copy(editImportance = value)
    }

    fun onEditType(id: Int?) {
        state = state.copy(editTypeId = id)
    }

    fun onEditNeedsControl(value: Boolean) {
        state = state.copy(editNeedsControl = value)
    }

    fun onEditRepeat(value: String) {
        state = state.copy(editRepeat = value, editRepeatDays = if (value == "weekly") state.editRepeatDays else "")
    }

    fun toggleEditRepeatDay(day: Int) {
        val current = state.editRepeatDays.split(",").filter { it.isNotBlank() }.toMutableSet()
        val key = day.toString()
        if (!current.add(key)) current.remove(key)
        val days = current.mapNotNull { it.toIntOrNull() }.sorted().joinToString(",")
        state = state.copy(editRepeat = "weekly", editRepeatDays = days)
    }

    fun beginEditTask(task: TaskDto) {
        if (task.archived) return
        state = state.copy(
            editTaskId = task.id,
            editTitle = task.title,
            editAssigneeId = task.assignee_id,
            editDue = task.due_at?.take(10).orEmpty(),
            editNote = task.description.orEmpty(),
            editImportance = task.importance,
            editTypeId = task.type_id,
            editNeedsControl = task.needs_control,
            editRepeat = task.repeat_rule,
            editRepeatDays = task.repeat_days,
            taskComposerOpen = false,
            error = null,
        )
    }

    fun cancelEditTask() {
        state = state.copy(editTaskId = null)
    }

    fun togglePersonComposer() {
        state = state.copy(personComposerOpen = !state.personComposerOpen)
    }

    fun toggleRepeatDay(day: Int) {
        val current = state.taskRepeatDays.split(",").filter { it.isNotBlank() }.toMutableSet()
        val key = day.toString()
        if (!current.add(key)) current.remove(key)
        val days = current.mapNotNull { it.toIntOrNull() }.sorted().joinToString(",")
        state = state.copy(taskRepeat = "weekly", taskRepeatDays = days)
    }

    fun onEventBirthday(value: Boolean) {
        state = state.copy(eventBirthday = value)
    }

    fun onEventPerson(id: Int?) {
        state = state.copy(eventPersonId = id)
    }

    fun toggleTaskScope(value: String) {
        val next = state.taskScopes.toMutableSet()
        if (!next.add(value)) next.remove(value)
        state = state.copy(taskScopes = next)
    }

    fun toggleTaskWho(value: String) {
        val next = state.taskWhos.toMutableSet()
        if (!next.add(value)) next.remove(value)
        state = state.copy(taskWhos = next)
    }

    fun toggleTaskImportance(value: String) {
        val next = state.taskImportances.toMutableSet()
        if (!next.add(value)) next.remove(value)
        state = state.copy(taskImportances = next)
    }

    fun onEventTitle(value: String) {
        state = state.copy(eventTitle = value)
    }

    fun onEventDate(value: String) {
        state = state.copy(eventDate = value)
    }

    fun onEventNote(value: String) {
        state = state.copy(eventNote = value)
    }

    fun ensureCalendar() {
        if (state.calYear != 0) return
        val today = LocalDate.now()
        state = state.copy(
            calYear = today.year,
            calMonth = today.monthValue,
            pickedDay = today.toString(),
            eventDate = today.toString(),
        )
    }

    fun shiftMonth(delta: Int) {
        ensureCalendar()
        val next = YearMonth.of(state.calYear, state.calMonth).plusMonths(delta.toLong())
        val today = LocalDate.now()
        val picked = if (today.year == next.year && today.monthValue == next.monthValue) {
            today
        } else {
            next.atDay(1)
        }
        state = state.copy(
            calYear = next.year,
            calMonth = next.monthValue,
            pickedDay = picked.toString(),
            eventDate = picked.toString(),
        )
    }

    fun pickDay(iso: String) {
        val day = LocalDate.parse(iso)
        state = state.copy(
            calYear = day.year,
            calMonth = day.monthValue,
            pickedDay = iso,
            eventDate = iso,
        )
    }

    fun openTab(tab: String) {
        val next = when {
            tab == "family" && !state.canSeeFamily -> "tasks"
            tab == "home" && !state.presenceEnabled -> "tasks"
            else -> tab
        }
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
                    userId = result.user.id,
                    password = "",
                    routeLabel = session.routeLabel(),
                    role = result.user.role,
                    canSeeFamily = session.canSeeFamily,
                )
                markHub(online = true)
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
        stopWatch()
        outbox.clear()
        taskCache.clear(session.userId)
        ArrivalNotifier.clearWatchNotification(app)
        session.clearSession()
        HomeWidget.show(app, loggedIn = false, userId = 0, tasks = emptyList())
        state = HubUiState(
            homeUrl = session.homeUrl,
            remoteUrl = session.remoteUrl,
            tab = "tasks",
            darkTheme = session.darkTheme,
        )
    }

    fun startWatch() {
        if (!session.isLoggedIn) return
        if (watchJob?.isActive == true) return
        watchJob = viewModelScope.launch {
            while (isActive) {
                probeHub()
                if (session.isLoggedIn && !state.hubSleeping) {
                    withContext(Dispatchers.IO) {
                        if (session.presenceEnabled) {
                            runCatching { ArrivalPoller.poll(app) }
                        }
                        runCatching { ReminderPoller.poll(app) }
                        runCatching { NoticePoller.poll(app) }
                        runCatching { UpdatePoller.poll(app) }
                        runCatching { HomeWidget.sync(app) }
                    }
                }
                delay(5_000)
            }
        }
    }

    fun stopWatch() {
        watchJob?.cancel()
        watchJob = null
    }

    private suspend fun probeHub() {
        val status = withContext(Dispatchers.IO) {
            runCatching { api.ping() }.getOrNull()
        }
        val online = status != null
        if (status != null) {
            session.presenceEnabled = status.presence_enabled
            if (state.presenceEnabled != status.presence_enabled) {
                state = state.copy(
                    presenceEnabled = status.presence_enabled,
                    tab = if (!status.presence_enabled && state.tab == "home") "tasks" else state.tab,
                )
            }
        }
        markHub(online)
        if (!online) {
            if (state.tasks.isEmpty()) restoreCachedTasks()
            if (!state.hubSleeping) {
                state = state.copy(hubSleeping = true, loading = false)
            }
            return
        }
        val hadPending = outbox.list().isNotEmpty()
        val outcome = if (hadPending) {
            withContext(Dispatchers.IO) { outbox.flush(api) }
        } else {
            FlushOutcome()
        }
        if (outcome.offline) {
            state = state.copy(hubSleeping = true, loading = false, pendingCount = outbox.list().size)
            publishOutbox()
            return
        }
        if (outcome.rejected != null) {
            state = state.copy(
                hubSleeping = false,
                loading = false,
                pendingCount = outbox.list().size,
                outboxError = outcome.rejected,
                tasks = mergeTasks(state.tasks.filter { it.id > 0 }),
                events = mergeEvents(state.events.filter { it.id > 0 }),
            )
            return
        }
        if (state.hubSleeping || hadPending) {
            state = state.copy(hubSleeping = false, error = null, outboxError = null, pendingCount = 0)
            refresh()
        }
    }

    fun discardOutboxHead() {
        val head = outbox.list().firstOrNull() ?: return
        outbox.remove(head.localId)
        state = state.copy(
            outboxError = null,
            pendingCount = outbox.list().size,
            tasks = mergeTasks(state.tasks.filter { it.id > 0 }),
            events = mergeEvents(state.events.filter { it.id > 0 }),
        )
    }

    fun refresh() {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching {
                withContext(Dispatchers.IO) {
                    val tasks = api.tasks()
                    val users = api.users()
                    val types = runCatching { api.taskTypes() }.getOrDefault(emptyList())
                    val events = runCatching { api.events() }.getOrDefault(emptyList())
                    val roles = runCatching { api.roles() }.getOrDefault(emptyList())
                    val home = runCatching { api.households() }.getOrDefault(emptyList()).firstOrNull()
                    val mine = roles.find { it.code == session.role }
                    val admin = mine?.admin == true || session.role == "admin"
                    val seeFamily = mine?.admin == true || mine?.see_family == true ||
                        (mine == null && session.canSeeFamily)
                    val status = runCatching { api.ping() }.getOrNull()
                    val presenceOn = status?.presence_enabled ?: session.presenceEnabled
                    val presence = if (presenceOn) runCatching { api.presence() }.getOrNull() else null
                    val router = if (admin && presenceOn) runCatching { api.router() }.getOrNull() else null
                    RefreshPack(
                        tasks,
                        users,
                        types,
                        events,
                        presence,
                        roles,
                        home?.id ?: 0,
                        home?.name ?: "",
                        admin,
                        seeFamily,
                        router,
                        status?.tailscale_url.orEmpty(),
                        presenceOn,
                    )
                }
            }.onSuccess { pack ->
                markHub(online = true)
                taskCache.saveTasks(session.userId, pack.tasks)
                taskCache.saveUsers(session.userId, pack.users)
                taskCache.saveTypes(session.userId, pack.types)
                TaskPoller.consider(app, pack.tasks)
                HomeWidget.show(app, loggedIn = true, userId = session.userId, tasks = pack.tasks)
                session.adminUser = pack.isAdmin
                session.familyAllowed = pack.canSeeFamily
                session.presenceEnabled = pack.presenceEnabled
                val me = pack.users.find { it.id == session.userId }
                state = state.copy(
                    loading = false,
                    hubSleeping = false,
                    tasks = mergeTasks(pack.tasks),
                    users = pack.users,
                    taskTypes = pack.types,
                    events = mergeEvents(pack.events),
                    presence = pack.presence,
                    roles = pack.roles,
                    householdId = pack.householdId,
                    householdName = pack.householdName,
                    isAdmin = pack.isAdmin,
                    canSeeFamily = pack.canSeeFamily,
                    presenceEnabled = pack.presenceEnabled,
                    tab = if (!pack.presenceEnabled && state.tab == "home") "tasks" else state.tab,
                    routerKind = pack.router?.kind ?: state.routerKind,
                    routerUrl = pack.router?.url ?: state.routerUrl,
                    routerLogin = pack.router?.login ?: state.routerLogin,
                    userId = session.userId,
                    accountName = me?.display_name ?: state.accountName,
                    accountLogin = me?.login ?: state.accountLogin,
                    tailscaleUrl = pack.tailscaleUrl,
                    macs = pack.users.associate { it.id to it.wifi_mac.orEmpty() },
                    routeLabel = session.routeLabel(),
                    pendingCount = outbox.list().size,
                    error = null,
                )
                checkUpdate()
            }.onFailure { err ->
                val sleeping = err is HubOfflineException
                markHub(online = !sleeping)
                if (sleeping && session.isLoggedIn) {
                    restoreCachedTasks()
                    state = state.copy(
                        loading = false,
                        hubSleeping = true,
                        error = if (state.tasks.isEmpty()) human(err) else null,
                    )
                    return@onFailure
                }
                state = state.copy(
                    loading = false,
                    hubSleeping = sleeping,
                    error = human(err),
                )
            }
        }
    }

    fun markDone(task: TaskDto) {
        changeStatus(task, "done", Outbox.TASK_DONE, openOnly = true)
    }

    fun markReview(task: TaskDto) {
        changeStatus(task, "review", Outbox.TASK_REVIEW, openOnly = true)
    }

    fun archiveTask(task: TaskDto) {
        changeStatus(task, "done", Outbox.TASK_DONE, openOnly = false)
    }

    fun deleteTask(task: TaskDto) {
        if (!task.archived) return
        if (task.id > 0 && !state.isAdmin) return
        if (task.id < 0) {
            val localId = -task.id
            outbox.list().filter { it.localId == localId || it.taskLocalId == localId }.forEach {
                outbox.remove(it.localId)
            }
            publishOutbox(sleeping = state.hubSleeping)
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { api.deleteTask(task.id) }
            }.onSuccess {
                state = state.copy(
                    tasks = mergeTasks(state.tasks.filter { it.id > 0 && it.id != task.id }),
                    pendingCount = outbox.list().size,
                    routeLabel = session.routeLabel(),
                )
                saveVisibleTasks()
            }.onFailure { err ->
                if (isOffline(err)) {
                    outbox.add(OutboxEntry(localId = outbox.nextId(), kind = Outbox.TASK_DELETE, taskId = task.id))
                    rememberOffline()
                } else {
                    state = state.copy(error = human(err))
                }
            }
        }
    }

    fun remind(task: TaskDto) {
        if (task.archived || task.status != "open" || task.assignee_id == null) return
        if (task.id < 0) {
            outbox.add(OutboxEntry(localId = outbox.nextId(), kind = Outbox.TASK_REMIND, taskLocalId = -task.id))
            publishOutbox(sleeping = state.hubSleeping)
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { api.remind(task.id) }
            }.onFailure { err ->
                if (isOffline(err)) {
                    outbox.add(OutboxEntry(localId = outbox.nextId(), kind = Outbox.TASK_REMIND, taskId = task.id))
                    rememberOffline()
                } else {
                    state = state.copy(error = human(err))
                }
            }
        }
    }

    private fun changeStatus(task: TaskDto, status: String, kind: String, openOnly: Boolean) {
        if (task.archived) return
        if (openOnly && task.status != "open") return
        if (task.id < 0) {
            outbox.add(OutboxEntry(localId = outbox.nextId(), kind = kind, taskLocalId = -task.id))
            publishOutbox(sleeping = state.hubSleeping)
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { api.setStatus(task.id, status) }
            }.onSuccess { updated ->
                state = state.copy(
                    tasks = mergeTasks(state.tasks.filter { it.id > 0 }.map { if (it.id == updated.id) updated else it }),
                    routeLabel = session.routeLabel(),
                    pendingCount = outbox.list().size,
                )
                saveVisibleTasks()
            }.onFailure { err ->
                if (isOffline(err)) {
                    outbox.add(OutboxEntry(localId = outbox.nextId(), kind = kind, taskId = task.id))
                    rememberOffline()
                } else {
                    state = state.copy(error = human(err))
                }
            }
        }
    }

    fun saveEditedTask() {
        val id = state.editTaskId ?: return
        val task = state.tasks.find { it.id == id } ?: run {
            state = state.copy(editTaskId = null, error = "Задача не найдена")
            return
        }
        if (task.archived) {
            state = state.copy(editTaskId = null, error = "Задачу из архива нельзя изменить")
            return
        }
        val title = state.editTitle.trim()
        if (title.isEmpty()) {
            state = state.copy(error = "Нужно название")
            return
        }
        val note = state.editNote.trim().ifBlank { null }
        val assignee = state.editAssigneeId
        val due = state.editDue.trim().ifBlank { null }?.let { "${it}T00:00:00" }
        val importance = state.editImportance
        val needsControl = state.editNeedsControl
        val repeat = state.editRepeat
        val repeatDays = state.editRepeatDays
        val typeId = state.editTypeId
        if (repeat == "weekly" && repeatDays.isBlank()) {
            state = state.copy(error = "Выберите дни повтора")
            return
        }
        if (task.id < 0) {
            val localId = -task.id
            if (!outbox.replaceCreate(localId, title, note, assignee, due, importance, needsControl, repeat, repeatDays, typeId)) {
                outbox.upsertTaskUpdate(
                    OutboxEntry(
                        localId = outbox.nextId(),
                        kind = Outbox.TASK_UPDATE,
                        title = title,
                        description = note,
                        assigneeId = assignee,
                        dueAt = due,
                        importance = importance,
                        needsControl = needsControl,
                        repeatRule = repeat,
                        repeatDays = repeatDays,
                        typeId = typeId,
                        taskLocalId = localId,
                    ),
                )
            }
            state = state.copy(editTaskId = null)
            publishOutbox(sleeping = state.hubSleeping)
            return
        }
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching {
                withContext(Dispatchers.IO) {
                    api.updateTask(task.id, title, note, assignee, due, importance, needsControl, repeat, repeatDays, typeId)
                }
            }.onSuccess { updated ->
                state = state.copy(
                    loading = false,
                    editTaskId = null,
                    tasks = mergeTasks(state.tasks.filter { it.id > 0 }.map { if (it.id == updated.id) updated else it }),
                    routeLabel = session.routeLabel(),
                    pendingCount = outbox.list().size,
                )
                saveVisibleTasks()
            }.onFailure { err ->
                if (isOffline(err)) {
                    outbox.upsertTaskUpdate(
                        OutboxEntry(
                            localId = outbox.nextId(),
                            kind = Outbox.TASK_UPDATE,
                            title = title,
                            description = note,
                            assigneeId = assignee,
                            dueAt = due,
                            importance = importance,
                            needsControl = needsControl,
                            repeatRule = repeat,
                            repeatDays = repeatDays,
                            typeId = typeId,
                            taskId = task.id,
                        ),
                    )
                    state = state.copy(editTaskId = null)
                    rememberOffline()
                } else {
                    state = state.copy(loading = false, error = human(err))
                }
            }
        }
    }

    fun addTask() {
        val title = state.newTitle.trim()
        if (title.isEmpty()) {
            state = state.copy(error = "Нужно название")
            return
        }
        val note = state.taskNote.trim().ifBlank { null }
        val assignee = state.taskAssigneeId
        val dueDay = state.taskDue.trim().ifBlank { LocalDate.now().toString() }
        val due = "${dueDay}T00:00:00"
        val importance = state.taskImportance
        val needsControl = state.taskNeedsControl
        val repeat = state.taskRepeat
        val repeatDays = state.taskRepeatDays
        val typeId = state.taskTypeId
        if (repeat == "weekly" && repeatDays.isBlank()) {
            state = state.copy(error = "Выберите дни повтора")
            return
        }
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching {
                withContext(Dispatchers.IO) {
                    api.createTask(title, note, assignee, due, importance, needsControl, repeat, repeatDays, typeId)
                }
            }.onSuccess { created ->
                session.rememberTasks(listOf(created.id))
                state = state.copy(
                    loading = false,
                    newTitle = "",
                    taskNote = "",
                    taskDue = LocalDate.now().toString(),
                    taskAssigneeId = null,
                    taskImportance = "normal",
                    taskTypeId = null,
                    taskNeedsControl = false,
                    taskRepeat = "",
                    taskRepeatDays = "",
                    taskComposerOpen = false,
                    tasks = sortTasks(listOf(created) + state.tasks),
                    routeLabel = session.routeLabel(),
                )
                saveVisibleTasks()
            }.onFailure { err ->
                if (isOffline(err)) {
                    val localId = outbox.nextId()
                    outbox.add(
                        OutboxEntry(
                            localId = localId,
                            kind = Outbox.TASK_CREATE,
                            title = title,
                            description = note,
                            assigneeId = assignee,
                            dueAt = due,
                            importance = importance,
                            needsControl = needsControl,
                            repeatRule = repeat,
                            repeatDays = repeatDays,
                            typeId = typeId,
                        ),
                    )
                    state = state.copy(
                        newTitle = "",
                        taskNote = "",
                        taskDue = LocalDate.now().toString(),
                        taskAssigneeId = null,
                        taskImportance = "normal",
                        taskTypeId = null,
                        taskNeedsControl = false,
                        taskRepeat = "",
                        taskRepeatDays = "",
                        taskComposerOpen = false,
                        loading = false,
                    )
                    rememberOffline()
                } else {
                    state = state.copy(loading = false, error = human(err))
                }
            }
        }
    }

    fun addEvent() {
        val title = state.eventTitle.trim()
        val date = state.eventDate.ifBlank { state.pickedDay }
        if (title.isEmpty()) {
            state = state.copy(error = "Нужно название")
            return
        }
        if (date.isBlank()) {
            state = state.copy(error = "Нужна дата")
            return
        }
        val notes = state.eventNote.trim().ifBlank { null }
        val birthday = state.eventBirthday
        val personId = state.eventPersonId
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching {
                withContext(Dispatchers.IO) { api.createEvent(title, date, notes, birthday, personId) }
            }.onSuccess { created ->
                pickDay(date)
                state = state.copy(
                    loading = false,
                    eventTitle = "",
                    eventNote = "",
                    eventBirthday = false,
                    eventPersonId = null,
                    events = (state.events.filter { it.id != created.id } + created)
                        .sortedWith(compareBy({ it.start_date }, { it.id })),
                    routeLabel = session.routeLabel(),
                )
            }.onFailure { err ->
                if (isOffline(err)) {
                    val localId = outbox.nextId()
                    outbox.add(
                        OutboxEntry(
                            localId = localId,
                            kind = Outbox.EVENT_CREATE,
                            title = title,
                            startDate = date,
                            notes = notes,
                            yearly = birthday,
                            personId = personId,
                        ),
                    )
                    pickDay(date)
                    state = state.copy(
                        eventTitle = "",
                        eventNote = "",
                        eventBirthday = false,
                        eventPersonId = null,
                        loading = false,
                    )
                    rememberOffline()
                } else {
                    state = state.copy(loading = false, error = human(err))
                }
            }
        }
    }

    fun deleteEvent(eventId: Int) {
        if (eventId < 0) {
            val localId = -eventId
            outbox.list().filter {
                (it.kind == Outbox.EVENT_CREATE && it.localId == localId) ||
                    (it.kind == Outbox.EVENT_DELETE && it.eventLocalId == localId)
            }.forEach { outbox.remove(it.localId) }
            publishOutbox(sleeping = state.hubSleeping)
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { api.deleteEvent(eventId) }
            }.onSuccess {
                state = state.copy(
                    events = mergeEvents(state.events.filter { it.id > 0 && it.id != eventId }),
                    pendingCount = outbox.list().size,
                    routeLabel = session.routeLabel(),
                )
            }.onFailure { err ->
                if (isOffline(err)) {
                    outbox.add(OutboxEntry(localId = outbox.nextId(), kind = Outbox.EVENT_DELETE, eventId = eventId))
                    rememberOffline()
                } else {
                    state = state.copy(error = human(err))
                }
            }
        }
    }

    private fun restoreCachedTasks() {
        if (!session.isLoggedIn) return
        val cached = taskCache.tasks(session.userId)
        val users = taskCache.users(session.userId)
        val types = taskCache.types(session.userId)
        if (cached.isEmpty() && users.isEmpty() && types.isEmpty() && outbox.list().isEmpty()) return
        val merged = mergeTasks(cached)
        state = state.copy(
            tasks = merged,
            users = users.ifEmpty { state.users },
            taskTypes = types.ifEmpty { state.taskTypes },
            events = mergeEvents(state.events.filter { it.id > 0 }),
            pendingCount = outbox.list().size,
        )
        HomeWidget.show(app, loggedIn = true, userId = session.userId, tasks = merged)
    }

    private fun saveVisibleTasks() {
        taskCache.saveTasks(session.userId, state.tasks.filter { it.id > 0 })
    }

    private fun rememberOffline() {
        markHub(online = false)
        publishOutbox(sleeping = true)
    }

    private fun publishOutbox(sleeping: Boolean = state.hubSleeping) {
        state = state.copy(
            hubSleeping = sleeping,
            loading = false,
            error = null,
            tasks = mergeTasks(state.tasks.filter { it.id > 0 }),
            events = mergeEvents(state.events.filter { it.id > 0 }),
            pendingCount = outbox.list().size,
        )
    }

    private fun mergeTasks(remote: List<TaskDto>): List<TaskDto> {
        val dropped = outbox.pendingServerTaskDeletes()
        val done = outbox.pendingServerTaskDones()
        val review = outbox.pendingServerTaskReviews()
        val updates = outbox.pendingServerTaskUpdates()
        val adjusted = remote.filter { it.id !in dropped }.map { task ->
            val edited = updates[task.id]
            val next = if (edited == null) {
                task
            } else {
                task.copy(
                    title = edited.title,
                    description = edited.description,
                    assignee_id = edited.assigneeId,
                    due_at = edited.dueAt,
                    importance = edited.importance,
                    needs_control = edited.needsControl,
                    repeat_rule = edited.repeatRule,
                    repeat_days = edited.repeatDays,
                    type_id = edited.typeId,
                )
            }
            when {
                next.id in done -> next.copy(status = "done", archived = true)
                next.id in review -> next.copy(status = "review", archived = false)
                else -> next
            }
        }
        return sortTasks(outbox.pendingTasks() + adjusted)
    }

    private fun sortTasks(tasks: List<TaskDto>): List<TaskDto> {
        return tasks.sortedWith(
            compareBy<TaskDto> { importanceRank(it.importance) }.thenBy { if (it.id < 0) it.id else -it.id },
        )
    }

    private fun importanceRank(value: String): Int = when (value) {
        "high" -> 0
        "low" -> 2
        else -> 1
    }

    private fun mergeEvents(remote: List<EventDto>): List<EventDto> {
        val hidden = outbox.pendingServerEventDeletes()
        return (outbox.pendingEvents() + remote.filter { it.id !in hidden })
            .sortedWith(compareBy({ it.start_date }, { it.id }))
    }

    private fun isOffline(err: Throwable): Boolean {
        if (err is ApiException) return false
        if (err is HubOfflineException || err is java.io.IOException) return true
        val text = err.message.orEmpty()
        return text.contains("Failed to connect", ignoreCase = true) ||
            text.contains("timeout", ignoreCase = true)
    }

    fun onHouseholdName(value: String) { state = state.copy(householdName = value) }
    fun onMac(userId: Int, value: String) { state = state.copy(macs = state.macs + (userId to value)) }
    fun onPersonName(value: String) { state = state.copy(personName = value) }
    fun onPersonLogin(value: String) { state = state.copy(personLogin = value) }
    fun onPersonRole(value: String) { state = state.copy(personRole = value) }
    fun onPersonPassword(value: String) { state = state.copy(personPassword = value) }
    fun onAccountName(value: String) { state = state.copy(accountName = value) }
    fun onAccountLogin(value: String) { state = state.copy(accountLogin = value) }
    fun onAccountPassword(value: String) { state = state.copy(accountPassword = value) }
    fun onRouterKind(value: String) { state = state.copy(routerKind = value) }
    fun onRouterUrl(value: String) { state = state.copy(routerUrl = value) }
    fun onRouterLogin(value: String) { state = state.copy(routerLogin = value) }
    fun onRouterPassword(value: String) { state = state.copy(routerPassword = value) }
    fun onEditName(value: String) { state = state.copy(editName = value) }
    fun onEditLogin(value: String) { state = state.copy(editLogin = value) }
    fun onEditRole(value: String) { state = state.copy(editRole = value) }
    fun onEditMac(value: String) { state = state.copy(editMac = value) }
    fun onEditPassword(value: String) { state = state.copy(editPassword = value) }

    fun beginEdit(user: UserDto) {
        state = state.copy(
            editUserId = user.id,
            editName = user.display_name,
            editLogin = user.login,
            editRole = user.role,
            editMac = user.wifi_mac.orEmpty(),
            editPassword = "",
            error = null,
        )
    }

    fun cancelEdit() {
        state = state.copy(editUserId = null, editPassword = "")
    }

    fun saveHousehold() {
        val name = state.householdName.trim()
        val id = state.householdId
        if (name.isEmpty() || id == 0) {
            state = state.copy(error = "Нужно название семьи")
            return
        }
        launchAdmin { api.renameHousehold(id, name) }
    }

    fun saveMacs() {
        val items = state.users.map { MacWrite(it.id, state.macs[it.id].orEmpty()) }
        launchAdmin { api.saveMacs(items) }
    }

    fun addPerson() {
        val name = state.personName.trim()
        val login = state.personLogin.trim()
        val password = state.personPassword
        if (name.isEmpty() || login.length < 2) {
            state = state.copy(error = "Нужны имя и логин", personComposerOpen = true)
            return
        }
        if (password.length < 4) {
            state = state.copy(error = "Пароль — минимум 4 символа", personComposerOpen = true)
            return
        }
        val role = state.personRole.ifBlank { "member" }
        launchAdmin(after = {
            state = state.copy(
                personName = "",
                personLogin = "",
                personPassword = "",
                personRole = "member",
                personComposerOpen = false,
            )
        }) { api.createUser(name, login, role, password) }
    }

    fun onNewRoleCode(value: String) { state = state.copy(newRoleCode = value) }
    fun onNewRoleTitle(value: String) { state = state.copy(newRoleTitle = value) }
    fun onNewRoleAdmin(value: Boolean) { state = state.copy(newRoleAdmin = value) }
    fun onNewRoleSeeFamily(value: Boolean) { state = state.copy(newRoleSeeFamily = value) }

    fun addRole() {
        val code = state.newRoleCode.trim()
        val title = state.newRoleTitle.trim()
        if (code.length < 2 || title.isEmpty()) {
            state = state.copy(error = "Нужны код и название роли")
            return
        }
        val admin = state.newRoleAdmin
        val seeFamily = state.newRoleSeeFamily
        launchAdmin(after = {
            state = state.copy(newRoleCode = "", newRoleTitle = "", newRoleAdmin = false, newRoleSeeFamily = false)
        }) { api.createRole(code, title, admin, seeFamily) }
    }

    fun saveRole(code: String, title: String, admin: Boolean, seeFamily: Boolean) {
        val name = title.trim()
        if (name.isEmpty()) {
            state = state.copy(error = "Нужно название роли")
            return
        }
        launchAdmin { api.updateRole(code, name, admin, seeFamily) }
    }

    fun deleteRole(code: String) {
        launchAdmin { api.deleteRole(code) }
    }

    fun saveEditedUser() {
        val id = state.editUserId ?: return
        val name = state.editName.trim()
        val login = state.editLogin.trim()
        val role = state.editRole
        val password = state.editPassword
        val mac = state.editMac
        launchAdmin(after = {
            state = state.copy(editUserId = null, editPassword = "")
        }) { api.updateUser(id, name, login, role, password, mac) }
    }

    fun saveMember(id: Int, name: String, login: String, role: String, password: String) {
        val person = state.users.find { it.id == id } ?: return
        val display = name.trim()
        val account = login.trim()
        if (display.isEmpty() || account.length < 2) {
            state = state.copy(error = "Нужны имя и логин")
            return
        }
        if (password.isNotEmpty() && password.length < 4) {
            state = state.copy(error = "Пароль — минимум 4 символа или пусто")
            return
        }
        launchAdmin { api.updateUser(id, display, account, role, password, person.wifi_mac.orEmpty()) }
    }

    fun deleteMember(id: Int) {
        launchAdmin { api.deleteUser(id) }
    }

    fun deleteEditedUser() {
        val id = state.editUserId ?: return
        launchAdmin(after = {
            state = state.copy(editUserId = null)
        }) { api.deleteUser(id) }
    }

    fun addTaskType() {
        val title = state.newTypeTitle.trim()
        val color = state.newTypeColor.trim()
        if (title.isEmpty()) {
            state = state.copy(error = "Нужно название типа")
            return
        }
        viewModelScope.launch {
            state = state.copy(loading = true, error = null, settingsSaved = false)
            runCatching {
                withContext(Dispatchers.IO) { api.createTaskType(title, color) }
            }.onSuccess {
                state = state.copy(newTypeTitle = "", newTypeColor = "#9A3B12", settingsSaved = true)
                refresh()
            }.onFailure { err ->
                state = state.copy(loading = false, error = human(err))
            }
        }
    }

    fun saveTaskType(id: Int, title: String, color: String) {
        val name = title.trim()
        if (name.isEmpty()) {
            state = state.copy(error = "Нужно название типа")
            return
        }
        viewModelScope.launch {
            state = state.copy(loading = true, error = null, settingsSaved = false)
            runCatching {
                withContext(Dispatchers.IO) { api.updateTaskType(id, name, color) }
            }.onSuccess {
                state = state.copy(settingsSaved = true)
                refresh()
            }.onFailure { err ->
                state = state.copy(loading = false, error = human(err))
            }
        }
    }

    fun deleteTaskType(id: Int) {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null, settingsSaved = false)
            runCatching {
                withContext(Dispatchers.IO) { api.deleteTaskType(id) }
            }.onSuccess {
                state = state.copy(
                    settingsSaved = true,
                    taskKindIds = state.taskKindIds - id,
                    taskTypeId = if (state.taskTypeId == id) null else state.taskTypeId,
                    editTypeId = if (state.editTypeId == id) null else state.editTypeId,
                )
                refresh()
            }.onFailure { err ->
                state = state.copy(loading = false, error = human(err))
            }
        }
    }

    fun saveAccount() {
        val name = state.accountName.trim()
        val login = state.accountLogin.trim()
        if (name.isEmpty() || login.length < 2) {
            state = state.copy(error = "Нужны имя и логин")
            return
        }
        if (state.accountPassword.isNotEmpty() && state.accountPassword.length < 4) {
            state = state.copy(error = "Пароль — минимум 4 символа или пусто")
            return
        }
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            runCatching {
                withContext(Dispatchers.IO) {
                    api.updateAccount(name, login, state.accountPassword)
                }
            }.onSuccess { user ->
                session.displayName = user.display_name
                state = state.copy(
                    loading = false,
                    displayName = user.display_name,
                    accountName = user.display_name,
                    accountLogin = user.login,
                    accountPassword = "",
                    settingsSaved = true,
                )
                refresh()
            }.onFailure { err ->
                fail(err)
            }
        }
    }

    fun saveRouter() {
        val kind = state.routerKind
        val url = state.routerUrl.trim()
        val login = state.routerLogin.trim()
        val password = state.routerPassword
        launchAdmin(after = {
            state = state.copy(routerPassword = "")
        }) { api.saveRouter(kind, url, login, password) }
    }

    fun savePresence(enabled: Boolean) {
        launchAdmin(after = {
            session.presenceEnabled = enabled
            state = state.copy(
                presenceEnabled = enabled,
                tab = if (!enabled && state.tab == "home") "tasks" else state.tab,
            )
        }) { api.savePresence(enabled) }
    }

    private fun launchAdmin(after: () -> Unit = {}, block: suspend () -> Any?) {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null, settingsSaved = false)
            runCatching { withContext(Dispatchers.IO) { block() } }
                .onSuccess {
                    after()
                    state = state.copy(loading = false, settingsSaved = true)
                    refresh()
                }
                .onFailure { fail(it) }
        }
    }

    private fun fail(err: Throwable) {
        val sleeping = isOffline(err)
        if (sleeping) markHub(online = false)
        state = state.copy(loading = false, hubSleeping = sleeping || state.hubSleeping, error = human(err))
    }

    fun downloadUpdate() {
        if (state.updateBusy) return
        if (!AppInstaller.canInstall(app)) {
            AppInstaller.openInstallSettings(app)
            state = state.copy(error = "Разреши установку для GorHomeHub и нажми «Обновить» ещё раз")
            return
        }
        viewModelScope.launch {
            state = state.copy(updateBusy = true, error = null)
            val file = File(app.cacheDir, "updates/gorhomehub.apk")
            runCatching {
                withContext(Dispatchers.IO) { api.downloadApk(file) }
            }.onSuccess {
                state = state.copy(updateBusy = false)
                AppInstaller.install(app, file)
            }.onFailure { err ->
                state = state.copy(updateBusy = false, error = human(err))
            }
        }
    }

    private fun checkUpdate() {
        viewModelScope.launch {
            val remote = withContext(Dispatchers.IO) { UpdatePoller.poll(app) } ?: return@launch
            state = state.copy(
                updateName = remote.version_name,
                updateAvailable = remote.version_code > BuildConfig.VERSION_CODE,
            )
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
