package com.gorhomehub.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.gorhomehub.app.BuildConfig
import com.gorhomehub.app.EventDto
import com.gorhomehub.app.HubUiState
import com.gorhomehub.app.HubViewModel
import com.gorhomehub.app.MemberPresenceDto
import com.gorhomehub.app.RoleDto
import com.gorhomehub.app.TaskDto
import com.gorhomehub.app.TaskTypeDto
import com.gorhomehub.app.UserDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HubApp(vm: HubViewModel) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val loggedIn = vm.state.loggedIn
    DisposableEffect(lifecycle, loggedIn) {
        if (!loggedIn) {
            vm.stopWatch()
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> vm.startWatch()
                    Lifecycle.Event.ON_STOP -> vm.stopWatch()
                    else -> Unit
                }
            }
            lifecycle.addObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                vm.startWatch()
            }
            onDispose {
                lifecycle.removeObserver(observer)
                vm.stopWatch()
            }
        }
    }
    if (!loggedIn) {
        LoginScreen(vm)
        return
    }
    val tab = vm.state.tab
    val title = when (tab) {
        "home" -> "Кто дома"
        "calendar" -> "Календарь"
        "family" -> "Семья"
        "classifiers" -> "Классификаторы"
        "settings" -> "Настройки"
        else -> "Задачи"
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (vm.state.hubSleeping) "Дом спит" else title)
                        if (vm.state.pendingCount > 0) {
                            Text(
                                "Ждёт отправки: ${vm.state.pendingCount}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        if (!vm.state.outboxError.isNullOrBlank()) {
                            Text(
                                vm.state.outboxError ?: "",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            TextButton(onClick = vm::discardOutboxHead) {
                                Text("Убрать из очереди")
                            }
                        }
                        if (vm.state.pendingCount == 0 &&
                            vm.state.outboxError.isNullOrBlank() &&
                            vm.state.routeLabel.isNotBlank() &&
                            !vm.state.hubSleeping
                        ) {
                            Text(
                                "через ${vm.state.routeLabel}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                },
                actions = {
                    HubStatusDot(online = !vm.state.hubSleeping)
                    IconButton(onClick = vm::refresh) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
                    }
                    IconButton(onClick = vm::signOut) {
                        Icon(Icons.Outlined.Logout, contentDescription = "Выйти")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == "tasks",
                    onClick = { vm.openTab("tasks") },
                    icon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null) },
                    label = { Text("Задачи") },
                )
                NavigationBarItem(
                    selected = tab == "calendar",
                    onClick = { vm.openTab("calendar") },
                    icon = { Icon(Icons.Outlined.DateRange, contentDescription = null) },
                    label = { Text("Календарь") },
                )
                if (vm.state.presenceEnabled) {
                    NavigationBarItem(
                        selected = tab == "home",
                        onClick = { vm.openTab("home") },
                        icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                        label = { Text("Кто дома") },
                    )
                }
                if (vm.state.canSeeFamily) {
                    NavigationBarItem(
                        selected = tab == "family",
                        onClick = { vm.openTab("family") },
                        icon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                        label = { Text("Семья") },
                    )
                }
                NavigationBarItem(
                    selected = tab == "classifiers",
                    onClick = { vm.openTab("classifiers") },
                    icon = { Icon(Icons.Outlined.Category, contentDescription = null) },
                    label = { Text("Классы") },
                )
                NavigationBarItem(
                    selected = tab == "settings",
                    onClick = { vm.openTab("settings") },
                    icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                    label = { Text("Настройки") },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (vm.state.updateAvailable) {
                UpdateBar(vm)
            }
            val inner = Modifier.weight(1f)
            when (tab) {
                "home" -> if (vm.state.presenceEnabled) HomeScreen(vm, inner) else TasksScreen(vm, inner)
                "calendar" -> CalendarScreen(vm, inner)
                "family" -> if (vm.state.canSeeFamily) FamilyScreen(vm, inner) else TasksScreen(vm, inner)
                "classifiers" -> ClassifiersScreen(vm, inner)
                "settings" -> SettingsScreen(vm, inner)
                else -> TasksScreen(vm, inner)
            }
        }
    }
}

@Composable
private fun UpdateBar(vm: HubViewModel) {
    val state = vm.state
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Есть версия ${state.updateName.ifBlank { "новее" }}",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = vm::downloadUpdate, enabled = !state.updateBusy) {
            Text(if (state.updateBusy) "Качаю…" else "Обновить")
        }
    }
}

