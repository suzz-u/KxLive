package com.suzzu.kxlive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoCamera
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
private fun KxCard(
    modifier: Modifier = Modifier,
    background: Brush? = null,
    borderColor: Color = KxCardBorder,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(background ?: Brush.verticalGradient(listOf(Color(0xFF1B1D23), Color(0xFF14161A))))
            .border(1.dp, borderColor, RoundedCornerShape(20.dp)),
        content = content,
    )
}

@Composable
private fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = KxText,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) Color(0x1FFFFFFF) else Color(0x0AFFFFFF))
            .border(1.dp, if (enabled) KxCardBorderStrong else KxCardBorder, RoundedCornerShape(50))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = accent)
            Spacer(Modifier.width(6.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            color = if (enabled) KxText else KxTextDim,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun NoticeBar(notice: String?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (notice == null) return
    Surface(
        color = Color(0xF21B1418),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0x33FF8A8E)),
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
            .background(
                Brush.verticalGradient(
                    listOf(KxBackgroundTop, Color(0xFF090A0D), KxBlack)
                )
            )
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFFF7276), Color(0xFFC8393E)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.PhotoCamera,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Cam Tether",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = KxText,
                )
                Text(
                    "USB カメラテザーモニター",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KxTextDim,
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                color = Color(0x14FFFFFF),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, KxCardBorder),
            ) {
                Text(
                    "v${state.appVersion}",
                    color = KxTextDim,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            if (state.updateAvailable != null) {
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = Color(0x264CC38A),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, KxGreen.copy(alpha = 0.4f)),
                ) {
                    Text(
                        "更新あり",
                        color = KxGreen,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            PillButton(
                text = if (state.updateChecking) "確認中…" else "再確認する",
                icon = Icons.Outlined.Refresh,
                accent = KxAccent,
                enabled = !state.updateChecking,
                loading = state.updateChecking,
                onClick = { vm.checkForUpdate(true) },
            )
        }
        Spacer(Modifier.height(16.dp))

        if (state.updateAvailable != null) {
            UpdateCard(onOpen = vm::openUpdateDialog)
            Spacer(Modifier.height(12.dp))
        }

        if (state.connecting || state.permissionPending) {
            ConnectingCard(state)
        } else {
            val tether = state.candidates.filter { it.canTether }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "接続できるデバイス",
                    color = KxTextDim,
                    style = MaterialTheme.typography.labelLarge,
                    letterSpacing = 0.6.sp,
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

        Spacer(Modifier.height(18.dp))
        SetupStepsCard()
        Spacer(Modifier.height(6.dp))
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
                Text("ログを表示", color = KxTextDim)
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun ConnectingCard(state: UiState) {
    KxCard {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(26.dp), color = KxAccent, strokeWidth = 3.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    if (state.permissionPending) "USB アクセスを許可してください" else "カメラを初期化しています…",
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
    KxCard {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x1AFFFFFF)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Usb,
                    contentDescription = null,
                    tint = KxText,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(c.label, color = KxText, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(
                    c.detail,
                    color = KxTextDim,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onConnect,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = KxAccent, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text("接続", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun EmptyDeviceCard() {
    KxCard {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Color(0x14FFFFFF)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Usb,
                    contentDescription = null,
                    tint = KxTextDim,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text("カメラを USB で接続してください", color = KxText, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "ケーブルを挿すと、ここに接続できるカメラが表示されます。",
                color = KxTextDim,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun PtpWarningCard() {
    KxCard(
        background = Brush.verticalGradient(listOf(Color(0xFF2A2314), Color(0xFF1C1810))),
        borderColor = KxAmber.copy(alpha = 0.35f),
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
    KxCard {
        Column(Modifier.padding(18.dp)) {
            Text("カメラ側の設定", color = KxText, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            StepRow("1", "カメラの USB 接続を「PC接続」または「PTP」に（PENTAX は「MSC」）")
            StepRow("2", "USB ケーブルを USB OTG アダプター経由でこの端末に接続し、電源を ON にする")
            StepRow("3", "表示されたカメラの「接続」を押して USB アクセスを許可する")
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x14FFFFFF)))
            Spacer(Modifier.height(10.dp))
            Text(
                "多くのカメラは USB 経由のライブビューに対応していないため、シャッターを切った直後の写真を大きく表示します。カメラ本体のシャッターでも自動で取り込みます。写真は端末の Pictures/KxLive に保存されます。",
                color = KxTextDim,
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun StepRow(num: String, text: String) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(22.dp).background(KxAccent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(num, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            color = KxText,
            style = MaterialTheme.typography.bodyMedium,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

private val GreenCardBrush = Brush.verticalGradient(listOf(Color(0xFF183025), Color(0xFF101C16)))

@Composable
private fun UpdateCard(onOpen: () -> Unit) {
    KxCard(background = GreenCardBrush, borderColor = KxGreen.copy(alpha = 0.35f)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("新しいビルドがあります", color = KxGreen, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(
                    "GitHub Releases から更新できます",
                    color = KxText,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onOpen,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = KxGreen, contentColor = Color(0xFF07140E)),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text("更新", fontWeight = FontWeight.Bold)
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onRecheck,
                    enabled = !state.updateDownloading && !state.updateChecking,
                ) {
                    Text(if (state.updateChecking) "確認中…" else "再確認する")
                }
                TextButton(onClick = onDismiss, enabled = !state.updateDownloading) { Text("あとで") }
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
            shape = RoundedCornerShape(20.dp),
            color = KxSurfaceHigh,
            border = BorderStroke(1.dp, KxCardBorderStrong),
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f),
        ) {
            Column(Modifier.padding(16.dp)) {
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
                        cm.setPrimaryClip(ClipData.newPlainText("Cam Tether log", logs.joinToString("\n")))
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
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0B0C0E))
                            .padding(10.dp),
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
