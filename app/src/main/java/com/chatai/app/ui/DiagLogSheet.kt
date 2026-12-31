@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.chatai.app.ui

import com.chatai.app.util.tr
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
        tr("diag.file_prefix") + SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date()) + ".txt"
    }

    fun share() {
        if (logText.isBlank()) {
            state.toast(tr("diag.no_log_share"))
            return
        }
        val ok = runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, tr("diag.mail_subject"))
                putExtra(Intent.EXTRA_TEXT, logText)
            }
            context.startActivity(Intent.createChooser(intent, tr("diag.share_title")))
        }.isSuccess
        if (!ok) state.toast(tr("diag.no_share_app"))
    }

    val saveTxt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(logText.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error(tr("diag.cannot_write"))
        }.isSuccess
        state.toast(if (ok) tr("export.saved_as", fileName) else tr("diag.save_failed"))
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
            Text(tr("diag.title"), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                if (logText.isBlank()) tr("diag.empty")
                else tr("diag.meta", lines.size),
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
                            tr("diag.empty_hint"),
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
                ) { Text(tr("diag.share")) }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(
                    onClick = { saveTxt.launch(fileName) },
                    enabled = logText.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) { Text(tr("diag.save_file")) }
            }
            if (logText.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        state.clearDiagLog()
                        logText = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(tr("diag.clear"), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
