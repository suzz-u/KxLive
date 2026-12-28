package com.suzzu.kxlive

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/** 接続した PTP カメラのストレージにある写真を一覧し、選んだものを端末に取り込む画面。 */
@Composable
fun CameraImportScreen(vm: MainViewModel, state: UiState, onClose: () -> Unit) {
    var selected by remember { mutableStateOf(setOf<String>()) }
    var wasImporting by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var wasDeleting by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.loadCameraPhotos()
    }

    LaunchedEffect(state.cameraImporting) {
        if (wasImporting && !state.cameraImporting) {
            selected = emptySet()
        }
        wasImporting = state.cameraImporting
    }

    LaunchedEffect(state.cameraPhotosDeleting) {
        if (wasDeleting && !state.cameraPhotosDeleting) {
            confirmDelete = false
        }
        wasDeleting = state.cameraPhotosDeleting
    }

    // 削除や再読み込みで一覧から消えた写真は選択から外す
    LaunchedEffect(state.cameraPhotos) {
        val keys = state.cameraPhotos.map { it.key }.toSet()
        if (selected.any { it !in keys }) {
            selected = selected.intersect(keys)
        }
    }

    BackHandler { onClose() }

    Column(
        Modifier.fillMaxSize().background(KxBlack).systemBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KxIconButton(
                icon = Icons.Outlined.ArrowBack,
                contentDescription = "戻る",
                onClick = onClose,
                size = 40.dp,
                iconSize = 20.dp,
                background = Color.Transparent,
            )
            Spacer(Modifier.width(2.dp))
            Text(
                "カメラ内の写真",
                color = KxText,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${selected.size} 枚選択",
                color = if (selected.isEmpty()) KxTextDim else KxAccent,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                style = KxNumberStyle,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
        KxHairline()
        if (state.cameraPhotosLoaded && state.cameraPhotos.isNotEmpty()) {
            val allSelected = state.cameraPhotos.all { it.key in selected }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KxTextButton(
                    text = if (allSelected) "すべて解除" else "すべて選択",
                    onClick = {
                        selected = if (allSelected) {
                            emptySet()
                        } else {
                            state.cameraPhotos.map { it.key }.toSet()
                        }
                    },
                    enabled = !state.cameraImporting && !state.cameraPhotosDeleting,
                    color = KxAccent,
                )
            }
            KxHairline()
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.cameraPhotosLoading || !state.cameraPhotosLoaded -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        Modifier.size(26.dp),
                        color = KxAccent,
                        strokeWidth = 2.dp,
                    )
                }
                state.cameraPhotos.isEmpty() -> Column(
                    Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(KxAccentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            tint = KxAccentBright,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "カメラ内に写真がありません",
                        color = KxText,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(state.cameraPhotos, key = { _, photo -> photo.key }) { _, photo ->
                        val isSelected = photo.key in selected
                        CameraPhotoThumb(
                            vm = vm,
                            photo = photo,
                            selected = isSelected,
                            enabled = !state.cameraImporting && !state.cameraPhotosDeleting,
                            onClick = {
                                selected = if (isSelected) selected - photo.key else selected + photo.key
                            },
                        )
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth().background(KxBlack)) {
            KxHairline()
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (selected.isNotEmpty()) {
                        KxSecondaryButton(
                            text = "カメラから削除",
                            icon = Icons.Outlined.Delete,
                            onClick = { confirmDelete = true },
                            enabled = !state.cameraImporting && !state.cameraPhotosDeleting,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
                        )
                    }
                    KxPrimaryButton(
                        text = "取り込む（${selected.size}枚）",
                        onClick = {
                            val chosen = state.cameraPhotos.filter { it.key in selected }
                            if (chosen.isNotEmpty()) vm.importCameraPhotos(chosen)
                        },
                        enabled = selected.isNotEmpty() && !state.cameraImporting && !state.cameraPhotosDeleting,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 11.dp),
                    )
                }
                if (state.cameraImporting) {
                    Spacer(Modifier.height(10.dp))
                    val total = state.cameraImportTotal.coerceAtLeast(1)
                    val done = state.cameraImportDone.coerceIn(0, total)
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "取り込み中… $done / $total",
                            color = KxText,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Medium,
                            style = KxNumberStyle,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${done * 100 / total}%",
                            color = KxTextDim,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Medium,
                            style = KxNumberStyle,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { done.toFloat() / total },
                        color = KxAccent,
                        trackColor = Color(0x1FFFFFFF),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        val count = selected.size
        Dialog(onDismissRequest = { if (!state.cameraPhotosDeleting) confirmDelete = false }) {
            KxDialogSurface {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "選んだ写真を削除しますか？",
                        color = KxText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "カメラ内の写真を ${count} 枚削除します。元に戻せません。",
                        color = KxTextDim,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        KxTextButton(
                            text = "キャンセル",
                            onClick = { confirmDelete = false },
                            enabled = !state.cameraPhotosDeleting,
                        )
                        Spacer(Modifier.width(4.dp))
                        KxPrimaryButton(
                            text = if (state.cameraPhotosDeleting) "削除中…" else "削除する",
                            onClick = {
                                val chosen = state.cameraPhotos.filter { it.key in selected }
                                if (chosen.isNotEmpty() && !state.cameraPhotosDeleting) {
                                    vm.deleteCameraPhotos(chosen)
                                }
                            },
                            enabled = !state.cameraPhotosDeleting && count > 0,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPhotoThumb(
    vm: MainViewModel,
    photo: CameraPhoto,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = photo.key) {
        value = vm.loadCameraPhotoThumbnail(photo)
    }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(KxSurface)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) KxAccent else Color(0x14FFFFFF),
                shape = shape,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = photo.name + if (selected) " 選択中" else "" },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = KxTextFaint,
                modifier = Modifier.size(22.dp),
            )
        }
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(KxAccent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = KxAccentInk,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
