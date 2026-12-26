package com.suzzu.kxlive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

@Composable
fun KxApp(state: UiState, viewModel: MainViewModel) {
    var showLogs by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(state.connected) {
        if (!state.connected) showImport = false
    }

    Box(Modifier.fillMaxSize().background(KxBlack)) {
        if (showHistory) {
            HistoryScreen(onClose = { showHistory = false })
        } else if (showSettings) {
            DisplaySettingsScreen(state = state, vm = viewModel, onClose = { showSettings = false })
        } else if (showImport && state.connected) {
            CameraImportScreen(vm = viewModel, state = state, onClose = { showImport = false })
        } else if (state.connected) {
            MonitorScreen(
                vm = viewModel,
                state = state,
                onShowLogs = { showLogs = true },
                onShowHistory = { showHistory = true },
                onShowImport = { showImport = true },
                onShowSettings = { showSettings = true },
            )
        } else {
            ConnectScreen(
                vm = viewModel,
                state = state,
                onShowLogs = { showLogs = true },
                onShowHistory = { showHistory = true },
            )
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
    Box(
        modifier
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1E232C))
            .border(1.dp, KxStroke, RoundedCornerShape(16.dp)),
    ) {
        Row(
            Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                notice,
                color = KxText,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1f),
            )
            KxIconButton(
                icon = Icons.Default.Close,
                contentDescription = "閉じる",
                onClick = onDismiss,
                size = 30.dp,
                iconSize = 14.dp,
                tint = KxTextDim,
                background = Color.Transparent,
            )
        }
    }
}

@Composable
fun ConnectScreen(
    vm: MainViewModel,
    state: UiState,
    onShowLogs: () -> Unit,
    onShowHistory: () -> Unit,
) {
    var showHelp by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(KxBlack)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(14.dp))

            // トップバー
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(KxAccent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.PhotoCamera,
                        contentDescription = null,
                        tint = KxAccentInk,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "Cam Tether",
                    color = KxText,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp,
                )
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x12FFFFFF))
                        .clickable(enabled = !state.updateChecking, role = Role.Button) { vm.checkForUpdate(true) }
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.updateChecking) {
                        CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 1.5.dp, color = KxTextDim)
                    } else {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = KxTextDim,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (state.updateChecking) "確認中…" else "更新を確認",
                        color = KxTextDim,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            if (state.updateAvailable != null) {
                Spacer(Modifier.height(16.dp))
                UpdateBanner(onOpen = vm::openUpdateDialog)
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val viewportHeight = maxHeight
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = viewportHeight).padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
            // ヒーロー
            Text(
                "カメラの写真を、\nすぐ大きく。",
                color = KxText,
                fontSize = 27.sp,
                lineHeight = 35.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "シャッターを切った直後の一枚を、この画面に表示します。",
                color = KxTextDim,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(28.dp))

            // カメラ
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KxSectionLabel("カメラ", Modifier.weight(1f))
                if (!state.connecting && !state.permissionPending) {
                    KxIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "デバイスを再確認",
                        onClick = { vm.rescanDevices() },
                        size = 30.dp,
                        iconSize = 15.dp,
                        tint = KxTextDim,
                        background = Color(0x12FFFFFF),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (state.connecting || state.permissionPending) {
                ConnectingCard(state)
            } else {
                val tether = state.candidates.filter { it.canTether }
                if (tether.isNotEmpty()) {
                    tether.forEachIndexed { index, c ->
                        if (index > 0) Spacer(Modifier.height(10.dp))
                        DeviceCard(c, onConnect = { vm.connectTo(c.device) })
                    }
                } else {
                    EmptyDeviceCard()
                }
                if (state.candidates.any { it.needsMscForPentax }) {
                    Spacer(Modifier.height(10.dp))
                    PtpWarningCard()
                }
            }

                    }
                }
            }

            KxHairline()
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "v${state.appVersion}",
                    color = KxTextFaint,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.weight(1f))
                KxTextButton("撮影履歴", onClick = onShowHistory)
                Box(Modifier.size(3.dp).background(Color(0x3DFFFFFF), CircleShape))
                KxTextButton("接続のしかた", onClick = { showHelp = true })
                Box(Modifier.size(3.dp).background(Color(0x3DFFFFFF), CircleShape))
                KxTextButton("ログ", onClick = onShowLogs)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (showHelp) {
        ConnectHelpDialog(onDismiss = { showHelp = false })
    }
}

