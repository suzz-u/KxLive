package com.suzzu.kxlive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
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

    Dialog(onDismissRequest = { if (!state.exposureApplying) onDismiss() }) {
        KxDialogSurface {
            Column(Modifier.padding(20.dp)) {
                KxDialogHeader(
                    title = "露出設定",
                    onDismiss = onDismiss,
                    closeEnabled = !state.exposureApplying,
                    trailing = {
                        if (state.exposureApplying) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 1.5.dp, color = KxTextDim)
                        }
                    },
                )
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SettingSection("露出モード", top = 14.dp) {
                        OptionRow(
                            labels = ExposureSettings.exposureModes.map { it.label },
                            selectedIndex = modeSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setExposureMode(ExposureSettings.exposureModes[index]) },
                        )
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    SettingSection("シャッタースピード", top = 16.dp) {
                        OptionRow(
                            labels = shutterOptions.map { it.formatShutter() },
                            selectedIndex = shutterSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setShutterSpeed(shutterOptions[index]) },
                        )
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    SettingSection("絞り", top = 16.dp) {
                        OptionRow(
                            labels = apertureOptions.map { it.formatAperture() },
                            selectedIndex = apertureSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setApertureValue(apertureOptions[index]) },
                        )
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    SettingSection("ISO", top = 16.dp) {
                        OptionRow(
                            labels = isoOptions.map { it.toString() },
                            selectedIndex = isoSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setIsoValue(isoOptions[index]) },
                        )
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    SettingSection("ホワイトバランス", top = 16.dp) {
                        OptionRow(
                            labels = ExposureSettings.whiteBalanceModes.map { it.label },
                            selectedIndex = wbSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setWhiteBalance(ExposureSettings.whiteBalanceModes[index]) },
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        "カメラ本体の設定が優先される場合があります",
                        color = KxTextFaint,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingSection(title: String, top: Dp, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = top)) {
        KxSectionLabel(title)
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
    val shape = RoundedCornerShape(10.dp)
    val background = when {
        selected -> KxAccent
        enabled -> Color(0xFF222730)
        else -> Color(0xFF1B1F27)
    }
    Box(
        modifier = Modifier
            .clip(shape)
            .background(background)
            .clickable(enabled = enabled && !selected, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = when {
                selected -> KxAccentInk
                enabled -> Color(0xFFDEE3EA)
                else -> KxTextFaint
            },
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}
