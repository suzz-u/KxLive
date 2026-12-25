package com.suzzu.kxlive

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

@Composable
fun MonitorScreen(vm: MainViewModel, state: UiState, onShowLogs: () -> Unit) {
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    var hudVisible by rememberSaveable { mutableStateOf(true) }
    var gridOn by rememberSaveable { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    var savedBadge by remember { mutableStateOf(false) }
    var showReturnHint by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var showExposurePanel by remember { mutableStateOf(false) }

    val image = state.image
    val currentImage by rememberUpdatedState(image)
    val busy = state.capturing || state.downloading

    LaunchedEffect(image?.id) {
        zoom = 1f
        offset = Offset.Zero
        if (image != null) {
            savedBadge = true
            delay(2400)
            savedBadge = false
        }
    }

    LaunchedEffect(hudVisible) {
        if (!hudVisible) {
            showReturnHint = true
            delay(2500)
            showReturnHint = false
        } else {
            showReturnHint = false
        }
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

    BackHandler {
        when {
            !hudVisible -> hudVisible = true
            confirmDisconnect -> confirmDisconnect = false
            else -> confirmDisconnect = true
        }
    }

    val transition = rememberInfiniteTransition(label = "statusPulse")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "statusPulseAlpha",
    )

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newZoom = (zoom * zoomChange).coerceIn(1f, 6f)
        zoom = newZoom
        offset = if (newZoom <= 1f) {
            Offset.Zero
        } else {
            clampOffset(
                Offset(offset.x + panChange.x, offset.y + panChange.y),
                currentImage, boxSize, newZoom
            )
        }
    }

    fun zoomTo(newZoom: Float) {
        zoom = newZoom.coerceIn(1f, 6f)
        offset = clampOffset(offset, image, boxSize, zoom)
    }

    val onShutter: () -> Unit = {
        if (!busy) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            vm.capture()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val wide = maxWidth > maxHeight
        Box(Modifier.fillMaxSize().onSizeChanged { boxSize = it }) {

            // ---- 画像レイヤー: タップで HUD 切替、ピンチ/ドラッグでズームとパン ----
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
                Crossfade(targetState = image, animationSpec = tween(220), label = "photo") { frame ->
                    if (frame != null) {
                        Image(
                            bitmap = frame.bitmap.asImageBitmap(),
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
                        EmptyViewfinder(state)
                    }
                }

                if (gridOn) {
                    CompositionGrid(
                        image = image,
                        zoom = zoom,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // ---- 上部 HUD ----
            if (hudVisible) {
                MonitorTopOverlay(
                    state = state,
                    image = image,
                    wide = wide,
                    gridOn = gridOn,
                    savedBadge = savedBadge,
                    pulse = pulse,
                    onToggleGrid = { gridOn = !gridOn },
                    onOpenExposure = { if (state.canEditExposure) showExposurePanel = true },
                    onShowDetails = { if (image != null) showDetails = true },
                    onBatteryInfo = { vm.announceBattery() },
                    onMenu = { menuOpen = true },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            } else {
                if (busy) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .displayCutoutPadding()
                            .padding(top = 12.dp),
                    ) {
                        BusyPill(state)
                    }
                }
                AnimatedVisibility(
                    visible = showReturnHint && !busy,
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(300)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(top = 12.dp),
                ) {
                    Surface(
                        color = Color(0x990E0F11),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, Color(0x22FFFFFF)),
                    ) {
                        Text(
                            "タップで操作バーを表示",
                            color = Color(0xD9FFFFFF),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // ---- 下部 / 右側の操作ドック ----
            if (hudVisible) {
                if (wide) {
                    MonitorRightDock(
                        state = state,
                        busy = busy,
                        image = image,
                        zoom = zoom,
                        onZoomIn = { zoomTo(zoom * 1.25f) },
                        onZoomOut = { zoomTo(zoom / 1.25f) },
                        onZoomReset = { zoom = 1f; offset = Offset.Zero },
                        onShowDetails = { showDetails = true },
                        onCapture = onShutter,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                    WideStatusPill(
                        state = state,
                        busy = busy,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 14.dp, bottom = 12.dp)
                            .navigationBarsPadding()
                            .displayCutoutPadding(),
                    )
                } else {
                    MonitorBottomDock(
                        state = state,
                        busy = busy,
                        image = image,
                        zoom = zoom,
                        onZoomIn = { zoomTo(zoom * 1.25f) },
                        onZoomOut = { zoomTo(zoom / 1.25f) },
                        onZoomReset = { zoom = 1f; offset = Offset.Zero },
                        onShowDetails = { showDetails = true },
                        onCapture = onShutter,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }

            // ---- メニュー ----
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
                    text = { Text("露出設定") },
                    enabled = state.canEditExposure,
                    onClick = {
                        menuOpen = false
                        if (state.canEditExposure) showExposurePanel = true
                    },
                )
                DropdownMenuItem(
                    text = { Text("写真の詳細") },
                    enabled = image != null,
                    onClick = {
                        menuOpen = false
                        if (image != null) showDetails = true
                    },
                )
                DropdownMenuItem(
                    text = { Text(if (gridOn) "グリッドを隠す" else "グリッドを表示") },
                    onClick = {
                        menuOpen = false
                        gridOn = !gridOn
                    },
                )
                DropdownMenuItem(
                    text = { Text("ログを表示") },
                    onClick = {
                        menuOpen = false
                        onShowLogs()
                    },
                )
                DropdownMenuItem(
                    text = { Text(if (state.updateAvailable != null) "アップデートする" else "更新を再確認") },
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
        }
    }

    if (showExposurePanel && state.canEditExposure) {
        ExposureSettingsDialog(state = state, vm = vm, onDismiss = { showExposurePanel = false })
    }

    if (showDetails && image != null) {
        PhotoDetailsDialog(image = image, onDismiss = { showDetails = false })
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            containerColor = KxSurfaceHigh,
            title = { Text("モニターを終了しますか？", color = KxText, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "カメラとの接続を切って接続画面に戻ります。",
                    color = KxTextDim,
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDisconnect = false
                    vm.disconnect()
                }) { Text("切断する", color = KxAccent) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisconnect = false }) { Text("続ける") }
            },
        )
    }
}

@Composable
private fun PhotoDetailsDialog(image: ImageFrame, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = KxSurfaceHigh,
            border = BorderStroke(1.dp, KxCardBorderStrong),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "写真の詳細",
                            color = KxText,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (image.savedName != null) {
                            Text(
                                image.savedName,
                                color = KxTextDim,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "閉じる", tint = KxText)
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (image.details.isEmpty()) {
                    Text("詳細情報はありません", color = KxTextDim, style = MaterialTheme.typography.bodySmall)
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        image.details.forEachIndexed { index, detail ->
                            if (index > 0) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x14FFFFFF)))
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    detail.label,
                                    color = KxTextDim,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(0.38f),
                                )
                                Text(
                                    detail.value,
                                    color = KxText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(0.62f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun clampOffset(offset: Offset, image: ImageFrame?, box: IntSize, zoom: Float): Offset {
    if (image == null || box.width <= 0 || box.height <= 0 || zoom <= 1f) return Offset.Zero
    val fit = minOf(
        box.width.toFloat() / image.width,
        box.height.toFloat() / image.height,
    )
    val dispW = image.width * fit * zoom
    val dispH = image.height * fit * zoom
    val maxX = ((dispW - box.width) / 2f).coerceAtLeast(0f)
    val maxY = ((dispH - box.height) / 2f).coerceAtLeast(0f)
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

private fun statusMessage(state: UiState, busy: Boolean): String = when {
    state.downloading -> "画像を取り込んでいます…"
    state.capturing -> "撮影中…"
    state.image?.savedName != null -> if (state.image.inGallery) "Pictures/KxLive に保存" else "端末に保存"
    state.image == null -> "カメラ本体のシャッターでも自動で取り込みます"
    busy -> "処理中…"
    else -> ""
}

// ---- 空のビューファインダー ----

@Composable
private fun EmptyViewfinder(state: UiState) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF16191F), Color(0xFF030405))))
    ) {
        Canvas(Modifier.fillMaxSize().padding(26.dp)) {
            val c = Color.White.copy(alpha = 0.16f)
            val len = 26.dp.toPx()
            val stroke = 2.dp.toPx()
            // 四隅のファインダーマーク
            drawLine(c, Offset(0f, 0f), Offset(len, 0f), stroke)
            drawLine(c, Offset(0f, 0f), Offset(0f, len), stroke)
            drawLine(c, Offset(size.width, 0f), Offset(size.width - len, 0f), stroke)
            drawLine(c, Offset(size.width, 0f), Offset(size.width, len), stroke)
            drawLine(c, Offset(0f, size.height), Offset(len, size.height), stroke)
            drawLine(c, Offset(0f, size.height), Offset(0f, size.height - len), stroke)
            drawLine(c, Offset(size.width, size.height), Offset(size.width - len, size.height), stroke)
            drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - len), stroke)
        }
        Column(
            Modifier.align(Alignment.Center).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.capturing) {
                CircularProgressIndicator(Modifier.size(34.dp), color = KxAmber, strokeWidth = 3.dp)
                Spacer(Modifier.height(16.dp))
                Text("撮影中…", color = KxText, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "カメラの応答を待っています",
                    color = KxTextDim,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Surface(
                    color = Color(0x1AFFFFFF),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                ) {
                    Text(
                        "READY",
                        color = KxGreen,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 2.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    "シャッターを切ると、ここに大きく表示されます",
                    color = KxText,
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "アプリのボタン、またはカメラ本体のシャッターで撮影",
                    color = KxTextDim,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

// ---- グリッド ----

@Composable
private fun CompositionGrid(image: ImageFrame?, zoom: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 1.dp.toPx()
        val color = Color.White.copy(alpha = 0.24f)
        var l = 0f
        var t = 0f
        var w = size.width
        var h = size.height
        if (image != null && zoom <= 1.01f) {
            // 写真の表示範囲に合わせて三分割線を引く
            val scale = minOf(size.width / image.width, size.height / image.height)
            w = image.width * scale
            h = image.height * scale
            l = (size.width - w) / 2f
            t = (size.height - h) / 2f
        }
        for (i in 1..2) {
            val x = l + w * i / 3f
            val y = t + h * i / 3f
            drawLine(color, Offset(x, t), Offset(x, t + h), stroke)
            drawLine(color, Offset(l, y), Offset(l + w, y), stroke)
        }
        // 中央の十字
        val cx = l + w / 2f
        val cy = t + h / 2f
        val mark = 9.dp.toPx()
        val centerColor = Color.White.copy(alpha = 0.4f)
        drawLine(centerColor, Offset(cx - mark, cy), Offset(cx + mark, cy), stroke)
        drawLine(centerColor, Offset(cx, cy - mark), Offset(cx, cy + mark), stroke)
    }
}

// ---- 上部 HUD ----

@Composable
private fun MonitorTopOverlay(
    state: UiState,
    image: ImageFrame?,
    wide: Boolean,
    gridOn: Boolean,
    savedBadge: Boolean,
    pulse: Float,
    onToggleGrid: () -> Unit,
    onOpenExposure: () -> Unit,
    onShowDetails: () -> Unit,
    onBatteryInfo: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = state.capturing || state.downloading
    val info = state.cameraInfo
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xF5000000), Color(0xA8000000), Color(0x00000000))
                )
            )
            .statusBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (wide) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                CameraIdentity(state, busy, pulse, Modifier.widthIn(max = 170.dp))
                Spacer(Modifier.width(10.dp))
                if (info != null && info.hasExposure) {
                    ExposureBar(info, Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.width(4.dp))
                BatteryBadge(info, onBatteryInfo)
                if (state.canEditExposure) {
                    ExposureSettingsButton(onClick = onOpenExposure)
                }
                PhotoDetailsButton(enabled = image != null, onClick = onShowDetails)
                GridIconButton(gridOn, onToggleGrid)
                MenuButton(onMenu)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                CameraIdentity(state, busy, pulse, Modifier.weight(1f))
                BatteryBadge(info, onBatteryInfo)
                if (state.canEditExposure) {
                    ExposureSettingsButton(onClick = onOpenExposure)
                }
                PhotoDetailsButton(enabled = image != null, onClick = onShowDetails)
                GridIconButton(gridOn, onToggleGrid)
                MenuButton(onMenu)
            }
            if (info != null && info.hasExposure) {
                Spacer(Modifier.height(8.dp))
                ExposureBar(info)
            }
        }

        AnimatedVisibility(visible = busy, enter = fadeIn(tween(150)), exit = fadeOut(tween(200))) {
            Box(Modifier.padding(top = 8.dp)) {
                BusyPill(state)
            }
        }
        AnimatedVisibility(
            visible = savedBadge && !busy,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(300)),
        ) {
            Box(Modifier.padding(top = 8.dp)) {
                SavedBadge(state.image)
            }
        }
    }
}

