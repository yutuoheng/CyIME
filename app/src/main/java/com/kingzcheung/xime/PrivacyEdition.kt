package com.kingzcheung.xime

/** Central policy for the fork's offline build. Other upstream variants retain their behavior. */
object PrivacyEdition {
    val enabled: Boolean get() = BuildConfig.BUILD_TYPE == "offline"
    val leanRuntime: Boolean get() = BuildConfig.PRIVACY_LEAN_RUNTIME
    val minimalLanguages: Boolean get() = BuildConfig.PRIVACY_MINIMAL_LANGUAGES

    // Only user-facing profiles are restricted; the Rime dependency schemas
    // (mixed English, correction and shared dictionaries) are still compiled.
    private val supportedProfiles = setOf("t9_pinyin", "rime_ice", "cyime_english", "__xime_english")
    fun allowsProfile(id: String): Boolean = !minimalLanguages || id in supportedProfiles

    fun allowsSettingsRoute(route: String): Boolean {
        val base = route.substringBefore('?').substringBefore('/')
        if (minimalLanguages && base in setOf("double_pinyin", "setup_guide")) return false
        if (leanRuntime && base in setOf("market", "plugins", "plugin_settings", "plugin_detail",
                "schema_market_detail", "model_market_detail", "speech_to_text", "handwriting_settings",
                "handwriting_training", "handwriting_contribute", "clipboard_sync",
                "dict_contribute", "glide_contribute", "log_viewer")) return false
        return true
    }

    private val unusedToolbarIds = setOf("ocr", "handwriting_lookup", "voice", "caption", "kana_hints")
    fun allowsToolbarId(id: String): Boolean = !enabled || id !in unusedToolbarIds
}
