package com.yulia.kosmos.util

import android.content.Context
import android.content.SharedPreferences

/** Simple SharedPreferences wrapper for Kosmos settings. */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.getSharedPreferences("kosmos_prefs", Context.MODE_PRIVATE)

    var apiKey: String?
        get() = sp.getString(KEY_API_KEY, null)
        set(value) = sp.edit().putString(KEY_API_KEY, value).apply()

    /** "deepseek" or "gigachat" — which AiClient CosmosController builds. */
    var provider: String
        get() = sp.getString(KEY_PROVIDER, PROVIDER_GIGACHAT) ?: PROVIDER_GIGACHAT
        set(value) = sp.edit().putString(KEY_PROVIDER, value).apply()

    /** GigaChat's ready-made base64 "Authorization data" string from the
     *  personal cabinet (Client ID + Client Secret already combined). */
    var gigaChatAuthKey: String?
        get() = sp.getString(KEY_GIGACHAT_KEY, null)
        set(value) = sp.edit().putString(KEY_GIGACHAT_KEY, value).apply()

    var iconSizeDp: Int
        get() = sp.getInt(KEY_ICON_SIZE, DEFAULT_ICON_SIZE_DP)
        set(value) = sp.edit().putInt(KEY_ICON_SIZE, value).apply()

    var themeIndex: Int
        get() = sp.getInt(KEY_THEME, 0)
        set(value) = sp.edit().putInt(KEY_THEME, value).apply()

    var mockMode: Boolean
        get() = sp.getBoolean(KEY_MOCK_MODE, true)
        set(value) = sp.edit().putBoolean(KEY_MOCK_MODE, value).apply()

    /** Only meaningful on a rooted device — see RootShellExecutor for exactly
     *  what root mode does and does not cover. */
    var rootModeEnabled: Boolean
        get() = sp.getBoolean(KEY_ROOT_MODE, false)
        set(value) = sp.edit().putBoolean(KEY_ROOT_MODE, value).apply()

    fun isAppHidden(packageName: String): Boolean =
        sp.getStringSet(KEY_HIDDEN_APPS, emptySet())?.contains(packageName) == true

    fun hiddenApps(): Set<String> =
        sp.getStringSet(KEY_HIDDEN_APPS, emptySet()) ?: emptySet()

    fun setAppHidden(packageName: String, hidden: Boolean) {
        val current = hiddenApps().toMutableSet()
        if (hidden) current.add(packageName) else current.remove(packageName)
        sp.edit().putStringSet(KEY_HIDDEN_APPS, current).apply()
    }

    companion object {
        private const val KEY_API_KEY = "deepseek_api_key"
        private const val KEY_PROVIDER = "ai_provider"
        private const val KEY_GIGACHAT_KEY = "gigachat_auth_key"
        const val PROVIDER_DEEPSEEK = "deepseek"
        const val PROVIDER_GIGACHAT = "gigachat"
        private const val KEY_ICON_SIZE = "icon_size_dp"
        private const val KEY_THEME = "theme_index"
        private const val KEY_MOCK_MODE = "mock_mode"
        private const val KEY_ROOT_MODE = "root_mode"
        private const val KEY_HIDDEN_APPS = "hidden_apps"
        const val DEFAULT_ICON_SIZE_DP = 56
    }
}
