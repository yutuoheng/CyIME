package com.kingzcheung.xime

/** Central policy for the fork's offline build. Other upstream variants retain their behavior. */
object PrivacyEdition {
    val enabled: Boolean get() = BuildConfig.BUILD_TYPE == "offline"
    val leanRuntime: Boolean get() = BuildConfig.PRIVACY_LEAN_RUNTIME
    val minimalLanguages: Boolean get() = BuildConfig.PRIVACY_MINIMAL_LANGUAGES

    private val unusedToolbarIds = setOf("ocr", "handwriting_lookup", "voice", "caption", "kana_hints")
    fun allowsToolbarId(id: String): Boolean = !enabled || id !in unusedToolbarIds
}
