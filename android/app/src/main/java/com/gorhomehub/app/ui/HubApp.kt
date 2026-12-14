package com.gorhomehub.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.gorhomehub.app.HubViewModel
import com.gorhomehub.app.MemberPresenceDto
import com.gorhomehub.app.TaskDto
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
                        } else if (vm.state.routeLabel.isNotBlank() && !vm.state.hubSleeping) {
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
                NavigationBarItem(
                    selected = tab == "home",
                    onClick = { vm.openTab("home") },
                    icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                    label = { Text("Кто дома") },
                )
                if (vm.state.canSeeFamily) {
                    NavigationBarItem(
                        selected = tab == "family",
                        onClick = { vm.openTab("family") },
                        icon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                        label = { Text("Семья") },
                    )
                }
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
                "home" -> HomeScreen(vm, inner)
                "calendar" -> CalendarScreen(vm, inner)
                "family" -> if (vm.state.canSeeFamily) FamilyScreen(vm, inner) else TasksScreen(vm, inner)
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
    val visible = state.tasks.filter { it.visibleTo(state.userId) }
    val active = visible.filter { !it.archived }
    val archive = visible.filter { it.archived }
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
        item { Text("Активные", style = MaterialTheme.typography.titleMedium) }
        if (state.loading && state.tasks.isEmpty() && !state.hubSleeping) {
            item { CircularProgressIndicator(modifier = Modifier.padding(24.dp)) }
        }
        if (active.isEmpty() && !state.loading && !state.hubSleeping) {
            item { Text("Нет активных задач.") }
        }
        items(active, key = { it.id }) { task ->
            TaskCard(
                task,
                names[task.assignee_id],
                me = state.userId,
                onDone = { vm.markDone(task) },
                onReview = { vm.markReview(task) },
                onArchive = { vm.archiveTask(task) },
                onRemind = { vm.remind(task) },
            )
        }
        if (archive.isNotEmpty()) {
            item { Text("Архив", style = MaterialTheme.typography.titleMedium) }
            items(archive, key = { "arch-${it.id}" }) { task ->
                ArchiveTaskCard(task, names[task.assignee_id])
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Новая задача", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = state.newTitle,
                        onValueChange = vm::onNewTitle,
                        label = { Text("Название") },
                        placeholder = { Text("Вынести мусор") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AssigneeField(
                        people = state.users,
                        selectedId = state.taskAssigneeId,
                        onSelect = vm::onTaskAssignee,
                    )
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
                            val selected = state.taskImportance == code
                            if (selected) {
                                Button(
                                    onClick = { vm.onTaskImportance(code) },
                                    modifier = Modifier.weight(1f),
                                ) { Text(label, maxLines = 1) }
                            } else {
                                OutlinedButton(
                                    onClick = { vm.onTaskImportance(code) },
                                    modifier = Modifier.weight(1f),
                                ) { Text(label, maxLines = 1) }
                            }
                        }
                    }
                    DateField(
                        label = "До какой даты",
                        value = state.taskDue,
                        onPick = vm::onTaskDue,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = state.taskNeedsControl,
                            onCheckedChange = vm::onTaskNeedsControl,
                        )
                        Text("Контролировать")
                    }
                    OutlinedTextField(
                        value = state.taskNote,
                        onValueChange = vm::onTaskNote,
                        label = { Text("Заметка") },
                        placeholder = { Text("необязательно") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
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
    val unknown = state.presence?.unknown_hosts.orEmpty()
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
        if (unknown.isNotEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("В сети, но без человека", style = MaterialTheme.typography.titleMedium)
                        Text("Скопируй MAC в карточку человека на вкладке «Семья».", style = MaterialTheme.typography.bodySmall)
                        unknown.forEach { host ->
                            Text(host.name, style = MaterialTheme.typography.titleSmall)
                            Text("${host.mac} · ${host.ip}", style = MaterialTheme.typography.bodySmall)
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
                                val mac = person.wifi_mac?.let { " · $it" }.orEmpty()
                                Text("${person.login} · $role$mac", style = MaterialTheme.typography.bodySmall)
                            }
                            if (state.isAdmin) {
                                TextButton(onClick = { vm.beginEdit(person) }) { Text("Изменить") }
                            }
                        }
                    }
                }
            }
        }
        if (state.isAdmin && state.editUserId != null) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Человек", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(state.editName, vm::onEditName, label = { Text("Имя") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(state.editLogin, vm::onEditLogin, label = { Text("Логин") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        ChoiceField(
                            label = "Роль",
                            value = titles[state.editRole] ?: state.editRole,
                            options = state.roles.map { it.code to it.title },
                            onPick = vm::onEditRole,
                        )
                        OutlinedTextField(state.editMac, vm::onEditMac, label = { Text("MAC Wi‑Fi") }, placeholder = { Text("aa:bb:cc:dd:ee:ff") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            state.editPassword,
                            vm::onEditPassword,
                            label = { Text("Пароль (пусто — не менять)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = vm::saveEditedUser, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Сохранить") }
                        TextButton(onClick = vm::cancelEdit) { Text("К семье") }
                        var confirmDelete by remember { mutableStateOf(false) }
                        TextButton(onClick = { confirmDelete = true }) { Text("Удалить") }
                        if (confirmDelete) {
                            AlertDialog(
                                onDismissRequest = { confirmDelete = false },
                                title = { Text("Удалить человека?") },
                                text = { Text("Сессия этого человека закроется, задачи останутся без исполнителя.") },
                                confirmButton = {
                                    TextButton(onClick = {
                                        confirmDelete = false
                                        vm.deleteEditedUser()
                                    }) { Text("Удалить") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { confirmDelete = false }) { Text("Отмена") }
                                },
                            )
                        }
                    }
                }
            }
        }
        if (state.isAdmin) {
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
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Добавить человека", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(state.personName, vm::onPersonName, label = { Text("Имя") }, placeholder = { Text("Папа") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(state.personLogin, vm::onPersonLogin, label = { Text("Логин") }, placeholder = { Text("dad") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        ChoiceField(
                            label = "Роль",
                            value = titles[state.personRole] ?: state.personRole,
                            options = state.roles.map { it.code to it.title }.ifEmpty { listOf("member" to "Член семьи") },
                            onPick = vm::onPersonRole,
                        )
                        OutlinedTextField(
                            state.personPassword,
                            vm::onPersonPassword,
                            label = { Text("Пароль") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = vm::addPerson, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Добавить") }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Классификатор ролей", style = MaterialTheme.typography.titleMedium)
                        var dropRole by remember { mutableStateOf<String?>(null) }
                        state.roles.forEach { role ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(role.title, style = MaterialTheme.typography.titleSmall)
                                    val flags = buildString {
                                        append(role.code)
                                        if (role.admin) append(" · admin")
                                        if (role.see_family) append(" · видит семью")
                                    }
                                    Text(flags, style = MaterialTheme.typography.bodySmall)
                                }
                                if (!role.system) {
                                    TextButton(onClick = { dropRole = role.code }) { Text("Удалить") }
                                }
                            }
                        }
                        OutlinedTextField(state.roleTitle, vm::onRoleTitle, label = { Text("Название") }, placeholder = { Text("Бабушка") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(state.roleCode, vm::onRoleCode, label = { Text("Код") }, placeholder = { Text("grandma") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = state.roleSeesFamily, onCheckedChange = vm::onRoleSeesFamily)
                            Text("видит вкладку «Семья»")
                        }
                        Button(onClick = vm::addRole, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Добавить роль") }
                        val pending = dropRole
                        if (pending != null) {
                            AlertDialog(
                                onDismissRequest = { dropRole = null },
                                title = { Text("Удалить роль?") },
                                confirmButton = {
                                    TextButton(onClick = {
                                        dropRole = null
                                        vm.deleteRole(pending)
                                    }) { Text("Удалить") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { dropRole = null }) { Text("Отмена") }
                                },
                            )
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
                Column(Modifier.padding(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { vm.shiftMonth(-1) }) { Text("←") }
                        Text(
                            monthTitle(year, month),
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        TextButton(onClick = { vm.shiftMonth(1) }) { Text("→") }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        weekdays.forEach { name ->
                            Text(
                                name,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    weeks.forEach { week ->
                        Row(Modifier.fillMaxWidth()) {
                            week.forEach { day ->
                                val iso = day.toString()
                                DayCell(
                                    day = day,
                                    inMonth = day.monthValue == month,
                                    today = day == today,
                                    picked = iso == picked,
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
                    Text(dayTitle(picked), style = MaterialTheme.typography.titleMedium)
                    if (dayEvents.isEmpty()) {
                        Text("На этот день событий нет.")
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
private fun DayCell(
    day: LocalDate,
    inMonth: Boolean,
    today: Boolean,
    picked: Boolean,
    events: List<EventDto>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = when {
        picked -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        today -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
        !inMonth -> Color(0xFFF3F0EA)
        else -> Color.Transparent
    }
    Column(
        modifier = modifier
            .height(52.dp)
            .border(0.5.dp, Color(0xFFE4DDD2))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(2.dp),
    ) {
        Text(
            day.dayOfMonth.toString(),
            fontSize = 11.sp,
            color = if (inMonth) MaterialTheme.colorScheme.onSurface else Color(0xFF8A8378),
        )
        events.take(3).forEach { event ->
            Text(
                event.title,
                fontSize = 8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (events.size > 3) {
            Text("ещё ${events.size - 3}", fontSize = 8.sp)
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
private fun ArchiveTaskCard(task: TaskDto, assignee: String?) {
    val who = assignee ?: "без исполнителя"
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(task.title, style = MaterialTheme.typography.titleMedium)
            Text(
                importanceLabel(task.importance),
                color = importanceColor(task.importance),
                style = MaterialTheme.typography.labelMedium,
            )
            Text("архив · $who", style = MaterialTheme.typography.bodySmall)
            if (!task.description.isNullOrBlank()) {
                Text(task.description ?: "", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun TaskDto.visibleTo(me: Int): Boolean {
    if (id < 0) return true
    if (assignee_id == null) return true
    return assignee_id == me || created_by_id == me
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
    me: Int,
    onDone: () -> Unit,
    onReview: () -> Unit,
    onArchive: () -> Unit,
    onRemind: () -> Unit,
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
    Card(modifier = Modifier.fillMaxWidth()) {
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
                Text(
                    buildString {
                        if (task.id < 0) append("ждёт отправки · ")
                        if (task.needs_control) append("контроль · ")
                        if (task.status == "review") append("к проверке · ")
                        append(who)
                        append(due)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!task.description.isNullOrBlank()) {
                    Text(task.description ?: "", style = MaterialTheme.typography.bodySmall)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (task.needs_control) {
                    if (task.status == "open" && assigneeHere) {
                        Button(onClick = onReview) { Text("К проверке") }
                    }
                    if (mine) {
                        OutlinedButton(onClick = onArchive) { Text("В архив") }
                    }
                } else if (task.status == "open" && canFinish) {
                    Button(onClick = onDone) { Text("Сделано") }
                }
                if (canRemind) {
                    OutlinedButton(onClick = onRemind) { Text("Напомнить") }
                }
            }
        }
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
) {
    var open by remember { mutableStateOf(false) }
    val label = people.firstOrNull { it.id == selectedId }?.display_name ?: "не важно"
    Column {
        Text("Кто", style = MaterialTheme.typography.labelLarge)
        Box {
            TextButton(onClick = { open = true }) { Text(label) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text("не важно") },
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
