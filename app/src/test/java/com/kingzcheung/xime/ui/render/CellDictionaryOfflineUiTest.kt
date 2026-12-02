package com.kingzcheung.xime.ui.render

import android.content.Context
import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.CellDictionaryCatalog
import com.kingzcheung.xime.settings.CellDictionaryState
import com.kingzcheung.xime.settings.DictionaryExport
import com.kingzcheung.xime.settings.InstalledCellDictionary
import com.kingzcheung.xime.ui.settings.CellDictionarySettingsPanel
import com.kingzcheung.xime.ui.theme.XimeTheme
import com.kingzcheung.xime.viewmodel.CellDictionaryUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CellDictionaryOfflineUiTest {
    private val rule = createAndroidComposeRule<ComponentActivity>()
    // ui-test-manifest is debug-only. Register the host in Robolectric's package manager so the
    // offline variant can exercise Compose without adding a test Activity to the shipped APK.
    private val hostActivity = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<Context>()
            val info = ActivityInfo().apply {
                name = ComponentActivity::class.java.name
                packageName = app.packageName
                theme = android.R.style.Theme_Material_Light_NoActionBar
            }
            shadowOf(app.packageManager).addOrUpdateActivity(info)
        }
    }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(hostActivity).around(rule)

    @Test fun offlineKeepsInstalledCatalogAndLocalDictionaryActions() {
        val offer = CellDictionaryCatalog.offers.first()
        val downloaded = InstalledCellDictionary(offer.id, offer.name, offer.category, 10, sha256 = "downloaded")
        val local = InstalledCellDictionary("local_test", "本地测试词库", "本地导入", 10, sha256 = "local", english = 1)
        val state = mutableStateOf(CellDictionaryState(installed = listOf(downloaded, local)))
        var imports = 0
        var applied = 0
        var remoteActions = 0
        val exported = mutableListOf<Triple<String?, String, DictionaryExport.Format>>()
        rule.setContent {
            XimeTheme {
                CellDictionarySettingsPanel(
                    state = CellDictionaryUiState(dictionaries = state.value, busy = false, autoUpdate = true),
                    onBack = {},
                    onDownload = { remoteActions++ },
                    onSelect = { id, enabled ->
                        state.value = state.value.copy(selected = if (enabled) state.value.selected + id else state.value.selected - id)
                    },
                    onApply = {
                        applied++
                        state.value = state.value.copy(applied = state.value.selected, appliedEnglish = state.value.selectedEnglish)
                    },
                    onImport = { imports++ },
                    onSource = { remoteActions++ },
                    embedded = true,
                    onSelectEnglish = { state.value = state.value.copy(selectedEnglish = it) },
                    onCheckWordUpdates = { remoteActions++ },
                    onAutoUpdate = { remoteActions++ },
                    onExport = { source, name, format -> exported += Triple(source, name, format) },
                    networkAllowed = false,
                )
            }
        }

        rule.onNode(hasSetTextAction()).performTextInput(downloaded.name)
        rule.onNodeWithContentDescription("启用${downloaded.name}").assertIsEnabled().performClick()
        rule.onNodeWithText("导入文件").assertIsEnabled().performClick()

        rule.onNode(hasSetTextAction()).performTextReplacement(local.name)
        rule.onNodeWithContentDescription("启用${local.name}").assertIsEnabled().performClick()
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("分类词库英文候选"))
        rule.onNodeWithText("分类词库英文候选").performClick()
        rule.onNodeWithText("应用更改").assertIsEnabled().performClick()

        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        rule.onNodeWithTag("cell-dictionary-export").assertIsEnabled().performClick()
        rule.onNodeWithTag("dictionary-export-source:${local.id}").performScrollTo().performClick()
        rule.onNodeWithTag("dictionary-export-format:TEXT").performScrollTo().performClick()
        rule.onNode(hasText("导出") and hasAnyAncestor(isDialog())).performClick()

        rule.runOnIdle {
            assertEquals(1, imports)
            assertEquals(1, applied)
            assertEquals(setOf(downloaded.id, local.id), state.value.applied)
            assertTrue(state.value.appliedEnglish)
            assertEquals(listOf(Triple(local.id, local.name, DictionaryExport.Format.TEXT)), exported)
            assertEquals(0, remoteActions)
        }
    }

    @Test fun offlineRemovesRemoteOffersAndUpdateActionsFromTheWholeList() {
        val networkAllowed = mutableStateOf(true)
        val offer = CellDictionaryCatalog.offers.first()
        rule.setContent {
            XimeTheme {
                CellDictionarySettingsPanel(
                    state = CellDictionaryUiState(busy = false, autoUpdate = true),
                    onBack = {}, onDownload = {}, onSelect = { _, _ -> }, onApply = {}, onImport = {}, onSource = {},
                    embedded = true, networkAllowed = networkAllowed.value,
                )
            }
        }

        // Narrow to one remote row and prove the online controls are reachable first.
        rule.onNode(hasSetTextAction()).performTextInput(offer.name)
        rule.onNode(hasText(offer.name) and !hasSetTextAction()).assertIsDisplayed()
        rule.onNodeWithText("下载").assertIsEnabled()
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("自动更新词库"))
        rule.onNodeWithText("自动更新词库").assertIsDisplayed()
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("检查内置词库更新"))
        rule.onNodeWithText("检查内置词库更新").assertIsDisplayed()

        rule.runOnIdle { networkAllowed.value = false }
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        rule.onNodeWithText("没有找到词库").assertIsDisplayed()
        rule.onNode(hasText(offer.name) and !hasSetTextAction()).assertDoesNotExist()
        rule.onNodeWithText("下载").assertDoesNotExist()
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("分类词库英文候选"))
        rule.onNodeWithText("分类词库英文候选").assertIsDisplayed()

        // Searching the entire lazy list avoids passing because a control is merely offscreen.
        assertMissingFromList("自动更新词库")
        assertMissingFromList("检查内置词库更新")
        assertMissingFromList("到搜狗词库网站找更多")
    }

    private fun assertMissingFromList(text: String) {
        val list = rule.onNode(hasScrollToIndexAction()).assertExists()
        assertThrows(AssertionError::class.java) { list.performScrollToNode(hasText(text)) }
    }
}
