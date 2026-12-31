package com.chatai.app.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * 轻量应用内多语言：
 * - language 设置可为 "system" / "zh" / "en"
 * - "system" 时跟随系统语言：系统为中文则显示简体中文，否则显示 English
 * - version 是 Compose 状态，读取文案时会订阅它，切换语言后界面自动重组
 */
object I18n {
    private var systemLang = "zh"
    private var mode = "system"
    private var currentLang = "zh"
    var version by mutableStateOf(0)
        private set

    fun setSystemLanguage(lang: String) {
        val next = if (lang.lowercase(Locale.ROOT).startsWith("zh")) "zh" else "en"
        if (next != systemLang) {
            systemLang = next
            resolve()
        }
    }

    fun setLanguage(setting: String) {
        mode = when (setting) {
            "zh" -> "zh"
            "en" -> "en"
            else -> "system"
        }
        resolve()
    }

    private fun resolve() {
        val next = when (mode) {
            "zh" -> "zh"
            "en" -> "en"
            else -> systemLang
        }
        if (next != currentLang) {
            currentLang = next
            version++
        }
    }

    /** 当前实际显示的语言：zh / en */
    fun language(): String = currentLang

    fun tr(key: String, vararg args: Any): String {
        version
        val map = if (currentLang == "en") StringsEn.map else StringsZh.map
        val fmt = map[key] ?: StringsZh.map[key] ?: key
        return if (args.isEmpty()) fmt else String.format(Locale.ROOT, fmt, *args)
    }
}

fun tr(key: String, vararg args: Any): String = I18n.tr(key, *args)
