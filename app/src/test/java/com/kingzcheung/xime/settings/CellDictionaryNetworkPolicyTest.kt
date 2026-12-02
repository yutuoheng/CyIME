package com.kingzcheung.xime.settings

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.network.NetworkDisabledException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class CellDictionaryNetworkPolicyTest {
    @get:Rule val temp = TemporaryFolder()
    private val context = mock<Context>()
    private val prefs = mock<SharedPreferences>()

    @Before fun setUp() {
        whenever(context.applicationContext).thenReturn(context)
        whenever(context.checkSelfPermission(Manifest.permission.INTERNET)).thenReturn(PackageManager.PERMISSION_DENIED)
        whenever(context.getSharedPreferences(any<String>(), any<Int>())).thenReturn(prefs)
        // An upgrade can retain this preference from a network-enabled installation.
        whenever(prefs.getBoolean(CellWordAutoUpdate.KEY_ENABLED, true)).thenReturn(true)
    }

    @Test fun deniedPermissionStopsKeyboardHideBeforePreferencesOrBackgroundWork() {
        CellWordAutoUpdate.onKeyboardHidden(context)

        assertFalse(CellWordAutoUpdate.isEnabled(context))
        verify(context, never()).getSharedPreferences(any<String>(), any<Int>())
        // Includes reading the due time and editing its retry/check timestamp.
        verifyNoInteractions(prefs)
    }

    @Test fun offlineBuildIgnoresSavedTrueEvenIfPermissionIsReportedGranted() {
        assumeTrue(BuildConfig.BUILD_TYPE == "offline")
        whenever(context.checkSelfPermission(Manifest.permission.INTERNET)).thenReturn(PackageManager.PERMISSION_GRANTED)

        CellWordAutoUpdate.onKeyboardHidden(context)

        assertFalse(CellWordAutoUpdate.isEnabled(context))
        verify(context, never()).getSharedPreferences(any<String>(), any<Int>())
        verifyNoInteractions(prefs)
        assertThrows(NetworkDisabledException::class.java) {
            runBlocking { CellDictionaryManager.checkWordUpdates(context) }
        }
        verify(context, never()).assets
    }

    @Test fun onlineBuildStillHonorsTheSavedAutoUpdateChoice() {
        assumeFalse(BuildConfig.BUILD_TYPE == "offline")
        whenever(context.checkSelfPermission(Manifest.permission.INTERNET)).thenReturn(PackageManager.PERMISSION_GRANTED)

        assertTrue(CellWordAutoUpdate.isEnabled(context))
        whenever(prefs.getBoolean(CellWordAutoUpdate.KEY_ENABLED, true)).thenReturn(false)
        assertFalse(CellWordAutoUpdate.isEnabled(context))
        verify(prefs, never()).edit()
    }

    @Test fun effectiveOfflineStateDoesNotOverwriteTheSavedChoice() {
        val editor = mock<SharedPreferences.Editor>()
        whenever(prefs.edit()).thenReturn(editor)
        whenever(editor.putBoolean(CellWordAutoUpdate.KEY_ENABLED, true)).thenReturn(editor)

        CellWordAutoUpdate.setEnabled(context, true)

        assertFalse(CellWordAutoUpdate.isEnabled(context))
        verify(editor).putBoolean(CellWordAutoUpdate.KEY_ENABLED, true)
        verify(editor).apply()
    }

    @Test fun deniedManualUpdateFailsBeforeReadingAssetsOrTryingMirrors() {
        assertThrows(NetworkDisabledException::class.java) {
            runBlocking { CellDictionaryManager.checkWordUpdates(context) }
        }

        verify(context, never()).assets
        verify(context, never()).filesDir
        verify(context, never()).applicationContext
    }

    @Test fun deniedDownloadFailsBeforeBuildingTheRequest() {
        val offer = mock<CellDictionaryOffer>()

        assertThrows(NetworkDisabledException::class.java) {
            runBlocking { CellDictionaryManager.download(context, offer) }
        }

        verifyNoInteractions(offer)
        verify(context, never()).applicationContext
    }

    @Test fun localImportSelectionAndExportRemainAvailableWithoutInternet() {
        whenever(context.filesDir).thenReturn(temp.newFolder())
        val store = CellDictionaryManager.store(context)
        val entry = store.installFile("你好 ni hao\nHello\n".byteInputStream())
        store.select(entry.id, true)
        store.selectEnglish(true)

        val reopened = CellDictionaryManager.store(context)
        assertEquals(setOf(entry.id), reopened.read().selected)
        assertTrue(reopened.read().selectedEnglish)
        val exported = DictionaryExport.write(DictionaryExport.Format.TEXT, "local",
            DictionaryExportSources.packWords(reopened, entry.id))
        assertEquals(2, exported.written)
        assertTrue(exported.bytes.toString(Charsets.UTF_8).contains("你好\tni hao\t"))
        assertTrue(exported.bytes.toString(Charsets.UTF_8).contains("Hello\thello\t"))
        verify(context, never()).checkSelfPermission(any<String>())
    }
}
