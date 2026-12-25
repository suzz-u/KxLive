package com.suzzu.kxlive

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
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = KxSurfaceHigh,
            border = BorderStroke(1.dp, KxCardBorderStrong),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x1FFFFFFF)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.Tune,
                            contentDescription = null,
                            tint = KxAccent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "露出設定",
                            color = KxText,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            if (state.exposureApplying) "カメラに反映しています…" else "変更するとすぐにカメラへ反映します",
                            color = KxTextDim,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (state.exposureApplying) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = KxAmber)
                        Spacer(Modifier.width(10.dp))
                    }
                    IconButton(onClick = onDismiss, enabled = !state.exposureApplying) {
                        Icon(Icons.Default.Close, contentDescription = "閉じる", tint = KxText)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SettingSection("露出モード", info.exposureModeLabel) {
                        OptionRow(
                            labels = ExposureSettings.exposureModes.map { it.label },
                            selectedIndex = modeSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setExposureMode(ExposureSettings.exposureModes[index]) },
                        )
                    }
                    SettingSection("シャッタースピード", info.shutterText) {
                        OptionRow(
                            labels = shutterOptions.map { it.formatShutter() },
                            selectedIndex = shutterSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setShutterSpeed(shutterOptions[index]) },
                        )
                    }
                    SettingSection("絞り", info.apertureText) {
                        OptionRow(
                            labels = apertureOptions.map { it.formatAperture() },
                            selectedIndex = apertureSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setApertureValue(apertureOptions[index]) },
                        )
                    }
                    SettingSection("ISO", if (info.isoValue > 0) "ISO ${info.isoValue}" else "—") {
                        OptionRow(
                            labels = isoOptions.map { it.toString() },
                            selectedIndex = isoSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setIsoValue(isoOptions[index]) },
                        )
                    }
                    SettingSection(
                        "ホワイトバランス",
                        ExposureSettings.whiteBalanceLabel(info.whiteBalanceMode),
                    ) {
                        OptionRow(
                            labels = ExposureSettings.whiteBalanceModes.map { it.label },
                            selectedIndex = wbSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setWhiteBalance(ExposureSettings.whiteBalanceModes[index]) },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "カメラ本体のモードダイヤルや自動設定が優先される場合があります。変更後はステータスを読み直して表示を更新します。",
                        color = KxTextDim,
                        style = MaterialTheme.typography.labelSmall,
                        lineHeight = 16.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingSection(title: String, current: String?, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                color = KxTextDim,
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 0.5.sp,
                modifier = Modifier.weight(1f),
            )
            if (!current.isNullOrBlank()) {
                Text(
                    current,
                    color = KxText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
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
        contentPadding = PaddingValues(horizontal = 1.dp),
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
    val background = when {
        selected -> KxAccent
        enabled -> Color(0x14FFFFFF)
        else -> Color(0x0AFFFFFF)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .border(1.dp, if (selected) KxAccent else KxCardBorder, RoundedCornerShape(50))
            .clickable(enabled = enabled && !selected, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Color.White else if (enabled) KxText else KxText.copy(alpha = 0.45f),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}
