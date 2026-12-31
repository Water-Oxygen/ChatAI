package com.chatai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "zh-rCN-w430dp-h900dp-xhdpi")
class AppSmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun capture(name: String) {
        rule.waitForIdle()
        Thread.sleep(550)
        rule.waitForIdle()
        rule.runOnUiThread {
            val activityView = rule.activity.window.decorView
            val w = activityView.width.coerceAtLeast(1)
            val h = activityView.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            activityView.draw(canvas)
            ShadowDialog.getShownDialogs().forEach { d ->
                if (d.isShowing) {
                    val dv = d.window?.decorView
                    if (dv != null && dv !== activityView) {
                        runCatching { dv.draw(canvas) }
                    }
                }
            }
            val dir = File("/workspace/render").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
    }

    private fun modelObj(id: String, name: String, base: String, key: String, mid: String): JSONObject =
        JSONObject().apply {
            put("id", id); put("name", name); put("baseUrl", base); put("apiKey", key)
            put("modelId", mid); put("temperature", 0.7); put("maxTokens", 0); put("systemPrompt", ""); put("contextWindow", 0)
        }

    private fun msgObj(id: String, role: String, content: String, reasoning: String = "", model: String = "", dur: Long = 0): JSONObject =
        JSONObject().apply {
            put("id", id); put("role", role); put("content", content); put("reasoning", reasoning)
            put("modelName", model); put("createdAt", System.currentTimeMillis() - 30000)
            put("durationMs", dur); put("images", JSONArray())
        }

