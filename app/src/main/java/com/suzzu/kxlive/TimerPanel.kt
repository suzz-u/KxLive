package com.suzzu.kxlive

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

private val SELF_TIMER_VALUES = listOf(0, 2, 5, 10)
private val SELF_TIMER_LABELS = listOf("オフ", "2秒", "5秒", "10秒")
private val INTERVAL_VALUES = listOf(5, 10, 30, 60, 300)
private val INTERVAL_LABELS = listOf("5秒", "10秒", "30秒", "1分", "5分")
private val COUNT_VALUES = listOf(3, 5, 10, 20, 30, 50)
private val COUNT_LABELS = COUNT_VALUES.map { "${it}枚" }

/** セルフタイマーとインターバル撮影の設定パネル。 */
@Composable
fun TimerSettingsDialog(state: UiState, vm: MainViewModel, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        KxDialogSurface {
            Column(Modifier.padding(20.dp)) {
                KxDialogHeader("タイマー", onDismiss = onDismiss)
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TimerSection("セルフタイマー", top = 14.dp) {
                        KxOptionRow(
                            labels = SELF_TIMER_LABELS,
                            selectedIndex = SELF_TIMER_VALUES.indexOf(state.selfTimerSeconds),
                            enabled = !state.intervalRunning,
                            onSelect = { index -> vm.setSelfTimer(SELF_TIMER_VALUES[index]) },
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "シャッターを押してから撮影するまでの待ち時間です",
                            color = KxTextFaint,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                    KxHairline(Modifier.padding(top = 16.dp))
                    TimerSection("インターバル撮影", top = 16.dp) {
                        if (state.intervalRunning) {
                            val total = state.intervalCount.coerceAtLeast(1)
                            val remaining = state.intervalRemaining.coerceIn(0, total)
                            val done = (total - remaining).coerceIn(0, total)
                            Text(
                                "残り $remaining 枚 / $total 枚",
                                color = KxText,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = KxNumberStyle,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (state.intervalNextIn > 0) "次の撮影まで ${state.intervalNextIn} 秒" else "撮影中…",
                                color = KxTextDim,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                style = KxNumberStyle,
                            )
                            Spacer(Modifier.height(12.dp))
                            LinearProgressIndicator(
                                progress = { done.toFloat() / total },
                                color = KxAccent,
                                trackColor = Color(0x1FFFFFFF),
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                            )
                            Spacer(Modifier.height(16.dp))
                            KxPrimaryButton(
                                text = "停止",
                                onClick = { vm.stopInterval() },
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(vertical = 11.dp),
                            )
                        } else {
                            KxOptionRow(
                                labels = INTERVAL_LABELS,
                                selectedIndex = INTERVAL_VALUES.indexOf(state.intervalSeconds),
                                onSelect = { index -> vm.setIntervalSeconds(INTERVAL_VALUES[index]) },
                            )
                            Spacer(Modifier.height(14.dp))
                            KxSectionLabel("枚数")
                            Spacer(Modifier.height(8.dp))
                            KxOptionRow(
                                labels = COUNT_LABELS,
                                selectedIndex = COUNT_VALUES.indexOf(state.intervalCount),
                                onSelect = { index -> vm.setIntervalCount(COUNT_VALUES[index]) },
                            )
                            Spacer(Modifier.height(16.dp))
                            KxPrimaryButton(
                                text = "インターバル撮影を開始",
                                onClick = { vm.startInterval() },
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(vertical = 11.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "指定した間隔ごとにシャッターを切り、撮った写真を順に取り込みます。",
                                color = KxTextFaint,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun TimerSection(title: String, top: Dp, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = top)) {
        KxSectionLabel(title)
        Spacer(Modifier.height(8.dp))
        content()
    }
}
