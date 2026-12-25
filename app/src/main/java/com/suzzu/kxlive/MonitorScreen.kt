package com.suzzu.kxlive

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

@Composable
fun MonitorScreen(vm: MainViewModel, state: UiState, onShowLogs: () -> Unit) {
    val view = LocalView.current
    var hudVisible by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var menuOpen by remember { mutableStateOf(false) }

    val image = state.image
    val currentImage by rememberUpdatedState(image)
    LaunchedEffect(image?.id) {
        zoom = 1f
        offset = Offset.Zero
    }

    // モニター中はシステムバーを隠して画面いっぱいに使う。画面も消灯しない。
    DisposableEffect(Unit) {
        val activity = view.context.findActivity()
        val window = activity?.window
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        if (window != null && controller != null) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (window != null && controller != null) {
                controller.show(WindowInsetsCompat.Type.systemBars())
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    BackHandler { vm.disconnect() }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newZoom = (zoom * zoomChange).coerceIn(1f, 6f)
        zoom = newZoom
        if (newZoom <= 1f) {
            offset = Offset.Zero
        } else {
            val img = currentImage
            var maxX = 0f
            var maxY = 0f
            if (img != null && boxSize.width > 0 && boxSize.height > 0) {
                val fit = minOf(
                    boxSize.width.toFloat() / img.width,
                    boxSize.height.toFloat() / img.height,
                )
                val dispW = img.width * fit * newZoom
                val dispH = img.height * fit * newZoom
                maxX = ((dispW - boxSize.width) / 2f).coerceAtLeast(0f)
                maxY = ((dispH - boxSize.height) / 2f).coerceAtLeast(0f)
            }
            offset = Offset(
                (offset.x + panChange.x).coerceIn(-maxX, maxX),
                (offset.y + panChange.y).coerceIn(-maxY, maxY),
            )
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { boxSize = it }) {
        // 画像レイヤー: タップで HUD 切替、ピンチ/ドラッグでズームとパン
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { hudVisible = !hudVisible },
                        onDoubleTap = {
                            if (zoom > 1f) {
                                zoom = 1f
                                offset = Offset.Zero
                            } else {
                                zoom = 2.5f
                                offset = Offset.Zero
                            }
                        },
                    )
                }
                .transformable(transformState),
        ) {
            if (image != null) {
                Image(
                    bitmap = image.bitmap.asImageBitmap(),
                    contentDescription = "撮影した写真",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            } else {
                EmptyMonitorPlaceholder(state)
            }

            if (zoom > 1.01f) {
                Surface(
                    color = Color(0xAA0E0F11),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
                ) {
                    Text(
                        "×%.1f".format(zoom),
                        color = KxText,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }

        if (hudVisible) {
            MonitorTopHud(
                state = state,
                onMenu = { menuOpen = true },
                modifier = Modifier.align(Alignment.TopCenter),
            )
            MonitorBottomHud(
                state = state,
                onCapture = vm::capture,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            modifier = Modifier
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(top = 48.dp, end = 8.dp)
                .align(Alignment.TopEnd),
        ) {
            DropdownMenuItem(
                text = { Text("ログを表示") },
                onClick = {
                    menuOpen = false
                    onShowLogs()
                },
            )
            DropdownMenuItem(
                text = { Text(if (state.updateAvailable != null) "アップデートする" else "アップデートを確認") },
                onClick = {
                    menuOpen = false
                    if (state.updateAvailable != null) vm.openUpdateDialog() else vm.checkForUpdate(true)
                },
            )
            DropdownMenuItem(
                text = { Text("切断する") },
                onClick = {
                    menuOpen = false
                    vm.disconnect()
                },
            )
        }

        if (state.downloading) {
            Surface(
                color = Color(0xCC1E2025),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(top = 110.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = KxAmber,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "画像を取り込んでいます…",
                        color = KxText,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyMonitorPlaceholder(state: UiState) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Outlined.PhotoCamera,
            contentDescription = null,
            tint = Color(0xFF3A3D44),
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            if (state.capturing) "撮影中…" else "シャッターを切ると、ここに大きく表示されます",
            color = KxTextDim,
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "カメラ本体のシャッターでも自動で取り込みます",
            color = Color(0xFF6B7078),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun MonitorTopHud(state: UiState, onMenu: () -> Unit, modifier: Modifier = Modifier) {
    Surface(color = Color(0xCC0E0F11), modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(KxGreen, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(
                    state.cameraName ?: "PENTAX K-x",
                    color = KxText,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.weight(1f))
                val info = state.cameraInfo
                if (info?.batteryVolt != null) {
                    Icon(
                        if (info.batteryLow) Icons.Outlined.BatteryAlert else Icons.Outlined.BatteryFull,
                        contentDescription = "電池",
                        tint = if (info.batteryLow) KxAmber else KxTextDim,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "%.2fV".format(info.batteryVolt),
                        color = if (info.batteryLow) KxAmber else KxTextDim,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.width(2.dp))
                }
                IconButton(onClick = onMenu, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "メニュー", tint = KxText)
                }
            }
            val info = state.cameraInfo
            if (info != null) {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    ExposureChip(info.exposureModeLabel, accent = true)
                    ExposureChip(info.shutterText)
                    ExposureChip(info.apertureText)
                    ExposureChip(info.isoText)
                    if (!info.jpegMode) ExposureChip("RAW設定", warn = true)
                }
            }
        }
    }
}

@Composable
private fun ExposureChip(text: String, accent: Boolean = false, warn: Boolean = false) {
    val bg = when {
        warn -> Color(0x33FFC857)
        accent -> Color(0xFF3A1518)
        else -> Color(0xFF262A31)
    }
    val fg = when {
        warn -> KxAmber
        accent -> Color(0xFFFFB3B6)
        else -> Color.White
    }
    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
        Text(
            text,
            color = fg,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun MonitorBottomHud(state: UiState, onCapture: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0x00000000), Color(0xCC000000))))
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(
                    "カメラ本体のシャッターでも",
                    color = KxTextDim,
                    style = MaterialTheme.typography.labelSmall,
                )
                Text(
                    "自動で取り込みます",
                    color = KxTextDim,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            ShutterButton(
                capturing = state.capturing || state.downloading,
                onClick = onCapture,
            )
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                if (state.captureCount > 0) {
                    Text(
                        "${state.captureCount} 枚",
                        color = KxText,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                val img = state.image
                if (img?.savedName != null) {
                    Text(
                        if (img.inGallery) "Pictures/KxLive に保存" else "端末に保存",
                        color = KxTextDim,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (state.capturing && !state.downloading) {
                    Text(
                        "撮影中…",
                        color = KxAmber,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShutterButton(capturing: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(86.dp)
            .clip(CircleShape)
            .background(if (capturing) Color(0xFF3A3D44) else Color.White)
            .clickable(enabled = !capturing, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(if (capturing) KxAmber else KxAccent),
        )
        if (capturing) {
            CircularProgressIndicator(
                Modifier.size(30.dp),
                color = Color.White,
                strokeWidth = 3.dp,
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
