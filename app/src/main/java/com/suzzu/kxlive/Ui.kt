package com.suzzu.kxlive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.material.icons.filled.Close

@Composable
fun KxApp(state: UiState, viewModel: MainViewModel) {
    var showLogs by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(KxBlack)) {
        if (state.connected) {
            MonitorScreen(vm = viewModel, state = state, onShowLogs = { showLogs = true })
        } else {
            ConnectScreen(vm = viewModel, state = state, onShowLogs = { showLogs = true })
        }
        NoticeBar(
            notice = state.notice,
            onDismiss = viewModel::dismissNotice,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        if (showLogs) {
            LogDialog(logs = state.logs, onDismiss = { showLogs = false })
        }
        if (state.updateDialogOpen && state.updateAvailable != null) {
            UpdateDialog(
                state = state,
                onDismiss = viewModel::dismissUpdateDialog,
                onUpdate = viewModel::startUpdate,
                onInstall = viewModel::installUpdate,
            )
        }
    }
}

@Composable
private fun NoticeBar(notice: String?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (notice == null) return
    Surface(
        color = Color(0xEE2A1518),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                notice,
                color = Color(0xFFFFD7D9),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "閉じる", tint = Color(0xFFFFD7D9))
            }
        }
    }
}

@Composable
fun ConnectScreen(vm: MainViewModel, state: UiState, onShowLogs: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(KxBlack)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(26.dp))
        Text(
            "K-x Live",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = KxText,
        )
        Text(
            "PENTAX K-x / Canon EOS Kiss Digital X テザーモニター",
            style = MaterialTheme.typography.titleMedium,
            color = KxTextDim,
        )
        Spacer(Modifier.height(22.dp))

        if (state.updateAvailable != null) {
            UpdateCard(onOpen = vm::openUpdateDialog)
            Spacer(Modifier.height(12.dp))
        }

        if (state.connecting || state.permissionPending) {
            ConnectingCard(state)
        } else {
            val tether = state.candidates.filter { it.canTether }
            if (tether.isNotEmpty()) {
                Text("接続できるデバイス", color = KxTextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                tether.forEach { c ->
                    DeviceCard(c, onConnect = { vm.connectTo(c.device) })
                    Spacer(Modifier.height(10.dp))
                }
            } else {
                EmptyDeviceCard()
            }
            if (state.candidates.any { it.needsMscForPentax }) {
                Spacer(Modifier.height(12.dp))
                PtpWarningCard()
            }
        }

        Spacer(Modifier.height(18.dp))
        SetupStepsCard()
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onShowLogs) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = null,
                    tint = KxTextDim,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("ログ", color = KxTextDim)
            }
            TextButton(onClick = { vm.checkForUpdate(true) }, enabled = !state.updateChecking) {
                if (state.updateChecking) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = KxTextDim)
                    Spacer(Modifier.width(6.dp))
                    Text("確認中…", color = KxTextDim)
                } else {
                    Text("アップデートを確認", color = KxTextDim)
                }
            }
        }
        Text(
            "v${state.appVersion}",
            color = Color(0xFF6B7078),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ConnectingCard(state: UiState) {
    Surface(color = KxSurface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(26.dp), color = KxAccent, strokeWidth = 3.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    if (state.permissionPending) "USB アクセスを許可してください" else "カメラを初期化しています…",
                    color = KxText,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "カメラの電源が入っていることを確認してください",
                    color = KxTextDim,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun DeviceCard(c: UsbCandidate, onConnect: () -> Unit) {
    Surface(color = KxSurface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.Usb,
                contentDescription = null,
                tint = KxText,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(c.label, color = KxText, fontWeight = FontWeight.SemiBold)
                Text(
                    c.detail,
                    color = KxTextDim,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Button(
                onClick = onConnect,
                colors = ButtonDefaults.buttonColors(containerColor = KxAccent, contentColor = Color.White),
            ) {
                Text("接続")
            }
        }
    }
}

@Composable
private fun EmptyDeviceCard() {
    Surface(color = KxSurface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Outlined.Usb,
                contentDescription = null,
                tint = KxTextDim,
                modifier = Modifier.size(44.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text("カメラを USB で接続してください", color = KxText, fontWeight = FontWeight.SemiBold)
            Text(
                "ケーブルを挿すと、ここに PENTAX K-x や Canon EOS Kiss Digital X が表示されます。",
                color = KxTextDim,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun PtpWarningCard() {
    Surface(
        color = Color(0x33FFC857),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("PTP モードで接続されています", color = KxAmber, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "カメラの MENU →「USB接続」を「MSC」に変更して、ケーブルを挿し直してください。",
                color = KxText,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SetupStepsCard() {
    Surface(color = KxSurfaceHigh, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("カメラ側の設定", color = KxText, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            StepRow("1", "PENTAX K-x: MENU →「USB接続」を「MSC」に")
            StepRow("2", "Canon EOS Kiss Digital X: MENU →「通信設定」を「PC接続」に")
            StepRow("3", "USB ケーブルを USB OTG アダプター経由でこの端末に接続し、電源を ON にする")
            Spacer(Modifier.height(10.dp))
            Text(
                "K-x と Kiss Digital X は USB 経由のライブビューに対応していないため、シャッターを切った直後の写真を大きく表示します。カメラ本体のシャッターでも自動で取り込みます。写真は端末の Pictures/KxLive に保存されます。",
                color = KxTextDim,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun StepRow(num: String, text: String) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(22.dp).background(KxAccent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(num, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = KxText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun UpdateCard(onOpen: () -> Unit) {
    Surface(color = Color(0x334CC38A), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("新しいビルドがあります", color = KxGreen, fontWeight = FontWeight.SemiBold)
                Text(
                    "GitHub Releases から更新できます",
                    color = KxText,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onOpen,
                colors = ButtonDefaults.buttonColors(containerColor = KxGreen, contentColor = Color.Black),
            ) {
                Text("更新")
            }
        }
    }
}

@Composable
private fun UpdateDialog(
    state: UiState,
    onDismiss: () -> Unit,
    onUpdate: () -> Unit,
    onInstall: () -> Unit,
) {
    val info = state.updateAvailable ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = KxSurfaceHigh,
        title = { Text("アップデート", color = KxText, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("新しいビルドが見つかりました。", color = KxText, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "配信日時: ${Updater.formatTimestamp(info.updatedAtMs)}",
                    color = KxTextDim,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (info.sizeBytes > 0) {
                    Text(
                        "サイズ: %.1f MB".format(info.sizeBytes / (1024.0 * 1024.0)),
                        color = KxTextDim,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    "現在のバージョン: v${state.appVersion}",
                    color = KxTextDim,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                when {
                    state.updateDownloading -> {
                        val p = state.updateProgress ?: 0f
                        LinearProgressIndicator(
                            progress = { p },
                            color = KxAmber,
                            trackColor = KxSurface,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "ダウンロード中… ${(p * 100).toInt()}%",
                            color = KxText,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    state.updateReady -> Text(
                        "ダウンロード済みです。インストールしてください。",
                        color = KxGreen,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    else -> Text(
                        "APK をダウンロードしてインストーラーを開きます。端末によっては「提供元不明のアプリ」の許可が必要です。",
                        color = KxTextDim,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            when {
                state.updateDownloading -> TextButton(onClick = {}, enabled = false) { Text("ダウンロード中…") }
                state.updateReady -> TextButton(onClick = onInstall) { Text("インストール") }
                else -> TextButton(onClick = onUpdate) { Text("ダウンロードして更新") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.updateDownloading) { Text("あとで") }
        },
    )
}

@Composable
fun LogDialog(logs: List<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) listState.scrollToItem(logs.size - 1)
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = KxSurfaceHigh,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "ログ",
                        color = KxText,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("KxLive log", logs.joinToString("\n")))
                        Toast.makeText(context, "ログをコピーしました", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("コピー")
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "閉じる", tint = KxText)
                    }
                }
                if (logs.isEmpty()) {
                    Text("ログはありません", color = KxTextDim, modifier = Modifier.padding(16.dp))
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0B0C0E), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                    ) {
                        items(logs) { line ->
                            Text(
                                line,
                                color = Color(0xFFCFD3DA),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
