package com.suzzu.kxlive

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * 露出モード・シャッタースピード・絞り・ISO・ホワイトバランス・ドライブモードを変更する設定パネル。
 * 選ぶとすぐにカメラへ送り、読み直したステータスで HUD と選択状態を更新する。
 * いまの設定はプリセットとして保存し、あとからタップでまとめて適用できる。
 */
@Composable
fun ExposureSettingsDialog(state: UiState, vm: MainViewModel, onDismiss: () -> Unit) {
    val info = state.cameraInfo ?: return
    val busy = state.exposureApplying || state.capturing || state.downloading
    var actionTarget by remember { mutableStateOf<ExposurePreset?>(null) }
    var deleteTarget by remember { mutableStateOf<ExposurePreset?>(null) }
    var nameDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ExposurePreset?>(null) }
    var presetName by remember { mutableStateOf("") }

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
    val driveSelected = ExposureSettings.driveModes.indexOfFirst { it.value == info.driveMode }
    val wbAdjustSupported = info.whiteBalanceAdjustMg in 0..14 && info.whiteBalanceAdjustBa in 0..14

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
                    SettingSection("プリセット", top = 14.dp) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (state.exposurePresets.isEmpty()) {
                                Text(
                                    "設定を保存して、ここから選んで呼び出せます",
                                    color = KxTextFaint,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            KxTextButton(
                                text = "現在の設定を保存",
                                onClick = {
                                    presetName = ""
                                    renameTarget = null
                                    nameDialog = true
                                },
                                enabled = !busy,
                                color = KxAccent,
                            )
                        }
                        if (state.exposurePresets.isNotEmpty()) {
                            PresetRow(
                                presets = state.exposurePresets,
                                info = info,
                                enabled = !busy,
                                onApply = { vm.applyExposurePreset(it) },
                                onLongPress = { actionTarget = it },
                            )
                            Text(
                                "タップで適用・長押しで操作",
                                color = KxTextFaint,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    SettingSection("露出モード", top = 16.dp) {
                        KxOptionRow(
                            labels = ExposureSettings.exposureModes.map { it.label },
                            selectedIndex = modeSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setExposureMode(ExposureSettings.exposureModes[index]) },
                        )
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    SettingSection("シャッタースピード", top = 16.dp) {
                        KxOptionRow(
                            labels = shutterOptions.map { it.formatShutter() },
                            selectedIndex = shutterSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setShutterSpeed(shutterOptions[index]) },
                        )
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    SettingSection("絞り", top = 16.dp) {
                        KxOptionRow(
                            labels = apertureOptions.map { it.formatAperture() },
                            selectedIndex = apertureSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setApertureValue(apertureOptions[index]) },
                        )
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    SettingSection("ISO", top = 16.dp) {
                        KxOptionRow(
                            labels = isoOptions.map { it.toString() },
                            selectedIndex = isoSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setIsoValue(isoOptions[index]) },
                        )
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    SettingSection("ホワイトバランス", top = 16.dp) {
                        KxOptionRow(
                            labels = ExposureSettings.whiteBalanceModes.map { it.label },
                            selectedIndex = wbSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setWhiteBalance(ExposureSettings.whiteBalanceModes[index]) },
                        )
                        if (wbAdjustSupported) {
                            Text(
                                "色味（グリーン ↔ マゼンタ）",
                                color = KxTextDim,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                            Spacer(Modifier.height(6.dp))
                            KxOptionRow(
                                labels = ExposureSettings.whiteBalanceAdjustMgLabels,
                                selectedIndex = 14 - info.whiteBalanceAdjustMg,
                                enabled = !busy,
                                onSelect = { index ->
                                    vm.setWhiteBalanceAdjustment(14 - index, info.whiteBalanceAdjustBa)
                                },
                            )
                            Text(
                                "色味（ブルー ↔ アンバー）",
                                color = KxTextDim,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                            Spacer(Modifier.height(6.dp))
                            KxOptionRow(
                                labels = ExposureSettings.whiteBalanceAdjustBaLabels,
                                selectedIndex = info.whiteBalanceAdjustBa,
                                enabled = !busy,
                                onSelect = { index ->
                                    vm.setWhiteBalanceAdjustment(info.whiteBalanceAdjustMg, index)
                                },
                            )
                            Row(
                                Modifier.fillMaxWidth().padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "色味をまとめて無調整に戻す",
                                    color = KxTextFaint,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                KxTextButton(
                                    text = "リセット",
                                    onClick = { vm.setWhiteBalanceAdjustment(7, 7) },
                                    enabled = !busy,
                                    color = KxAccent,
                                )
                            }
                        }
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    SettingSection("ドライブモード", top = 16.dp) {
                        KxOptionRow(
                            labels = ExposureSettings.driveModes.map { it.label },
                            selectedIndex = driveSelected,
                            enabled = !busy,
                            onSelect = { index -> vm.setDriveMode(ExposureSettings.driveModes[index]) },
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

    val action = actionTarget
    if (action != null) {
        val actionIndex = state.exposurePresets.indexOfFirst { it.id == action.id }
        Dialog(onDismissRequest = { actionTarget = null }) {
            KxDialogSurface {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                        Text(
                            "プリセット",
                            color = KxTextDim,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            action.displayName,
                            color = KxText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    KxHairline()
                    PresetActionRow("名前を変更") {
                        actionTarget = null
                        presetName = action.name
                        renameTarget = action
                        nameDialog = true
                    }
                    KxHairline()
                    PresetActionRow("現在の設定で上書き") {
                        actionTarget = null
                        vm.overwriteExposurePreset(action.id)
                    }
                    KxHairline()
                    PresetActionRow("複製する") {
                        actionTarget = null
                        vm.duplicateExposurePreset(action.id)
                    }
                    KxHairline()
                    PresetActionRow("左へ移動", enabled = actionIndex > 0) {
                        actionTarget = null
                        vm.moveExposurePreset(action.id, -1)
                    }
                    KxHairline()
                    PresetActionRow(
                        "右へ移動",
                        enabled = actionIndex in 0 until state.exposurePresets.lastIndex,
                    ) {
                        actionTarget = null
                        vm.moveExposurePreset(action.id, 1)
                    }
                    KxHairline()
                    PresetActionRow("削除する", color = KxAmber) {
                        actionTarget = null
                        deleteTarget = action
                    }
                    Spacer(Modifier.height(4.dp))
                    KxTextButton(
                        text = "キャンセル",
                        onClick = { actionTarget = null },
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(end = 12.dp),
                    )
                }
            }
        }
    }

    val target = deleteTarget
    if (target != null) {
        Dialog(onDismissRequest = { deleteTarget = null }) {
            KxDialogSurface {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "プリセットを削除しますか？",
                        color = KxText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        target.displayName,
                        color = KxTextDim,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        KxTextButton(
                            text = "キャンセル",
                            onClick = { deleteTarget = null },
                        )
                        Spacer(Modifier.width(4.dp))
                        KxPrimaryButton(
                            text = "削除する",
                            onClick = {
                                vm.deleteExposurePreset(target.id)
                                deleteTarget = null
                            },
                        )
                    }
                }
            }
        }
    }

    if (nameDialog) {
        val renaming = renameTarget
        Dialog(onDismissRequest = { nameDialog = false }) {
            KxDialogSurface {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        if (renaming != null) "プリセットの名前を変更" else "プリセットの名前",
                        color = KxText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "空のままにすると、設定内容から名前を付けます",
                        color = KxTextDim,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { if (it.length <= 24) presetName = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = {
                            Text("例: 夕景", color = KxTextFaint, fontSize = 14.sp)
                        },
                        textStyle = TextStyle(color = KxText, fontSize = 14.sp),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = KxText,
                            unfocusedTextColor = KxText,
                            cursorColor = KxAccent,
                            focusedBorderColor = KxAccent,
                            unfocusedBorderColor = KxStrokeStrong,
                            focusedContainerColor = KxSurface,
                            unfocusedContainerColor = KxSurface,
                            focusedPlaceholderColor = KxTextFaint,
                            unfocusedPlaceholderColor = KxTextFaint,
                        ),
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        KxTextButton(
                            text = "キャンセル",
                            onClick = { nameDialog = false },
                        )
                        Spacer(Modifier.width(4.dp))
                        KxPrimaryButton(
                            text = if (renaming != null) "変更する" else "保存する",
                            onClick = {
                                if (renaming != null) {
                                    vm.renameExposurePreset(renaming.id, presetName)
                                } else {
                                    vm.saveExposurePreset(presetName)
                                }
                                nameDialog = false
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PresetRow(
    presets: List<ExposurePreset>,
    info: CameraInfo,
    enabled: Boolean,
    onApply: (ExposurePreset) -> Unit,
    onLongPress: (ExposurePreset) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 8.dp),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        items(presets, key = { it.id }) { preset ->
            val selected = preset.matches(info)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        when {
                            selected -> KxAccent
                            enabled -> Color(0xFF222730)
                            else -> Color(0xFF1B1F27)
                        }
                    )
                    .combinedClickable(
                        enabled = enabled,
                        role = Role.Button,
                        onLongClickLabel = "プリセットを操作",
                        onLongClick = { onLongPress(preset) },
                        onClick = { onApply(preset) },
                    )
                    .padding(horizontal = 13.dp, vertical = 9.dp),
            ) {
                Text(
                    preset.displayName,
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
    }
}

@Composable
private fun PresetActionRow(
    label: String,
    color: Color = KxText,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Text(
        label,
        color = if (enabled) color else KxTextFaint,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    )
}

@Composable
private fun SettingSection(title: String, top: Dp, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = top)) {
        KxSectionLabel(title)
        Spacer(Modifier.height(8.dp))
        content()
    }
}