@Composable
private fun ConnectingCard(state: UiState) {
    KxCard {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), color = KxAccent, strokeWidth = 2.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    if (state.permissionPending) "USB アクセスを許可してください" else "カメラを準備しています…",
                    color = KxText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "カメラの電源が入っていることを確認してください",
                    color = KxTextDim,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
    }
}

@Composable
private fun DeviceCard(c: UsbCandidate, onConnect: () -> Unit) {
    KxCard {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(KxAccentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Usb,
                    contentDescription = null,
                    tint = KxAccentBright,
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    c.label,
                    color = KxText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(c.detail, color = KxTextDim, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Spacer(Modifier.width(8.dp))
            KxPrimaryButton(
                text = "接続",
                onClick = onConnect,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun EmptyDeviceCard() {
    KxCard {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(KxAccentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Usb,
                    contentDescription = null,
                    tint = KxAccentBright,
                    modifier = Modifier.size(23.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "カメラを接続してください",
                color = KxText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "USB ケーブルでつなぐと、ここに表示されます",
                color = KxTextDim,
                fontSize = 12.sp,
                lineHeight = 18.sp,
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
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x1FFFB86B))
            .border(1.dp, Color(0x33FFB86B), RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(KxAmber, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(
                    "PTP モードで接続されています",
                    color = KxAmber,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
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
            Column(Modifier.padding(20.dp)) {
                KxDialogHeader("接続のしかた", onDismiss = onDismiss)
                Spacer(Modifier.height(14.dp))
                StepRow("1", "カメラの USB 接続を「PC接続」または「PTP」に（PENTAX は「MSC」）")
                StepRow("2", "USB ケーブルを USB OTG アダプター経由でこの端末に接続し、電源を ON にする")
                StepRow("3", "表示されたカメラの「接続」を押して USB アクセスを許可する")
                Spacer(Modifier.height(14.dp))
                KxHairline()
                Spacer(Modifier.height(14.dp))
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
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(KxAccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Text(num, color = KxAccentBright, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            color = KxText.copy(alpha = 0.92f),
            fontSize = 13.sp,
            lineHeight = 20.sp,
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
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0x263DDC84)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Refresh,
                    contentDescription = null,
                    tint = KxGreen,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "新しいビルドがあります",
                    color = KxText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "GitHub Releases から更新できます",
                    color = KxTextDim,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
            Spacer(Modifier.width(8.dp))
            KxPrimaryButton(
                text = "更新",
                onClick = onOpen,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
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
            Column(Modifier.padding(20.dp)) {
                KxDialogHeader(
                    title = "アップデート",
                    onDismiss = onDismiss,
                    closeEnabled = !state.updateDownloading,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "新しいビルドが見つかりました。",
                    color = KxText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
                Spacer(Modifier.height(10.dp))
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
                            lineHeight = 17.sp,
                        )
                    }
                    state.updateReady -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).background(KxGreen, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "ダウンロード済みです。インストールしてください。",
                            color = KxText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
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
                    KxTextButton(
                        text = if (state.updateChecking) "確認中…" else "再確認する",
                        onClick = onRecheck,
                        enabled = !state.updateDownloading && !state.updateChecking,
                        modifier = Modifier.padding(start = 0.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    KxTextButton(
                        text = "あとで",
                        onClick = onDismiss,
                        enabled = !state.updateDownloading,
                    )
                    Spacer(Modifier.width(4.dp))
                    when {
                        state.updateDownloading -> KxPrimaryButton(
                            text = "ダウンロード中…",
                            onClick = {},
                            enabled = false,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        )
                        state.updateReady -> KxPrimaryButton(
                            text = "インストール",
                            onClick = onInstall,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        )
                        else -> KxPrimaryButton(
                            text = "更新する",
                            onClick = onUpdate,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label,
            color = KxTextDim,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.weight(0.45f),
        )
        Text(
            value,
            color = KxText,
            fontSize = 12.sp,
            lineHeight = 17.sp,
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
                KxDialogHeader(
                    title = "ログ",
                    onDismiss = onDismiss,
                    trailing = {
                        KxTextButton(
                            text = "コピー",
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Cam Tether log", logs.joinToString("\n")))
                                Toast.makeText(context, "ログをコピーしました", Toast.LENGTH_SHORT).show()
                            },
                            color = KxAccent,
                        )
                    },
                )
                Spacer(Modifier.height(12.dp))
                if (logs.isEmpty()) {
                    Text(
                        "ログはありません",
                        color = KxTextDim,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(4.dp),
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0C0E13))
                            .border(1.dp, KxStroke, RoundedCornerShape(14.dp)),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                        ) {
                            items(logs) { line ->
                                Text(
                                    line,
                                    color = Color(0xFFBFC5CF),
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