@Composable
private fun CameraIdentity(
    state: UiState,
    busy: Boolean,
    pulse: Float,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(if (busy) KxAmber.copy(alpha = pulse) else KxGreen)
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(
                state.cameraName ?: "カメラ",
                color = KxText,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (busy) "取り込み中" else "テザー接続中",
                color = KxTextDim,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun BatteryBadge(info: CameraInfo?, onClick: () -> Unit) {
    if (info == null || (info.batteryPercent == null && info.batteryVolt == null)) return
    val low = info.batteryLow
    val tint = if (low) KxAmber else KxText
    Surface(
        color = Color(0x99000000),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, if (low) KxAmber.copy(alpha = 0.5f) else KxCardBorder),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "電池残量の詳細" },
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (low) Icons.Outlined.BatteryAlert else Icons.Outlined.BatteryFull,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                info.batteryPercent?.let { "$it%" } ?: (info.batteryVolt?.let { "%.2fV".format(it) } ?: "—"),
                color = tint,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ExposureSettingsButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .semantics { contentDescription = "露出設定" },
    ) {
        Icon(Icons.Outlined.Tune, contentDescription = null, tint = KxText)
    }
}

@Composable
private fun PhotoDetailsButton(enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(40.dp)
            .semantics { contentDescription = "写真の詳細" },
    ) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = null,
            tint = if (enabled) KxText else Color(0x44FFFFFF),
        )
    }
}

