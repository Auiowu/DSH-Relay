package com.dshrelay.app.ui.theme

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Appearance preference. Persisted as a plain, non-sensitive SharedPreferences key. */
enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
    ;

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.name == key } ?: SYSTEM
    }
}

fun ThemeMode.resolveDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

interface ThemePreferenceStore {
    fun load(): ThemeMode
    fun save(mode: ThemeMode)
}

class SharedPreferencesThemeStore(context: Context) : ThemePreferenceStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): ThemeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, null))

    override fun save(mode: ThemeMode) {
        prefs.edit { putString(KEY_THEME_MODE, mode.name) }
    }

    companion object {
        const val PREFS_NAME = "dsh_relay_prefs"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_DEVICE_NAME = "device_name"
    }
}

class InMemoryThemePreferenceStore(initial: ThemeMode = ThemeMode.SYSTEM) : ThemePreferenceStore {
    private var mode = initial
    override fun load(): ThemeMode = mode
    override fun save(mode: ThemeMode) {
        this.mode = mode
    }
}

/** Remembers the device name the user last used while pairing (non-sensitive). */
interface DeviceNameStore {
    fun load(): String?
    fun save(name: String)
}

class SharedPreferencesDeviceNameStore(context: Context) : DeviceNameStore {
    private val prefs = context.applicationContext.getSharedPreferences(
        SharedPreferencesThemeStore.PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    override fun load(): String? = prefs.getString(SharedPreferencesThemeStore.KEY_DEVICE_NAME, null)

    override fun save(name: String) {
        prefs.edit { putString(SharedPreferencesThemeStore.KEY_DEVICE_NAME, name) }
    }
}

class InMemoryDeviceNameStore(initial: String? = null) : DeviceNameStore {
    private var name: String? = initial
    override fun load(): String? = name
    override fun save(name: String) {
        this.name = name
    }
}

/** Small state holder used by the Android entry point; kept free of Android types for tests. */
class ThemeController(private val store: ThemePreferenceStore) {
    private val _mode = MutableStateFlow(store.load())
    val mode: StateFlow<ThemeMode> = _mode.asStateFlow()

    fun setMode(mode: ThemeMode) {
        if (_mode.value == mode) return
        _mode.value = mode
        store.save(mode)
    }
}