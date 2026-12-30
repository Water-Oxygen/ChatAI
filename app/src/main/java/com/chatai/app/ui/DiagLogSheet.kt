@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.chatai.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.chatai.app.AppState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 开发人员选项里的诊断日志面板：预览最近日志，支持分享、保存文件与清空 */
@Composable
fun DiagLogSheet(state: AppState, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var logText by remember { mutableStateOf(state.readDiagLog()) }
    val lines = remember(logText) { logText.lines().filter { it.isNotBlank() } }
    val fileName = remember {
        "ChatAI-日志-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(Date()) + ".txt"
    }

    fun share() {
        if (logText.isBlank()) {
            state.toast("暂无日志可分享")
            return
        }
        val ok = runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "ChatAI 诊断日志")
                putExtra(Intent.EXTRA_TEXT, logText)
            }
            context.startActivity(Intent.createChooser(intent, "分享日志"))
        }.isSuccess
        if (!ok) state.toast("没有可用的分享方式")
    }

    val saveTxt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(logText.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("无法写入文件")
        }.isSuccess
        state.toast(if (ok) "已保存为 $fileName" else "保存失败，请重试")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .navigationBarsPadding()
                .padding(bottom = 18.dp)
        ) {
            Text("诊断日志", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                if (logText.isBlank()) "还没有记录任何日志"
                else "${lines.size} 行 · 只保存在本机，不含 API Key",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
            )
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
            ) {
                if (logText.isBlank()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "请先在「开发人员选项」中开启「记录诊断日志」，再发送一条会触发联网搜索或接口错误的消息，然后回到这里导出。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    SelectionContainer {
                        Text(
                            text = if (logText.length > 6000) "…" + logText.takeLast(6000) else logText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { share() },
                    enabled = logText.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) { Text("分享日志") }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(
                    onClick = { saveTxt.launch(fileName) },
                    enabled = logText.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) { Text("保存为文件") }
            }
            if (logText.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        state.clearDiagLog()
                        logText = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("清空日志", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
