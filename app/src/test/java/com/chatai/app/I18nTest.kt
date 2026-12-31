package com.chatai.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chatai.app.util.I18n
import com.chatai.app.util.StringsEn
import com.chatai.app.util.StringsZh
import com.chatai.app.util.tr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class I18nTest {

    @Test
    fun zhAndEnHaveSameKeys() {
        assertEquals(StringsZh.map.keys, StringsEn.map.keys)
        assertTrue(StringsZh.map.isNotEmpty())
        assertTrue(StringsZh.map.values.none { it.isBlank() })
        assertTrue(StringsEn.map.values.none { it.isBlank() })
    }

    @Test
    fun manualLanguageSwitchUpdatesText() {
        I18n.setSystemLanguage("zh")
        I18n.setLanguage("system")
        assertEquals("zh", I18n.language())
        assertEquals("确定", tr("common.ok"))
        assertEquals("已保存为 a.txt", tr("export.saved_as", "a.txt"))

        I18n.setLanguage("en")
        assertEquals("en", I18n.language())
        assertEquals("OK", tr("common.ok"))
        assertEquals("Saved as a.txt", tr("export.saved_as", "a.txt"))

        I18n.setLanguage("zh")
        assertEquals("确定", tr("common.ok"))
    }

    @Test
    fun systemModeFollowsSystemLanguage() {
        I18n.setSystemLanguage("en")
        I18n.setLanguage("system")
        assertEquals("en", I18n.language())
        assertEquals("OK", tr("common.ok"))

        I18n.setSystemLanguage("zh")
        assertEquals("zh", I18n.language())
        assertEquals("确定", tr("common.ok"))

        // 手动指定语言时不跟随系统
        I18n.setLanguage("en")
        I18n.setSystemLanguage("zh")
        assertEquals("en", I18n.language())
        assertEquals("OK", tr("common.ok"))
    }

    @Test
    fun appSettingsLanguageUpdatesStateText() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val state = AppState(context)
        state.updateSettings { it.copy(language = "en") }
        assertEquals("Model saved", tr("toast.model_saved"))
        state.updateSettings { it.copy(language = "zh") }
        assertEquals("模型已保存", tr("toast.model_saved"))
    }

    @Test
    fun textAnimationSettingsPersist() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = com.chatai.app.data.Store(context)
        store.clearAllData()
        val defaults = store.loadSettings()
        assertEquals(setOf("fade"), defaults.textAnims)
        assertEquals(1f, defaults.textAnimAmplitude, 0.001f)
        assertEquals(1f, defaults.textAnimSpeed, 0.001f)
        store.saveSettings(
            defaults.copy(
                textAnims = setOf("rise", "pop", "bounce"),
                textAnimAmplitude = 1.4f,
                textAnimSpeed = 0.7f
            )
        )
        val loaded = store.loadSettings()
        assertEquals(setOf("rise", "pop", "bounce"), loaded.textAnims)
        assertEquals(1.4f, loaded.textAnimAmplitude, 0.001f)
        assertEquals(0.7f, loaded.textAnimSpeed, 0.001f)
    }

    @Test
    fun searchProgressSettingPersistsAndDefaultsOn() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = com.chatai.app.data.Store(context)
        store.clearAllData()
        val defaults = store.loadSettings()
        assertTrue(defaults.showSearchProgress)
        assertEquals("system", defaults.language)
        store.saveSettings(defaults.copy(showSearchProgress = false, language = "en"))
        val loaded = store.loadSettings()
        assertEquals(false, loaded.showSearchProgress)
        assertEquals("en", loaded.language)
    }
}
