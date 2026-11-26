package com.perch.timer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perch.core.ui.NumeralStyle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

private val RowHeight = 56.dp
private const val LOOP_REPEATS = 1000

/** floorMod: always in 0 until [count], also for negative [i]. */
internal fun wrap(i: Int, count: Int): Int = Math.floorMod(i, count)

/**
 * Snapping number wheel, 5 rows visible. Looping wheels are a huge repeated list started in the middle
 * (ponytail: ends are ~500 laps away, nobody scrolls that far).
 */
@Composable
internal fun Wheel(
    count: Int,
    value: Int,
    onValueChange: (Int) -> Unit,
    label: (Int) -> String,
    description: String,
    modifier: Modifier = Modifier,
    loop: Boolean = true,
) {
    val itemCount = if (loop) count * LOOP_REPEATS else count
    val state = rememberLazyListState(initialFirstVisibleItemIndex = if (loop) count * (LOOP_REPEATS / 2) + value else value)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val onChange by rememberUpdatedState(onValueChange)
    val current by rememberUpdatedState(value)
    fun valueAt(i: Int) = if (loop) wrap(i, count) else i

    val center by remember(state) { derivedStateOf { state.centerIndex() } }

    // Scrolling (user or fling) -> report the centred value.
    LaunchedEffect(state) {
        var first = true
        snapshotFlow { state.centerIndex() }.distinctUntilChanged().collect { i ->
            val v = valueAt(i)
            if (!first && v != current) {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                onChange(v)
            }
            first = false
        }
    }

    // External change (preset etc.) -> scroll to the nearest matching row. Skipped mid-gesture.
    LaunchedEffect(value) {
        val c = state.centerIndex()
        if (valueAt(c) == value || state.isScrollInProgress) return@LaunchedEffect
        var delta = value - valueAt(c)
        if (loop) {
            delta = wrap(delta, count)
            if (delta > count / 2) delta -= count
        }
        state.animateScrollToItem(c + delta)
    }

    fun step(d: Int): Boolean {
        val n = if (loop) wrap(current + d, count) else current + d
        if (n !in 0 until count) return false
        onChange(n)
        return true
    }

    Box(
        modifier
            .width(88.dp)
            .height(RowHeight * 5)
            .clearAndSetSemantics {
                contentDescription = description
                stateDescription = label(value)
                customActions = listOf(
                    CustomAccessibilityAction("Increase") { step(1) },
                    CustomAccessibilityAction("Decrease") { step(-1) },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(RowHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface),
        )
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(vertical = RowHeight * 2),
            flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Center),
        ) {
            items(itemCount) { i ->
                val d = abs(i - center)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(RowHeight)
                        .clickable(remember { MutableInteractionSource() }, indication = null, enabled = d != 0) {
                            scope.launch { state.animateScrollToItem(i) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label(valueAt(i)),
                        style = NumeralStyle.copy(fontSize = 44.sp, fontWeight = FontWeight.SemiBold),
                        color = if (d == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.alpha(if (d == 0) 1f else if (d == 1) 0.6f else 0.3f),
                    )
                }
            }
        }
    }
}

/** Index of the row nearest the viewport centre. */
private fun LazyListState.centerIndex(): Int {
    val info = layoutInfo
    val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - mid) }?.index ?: firstVisibleItemIndex
}
