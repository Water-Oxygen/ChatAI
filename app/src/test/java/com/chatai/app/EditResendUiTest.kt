package com.chatai.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chatai.app.ui.ChatAiTheme
import com.chatai.app.ui.ChatAppRoot
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "zh-rCN-w430dp-h900dp-xhdpi")
class EditResendUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun pump(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            runCatching { rule.mainClock.advanceTimeBy(16) }
            Thread.sleep(16)
        }
    }

    private fun msgObj(id: String, role: String, content: String, model: String = ""): JSONObject =
        JSONObject().apply {
            put("id", id); put("role", role); put("content", content); put("reasoning", "")
            put("modelName", model); put("createdAt", System.currentTimeMillis() - 30000)
            put("durationMs", 3000L); put("images", JSONArray())
        }

    private fun countText(needle: String): Int =
        rule.onAllNodesWithText(needle, substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes().size

    @Test
    fun editAndResendImmediatelyDropsRemovedAnswer() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("chatai_store", Context.MODE_PRIVATE)
        val models = JSONArray().apply {
            put(JSONObject().apply {
                // 指向一个没有服务的本地端口，让重新生成立刻失败，专注验证旧回答是否残留
                put("id", "m1"); put("name", "测试模型"); put("baseUrl", "http://127.0.0.1:1/v1")
                put("apiKey", "k"); put("modelId", "mock-chat"); put("temperature", 0.7); put("maxTokens", 0)
                put("systemPrompt", ""); put("contextWindow", 0); put("searchEnabled", false)
            })
        }
        val msgs = JSONArray().apply {
            put(msgObj("u0", "user", "上一条问题"))
            put(msgObj("a1", "assistant", "上一条回答内容", model = "K站"))
            put(msgObj("u1", "user", "iPhone18PRO配置"))
            put(msgObj("a2", "assistant", "旧的回答内容XYZ", model = "K站"))
        }
        val conv = JSONObject().apply {
            put("id", "c1"); put("title", "测试对话")
            put("createdAt", System.currentTimeMillis() - 600000)
            put("updatedAt", System.currentTimeMillis() - 10000)
            put("pinned", false); put("messages", msgs)
        }
        val settings = JSONObject().apply {
            put("themeMode", "dark"); put("themeColor", 0xFF5B5BD6); put("dynamicColor", false)
            put("fontScale", 1.0); put("bgMode", "plain"); put("bgImage", "")
            put("autoMemory", false); put("autoCompress", false)
        }
        prefs.edit().clear()
            .putString("models", models.toString())
            .putString("current_model", "m1")
            .putString("conversations", JSONArray().put(conv).toString())
            .putString("memories", "[]")
            .putString("settings", settings.toString())
            .commit()
        val state = AppState(ctx)
        state.openConversation("c1")
        rule.runOnUiThread {
            rule.activity.setContent {
                ChatAiTheme(state.settings) { ChatAppRoot(state) }
            }
        }
        pump(600)
        assertTrue("编辑前应显示旧回答", countText("旧的回答内容XYZ") >= 1)

        rule.runOnUiThread { state.editAndResend("u1", "改写后的消息") }
        // 只等待几帧：被截掉的旧回答必须立刻从界面消失，不能作为残影留在列表里
        pump(120)
        assertFalse("编辑重发后旧回答不应再显示", state.messages.any { it.content.contains("旧的回答内容XYZ") })
        assertEquals(0, countText("旧的回答内容XYZ"))
        assertEquals(0, countText("iPhone18PRO配置"))
        assertTrue("应显示改写后的用户消息", countText("改写后的消息") >= 1)
    }
}
