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
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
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
private fun NoticeBar(notice: String?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (notice == null) return
    Surface(
        color = Color(0xF21A1C23),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0x24FFFFFF)),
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
            KxGlassIconButton(
                icon = Icons.Default.Close,
                contentDescription = "閉じる",
                onClick = onDismiss,
                size = 32.dp,
                iconSize = 16.dp,
                tint = KxTextDim,
                backgroundColor = Color.Transparent,
                borderColor = Color.Transparent,
            )
        }
    }
}

@Composable
fun ConnectScreen(vm: MainViewModel, state: UiState, onShowLogs: () -> Unit) {
    var showHelp by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(KxBlack)) {
        // 上部のうっすらとした水色の光
        Box(
            Modifier
                .fillMaxWidth()
                .height(520.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x424FD3F7), Color(0x144FD3F7), Color(0x004FD3F7))
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(18.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x14FFFFFF))
                        .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        "v${state.appVersion}",
                        color = KxTextDim,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (state.updateAvailable != null) {
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.size(6.dp).background(KxGreen, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text("更新があります", color = KxText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x14FFFFFF))
                        .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(50))
                        .clickable(enabled = !state.updateChecking, role = Role.Button) { vm.checkForUpdate(true) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.updateChecking) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp, color = KxTextDim)
                    } else {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = KxText,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (state.updateChecking) "確認中…" else "再確認する",
                        color = if (state.updateChecking) KxTextDim else KxText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Spacer(Modifier.height(40.dp))
            Box(
                Modifier
                    .size(84.dp)
                    .shadow(
                        24.dp,
                        RoundedCornerShape(26.dp),
                        ambientColor = Color(0x994FD3F7),
                        spotColor = Color(0x994FD3F7),
                    )
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(listOf(KxAccentBright, KxAccentDeep))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.PhotoCamera,
                    contentDescription = null,
                    tint = KxAccentInk,
                    modifier = Modifier.size(40.dp),
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                "Cam Tether",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = KxText,
                letterSpacing = (-0.8).sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "USB カメラテザーモニター",
                style = MaterialTheme.typography.bodyMedium,
                color = KxTextDim,
                letterSpacing = 0.3.sp,
            )
            Spacer(Modifier.height(36.dp))

            if (state.updateAvailable != null) {
                UpdateBanner(onOpen = vm::openUpdateDialog)
                Spacer(Modifier.height(14.dp))
            }

            if (state.connecting || state.permissionPending) {
                ConnectingCard(state)
            } else {
                val tether = state.candidates.filter { it.canTether }
                if (tether.isNotEmpty()) {
                    tether.forEach { c ->
                        DeviceCard(c, onConnect = { vm.connectTo(c.device) })
                        Spacer(Modifier.height(12.dp))
                    }
                } else {
                    EmptyDeviceCard()
                }
                if (state.candidates.any { it.needsMscForPentax }) {
                    Spacer(Modifier.height(12.dp))
                    PtpWarningCard()
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x14FFFFFF))
                        .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(50))
                        .clickable(role = Role.Button) { vm.rescanDevices() }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = KxTextDim,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("デバイスを再確認", color = KxTextDim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }

            Spacer(Modifier.height(30.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FooterLink("接続のしかた") { showHelp = true }
                Box(Modifier.size(3.dp).background(Color(0x4DFFFFFF), CircleShape))
                FooterLink("ログを表示", onClick = onShowLogs)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (showHelp) {
        ConnectHelpDialog(onDismiss = { showHelp = false })
    }
}

@Composable
private fun FooterLink(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = KxTextDim,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun ConnectingCard(state: UiState) {
    KxCard {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(22.dp), color = KxAccent, strokeWidth = 2.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    if (state.permissionPending) "USB アクセスを許可してください" else "カメラを準備しています…",
                    color = KxText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "カメラの電源が入っていることを確認してください",
                    color = KxTextDim,
                    fontSize = 12.sp,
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
                    .background(Color(0x264FD3F7))
                    .border(1.dp, Color(0x334FD3F7), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Usb,
                    contentDescription = null,
                    tint = KxAccentBright,
                    modifier = Modifier.size(23.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(c.label, color = KxText, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(2.dp))
                Text(c.detail, color = KxTextDim, fontSize = 11.sp)
            }
            Spacer(Modifier.width(10.dp))
            KxAccentButton(
                text = "接続",
                onClick = onConnect,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun EmptyDeviceCard() {
    KxCard {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(92.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(listOf(Color(0x3D4FD3F7), Color(0x004FD3F7)))
                        )
                )
                Box(
                    Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(Color(0x14FFFFFF))
                        .border(1.dp, Color(0x1FFFFFFF), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Usb,
                        contentDescription = null,
                        tint = KxAccentBright,
                        modifier = Modifier.size(25.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("カメラを接続してください", color = KxText, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                "USB ケーブルを挿すと、ここに表示されます",
                color = KxTextDim,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PtpWarningCard() {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x1FFFB86B))
            .border(1.dp, Color(0x33FFB86B), RoundedCornerShape(18.dp)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(KxAmber, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text("PTP モードで接続されています", color = KxAmber, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "カメラの MENU →「USB接続」を「MSC」に変更して、ケーブルを挿し直してください。",
                color = KxText.copy(alpha = 0.88f),
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun ConnectHelpDialog(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        KxDialogSurface {
            Column(Modifier.padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "接続のしかた",
                        color = KxText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        modifier = Modifier.weight(1f),
                    )
                    KxGlassIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "閉じる",
                        onClick = onDismiss,
                        size = 34.dp,
                        iconSize = 18.dp,
                        tint = KxTextDim,
                        backgroundColor = Color(0x14FFFFFF),
                        borderColor = Color(0x1FFFFFFF),
                    )
                }
                Spacer(Modifier.height(16.dp))
                StepRow("1", "カメラの USB 接続を「PC接続」または「PTP」に（PENTAX は「MSC」）")
                StepRow("2", "USB ケーブルを USB OTG アダプター経由でこの端末に接続し、電源を ON にする")
                StepRow("3", "表示されたカメラの「接続」を押して USB アクセスを許可する")
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x0FFFFFFF)))
                Spacer(Modifier.height(12.dp))
                Text(
                    "シャッターを切った直後の写真を大きく表示します。カメラ本体のシャッターでも取り込めます。写真は Pictures/KxLive に保存されます。",
                    color = KxTextDim,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}

@Composable
private fun StepRow(num: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color(0x264FD3F7))
                .border(1.dp, Color(0x334FD3F7), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(num, color = KxAccentBright, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            color = KxText.copy(alpha = 0.9f),
            fontSize = 13.sp,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun UpdateBanner(onOpen: () -> Unit) {
    KxCard {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0x263DDC84)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Refresh,
                    contentDescription = null,
                    tint = KxGreen,
                    modifier = Modifier.size(19.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("新しいビルドがあります", color = KxText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.height(2.dp))
                Text("GitHub Releases から更新できます", color = KxTextDim, fontSize = 12.sp)
            }
            Spacer(Modifier.width(10.dp))
            KxAccentButton(
                text = "更新",
                onClick = onOpen,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
            )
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
    Dialog(onDismissRequest = { if (!state.updateDownloading) onDismiss() }) {
        KxDialogSurface {
            Column(Modifier.padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "アップデート",
                        color = KxText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        modifier = Modifier.weight(1f),
                    )
                    KxGlassIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "閉じる",
                        onClick = onDismiss,
                        enabled = !state.updateDownloading,
                        size = 34.dp,
                        iconSize = 18.dp,
                        tint = KxTextDim,
                        backgroundColor = Color(0x14FFFFFF),
                        borderColor = Color(0x1FFFFFFF),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("新しいビルドが見つかりました。", color = KxText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                InfoLine("配信日時", Updater.formatTimestamp(info.updatedAtMs))
                if (info.sizeBytes > 0) {
                    InfoLine("サイズ", "%.1f MB".format(info.sizeBytes / (1024.0 * 1024.0)))
                }
                InfoLine("現在のバージョン", "v${state.appVersion}")
                Spacer(Modifier.height(14.dp))
                when {
                    state.updateDownloading -> {
                        val p = state.updateProgress ?: 0f
                        LinearProgressIndicator(
                            progress = { p },
                            color = KxAccent,
                            trackColor = Color(0x1FFFFFFF),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "ダウンロード中… ${(p * 100).toInt()}%",
                            color = KxText,
                            fontSize = 12.sp,
                        )
                    }
                    state.updateReady -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).background(KxGreen, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "ダウンロード済みです。インストールしてください。",
                            color = KxText,
                            fontSize = 13.sp,
                        )
                    }
                    else -> Text(
                        "APK をダウンロードしてインストーラーを開きます。端末によっては「提供元不明のアプリ」の許可が必要です。",
                        color = KxTextDim,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = onRecheck,
                        enabled = !state.updateDownloading && !state.updateChecking,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            if (state.updateChecking) "確認中…" else "再確認する",
                            color = if (state.updateDownloading || state.updateChecking) KxTextFaint else KxTextDim,
                            fontSize = 13.sp,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = onDismiss,
                        enabled = !state.updateDownloading,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            "あとで",
                            color = if (state.updateDownloading) KxTextFaint else KxTextDim,
                            fontSize = 13.sp,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    when {
                        state.updateDownloading -> KxAccentButton(
                            text = "ダウンロード中…",
                            onClick = {},
                            enabled = false,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
                        )
                        state.updateReady -> KxAccentButton(
                            text = "インストール",
                            onClick = onInstall,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                        )
                        else -> KxAccentButton(
                            text = "更新する",
                            onClick = onUpdate,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = KxTextDim, fontSize = 12.sp, modifier = Modifier.weight(0.45f))
        Text(
            value,
            color = KxText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.55f),
        )
    }
}

@Composable
fun LogDialog(logs: List<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) listState.scrollToItem(logs.size - 1)
    }
    Dialog(onDismissRequest = onDismiss) {
        KxDialogSurface(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f)) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "ログ",
                        color = KxText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Cam Tether log", logs.joinToString("\n")))
                            Toast.makeText(context, "ログをコピーしました", Toast.LENGTH_SHORT).show()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("コピー", color = KxAccent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.width(2.dp))
                    KxGlassIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "閉じる",
                        onClick = onDismiss,
                        size = 34.dp,
                        iconSize = 18.dp,
                        tint = KxTextDim,
                        backgroundColor = Color(0x14FFFFFF),
                        borderColor = Color(0x1FFFFFFF),
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (logs.isEmpty()) {
                    Text("ログはありません", color = KxTextDim, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF0C0D11))
                            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(16.dp)),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                        ) {
                            items(logs) { line ->
                                Text(
                                    line,
                                    color = Color(0xFFC4C7D0),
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
}