@Composable
private fun ExposureBar(info: CameraInfo, modifier: Modifier = Modifier) {
    Surface(
        color = Color(0xCC111317),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0x2EFFFFFF)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExposureCell("モード", info.exposureModeLabel, tint = Color(0xFFFFB3B6))
            CellDivider()
            ExposureCell("シャッター", info.shutterText)
            CellDivider()
            ExposureCell("絞り", info.apertureText)
            CellDivider()
            ExposureCell("ISO", info.isoText.removePrefix("ISO ").ifEmpty { "—" })
            ExposureSettings.whiteBalanceLabel(info.whiteBalanceMode)?.let { wb ->
                CellDivider()
                ExposureCell("WB", wb)
            }
            if (!info.jpegMode) {
                CellDivider()
                ExposureCell("画質", "RAW", tint = KxAmber)
            }
        }
    }
}

@Composable
private fun ExposureCell(label: String, value: String, tint: Color = Color(0xFFF7F8FA)) {
    Column(Modifier.padding(horizontal = 11.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            color = Color(0x8CFFFFFF),
            fontSize = 9.sp,
            letterSpacing = 0.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            color = tint,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun CellDivider() {
    Box(Modifier.width(1.dp).height(26.dp).background(Color(0x22FFFFFF)))
}

@Composable
private fun GridIconButton(active: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .semantics { contentDescription = if (active) "グリッドを隠す" else "グリッドを表示" },
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (active) Color(0x33FFFFFF) else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(15.dp)) {
                val c = if (active) Color.White else Color.White.copy(alpha = 0.7f)
                val s = 1.dp.toPx()
                drawRect(c, topLeft = Offset.Zero, size = size, style = Stroke(width = s))
                for (i in 1..2) {
                    drawLine(c, Offset(size.width * i / 3f, 0f), Offset(size.width * i / 3f, size.height), s)
                    drawLine(c, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), s)
                }
            }
        }
    }
}

