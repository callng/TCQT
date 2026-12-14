package com.owo233.tcqt.host.service

import com.owo233.tcqt.core.config.SettingsStore
import com.owo233.tcqt.host.service.RecallManager.MessageKey
import kotlinx.serialization.json.Json

/** MAIN and MSF share the legacy JSON list. Only the file-locked update can claim an event. */
internal class StoredRecallHistory(private val store: SettingsStore) {
    private companion object {
        const val STORAGE_KEY = "messages"
        const val CAPACITY = 2048
        val json = Json { ignoreUnknownKeys = true }
    }

    private val history = RecallEventHistory<MessageKey>(CAPACITY)
    private var encoded = ""

    private fun load(value: String) {
        if (value == encoded) return
        val keys = if (value.isBlank()) emptyList() else runCatching {
            json.decodeFromString<List<MessageKey>>(value)
        }.getOrDefault(emptyList())
        history.restore(keys.takeLast(CAPACITY))
        encoded = value
    }

    @Synchronized
    fun containsAny(keys: Set<MessageKey>): Boolean {
        load((store[STORAGE_KEY] as? String).orEmpty())
        return history.containsAny(keys)
    }

    fun add(key: MessageKey): Boolean = update { history.add(key) }

    fun remove(key: MessageKey): Boolean = update { history.remove(key) }

    @Synchronized
    private fun update(change: () -> Boolean): Boolean {
        var changed = false
        store.update { values ->
            load((values[STORAGE_KEY] as? String).orEmpty())
            changed = change()
            if (changed) {
                encoded = json.encodeToString(history.snapshot())
                values[STORAGE_KEY] = encoded
            }
        }
        return changed
    }
}

/** Ordered, bounded history; claiming an event is atomic with respect to duplicate callbacks. */
internal class RecallEventHistory<K>(private val capacity: Int) {
    init {
        require(capacity > 0)
    }

    private val entries = LinkedHashSet<K>()

    @Synchronized
    fun add(key: K): Boolean {
        if (!entries.add(key)) return false
        while (entries.size > capacity) entries.remove(entries.first())
        return true
    }

    @Synchronized
    fun remove(key: K): Boolean = entries.remove(key)

    @Synchronized
    fun restore(keys: Collection<K>) {
        entries.clear()
        keys.forEach(::add)
    }

    @Synchronized
    fun containsAny(keys: Set<K>): Boolean = keys.any(entries::contains)

    @Synchronized
    fun snapshot(): List<K> = entries.toList()
}