    private fun seed(themeMode: String = "light", themeColor: Long = 0xFF5B5BD6) {
        val prefs = rule.activity.getSharedPreferences("chatai_store", Context.MODE_PRIVATE)
        val models = JSONArray().apply {
            put(modelObj("m1", "DeepSeek V3", "https://api.deepseek.com/v1", "sk-test", "deepseek-chat"))
            put(modelObj("m2", "通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "sk-test", "qwen-plus"))
            put(modelObj("m3", "本地 Ollama", "http://192.168.1.8:11434/v1", "", "qwen2.5:14b"))
        }
        val md = """### 快速排序

快速排序是一种**分治**算法，平均时间复杂度为 `O(n log n)`。

```python
def quick_sort(arr):
    if len(arr) <= 1:
        return arr
    pivot = arr[len(arr) // 2]
    left = [x for x in arr if x < pivot]
    middle = [x for x in arr if x == pivot]
    right = [x for x in arr if x > pivot]
    return quick_sort(left) + middle + quick_sort(right)

print(quick_sort([3, 6, 8, 10, 1, 2, 1]))
```

- **最好情况**：每次划分均匀，复杂度 O(n log n)
- **最坏情况**：已有序时退化为 O(n²)
- **空间复杂度**：O(n)

你也可以参考 [Python 官方文档](https://docs.python.org/3/)。"""

        val msgs = JSONArray().apply {
            put(msgObj("u1", "user", "帮我用 Python 写一个快速排序，并解释一下时间复杂度。"))
            put(msgObj("a1", "assistant", md, reasoning = "用户想要一个 Python 快速排序实现，并解释复杂度。先给出简洁、易读的实现，再分最好、最坏、平均三种情况说明时间复杂度，最后提醒空间复杂度。", model = "DeepSeek V3", dur = 4200))
            put(msgObj("u2", "user", "那归并排序呢？简单说说区别。"))
            put(msgObj("a2", "assistant", "归并排序同样是**分治**思想，但它的划分方式是固定的：\n\n1. 把数组不断二分，直到只剩一个元素\n2. 再把有序的子数组两两合并\n\n与快速排序相比：\n\n- 归并排序的时间复杂度稳定为 O(n log n)，没有最坏退化\n- 需要 O(n) 的额外空间\n- 快速排序通常更快，但最坏情况下会退化为 O(n²)", model = "DeepSeek V3", dur = 2800))
        }
        val conv = JSONObject().apply {
            put("id", "c1"); put("title", "快速排序与归并排序")
            put("createdAt", System.currentTimeMillis() - 60000)
            put("updatedAt", System.currentTimeMillis() - 20000)
            put("pinned", false); put("messages", msgs)
        }
        val conv2 = JSONObject().apply {
            put("id", "c2"); put("title", "周末杭州两日游规划")
            put("createdAt", System.currentTimeMillis() - 86400000)
            put("updatedAt", System.currentTimeMillis() - 86400000)
            put("pinned", true)
            put("messages", JSONArray().apply { put(msgObj("u9", "user", "帮我规划杭州两日游")) })
        }
        val memories = JSONArray().apply {
            put(JSONObject().apply { put("id", "mem1"); put("content", "用户使用一台安卓手机"); put("source", "自动"); put("createdAt", System.currentTimeMillis() - 3600000) })
            put(JSONObject().apply { put("id", "mem2"); put("content", "用户住在杭州，喜欢简洁直接的回答"); put("source", "手动"); put("createdAt", System.currentTimeMillis() - 7200000) })
            put(JSONObject().apply { put("id", "mem3"); put("content", "用户正在学习 Python 与算法"); put("source", "自动"); put("createdAt", System.currentTimeMillis() - 10800000) })
        }
        val settings = JSONObject().apply {
            put("themeMode", themeMode); put("themeColor", themeColor); put("dynamicColor", false)
            put("fontScale", 1.0); put("bgMode", "plain"); put("bgImage", ""); put("autoMemory", true); put("autoCompress", true)
        }
        prefs.edit()
            .clear()
            .putString("models", models.toString())
            .putString("current_model", "m1")
            .putString("conversations", JSONArray().put(conv).put(conv2).toString())
            .putString("active_conversation", "c1")
            .putString("memories", memories.toString())
            .putString("settings", settings.toString())
            .commit()
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
    }

    private fun pressBack() {
        rule.runOnUiThread {
            val latest = ShadowDialog.getLatestDialog()
            if (latest != null && latest.isShowing) {
                @Suppress("DEPRECATION")
                latest.onBackPressed()
            } else {
                rule.activity.onBackPressedDispatcher.onBackPressed()
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun renderEmptyAndCustomBackground() {
        val prefs = rule.activity.getSharedPreferences("chatai_store", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
        capture("01_home_empty")

        // 生成一张测试背景图并启用自定义背景
        val w = 720
        val h = 1560
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val gradient = android.graphics.LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(0xFFB7C6FF.toInt(), 0xFFFFD9C7.toInt(), 0xFFC8F3E4.toInt()),
            null, android.graphics.Shader.TileMode.CLAMP
        )
        paint.shader = gradient
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        val file = File(rule.activity.filesDir, "custom_bg.jpg")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        val settings = JSONObject().apply {
            put("themeMode", "light"); put("themeColor", 0xFF5B5BD6); put("dynamicColor", false)
            put("fontScale", 1.0); put("bgMode", "custom"); put("bgImage", file.absolutePath); put("autoMemory", true)
        }
        prefs.edit().putString("settings", settings.toString()).putString("models", "[]")
            .putString("current_model", "").putString("conversations", "[]")
            .putString("active_conversation", "").putString("memories", "[]").commit()
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
        capture("01b_home_custom_bg")
    }

    @Test
    fun renderAllPages() {
        seed()
        capture("03_chat")

        rule.onNodeWithContentDescription("更多功能").performClick()
        capture("04_quick")
        pressBack()

        rule.onNodeWithText("DeepSeek V3 · 点击切换模型").performClick()
        capture("05_model_picker")
        pressBack()

        rule.onNodeWithContentDescription("打开菜单").performClick()
        capture("06_drawer_list")

        rule.onNodeWithContentDescription("设置").performClick()
        capture("07_settings_top")
        rule.onNodeWithText("关于").performScrollTo()
        capture("08_settings_bottom")
        rule.onNodeWithContentDescription("返回").performClick()

        rule.onNodeWithContentDescription("打开菜单").performClick()
        rule.onNodeWithContentDescription("常用功能").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("管理模型").performClick()
        capture("09_models")

        rule.onNodeWithContentDescription("添加模型").performClick()
        capture("10_model_edit")
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithContentDescription("返回").performClick()

        rule.onNodeWithContentDescription("更多功能").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("记忆管理").performClick()
        capture("11_memory")
        rule.onNodeWithContentDescription("返回").performClick()

        seed(themeMode = "dark", themeColor = 0xFFD95B43)
        capture("13_dark_chat")
        rule.onNodeWithContentDescription("打开菜单").performClick()
        capture("14_dark_drawer")
    }

    @Test
    fun renderNewFeatures() {
        seed()
        val prefs = rule.activity.getSharedPreferences("chatai_store", Context.MODE_PRIVATE)
        val convs = JSONArray(prefs.getString("conversations", "[]"))
        val c = convs.getJSONObject(0)
        c.put("summary", "用户先询问了 Python 快速排序的实现，并讨论了时间复杂度；随后开始对比归并排序。")
        c.put("summaryCount", 2)
        c.put("messages", JSONArray().put(
            msgObj("u2", "user", "那归并排序呢？简单说说区别。")
        ).put(
            msgObj("a2", "assistant", "归并排序同样是**分治**思想，划分方式固定：先不断二分，再把有序子数组合并。\n\n- 时间复杂度稳定为 O(n log n)\n- 需要 O(n) 额外空间", model = "DeepSeek V3", dur = 2800)
        ))
        val providerModels = JSONObject().put(
            "https://api.deepseek.com/v1",
            JSONArray().put("deepseek-chat").put("deepseek-reasoner").put("deepseek-coder")
        )
        prefs.edit()
            .putString("conversations", convs.toString())
            .putString("provider_models", providerModels.toString())
            .commit()
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()

        capture("15_summary_chat")
        rule.onNodeWithText("较早对话摘要 · 已压缩 2 条消息").performClick()
        capture("15b_summary_expanded")

        rule.onNodeWithContentDescription("更多功能").performClick()
        capture("16_quick_export")
        rule.onNodeWithText("导出当前对话").performClick()
        capture("17_export_sheet")
        rule.onNodeWithText("纯文本").performClick()
        capture("17b_export_plain")
        pressBack()

        rule.onNodeWithText("DeepSeek V3 · 点击切换模型").performClick()
        capture("18_model_picker_provider")
        pressBack()

        rule.onNodeWithContentDescription("打开菜单").performClick()
        rule.onNodeWithContentDescription("设置").performClick()
        rule.onNodeWithText("自动压缩长对话").performScrollTo()
        capture("19_settings_compress")
        rule.onNodeWithContentDescription("返回").performClick()
    }

    @Test
    fun renderFileBubble() {
        seed()
        val prefs = rule.activity.getSharedPreferences("chatai_store", Context.MODE_PRIVATE)
        val convs = JSONArray(prefs.getString("conversations", "[]"))
        val conv = convs.getJSONObject(0)
        val msgs = conv.getJSONArray("messages")
        msgs.put(
            msgObj(
                "u3", "user",
                "帮我总结一下这个文件\n\n【文件：会议纪要.txt】\n```\n时间：周三下午\n议题：新版本发布\n结论：周五上线\n```"
            )
        )
        msgs.put(msgObj("a3", "assistant", "会议纪要显示：周三下午讨论了**新版本发布**，结论是周五上线。", model = "DeepSeek V3", dur = 1200))
        conv.put("messages", msgs)
        convs.put(0, conv)
        prefs.edit().putString("conversations", convs.toString()).commit()
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()

        capture("20_file_bubble")
        rule.onNodeWithText("会议纪要.txt").performClick()
        capture("20b_file_preview")
    }

    @Test
    fun settingsLanguageAndProgressSwitch() {
        seed()
        rule.onNodeWithContentDescription("打开菜单").performClick()
        rule.onNodeWithContentDescription("设置").performClick()
        rule.waitForIdle()

        // 默认中文界面：存在语言区块与搜索状态提示开关
        rule.onNodeWithText("语言").performScrollTo().assertExists()
        rule.onNodeWithText("显示搜索状态提示").performScrollTo().assertExists()

        // 切换为 English 后界面立即变英文
        rule.onNodeWithText("English").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Language").assertExists()
        rule.onNodeWithText("Appearance").performScrollTo().assertExists()
        rule.onNodeWithText("Show search progress banner").performScrollTo().assertExists()

        // 切回简体中文
        rule.onNodeWithText("简体中文").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("语言").performScrollTo().assertExists()
        rule.onNodeWithText("显示搜索状态提示").performScrollTo().assertExists()
        rule.onNodeWithText("设置").assertExists()
    }

    @Test
    fun textAppearanceAnimationSettings() {
        seed()
        rule.onNodeWithContentDescription("打开菜单").performClick()
        rule.onNodeWithContentDescription("设置").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("文字生成动画").performScrollTo().assertExists()
        // 默认选中“渐显”，再叠加“从下往上”“突然放大”“旋转”“果冻”
        rule.onNodeWithText("从下往上").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("突然放大").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("旋转").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("果冻").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("弹一下落回去").performScrollTo().assertExists()
        rule.onNodeWithText("从右滑入").performScrollTo().assertExists()
        rule.onNodeWithText("翻牌").performScrollTo().assertExists()
        rule.onNodeWithText("动画幅度").performScrollTo().assertExists()
        rule.onNodeWithText("文字动画速度").performScrollTo().assertExists()

        val prefs = rule.activity.getSharedPreferences("chatai_store", Context.MODE_PRIVATE)
        val savedArr = JSONObject(prefs.getString("settings", "{}")).getJSONArray("textAnims")
        val saved = (0 until savedArr.length()).map { savedArr.getString(it) }.toSet()
        org.junit.Assert.assertEquals(setOf("fade", "rise", "pop", "rotate", "jelly"), saved)

        // 全部取消后提示文字直接出现
        rule.onNodeWithText("渐显").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("从下往上").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("突然放大").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("旋转").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("果冻").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("未选择动画，文字会直接出现").performScrollTo().assertExists()
    }
}