@Composable
private fun LoginScreen(vm: HubViewModel) {
    val state = vm.state
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Домашний хаб", style = MaterialTheme.typography.labelMedium)
        Text("Вход", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = state.homeUrl,
            onValueChange = vm::onHomeUrl,
            label = { Text("Дома (Wi‑Fi)") },
            placeholder = { Text("http://192.168.100.189:8000") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = state.remoteUrl,
            onValueChange = vm::onRemoteUrl,
            label = { Text("С улицы (Tailscale)") },
            placeholder = { Text("http://100.x.x.x:8000") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = state.login,
            onValueChange = vm::onLogin,
            label = { Text("Логин") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = state.password,
            onValueChange = vm::onPassword,
            label = { Text("Пароль") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.error != null) {
            Spacer(Modifier.height(12.dp))
            Text(state.error, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = vm::signIn,
            enabled = !state.loading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (state.loading) "Входим…" else "Войти")
        }
    }
}

@Composable
private fun HubStatusDot(online: Boolean) {
    val color = if (online) Color(0xFF2F9E44) else Color(0xFF9E9E9E)
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Icon(
            Icons.Filled.Circle,
            contentDescription = if (online) "Хаб на связи" else "Дом спит",
            tint = color,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun SettingsScreen(vm: HubViewModel, modifier: Modifier = Modifier) {
    val state = vm.state
    val roleTitle = state.roles.find { it.code == state.role }?.title ?: state.role
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.hubSleeping) item { SleepingBanner() }
        if (state.error != null) {
            item { Text(state.error ?: "", color = MaterialTheme.colorScheme.error) }
        }
        if (state.settingsSaved) {
            item { Text("Сохранено", color = MaterialTheme.colorScheme.primary) }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Оформление", style = MaterialTheme.typography.titleMedium)
                    Text("Тема сохраняется на этом телефоне.", style = MaterialTheme.typography.bodySmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(if (state.darkTheme) "Тёмная тема" else "Светлая тема")
                        ThemeIconButton(state.darkTheme) { vm.setDarkTheme(!state.darkTheme) }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Моя учётка", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(state.accountName, vm::onAccountName, label = { Text("Имя") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(state.accountLogin, vm::onAccountLogin, label = { Text("Логин") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(roleTitle, {}, readOnly = true, label = { Text("Роль") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        state.accountPassword,
                        vm::onAccountPassword,
                        label = { Text("Новый пароль (пусто — не менять)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(onClick = vm::saveAccount, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Сохранить") }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Связь с хабом", style = MaterialTheme.typography.titleMedium)
                    if (state.tailscaleUrl.isNotBlank()) {
                        Text("Tailscale на домашнем ПК: ${state.tailscaleUrl}", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("Tailscale на ПК не найден. Вставьте адрес 100.x в поле «С улицы», когда он появится.", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(state.homeUrl, vm::onHomeUrl, label = { Text("Дома (Wi‑Fi)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(state.remoteUrl, vm::onRemoteUrl, label = { Text("С улицы (Tailscale)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(onClick = vm::saveConnection, modifier = Modifier.fillMaxWidth()) { Text("Сохранить адреса") }
                }
            }
        }
        if (state.isAdmin) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Кто дома", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Хаб опрашивает роутер, показывает вкладку и присылает уведомления, когда кто-то появляется в домашнем Wi‑Fi.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = state.presenceEnabled,
                                onCheckedChange = { vm.savePresence(it) },
                                enabled = !state.loading,
                            )
                            Text("Следить, кто дома")
                        }
                    }
                }
            }
        }
        if (state.isAdmin && state.presenceEnabled) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Роутер Wi‑Fi", style = MaterialTheme.typography.titleMedium)
                        Text("Нужен, чтобы вкладка «Кто дома» видела устройства в сети.", style = MaterialTheme.typography.bodySmall)
                        ChoiceField(
                            label = "Тип",
                            value = when (state.routerKind) {
                                "tenda" -> "Tenda"
                                "keenetic" -> "Keenetic"
                                else -> "Авто"
                            },
                            options = listOf("auto" to "Авто", "tenda" to "Tenda", "keenetic" to "Keenetic"),
                            onPick = vm::onRouterKind,
                        )
                        OutlinedTextField(state.routerUrl, vm::onRouterUrl, label = { Text("Адрес") }, placeholder = { Text("http://192.168.100.1") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(state.routerLogin, vm::onRouterLogin, label = { Text("Логин (у Tenda часто не нужен)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            state.routerPassword,
                            vm::onRouterPassword,
                            label = { Text("Пароль (пусто — не менять)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = vm::saveRouter, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Сохранить роутер") }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Приложение", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (state.updateAvailable) {
                            "На хабе версия ${state.updateName}. Скачается и откроется установка Android."
                        } else {
                            "Эта сборка ${BuildConfig.VERSION_NAME}. Новая появится здесь после сборки APK."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (state.updateAvailable) {
                        Button(
                            onClick = vm::downloadUpdate,
                            enabled = !state.updateBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (state.updateBusy) "Качаю…" else "Обновить") }
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = vm::signOut, modifier = Modifier.fillMaxWidth()) { Text("Выйти") }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun TasksScreen(vm: HubViewModel, modifier: Modifier = Modifier) {
    val state = vm.state
    val names = state.users.associate { it.id to it.display_name }
    val visible = state.tasks.filter { task ->
        (state.isAdmin || task.visibleTo(state.userId)) && task.matchesFilters(state)
    }
    val active = visible.filter { !it.archived }
    val archive = visible.filter { it.archived }
    val showActive = state.taskScopes.isEmpty() || "active" in state.taskScopes
    val showArchive = state.taskScopes.isEmpty() || "archive" in state.taskScopes
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.hubSleeping) {
            item { SleepingBanner() }
        }
        if (state.error != null) {
            item { Text(state.error ?: "", color = MaterialTheme.colorScheme.error) }
        }
        item { TaskFilters(state, vm) }
        if (state.editTaskId != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Изменить задачу", style = MaterialTheme.typography.titleMedium)
                        TaskFormFields(
                            title = state.editTitle,
                            onTitle = vm::onEditTitle,
                            people = state.users,
                            assigneeId = state.editAssigneeId,
                            onAssignee = vm::onEditAssignee,
                            importance = state.editImportance,
                            onImportance = vm::onEditImportance,
                            types = state.taskTypes,
                            typeId = state.editTypeId,
                            onType = vm::onEditType,
                            due = state.editDue,
                            onDue = vm::onEditDue,
                            needsControl = state.editNeedsControl,
                            onNeedsControl = vm::onEditNeedsControl,
                            repeat = state.editRepeat,
                            onRepeat = vm::onEditRepeat,
                            repeatDays = state.editRepeatDays,
                            onToggleDay = vm::toggleEditRepeatDay,
                            note = state.editNote,
                            onNote = vm::onEditNote,
                        )
                        Button(
                            onClick = vm::saveEditedTask,
                            enabled = !state.loading,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Сохранить") }
                        TextButton(onClick = vm::cancelEditTask) { Text("Отмена") }
                    }
                }
            }
        }
        if (showActive) {
            item { Text("Активные", style = MaterialTheme.typography.titleMedium) }
        }
        if (state.loading && state.tasks.isEmpty() && !state.hubSleeping) {
            item { CircularProgressIndicator(modifier = Modifier.padding(24.dp)) }
        }
        if (state.hubSleeping && state.tasks.isNotEmpty()) {
            item { Text("Показаны задачи, сохранённые на телефоне.", style = MaterialTheme.typography.bodySmall) }
        }
        if (showActive && active.isEmpty() && !state.loading) {
            item {
                Text(
                    when {
                        state.hubSleeping && state.tasks.isEmpty() -> "Сохранённых задач пока нет. Список появится, когда хаб будет включён."
                        state.filtersAreDefault() -> "Нет активных задач."
                        else -> "Нет таких активных задач."
                    },
                )
            }
        }
        if (showActive) {
            items(active, key = { it.id }) { task ->
                TaskCard(
                    task,
                    names[task.assignee_id],
                    type = state.taskTypes.find { it.id == task.type_id },
                    me = state.userId,
                    onDone = { vm.markDone(task) },
                    onReview = { vm.markReview(task) },
                    onArchive = { vm.archiveTask(task) },
                    onRemind = { vm.remind(task) },
                    onEdit = { vm.beginEditTask(task) },
                )
            }
        }
        if (showArchive) {
            item { Text("Архив", style = MaterialTheme.typography.titleMedium) }
            if (archive.isEmpty() && !state.loading) {
                item { Text(if (state.taskScopes == setOf("archive") && state.taskWhos.isEmpty() && state.taskImportances.isEmpty() && state.taskKindIds.isEmpty()) "Архив пуст." else "В архиве ничего не нашлось.") }
            }
            items(archive, key = { "arch-${it.id}" }) { task ->
                ArchiveTaskCard(
                    task,
                    names[task.assignee_id],
                    type = state.taskTypes.find { it.id == task.type_id },
                    canDelete = state.isAdmin || task.id < 0,
                    onDelete = { vm.deleteTask(task) },
                )
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = vm::toggleTaskComposer),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Новая задача",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(if (state.taskComposerOpen) "Свернуть" else "Открыть")
                    }
                    if (!state.taskComposerOpen) return@Column
                    TaskFormFields(
                        title = state.newTitle,
                        onTitle = vm::onNewTitle,
                        people = state.users,
                        assigneeId = state.taskAssigneeId,
                        onAssignee = vm::onTaskAssignee,
                        importance = state.taskImportance,
                        onImportance = vm::onTaskImportance,
                        types = state.taskTypes,
                        typeId = state.taskTypeId,
                        onType = vm::onTaskType,
                        due = state.taskDue,
                        onDue = vm::onTaskDue,
                        allowClearDue = false,
                        needsControl = state.taskNeedsControl,
                        onNeedsControl = vm::onTaskNeedsControl,
                        repeat = state.taskRepeat,
                        onRepeat = vm::onTaskRepeat,
                        repeatDays = state.taskRepeatDays,
                        onToggleDay = vm::toggleRepeatDay,
                        note = state.taskNote,
                        onNote = vm::onTaskNote,
                    )
                    Button(
                        onClick = vm::addTask,
                        enabled = !state.loading,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Добавить") }
                }
            }
        }
    }
}

@Composable
private fun SleepingBanner() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("Дом спит", style = MaterialTheme.typography.titleMedium)
            Text(
                "Компьютер выключен или телефон не видит хаб. Дома — тот же Wi‑Fi. С улицы включите Tailscale.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun HomeScreen(vm: HubViewModel, modifier: Modifier = Modifier) {
    val state = vm.state
    val members = state.presence?.members.orEmpty()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.hubSleeping) item { SleepingBanner() }
        if (state.presence?.error != null) {
            item { Text(state.presence.error ?: "", color = MaterialTheme.colorScheme.error) }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("По домашнему Wi‑Fi", style = MaterialTheme.typography.titleMedium)
                    if (state.presence?.router_ok == true) {
                        Text(
                            "«Дома» = телефон или компьютер сейчас в домашнем Wi‑Fi. MAC должен совпасть с тем, что видит роутер.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (members.isEmpty() && !state.hubSleeping) {
                        Text("Пока нет данных. Настройте роутер в Настройках.")
                    }
                    members.forEach { member ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(member.display_name, style = MaterialTheme.typography.titleSmall)
                            Text(homeLabel(member), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FamilyScreen(vm: HubViewModel, modifier: Modifier = Modifier) {
    val state = vm.state
    val titles = state.roles.associate { it.code to it.title }
    val unknown = state.presence?.unknown_hosts.orEmpty()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.hubSleeping) item { SleepingBanner() }
        if (state.error != null) {
            item { Text(state.error ?: "", color = MaterialTheme.colorScheme.error) }
        }
        if (state.isAdmin) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Название", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(state.householdName, vm::onHouseholdName, label = { Text("Как зовём дом") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(onClick = vm::saveHousehold, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Сохранить") }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Люди", style = MaterialTheme.typography.titleMedium)
                    if (state.users.isEmpty()) Text("Пока никого нет.")
                    state.users.forEach { person ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(person.display_name, style = MaterialTheme.typography.titleSmall)
                                val role = titles[person.role] ?: person.role
                                val mac = if (state.presenceEnabled) person.wifi_mac?.let { " · $it" }.orEmpty() else ""
                                Text("${person.login} · $role$mac", style = MaterialTheme.typography.bodySmall)
                            }
                            if (state.isAdmin) {
                                TextButton(onClick = { vm.openTab("classifiers") }) { Text("Изменить") }
                            }
                        }
                    }
                }
            }
        }
        if (state.isAdmin && state.presenceEnabled) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("MAC для «кто дома»", style = MaterialTheme.typography.titleMedium)
                        Text("Бери MAC из списка «в сети без привязки» — это то, что видит роутер.", style = MaterialTheme.typography.bodySmall)
                        state.users.forEach { person ->
                            OutlinedTextField(
                                state.macs[person.id].orEmpty(),
                                { vm.onMac(person.id, it) },
                                label = { Text(person.display_name) },
                                placeholder = { Text("aa:bb:cc:dd:ee:ff") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Button(onClick = vm::saveMacs, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Сохранить MAC") }
                    }
                }
            }
            if (unknown.isNotEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("В сети без привязки", style = MaterialTheme.typography.titleMedium)
                            unknown.forEach { host ->
                                Text(host.name, style = MaterialTheme.typography.titleSmall)
                                Text("${host.mac} · ${host.ip}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        if (state.isAdmin) {
            item {
                TextButton(onClick = { vm.openTab("classifiers") }) {
                    Text("Членов семьи настраивают в классификаторах")
                }
            }
        }
    }
}

@Composable
private fun ClassifiersScreen(vm: HubViewModel, modifier: Modifier = Modifier) {
    val state = vm.state
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.hubSleeping) item { SleepingBanner() }
        if (state.error != null) {
            item { Text(state.error ?: "", color = MaterialTheme.colorScheme.error) }
        }
        if (state.settingsSaved) {
            item { Text("Сохранено", color = MaterialTheme.colorScheme.primary) }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Члены семьи", style = MaterialTheme.typography.titleMedium)
                    val titles = state.roles.associate { it.code to it.title }
                    if (state.users.isEmpty()) Text("Пока никого нет.")
                    state.users.forEach { person ->
                        if (state.isAdmin) {
                            MemberEditor(
                                person = person,
                                roles = state.roles,
                                enabled = !state.loading,
                                onSave = { name, login, role, password -> vm.saveMember(person.id, name, login, role, password) },
                                onDelete = { vm.deleteMember(person.id) },
                            )
                        } else {
                            Text("${person.display_name} · ${titles[person.role] ?: person.role}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (state.isAdmin) {
                        var addMember by remember { mutableStateOf(false) }
                        TextButton(onClick = { addMember = !addMember }) { Text(if (addMember) "Свернуть" else "Новый член семьи") }
                        if (addMember) {
                            OutlinedTextField(state.personName, vm::onPersonName, placeholder = { Text("Папа") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(state.personLogin, vm::onPersonLogin, placeholder = { Text("dad") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            ChoiceField(
                                label = "Роль",
                                value = titles[state.personRole] ?: state.personRole,
                                options = state.roles.map { it.code to it.title }.ifEmpty { listOf("member" to "Член семьи") },
                                onPick = vm::onPersonRole,
                            )
                            OutlinedTextField(
                                state.personPassword,
                                vm::onPersonPassword,
                                placeholder = { Text("пароль") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(onClick = vm::addPerson, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Добавить") }
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Типы задач", style = MaterialTheme.typography.titleMedium)
                    state.taskTypes.forEach { item ->
                        TaskTypeEditor(
                            item = item,
                            enabled = !state.loading,
                            onSave = { title, color -> vm.saveTaskType(item.id, title, color) },
                            onDelete = { vm.deleteTaskType(item.id) },
                        )
                    }
                    var addType by remember { mutableStateOf(false) }
                    TextButton(onClick = { addType = !addType }) { Text(if (addType) "Свернуть" else "Новый тип") }
                    if (addType) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TypeColorDot(state.newTypeColor, vm::onNewTypeColor)
                            OutlinedTextField(
                                value = state.newTypeTitle,
                                onValueChange = vm::onNewTypeTitle,
                                placeholder = { Text("Новый тип") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = vm::addTaskType, enabled = !state.loading) {
                                Icon(Icons.Outlined.Check, contentDescription = "Добавить тип")
                            }
                        }
                    }
                }
            }
        }
        if (state.isAdmin) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Роли", style = MaterialTheme.typography.titleMedium)
                        state.roles.forEach { role ->
                            RoleEditor(
                                role = role,
                                enabled = !state.loading,
                                onSave = { title, admin, seeFamily -> vm.saveRole(role.code, title, admin, seeFamily) },
                                onDelete = { vm.deleteRole(role.code) },
                            )
                        }
                        var addRole by remember { mutableStateOf(false) }
                        TextButton(onClick = { addRole = !addRole }) { Text(if (addRole) "Свернуть" else "Новая роль") }
                        if (addRole) {
                            OutlinedTextField(state.newRoleCode, vm::onNewRoleCode, placeholder = { Text("guest") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(state.newRoleTitle, vm::onNewRoleTitle, placeholder = { Text("Гость") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = state.newRoleAdmin, onCheckedChange = vm::onNewRoleAdmin)
                                Text("Админ")
                                Checkbox(checked = state.newRoleSeeFamily, onCheckedChange = vm::onNewRoleSeeFamily)
                                Text("Семья")
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = vm::addRole, enabled = !state.loading) {
                                    Icon(Icons.Outlined.Check, contentDescription = "Добавить роль")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun homeLabel(member: MemberPresenceDto): String {
    return when {
        member.home -> "дома"
        member.wifi_mac.isNullOrBlank() -> "нет MAC"
        else -> "не в Wi‑Fi"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarScreen(vm: HubViewModel, modifier: Modifier = Modifier) {
    val state = vm.state
    LaunchedEffect(Unit) { vm.ensureCalendar() }
    val today = LocalDate.now()
    val year = if (state.calYear == 0) today.year else state.calYear
    val month = if (state.calMonth == 0) today.monthValue else state.calMonth
    val picked = state.pickedDay.ifBlank { today.toString() }
    val weeks = remember(year, month) { monthWeeks(year, month) }
    val dayEvents = state.events.filter { eventCovers(it, picked) }
    val dayTasks = tasksDue(state, picked)
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.hubSleeping) {
            item { SleepingBanner() }
        }
        if (state.error != null) {
            item { Text(state.error ?: "", color = MaterialTheme.colorScheme.error) }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MonthArrow("←") { vm.shiftMonth(-1) }
                        Text(
                            monthTitle(year, month).uppercase(),
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        MonthArrow("→") { vm.shiftMonth(1) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        weekdays.forEach { name ->
                            Text(
                                name,
                                modifier = Modifier.weight(1f).padding(bottom = 4.dp),
                                textAlign = TextAlign.Center,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    weeks.forEach { week ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            week.forEach { day ->
                                val iso = day.toString()
                                DayCell(
                                    day = day,
                                    inMonth = day.monthValue == month && day.year == year,
                                    today = day == today,
                                    picked = iso == picked,
                                    rails = railTones(state, iso),
                                    startLabel = taskStartLabel(taskStarts(state, iso)),
                                    events = state.events.filter { eventCovers(it, iso) },
                                    onClick = { vm.pickDay(iso) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        dayTitle(picked).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (dayTasks.isEmpty() && dayEvents.isEmpty()) {
                        Text(
                            "На этот день пусто.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    dayTasks.forEach { task ->
                        val type = state.taskTypes.find { it.id == task.type_id }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(type?.let { pastelTypeColor(it.color) } ?: Color.Transparent)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(task.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    buildString {
                                        append("задача")
                                        type?.title?.let { append(" · $it") }
                                        task.due_at?.take(10)?.let { due ->
                                            val parsed = runCatching { LocalDate.parse(due) }.getOrNull()
                                            if (parsed != null) {
                                                append(" · до ${parsed.dayOfMonth.toString().padStart(2, '0')}.${parsed.monthValue.toString().padStart(2, '0')}")
                                            }
                                        }
                                        state.users.find { it.id == task.assignee_id }?.display_name?.let { append(" · $it") }
                                        if (task.status == "review") append(" · к проверке")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = type?.let { parseTypeColor(it.color) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { vm.openTab("tasks") }) { Text("К задаче") }
                        }
                    }
                    dayEvents.forEach { event ->
                        EventRow(event, onDelete = { vm.deleteEvent(event.id) })
                    }
                    OutlinedTextField(
                        value = state.eventTitle,
                        onValueChange = vm::onEventTitle,
                        label = { Text("Название") },
                        placeholder = { Text("Школа, гости, поездка…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    DateField(
                        label = "Дата",
                        value = state.eventDate.ifBlank { picked },
                        onPick = vm::onEventDate,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = state.eventBirthday, onCheckedChange = vm::onEventBirthday)
                        Text("День рождения, каждый год")
                    }
                    AssigneeField(
                        people = state.users,
                        selectedId = state.eventPersonId,
                        onSelect = vm::onEventPerson,
                        emptyLabel = "не выбран",
                    )
                    OutlinedTextField(
                        value = state.eventNote,
                        onValueChange = vm::onEventNote,
                        label = { Text("Заметка") },
                        placeholder = { Text("необязательно") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = vm::addEvent,
                        enabled = !state.loading,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Добавить") }
                }
            }
        }
    }
}

@Composable
private fun MonthArrow(label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(10.dp))
            .background(scheme.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = scheme.primary, fontSize = 16.sp)
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    inMonth: Boolean,
    today: Boolean,
    picked: Boolean,
    rails: List<Int>,
    startLabel: String?,
    events: List<EventDto>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val eventFill = events.firstOrNull()?.let { eventPastel(it.id) }
    val onEvent = eventFill != null
    val ink = if (onEvent) Color(0xFF1C1914) else scheme.onSurface
    val shape = RoundedCornerShape(10.dp)
    val borderColor = when {
        picked && onEvent -> ink
        picked || today -> scheme.primary
        onEvent -> Color.Transparent
        else -> scheme.outlineVariant
    }
    Column(
        modifier = modifier
            .heightIn(min = 72.dp)
            .alpha(if (inMonth) 1f else 0.38f)
            .clip(shape)
            .border(if (picked) 1.5.dp else 1.dp, borderColor, shape)
            .background(eventFill ?: scheme.surfaceContainerLowest)
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            day.dayOfMonth.toString(),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = ink,
        )
        if (!startLabel.isNullOrBlank()) {
            Text(
                startLabel,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (onEvent) ink else scheme.primary,
            )
        }
        events.take(1).forEach { event ->
            Text(
                event.title,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = ink,
            )
        }
        Spacer(Modifier.weight(1f))
        rails.forEach { tone ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(railColor(tone, false)),
            )
        }
    }
}

@Composable
private fun EventRow(event: EventDto, onDelete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(event.title, style = MaterialTheme.typography.titleSmall)
            if (event.id < 0) {
                Text("ждёт отправки", style = MaterialTheme.typography.bodySmall)
            }
            if (event.yearly || event.kind == "birthday") {
                Text("каждый год", style = MaterialTheme.typography.bodySmall)
            }
            if (!event.notes.isNullOrBlank()) {
                Text(event.notes ?: "", style = MaterialTheme.typography.bodySmall)
            }
        }
        TextButton(onClick = { confirm = true }) { Text("Удалить") }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Удалить событие?") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onDelete()
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun ArchiveTaskCard(
    task: TaskDto,
    assignee: String?,
    type: TaskTypeDto?,
    canDelete: Boolean,
    onDelete: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    val who = assignee ?: "без исполнителя"
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = if (type != null) {
            CardDefaults.cardColors(containerColor = pastelTypeColor(type.color))
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(task.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    importanceLabel(task.importance),
                    color = importanceColor(task.importance),
                    style = MaterialTheme.typography.labelMedium,
                )
                if (type != null) {
                    Text(type.title, color = parseTypeColor(type.color), style = MaterialTheme.typography.labelMedium)
                }
                Text("архив · $who", style = MaterialTheme.typography.bodySmall)
                if (!task.description.isNullOrBlank()) {
                    Text(task.description ?: "", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (canDelete) {
                TextButton(onClick = { confirm = true }) { Text("Удалить") }
            }
        }
    }
    if (canDelete && confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Удалить задачу?") },
            text = { Text("Она пропадёт из архива.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onDelete()
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text("Отмена") }
            },
        )
    }
}

private fun TaskDto.visibleTo(me: Int): Boolean {
    if (id < 0) return true
    if (assignee_id == null) return true
    return assignee_id == me || created_by_id == me
}

private fun HubUiState.filtersAreDefault(): Boolean {
    return taskScopes == setOf("active") && taskWhos.isEmpty() && taskImportances.isEmpty() && taskKindIds.isEmpty()
}

private fun TaskDto.matchesFilters(state: HubUiState): Boolean {
    if (state.taskImportances.isNotEmpty() && importance !in state.taskImportances) return false
    if (state.taskKindIds.isNotEmpty() && type_id !in state.taskKindIds) return false
    if (state.taskWhos.isEmpty() || id < 0) return true
    val mine = assignee_id == state.userId
    val author = created_by_id == state.userId
    return ("mine" in state.taskWhos && mine) || ("author" in state.taskWhos && author)
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun TaskFilters(state: HubUiState, vm: HubViewModel) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MultiCombo(
            title = "Список",
            summary = filterSummary(state.taskScopes, listOf("active" to "Активные", "archive" to "Архив"), "Все"),
            options = listOf("active" to "Активные", "archive" to "Архив"),
            selected = state.taskScopes,
            onToggle = vm::toggleTaskScope,
        )
        MultiCombo(
            title = "Кто",
            summary = filterSummary(state.taskWhos, listOf("mine" to "Мне", "author" to "От меня"), "Все"),
            options = listOf("mine" to "Мне", "author" to "От меня"),
            selected = state.taskWhos,
            onToggle = vm::toggleTaskWho,
        )
        MultiCombo(
            title = "Важность",
            summary = filterSummary(state.taskImportances, listOf("low" to "Низкая", "normal" to "Обычная", "high" to "Высокая"), "Все"),
            options = listOf("low" to "Низкая", "normal" to "Обычная", "high" to "Высокая"),
            selected = state.taskImportances,
            onToggle = vm::toggleTaskImportance,
        )
        MultiCombo(
            title = "Тип",
            summary = filterSummary(
                state.taskKindIds.map { it.toString() }.toSet(),
                state.taskTypes.map { it.id.toString() to it.title },
                "Все",
            ),
            options = state.taskTypes.map { it.id.toString() to it.title },
            selected = state.taskKindIds.map { it.toString() }.toSet(),
            onToggle = { vm.toggleTaskKind(it.toInt()) },
        )
    }
}

private fun filterSummary(selected: Set<String>, options: List<Pair<String, String>>, empty: String): String {
    if (selected.isEmpty()) return empty
    val labels = options.filter { it.first in selected }.map { it.second }
    return if (labels.isEmpty()) empty else labels.joinToString(", ")
}

@Composable
private fun MultiCombo(
    title: String,
    summary: String,
    options: List<Pair<String, String>>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text("$title: $summary")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (code, label) ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = code in selected, onCheckedChange = null)
                            Text(label)
                        }
                    },
                    onClick = { onToggle(code) },
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun TaskFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

private fun repeatLabel(rule: String, days: String): String {
    if (rule == "daily") return "каждый день"
    if (rule != "weekly") return ""
    val names = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
    return days.split(",")
        .mapNotNull { it.toIntOrNull() }
        .filter { it in 1..7 }
        .joinToString(" ") { names[it - 1] }
}

private fun importanceLabel(code: String): String = when (code) {
    "high" -> "Высокая"
    "low" -> "Низкая"
    else -> "Обычная"
}

@Composable
private fun importanceColor(code: String): Color = when (code) {
    "high" -> Color(0xFF9A3B12)
    "low" -> MaterialTheme.colorScheme.outline
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun TaskCard(
    task: TaskDto,
    assignee: String?,
    type: TaskTypeDto?,
    me: Int,
    onDone: () -> Unit,
    onReview: () -> Unit,
    onArchive: () -> Unit,
    onRemind: () -> Unit,
    onEdit: () -> Unit,
) {
    val who = assignee ?: "без исполнителя"
    val due = task.due_at?.take(10)?.let { " · до $it" }.orEmpty()
    val mine = task.created_by_id == me || task.id < 0
    val assigneeHere = task.assignee_id == null || task.assignee_id == me
    val canFinish = mine || task.assignee_id == me || (task.created_by_id == null && task.assignee_id == null && task.id > 0)
    val canRemind = task.status == "open" &&
        task.assignee_id != null &&
        task.assignee_id != me &&
        (task.created_by_id == me || task.id < 0)
    val showReview = task.needs_control && task.status == "open" && assigneeHere
    val showArchive = task.needs_control && mine
    val showDone = !task.needs_control && task.status == "open" && canFinish
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = if (type != null) {
            CardDefaults.cardColors(containerColor = pastelTypeColor(type.color))
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(task.title, style = MaterialTheme.typography.titleMedium)
            Text(
                importanceLabel(task.importance),
                color = importanceColor(task.importance),
                style = MaterialTheme.typography.labelMedium,
            )
            if (type != null) {
                Text(type.title, color = parseTypeColor(type.color), style = MaterialTheme.typography.labelMedium)
            }
            Text(
                buildString {
                    if (task.id < 0) append("ждёт отправки · ")
                    if (task.needs_control) append("контроль · ")
                    if (task.status == "review") append("к проверке · ")
                        append(who)
                        append(due)
                        val repeat = repeatLabel(task.repeat_rule, task.repeat_days)
                        if (repeat.isNotBlank()) append(" · $repeat")
                    },
                style = MaterialTheme.typography.bodySmall,
            )
            if (!task.description.isNullOrBlank()) {
                Text(task.description ?: "", style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showReview) {
                    TextButton(onClick = onReview) { Text("К проверке") }
                }
                if (showArchive) {
                    TextButton(onClick = onArchive) { Text("В архив") }
                }
                if (showDone) {
                    TextButton(onClick = onDone) { Text("Сделано") }
                }
                if (canRemind) {
                    TextButton(onClick = onRemind) { Text("Напомнить") }
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Изменить")
                }
            }
        }
    }
}

@Composable
private fun TaskFormFields(
    title: String,
    onTitle: (String) -> Unit,
    people: List<UserDto>,
    assigneeId: Int?,
    onAssignee: (Int?) -> Unit,
    importance: String,
    onImportance: (String) -> Unit,
    types: List<TaskTypeDto>,
    typeId: Int?,
    onType: (Int?) -> Unit,
    due: String,
    onDue: (String) -> Unit,
    allowClearDue: Boolean = true,
    needsControl: Boolean,
    onNeedsControl: (Boolean) -> Unit,
    repeat: String,
    onRepeat: (String) -> Unit,
    repeatDays: String,
    onToggleDay: (Int) -> Unit,
    note: String,
    onNote: (String) -> Unit,
) {
    OutlinedTextField(
        value = title,
        onValueChange = onTitle,
        label = { Text("Название") },
        placeholder = { Text("Вынести мусор") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    AssigneeField(
        people = people,
        selectedId = assigneeId,
        onSelect = onAssignee,
    )
    TypeField(types = types, selectedId = typeId, onSelect = onType)
    Text("Важность", style = MaterialTheme.typography.labelLarge)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            "low" to "Низкая",
            "normal" to "Обычная",
            "high" to "Высокая",
        ).forEach { (code, label) ->
            val selected = importance == code
            if (selected) {
                Button(
                    onClick = { onImportance(code) },
                    modifier = Modifier.weight(1f),
                ) { Text(label, maxLines = 1) }
            } else {
                OutlinedButton(
                    onClick = { onImportance(code) },
                    modifier = Modifier.weight(1f),
                ) { Text(label, maxLines = 1) }
            }
        }
    }
    DateField(
        label = "До какой даты",
        value = due,
        onPick = onDue,
    )
    if (allowClearDue && due.isNotBlank()) {
        TextButton(onClick = { onDue("") }) { Text("Убрать дату") }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = needsControl,
            onCheckedChange = onNeedsControl,
        )
        Text("Контролировать")
    }
    Text("Повтор", style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TaskFilterChip("Нет", repeat.isEmpty()) { onRepeat("") }
        TaskFilterChip("Каждый день", repeat == "daily") { onRepeat("daily") }
        TaskFilterChip("По дням", repeat == "weekly") { onRepeat("weekly") }
    }
    if (repeat == "weekly") {
        val pickedDays = repeatDays.split(",").toSet()
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(1 to "Пн", 2 to "Вт", 3 to "Ср", 4 to "Чт", 5 to "Пт", 6 to "Сб", 7 to "Вс")
                .forEach { (day, name) ->
                    TaskFilterChip(name, pickedDays.contains(day.toString())) {
                        onToggleDay(day)
                    }
                }
        }
    }
    OutlinedTextField(
        value = note,
        onValueChange = onNote,
        label = { Text("Заметка") },
        placeholder = { Text("необязательно") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun parseTypeColor(value: String): Color {
    val hex = value.trim().removePrefix("#")
    if (hex.length != 6) return Color(0xFF9A3B12)
    return runCatching { Color(android.graphics.Color.parseColor("#$hex")) }.getOrDefault(Color(0xFF9A3B12))
}

@Composable
private fun pastelTypeColor(value: String): Color {
    val tint = parseTypeColor(value)
    val surface = MaterialTheme.colorScheme.surface
    val amount = 0.24f
    return Color(
        red = surface.red * (1f - amount) + tint.red * amount,
        green = surface.green * (1f - amount) + tint.green * amount,
        blue = surface.blue * (1f - amount) + tint.blue * amount,
        alpha = 1f,
    )
}

@Composable
private fun TypeField(types: List<TaskTypeDto>, selectedId: Int?, onSelect: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selected = types.firstOrNull { it.id == selectedId }
    Column {
        Text("Тип", style = MaterialTheme.typography.labelLarge)
        Box {
            TextButton(onClick = { open = true }) {
                Text(selected?.title ?: "без типа", color = selected?.let { parseTypeColor(it.color) } ?: MaterialTheme.colorScheme.primary)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text("без типа") },
                    onClick = {
                        onSelect(null)
                        open = false
                    },
                )
                types.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.title, color = parseTypeColor(item.color)) },
                        onClick = {
                            onSelect(item.id)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TypeColorDot(value: String, onChange: (String) -> Unit) {
    val presets = listOf("#3F6B45", "#9A3B12", "#2F5D8C", "#8A6230", "#6B3F6B", "#3F5A6B")
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(parseTypeColor(value))
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                .clickable { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { hex ->
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(parseTypeColor(hex))
                            .border(
                                2.dp,
                                if (value.equals(hex, ignoreCase = true)) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                CircleShape,
                            )
                            .clickable {
                                onChange(hex)
                                open = false
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskTypeEditor(
    item: TaskTypeDto,
    enabled: Boolean,
    onSave: (String, String) -> Unit,
    onDelete: () -> Unit,
) {
    var title by remember(item.id, item.title) { mutableStateOf(item.title) }
    var color by remember(item.id, item.color) { mutableStateOf(item.color) }
    var confirm by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TypeColorDot(color) { color = it }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onSave(title, color) }, enabled = enabled) {
            Icon(Icons.Outlined.Check, contentDescription = "Сохранить тип")
        }
        IconButton(onClick = { confirm = true }) {
            Icon(Icons.Outlined.Delete, contentDescription = "Удалить тип")
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Удалить тип?") },
            text = { Text("Задачи останутся без типа.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onDelete()
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun MemberEditor(
    person: UserDto,
    roles: List<RoleDto>,
    enabled: Boolean,
    onSave: (String, String, String, String) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember(person.id, person.display_name) { mutableStateOf(person.display_name) }
    var login by remember(person.id, person.login) { mutableStateOf(person.login) }
    var role by remember(person.id, person.role) { mutableStateOf(person.role) }
    var password by remember(person.id) { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val titles = roles.associate { it.code to it.title }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("Имя") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = {
                onSave(name, login, role, password)
                password = ""
            }, enabled = enabled) {
                Icon(Icons.Outlined.Check, contentDescription = "Сохранить ${person.display_name}")
            }
            IconButton(onClick = { confirm = true }) {
                Icon(Icons.Outlined.Delete, contentDescription = "Удалить ${person.display_name}")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = login,
                onValueChange = { login = it },
                placeholder = { Text("логин") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            ChoiceField(
                label = "Роль",
                value = titles[role] ?: role,
                options = roles.map { it.code to it.title }.ifEmpty { listOf("member" to "Член семьи") },
                onPick = { role = it },
            )
        }
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            placeholder = { Text("пароль, пусто — не менять") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Удалить человека?") },
            text = { Text("Сессия этого человека закроется, задачи останутся без исполнителя.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onDelete()
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun RoleEditor(
    role: RoleDto,
    enabled: Boolean,
    onSave: (String, Boolean, Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var title by remember(role.code, role.title) { mutableStateOf(role.title) }
    var admin by remember(role.code, role.admin) { mutableStateOf(role.admin) }
    var seeFamily by remember(role.code, role.see_family) { mutableStateOf(role.see_family) }
    var confirm by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onSave(title, admin, seeFamily) }, enabled = enabled) {
                Icon(Icons.Outlined.Check, contentDescription = "Сохранить роль")
            }
            if (!role.system) {
                IconButton(onClick = { confirm = true }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Удалить роль")
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(role.code, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Checkbox(checked = admin, onCheckedChange = { if (!role.system) admin = it }, enabled = !role.system)
            Text("админ", style = MaterialTheme.typography.bodySmall)
            Checkbox(checked = seeFamily, onCheckedChange = { if (!role.system) seeFamily = it }, enabled = !role.system)
            Text("семья", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Удалить роль?") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onDelete()
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun ChoiceField(label: String, value: String, options: List<Pair<String, String>>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Box {
            TextButton(onClick = { open = true }) { Text(value.ifBlank { "выбрать" }) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (code, title) ->
                    DropdownMenuItem(
                        text = { Text(title) },
                        onClick = {
                            onPick(code)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AssigneeField(
    people: List<UserDto>,
    selectedId: Int?,
    onSelect: (Int?) -> Unit,
    emptyLabel: String = "не важно",
) {
    var open by remember { mutableStateOf(false) }
    val label = people.firstOrNull { it.id == selectedId }?.display_name ?: emptyLabel
    Column {
        Text("Кто", style = MaterialTheme.typography.labelLarge)
        Box {
            TextButton(onClick = { open = true }) { Text(label) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text(emptyLabel) },
                    onClick = {
                        onSelect(null)
                        open = false
                    },
                )
                people.forEach { person ->
                    DropdownMenuItem(
                        text = { Text(person.display_name) },
                        onClick = {
                            onSelect(person.id)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(label: String, value: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            Modifier
                .matchParentSize()
                .clickable { open = true },
        )
    }
    if (open) {
        val initial = value.takeIf { it.length >= 10 }?.let {
            runCatching {
                LocalDate.parse(it.take(10)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }.getOrNull()
        }
        val picker = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { millis ->
                        val day = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onPick(day.toString())
                    }
                    open = false
                }) { Text("Ок") }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text("Отмена") }
            },
        ) { DatePicker(state = picker) }
    }
}

private val months = listOf(
    "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
    "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь",
)
private val monthsGen = listOf(
    "января", "февраля", "марта", "апреля", "мая", "июня",
    "июля", "августа", "сентября", "октября", "ноября", "декабря",
)
private val weekdays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

private fun monthTitle(year: Int, month: Int): String = "${months[month - 1]} $year"

private fun dayTitle(iso: String): String {
    val day = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return iso
    return "${day.dayOfMonth} ${monthsGen[day.monthValue - 1]} ${day.year}"
}

private fun monthWeeks(year: Int, month: Int): List<List<LocalDate>> {
    val first = YearMonth.of(year, month).atDay(1)
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
    return (0 until 6).map { week ->
        (0 until 7).map { offset -> start.plusDays((week * 7 + offset).toLong()) }
    }.filter { week -> week.any { it.monthValue == month && it.year == year } }
}

private fun taskDueDate(task: TaskDto): LocalDate? {
    if (task.archived) return null
    return task.due_at?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}

private fun taskSegments(due: LocalDate, today: LocalDate): List<Pair<LocalDate, LocalDate>> {
    return if (!due.isBefore(today)) {
        listOf(today to due)
    } else {
        listOf(today to today, due to due)
    }
}

private fun taskVisible(state: HubUiState, task: TaskDto): Boolean {
    return state.isAdmin || task.visibleTo(state.userId)
}

private fun tasksDue(state: HubUiState, iso: String): List<TaskDto> {
    val day = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return emptyList()
    val today = LocalDate.now()
    return state.tasks.filter { task ->
        val due = taskDueDate(task) ?: return@filter false
        taskVisible(state, task) && taskSegments(due, today).any { !day.isBefore(it.first) && !day.isAfter(it.second) }
    }
}

private fun railTones(state: HubUiState, iso: String): List<Int> {
    val day = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return emptyList()
    val today = LocalDate.now()
    return state.tasks.mapNotNull { task ->
        val due = taskDueDate(task) ?: return@mapNotNull null
        if (!taskVisible(state, task)) return@mapNotNull null
        if (taskSegments(due, today).none { !day.isBefore(it.first) && !day.isAfter(it.second) }) return@mapNotNull null
        val left = java.time.temporal.ChronoUnit.DAYS.between(day, due).toInt()
        when {
            left <= 0 -> 0
            left == 1 -> 1
            left <= 3 -> 2
            else -> 3
        }
    }.sorted()
}

private val eventPastels = listOf(
    Color(0xFFF6D6D6),
    Color(0xFFF6E3C4),
    Color(0xFFF3EFC2),
    Color(0xFFD7EFD4),
    Color(0xFFD4E8F6),
    Color(0xFFE4D8F6),
    Color(0xFFF6D6EA),
    Color(0xFFD8F0EA),
)

private fun eventPastel(id: Int): Color {
    val index = ((id % eventPastels.size) + eventPastels.size) % eventPastels.size
    return eventPastels[index]
}

@Composable
private fun ThemeIconButton(dark: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            if (dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
            contentDescription = if (dark) "Светлая тема" else "Тёмная тема",
        )
    }
}

private fun railColor(tone: Int, onEvent: Boolean): Color {
    if (onEvent) {
        return when (tone) {
            0 -> Color(0xFFFFB0AA)
            1 -> Color(0xFFFFB067)
            2 -> Color(0xFFFFE08A)
            else -> Color(0xFF8EE0B0)
        }
    }
    return when (tone) {
        0 -> Color(0xFFD6453D)
        1 -> Color(0xFFE07A2F)
        2 -> Color(0xFFE0C04A)
        else -> Color(0xFF2F9E5A)
    }
}

private fun taskStartLabel(tasks: List<TaskDto>): String? {
    return when (tasks.size) {
        0 -> null
        1 -> tasks[0].title
        else -> {
            val word = when (tasks.size % 10) {
                1 -> if (tasks.size % 100 == 11) "задач" else "задача"
                2, 3, 4 -> if (tasks.size % 100 in 12..14) "задач" else "задачи"
                else -> "задач"
            }
            "${tasks.size} $word"
        }
    }
}

private fun taskStarts(state: HubUiState, iso: String): List<TaskDto> {
    val day = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return emptyList()
    val today = LocalDate.now()
    return state.tasks.filter { task ->
        val due = taskDueDate(task) ?: return@filter false
        taskVisible(state, task) && taskSegments(due, today).any { it.first == day }
    }
}

private fun eventCovers(event: EventDto, iso: String): Boolean {
    val day = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return false
    val start = runCatching { LocalDate.parse(event.start_date.take(10)) }.getOrNull() ?: return false
    val end = event.end_date?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: start
    if (event.yearly) {
        val occ = runCatching { start.withYear(day.year) }.getOrNull() ?: return false
        val last = if (event.end_date != null) occ.plusDays(java.time.temporal.ChronoUnit.DAYS.between(start, end)) else occ
        return !day.isBefore(occ) && !day.isAfter(last)
    }
    return !day.isBefore(start) && !day.isAfter(end)
}
