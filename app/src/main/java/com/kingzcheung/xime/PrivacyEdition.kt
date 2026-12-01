package com.kingzcheung.xime

/** Central policy for the fork's offline build. Other upstream variants retain their behavior. */
object PrivacyEdition {
    val enabled: Boolean get() = BuildConfig.BUILD_TYPE == "offline"

    private val unusedToolbarIds = setOf("ocr", "handwriting_lookup", "voice", "caption", "kana_hints")
    fun allowsToolbarId(id: String): Boolean = !enabled || id !in unusedToolbarIds
}
