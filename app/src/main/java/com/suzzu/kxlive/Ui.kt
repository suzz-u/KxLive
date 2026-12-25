package com.suzzu.kxlive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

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
                onRecheck = { viewModel.checkForUpdate(true) },
            )
        }
    }
}

@Composable
private fun CardSurface(
    modifier: Modifier = Modifier,
    color: Color = KxSurface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = color,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}

@Composable
private fun NoticeBar(notice: String?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (notice == null) return
    Surface(
        color = KxSurfaceHigh,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 16.dp, top = 2.dp, bottom = 2.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                notice,
                color = KxText,
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 18.sp,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "閉じる",
                    tint = KxTextDim,
                    modifier = Modifier.size(18.dp),
                )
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
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(28.dp))
        Text(
            "Cam Tether",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = KxText,
            letterSpacing = (-0.5).sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "USB カメラテザーモニター",
            style = MaterialTheme.typography.bodyMedium,
            color = KxTextDim,
        )
        Spacer(Modifier.height(16.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "v${state.appVersion}",
                style = MaterialTheme.typography.labelMedium,
                color = KxTextDim,
            )
            if (state.updateAvailable != null) {
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(6.dp).background(KxGreen, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text("更新があります", style = MaterialTheme.typography.labelMedium, color = KxText)
            }
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(enabled = !state.updateChecking, role = Role.Button) { vm.checkForUpdate(true) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.updateChecking) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp, color = KxTextDim)
                } else {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = KxTextDim,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    if (state.updateChecking) "確認中…" else "再確認する",
                    style = MaterialTheme.typography.labelMedium,
                    color = KxTextDim,
                )
            }
        }
        Spacer(Modifier.height(20.dp))

        if (state.updateAvailable != null) {
            UpdateBanner(onOpen = vm::openUpdateDialog)
            Spacer(Modifier.height(12.dp))
        }

        if (state.connecting || state.permissionPending) {
            ConnectingCard(state)
        } else {
            val tether = state.candidates.filter { it.canTether }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "接続できるデバイス",
                    style = MaterialTheme.typography.labelLarge,
                    color = KxTextDim,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { vm.rescanDevices() },
                    modifier = Modifier
                        .size(36.dp)
                        .semantics { contentDescription = "デバイスを再確認" },
                ) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = KxTextDim,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            if (tether.isNotEmpty()) {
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

        Spacer(Modifier.height(24.dp))
        SetupStepsCard()
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = onShowLogs) {
                Text("ログを表示", color = KxTextDim, style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ConnectingCard(state: UiState) {
    CardSurface {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(22.dp), color = KxText, strokeWidth = 2.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    if (state.permissionPending) "USB アクセスを許可してください" else "カメラを準備しています…",
                    color = KxText,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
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
    CardSurface {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.Usb,
                contentDescription = null,
                tint = KxTextDim,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(c.label, color = KxText, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(2.dp))
                Text(c.detail, color = KxTextDim, style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onConnect,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF0A0A0C),
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text("接続", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun EmptyDeviceCard() {
    CardSurface {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Outlined.Usb,
                contentDescription = null,
                tint = Color(0x4DFFFFFF),
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text("カメラを接続してください", color = KxText, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "USB ケーブルを挿すと、ここに表示されます",
                color = KxTextDim,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PtpWarningCard() {
    Surface(
        color = Color(0x1FFFB74D),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("PTP モードで接続されています", color = KxAmber, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "カメラの MENU →「USB接続」を「MSC」に変更して、ケーブルを挿し直してください。",
                color = KxText.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun SetupStepsCard() {
    CardSurface {
        Column(Modifier.padding(18.dp)) {
            Text("接続のしかた", color = KxText, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            StepRow("1", "カメラの USB 接続を「PC接続」または「PTP」に（PENTAX は「MSC」）")
            StepRow("2", "USB ケーブルを USB OTG アダプター経由でこの端末に接続し、電源を ON にする")
            StepRow("3", "表示されたカメラの「接続」を押して USB アクセスを許可する")
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x0FFFFFFF)))
            Spacer(Modifier.height(12.dp))
            Text(
                "シャッターを切った直後の写真を大きく表示します。カメラ本体のシャッターでも取り込めます。写真は Pictures/KxLive に保存されます。",
                color = KxTextDim,
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun StepRow(num: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Text(
            num,
            color = KxTextDim,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.width(18.dp),
        )
        Text(
            text,
            color = KxText.copy(alpha = 0.9f),
            style = MaterialTheme.typography.bodyMedium,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun UpdateBanner(onOpen: () -> Unit) {
    CardSurface {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("新しいビルドがあります", color = KxText, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(
                    "GitHub Releases から更新できます",
                    color = KxTextDim,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onOpen,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KxGreen,
                    contentColor = Color(0xFF06130C),
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text("更新", fontWeight = FontWeight.SemiBold)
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
    onRecheck: () -> Unit,
) {
    val info = state.updateAvailable ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = Color(0xFF17171A),
        title = {
            Text(
                "アップデート",
                color = KxText,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge,
            )
        },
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
                            color = KxText,
                            trackColor = KxSurfaceHigh,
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
                        lineHeight = 18.sp,
                    )
                }
            }
        },
        confirmButton = {
            when {
                state.updateDownloading -> TextButton(onClick = {}, enabled = false) { Text("ダウンロード中…") }
                state.updateReady -> TextButton(onClick = onInstall) { Text("インストール", fontWeight = FontWeight.SemiBold) }
                else -> TextButton(onClick = onUpdate) { Text("ダウンロードして更新", fontWeight = FontWeight.SemiBold) }
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onRecheck,
                    enabled = !state.updateDownloading && !state.updateChecking,
                ) {
                    Text(if (state.updateChecking) "確認中…" else "再確認する", color = KxTextDim)
                }
                TextButton(onClick = onDismiss, enabled = !state.updateDownloading) {
                    Text("あとで", color = KxTextDim)
                }
            }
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
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF17171A),
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f),
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "ログ",
                        color = KxText,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Cam Tether log", logs.joinToString("\n")))
                        Toast.makeText(context, "ログをコピーしました", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("コピー", color = KxTextDim)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "閉じる", tint = KxTextDim)
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (logs.isEmpty()) {
                    Text("ログはありません", color = KxTextDim, modifier = Modifier.padding(16.dp))
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0D0D0F))
                            .padding(12.dp),
                    ) {
                        items(logs) { line ->
                            Text(
                                line,
                                color = Color(0xFFB8B8BF),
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
