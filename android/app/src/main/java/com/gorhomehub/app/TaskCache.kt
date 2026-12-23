package com.gorhomehub.app

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class TaskCache(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ghh-tasks", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun saveTasks(userId: Int, tasks: List<TaskDto>) {
        if (userId <= 0) return
        prefs.edit().putString(tasksKey(userId), json.encodeToString(tasks.filter { it.id > 0 })).apply()
    }

    fun saveUsers(userId: Int, users: List<UserDto>) {
        if (userId <= 0) return
        prefs.edit().putString(usersKey(userId), json.encodeToString(users)).apply()
    }

    fun saveTypes(userId: Int, types: List<TaskTypeDto>) {
        if (userId <= 0) return
        prefs.edit().putString(typesKey(userId), json.encodeToString(types)).apply()
    }

    fun tasks(userId: Int): List<TaskDto> {
        if (userId <= 0) return emptyList()
        val raw = prefs.getString(tasksKey(userId), null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<TaskDto>>(raw) }.getOrDefault(emptyList())
    }

    fun users(userId: Int): List<UserDto> {
        if (userId <= 0) return emptyList()
        val raw = prefs.getString(usersKey(userId), null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<UserDto>>(raw) }.getOrDefault(emptyList())
    }

    fun types(userId: Int): List<TaskTypeDto> {
        if (userId <= 0) return emptyList()
        val raw = prefs.getString(typesKey(userId), null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<TaskTypeDto>>(raw) }.getOrDefault(emptyList())
    }

    fun hasTasks(userId: Int): Boolean = userId > 0 && prefs.contains(tasksKey(userId))

    fun clear(userId: Int) {
        if (userId <= 0) return
        prefs.edit().remove(tasksKey(userId)).remove(usersKey(userId)).remove(typesKey(userId)).apply()
    }

    private fun tasksKey(userId: Int) = "tasks:$userId"

    private fun usersKey(userId: Int) = "users:$userId"

    private fun typesKey(userId: Int) = "types:$userId"
}