@Composable
private fun MenuButton(onMenu: () -> Unit) {
    IconButton(onClick = onMenu, modifier = Modifier.size(40.dp)) {
        Icon(Icons.Outlined.MoreVert, contentDescription = "メニュー", tint = KxText)
    }
}

@Composable
private fun BusyPill(state: UiState) {
    Surface(
        color = Color(0xE615171B),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, Color(0x33FFFFFF)),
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
                if (state.downloading) "画像を取り込んでいます…" else "撮影中…",
                color = KxText,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun SavedBadge(image: ImageFrame?) {
    Surface(
        color = Color(0xCC10261C),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, KxGreen.copy(alpha = 0.4f)),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).background(KxGreen, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text("保存しました", color = KxGreen, style = MaterialTheme.typography.labelSmall)
            if (image?.savedName != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    image.savedName,
                    color = KxTextDim,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
            }
        }
    }
}

// ---- 操作ドック ----

@Composable
private fun MonitorBottomDock(
    state: UiState,
    busy: Boolean,
    image: ImageFrame?,
    zoom: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomReset: () -> Unit,
    onShowDetails: () -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0x00000000), Color(0xD9000000))))
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (image != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ZoomControl(
                    vertical = false,
                    zoom = zoom,
                    onZoomIn = onZoomIn,
                    onZoomOut = onZoomOut,
                    onZoomReset = onZoomReset,
                )
                Spacer(Modifier.width(8.dp))
                DetailsChip(onClick = onShowDetails)
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("STATUS", color = Color(0x88FFFFFF), fontSize = 9.sp, letterSpacing = 1.sp)
                Spacer(Modifier.height(2.dp))
                Text(
                    statusMessage(state, busy),
                    color = if (busy) KxAmber else KxTextDim,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ShutterButton(busy = busy, onClick = onCapture)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                if (state.captureCount > 0) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "${state.captureCount}",
                            color = KxText,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            "枚",
                            color = KxTextDim,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                }
                image?.let {
                    Text(
                        "%.1f MB".format(it.byteCount / (1024.0 * 1024.0)),
                        color = KxTextDim,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun MonitorRightDock(
    state: UiState,
    busy: Boolean,
    image: ImageFrame?,
    zoom: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomReset: () -> Unit,
    onShowDetails: () -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(end = 16.dp, bottom = 14.dp, top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (image != null) {
            ZoomControl(
                vertical = true,
                zoom = zoom,
                onZoomIn = onZoomIn,
                onZoomOut = onZoomOut,
                onZoomReset = onZoomReset,
            )
            DetailsChip(onClick = onShowDetails)
        }
        ShutterButton(busy = busy, onClick = onCapture, size = 88.dp)
    }
}

@Composable
private fun DetailsChip(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xCC15171B))
            .border(1.dp, KxCardBorder, RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { contentDescription = "写真の詳細" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = KxText, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            "詳細",
            color = KxText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun WideStatusPill(state: UiState, busy: Boolean, modifier: Modifier = Modifier) {
    val msg = statusMessage(state, busy)
    val text = buildString {
        if (state.captureCount > 0) {
            append("撮影 ${state.captureCount} 枚")
            if (msg.isNotEmpty()) append("  ·  ")
        }
        if (msg.isNotEmpty()) append(msg)
        if (isEmpty()) append("テザー接続中")
    }
    Surface(
        color = Color(0x99101216),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, Color(0x22FFFFFF)),
        modifier = modifier,
    ) {
        Text(
            text,
            color = if (busy) KxAmber else KxTextDim,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ZoomControl(
    vertical: Boolean,
    zoom: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color(0xD9111316),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, KxCardBorder),
        modifier = modifier,
    ) {
        if (vertical) {
            Column(
                Modifier.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ZoomButton("＋", "ズームイン", enabled = zoom < 5.9f, onClick = onZoomIn)
                Text(
                    "×%.1f".format(zoom),
                    color = KxText,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(vertical = 1.dp),
                )
                ZoomButton("−", "ズームアウト", enabled = zoom > 1.05f, onClick = onZoomOut)
                if (zoom > 1.01f) {
                    ZoomButton("全体", "全体表示", enabled = true, onClick = onZoomReset)
                } else {
                    Spacer(Modifier.height(6.dp))
                }
            }
        } else {
            Row(
                Modifier.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ZoomButton("−", "ズームアウト", enabled = zoom > 1.05f, onClick = onZoomOut)
                Text(
                    "×%.1f".format(zoom),
                    color = KxText,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                ZoomButton("＋", "ズームイン", enabled = zoom < 5.9f, onClick = onZoomIn)
                if (zoom > 1.01f) {
                    Box(Modifier.width(1.dp).height(20.dp).background(Color(0x22FFFFFF)))
                    Box(
                        Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onZoomReset)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "全体",
                            color = KxText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomButton(label: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (enabled) KxText else Color(0x44FFFFFF),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = if (label.length > 1) 10.sp else 19.sp,
        )
    }
}

@Composable
private fun ShutterButton(
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "シャッター" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFFFDFDFD), Color(0xFFD7DADF))),
                    CircleShape,
                )
        )
        Box(Modifier.size(size - 12.dp).background(Color(0xFF050608), CircleShape))
        Box(
            Modifier
                .size(size - 26.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            if (busy) Color(0xFFFFDD99) else Color(0xFFFF7377),
                            if (busy) KxAmber else KxAccent,
                        )
                    ),
                    CircleShape,
                )
        )
        if (busy) {
            CircularProgressIndicator(
                Modifier.size(size * 0.32f),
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
