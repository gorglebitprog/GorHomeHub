package com.gorhomehub.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.gorhomehub.app.EventDto
import com.gorhomehub.app.HubViewModel
import com.gorhomehub.app.MemberPresenceDto
import com.gorhomehub.app.TaskDto
import com.gorhomehub.app.UserDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HubApp(vm: HubViewModel) {
    if (!vm.state.loggedIn) {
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
                        if (vm.state.routeLabel.isNotBlank() && !vm.state.hubSleeping) {
                            Text(
                                "через ${vm.state.routeLabel}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                },
                actions = {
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
                    label = { Text("Дом") },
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
                    label = { Text("Ещё") },
                )
            }
        },
    ) { padding ->
        val inner = Modifier.padding(padding)
        when (tab) {
            "home" -> HomeScreen(vm, inner)
            "calendar" -> CalendarScreen(vm, inner)
            "family" -> if (vm.state.canSeeFamily) FamilyScreen(vm, inner) else TasksScreen(vm, inner)
            "settings" -> SettingsScreen(vm, inner)
            else -> TasksScreen(vm, inner)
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
private fun SettingsScreen(vm: HubViewModel, modifier: Modifier = Modifier) {
    val state = vm.state
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Связь с хабом", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = state.homeUrl,
            onValueChange = vm::onHomeUrl,
            label = { Text("Дома (Wi‑Fi)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.remoteUrl,
            onValueChange = vm::onRemoteUrl,
            label = { Text("С улицы (Tailscale)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = vm::saveConnection, modifier = Modifier.fillMaxWidth()) {
            Text("Сохранить адреса")
        }
        if (state.settingsSaved) {
            Text("Адреса сохранены", color = MaterialTheme.colorScheme.primary)
        }
        Text(
            "С улицы нужен Tailscale на телефоне и ПК, один аккаунт. Адрес 100.x появится в web → Настройки, когда Tailscale запущен на домашнем компьютере.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (state.hubSleeping) {
            Text("Дом спит: хаб сейчас недоступен.", color = MaterialTheme.colorScheme.error)
        }
        OutlinedButton(onClick = vm::signOut, modifier = Modifier.fillMaxWidth()) {
            Text("Выйти")
        }
    }
}

@Composable
private fun TasksScreen(vm: HubViewModel, modifier: Modifier = Modifier) {
    val state = vm.state
    val names = state.users.associate { it.id to it.display_name }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
            if (state.hubSleeping) {
                item { SleepingBanner() }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.newTitle,
                        onValueChange = vm::onNewTitle,
                        label = { Text("Новое задание") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = vm::addTask, enabled = !state.loading) {
                        Text("Ок")
                    }
                }
            }
            if (state.error != null) {
                item {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                }
            }
            val active = state.tasks.filter { it.status == "open" }
            if (state.loading && state.tasks.isEmpty() && !state.hubSleeping) {
                item {
                    CircularProgressIndicator(modifier = Modifier.padding(24.dp))
                }
            }
            if (active.isEmpty() && !state.loading && !state.hubSleeping) {
                item { Text("Нет активных задач.") }
            }
            items(active, key = { it.id }) { task ->
                TaskCard(task, names[task.assignee_id], onToggle = { vm.toggle(task) })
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
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.hubSleeping) {
            item { SleepingBanner() }
        }
        if (state.presence?.error != null) {
            item { Text(state.presence.error ?: "", color = MaterialTheme.colorScheme.error) }
        }
        val members = state.presence?.members.orEmpty()
        if (members.isEmpty() && !state.hubSleeping) {
            item { Text("Пока нет данных. Настройте роутер в web → Настройки.") }
        }
        items(members, key = { it.user_id }) { member ->
            PresenceCard(member)
        }
    }
}

@Composable
private fun FamilyScreen(vm: HubViewModel, modifier: Modifier = Modifier) {
    val state = vm.state
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.hubSleeping) {
            item { SleepingBanner() }
        }
        if (state.users.isEmpty() && !state.hubSleeping) {
            item { Text("Пока никого нет.") }
        }
        items(state.users, key = { it.id }) { person ->
            PersonCard(person)
        }
    }
}

@Composable
private fun PersonCard(person: UserDto) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(person.display_name, style = MaterialTheme.typography.titleMedium)
            Text(person.role, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PresenceCard(member: MemberPresenceDto) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(member.display_name, style = MaterialTheme.typography.titleMedium)
            Text(
                if (member.home) "дома в Wi‑Fi" else "не в домашнем Wi‑Fi",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun CalendarScreen(vm: HubViewModel, modifier: Modifier = Modifier) {
    val state = vm.state
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.hubSleeping) {
            item { SleepingBanner() }
        }
        if (state.events.isEmpty() && !state.hubSleeping) {
            item { Text("Событий нет.") }
        }
        items(state.events, key = { it.id }) { event ->
            EventCard(event)
        }
    }
}

@Composable
private fun EventCard(event: EventDto) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(event.title, style = MaterialTheme.typography.titleMedium)
            Text(
                event.start_date.ifBlank { event.next_date },
                style = MaterialTheme.typography.bodySmall,
            )
            if (!event.notes.isNullOrBlank()) {
                Text(event.notes ?: "", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun TaskCard(task: TaskDto, assignee: String?, onToggle: () -> Unit) {
    val open = task.status == "open"
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(task.title, style = MaterialTheme.typography.titleMedium)
            val who = assignee ?: "без исполнителя"
            Text(who, style = MaterialTheme.typography.bodySmall)
            if (!task.description.isNullOrBlank()) {
                Text(task.description ?: "", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onToggle) {
                Text(if (open) "Сделано" else "Вернуть")
            }
        }
    }
}
