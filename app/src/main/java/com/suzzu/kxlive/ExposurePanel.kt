package com.suzzu.kxlive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * 露出モード・シャッタースピード・絞り・ISO・ホワイトバランスを変更する設定パネル。
 * 選ぶとすぐにカメラへ送り、読み直したステータスで HUD と選択状態を更新する。
 */
@Composable
fun ExposureSettingsDialog(state: UiState, vm: MainViewModel, onDismiss: () -> Unit) {
    val info = state.cameraInfo ?: return
    val busy = state.exposureApplying || state.capturing || state.downloading

    val shutterOptions = remember(info.maxShutter, info.shutter) {
        val list = ExposureSettings.shutterSpeeds(info.maxShutter).toMutableList()
        val cur = info.shutter
        if (cur != null && list.none { it.approxEquals(cur) }) {
            list.add(cur)
            list.sortBy { it.value() }
        }
        list
    }
    val shutterSelected = shutterOptions.indexOfFirst { info.shutter?.approxEquals(it) == true }

    val apertureOptions = remember(info.lensMinAperture, info.lensMaxAperture, info.aperture) {
        val list = ExposureSettings.apertureValues(info.lensMinAperture, info.lensMaxAperture).toMutableList()
        val cur = info.aperture
        if (cur != null && list.none { it.approxEquals(cur) }) {
            list.add(cur)
            list.sortBy { it.value() }
        }
        list
    }
    val apertureSelected = apertureOptions.indexOfFirst { info.aperture?.approxEquals(it) == true }

    val isoOptions = remember(info.isoValue) {
        val list = ExposureSettings.isoValues.toMutableList()
        if (info.isoValue > 0 && info.isoValue !in list) {
            list.add(info.isoValue)
            list.sort()
        }
        list
    }
    val isoSelected = isoOptions.indexOf(info.isoValue)

    val modeSelected = ExposureSettings.exposureModes.indexOfFirst { it.gui == info.exposureMode }
    val wbSelected = ExposureSettings.whiteBalanceModes.indexOfFirst { it.mode == info.whiteBalanceMode }

    Dialog(onDismissRequest = onDismiss) {
        KxDialogSurface {
            Column(Modifier.padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "露出設定",
                        color = KxText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.exposureApplying) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 1.5.dp, color = KxTextDim)
                        Spacer(Modifier.width(10.dp))
                    }
                    KxGlassIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "閉じる",
                        onClick = onDismiss,
                        enabled = !state.exposureApplying,
                        size = 34.dp,
                        iconSize = 18.dp,
                        tint = KxTextDim,
                        backgroundColor = Color(0x14FFFFFF),
                        borderColor = Color(0x1FFFFFFF),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SettingSection("露出モード") {
                        OptionRow(
                            labels = ExposureSettings.exposureModes.map { it.label },
                            selectedIndex = modeSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setExposureMode(ExposureSettings.exposureModes[index]) },
                        )
                    }
                    SettingSection("シャッタースピード") {
                        OptionRow(
                            labels = shutterOptions.map { it.formatShutter() },
                            selectedIndex = shutterSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setShutterSpeed(shutterOptions[index]) },
                        )
                    }
                    SettingSection("絞り") {
                        OptionRow(
                            labels = apertureOptions.map { it.formatAperture() },
                            selectedIndex = apertureSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setApertureValue(apertureOptions[index]) },
                        )
                    }
                    SettingSection("ISO") {
                        OptionRow(
                            labels = isoOptions.map { it.toString() },
                            selectedIndex = isoSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setIsoValue(isoOptions[index]) },
                        )
                    }
                    SettingSection("ホワイトバランス") {
                        OptionRow(
                            labels = ExposureSettings.whiteBalanceModes.map { it.label },
                            selectedIndex = wbSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setWhiteBalance(ExposureSettings.whiteBalanceModes[index]) },
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        "カメラ本体の設定が優先される場合があります",
                        color = KxTextFaint,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 18.dp)) {
        Text(
            title,
            color = KxTextDim,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp,
        )
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun OptionRow(
    labels: List<String>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex, labels.size) {
        if (selectedIndex in labels.indices) {
            listState.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0))
        }
    }
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 8.dp),
    ) {
        itemsIndexed(labels) { index, label ->
            SettingChip(
                label = label,
                selected = index == selectedIndex,
                enabled = enabled,
                onClick = { onSelect(index) },
            )
        }
    }
}

@Composable
private fun SettingChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    val background: Brush = when {
        selected -> Brush.verticalGradient(listOf(Color(0xFFFF6F64), Color(0xFFE33B33)))
        enabled -> SolidColor(Color(0xFF23252E))
        else -> SolidColor(Color(0xFF1A1B21))
    }
    Box(
        modifier = Modifier
            .clip(shape)
            .background(background)
            .clickable(enabled = enabled && !selected, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = when {
                selected -> Color.White
                enabled -> Color(0xFFE9EAF0)
                else -> KxTextFaint
            },
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}
