package com.suzzu.kxlive

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** モニター表示の設定をまとめた画面。 */
@Composable
fun DisplaySettingsScreen(state: UiState, vm: MainViewModel, onClose: () -> Unit) {
    val settings = state.settings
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
                "表示設定",
                color = KxText,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
            )
        }
        KxHairline()

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            KxSectionLabel("表示")
            Spacer(Modifier.height(8.dp))
            SettingSurface {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "画面の明るさ",
                            color = KxText,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${(settings.brightness * 100).roundToInt()}%",
                            color = KxTextDim,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Medium,
                            style = KxNumberStyle,
                        )
                    }
                    Slider(
                        value = settings.brightness,
                        onValueChange = { v ->
                            vm.updateSettings { it.copy(brightness = v.coerceIn(0.05f, 1f)) }
                        },
                        valueRange = 0.05f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = KxAccent,
                            activeTrackColor = KxAccent,
                            inactiveTrackColor = Color(0x1FFFFFFF),
                        ),
                    )
                    KxHairline()
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "画面を常時点灯",
                                color = KxText,
                                fontSize = 14.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "モニター中に画面を消灯しません",
                                color = KxTextDim,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        KxSwitch(
                            checked = settings.keepScreenOn,
                            onCheckedChange = { v -> vm.updateSettings { it.copy(keepScreenOn = v) } },
                        )
                    }
                    KxHairline()
                    ToggleRow(
                        title = "ヒストグラムを表示",
                        desc = "モニター画面を開いたときから明るさの分布を表示します",
                        checked = settings.showHistogram,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(showHistogram = v) } },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            KxSectionLabel("グリッド")
            Spacer(Modifier.height(8.dp))
            SettingSurface {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(
                        "グリッドの種類",
                        color = KxText,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "撮影画面に表示する構図ガイド",
                        color = KxTextDim,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    KxOptionRow(
                        labels = GridMode.values().map { it.label },
                        selectedIndex = settings.gridMode.ordinal,
                        onSelect = { index ->
                            vm.updateSettings { it.copy(gridMode = GridMode.values()[index]) }
                        },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            KxSectionLabel("スライドショー")
            Spacer(Modifier.height(8.dp))
            SettingSurface {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    Column(Modifier.padding(top = 8.dp)) {
                        Text(
                            "スライドショーの間隔",
                            color = KxText,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "撮影履歴の全画面表示で次の写真に進むまでの時間",
                            color = KxTextDim,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        KxOptionRow(
                            labels = SLIDESHOW_SECONDS.map { "${it}秒" },
                            selectedIndex = SLIDESHOW_SECONDS.indexOf(settings.slideshowSeconds),
                            onSelect = { index ->
                                vm.updateSettings { it.copy(slideshowSeconds = SLIDESHOW_SECONDS[index]) }
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    KxHairline()
                    ToggleRow(
                        title = "スライドショーを繰り返す",
                        desc = "最後の写真まで行ったら最初に戻って続けます",
                        checked = settings.slideshowRepeat,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(slideshowRepeat = v) } },
                    )
                    KxHairline()
                    ToggleRow(
                        title = "シャッフルで再生する",
                        desc = "ランダムな順に次の写真へ進みます",
                        checked = settings.slideshowShuffle,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(slideshowShuffle = v) } },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            KxSectionLabel("サウンド")
            Spacer(Modifier.height(8.dp))
            SettingSurface {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    ToggleRow(
                        title = "シャッター音",
                        desc = "シャッターとタイマーの合図に音を鳴らします",
                        checked = settings.shutterSound,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(shutterSound = v) } },
                    )
                    KxHairline()
                    ToggleRow(
                        title = "バイブ",
                        desc = "シャッターとタイマーの合図で振動します",
                        checked = settings.vibration,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(vibration = v) } },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            KxSectionLabel("接続")
            Spacer(Modifier.height(8.dp))
            SettingSurface {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    ToggleRow(
                        title = "自動で接続",
                        desc = "最後に使ったカメラに、起動時や USB 接続時に自動でつなぎます",
                        checked = settings.autoConnect,
                        onCheckedChange = { v -> vm.updateSettings { it.copy(autoConnect = v) } },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingSurface(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(KxSurface)
            .border(1.dp, Color(0x0FFFFFFF), shape),
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun ToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = KxText,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                desc,
                color = KxTextDim,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        KxSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun KxSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = KxAccentInk,
            checkedTrackColor = KxAccent,
            checkedBorderColor = KxAccent,
            uncheckedThumbColor = KxTextDim,
            uncheckedTrackColor = Color(0xFF1C2028),
            uncheckedBorderColor = KxStrokeStrong,
        ),
    )
}
