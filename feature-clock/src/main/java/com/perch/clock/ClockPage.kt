package com.perch.clock

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.core.ui.NumeralStyle
import com.perch.core.ui.PageScaffold
import java.time.format.DateTimeFormatter
import java.text.NumberFormat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import com.perch.core.time.rememberIs24Hour
import com.perch.core.time.rememberTimeFormatter
import java.time.format.TextStyle
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity

/** StandBy-style clock: huge condensed digits left, day/date and next alarm in a column on the right. */
@Composable
fun ClockPage(onOpenSettings: () -> Unit = {}, vm: ClockViewModel = hiltViewModel()) {
    val now by vm.now.collectAsStateWithLifecycle()
    val alarm by vm.nextAlarm.collectAsStateWithLifecycle()
    val accent = MaterialTheme.colorScheme.primary
    val text = MaterialTheme.colorScheme.onBackground
    val locale = LocalConfiguration.current.locales[0]
    val is24 = rememberIs24Hour()
    val timeFmt = rememberTimeFormatter()
    val nf = NumberFormat.getInstance(locale).apply { isGroupingUsed = false }
    // Grows with the font scale so the day/date does not clip; capped so the clock keeps its room.
    val columnWidth = (220f * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)).dp
    PageScaffold(showCornerClock = false) {
        Row(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            BigTime(now.format(timeFmt), if (is24) null else DateTimeFormatter.ofPattern("a", locale).format(now), accent, Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(columnWidth).fillMaxHeight().padding(vertical = 16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                val label = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = accent)) {
                            append(now.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).uppercase(locale).trimEnd('.'))
                        }
                        append(" ")
                        withStyle(SpanStyle(color = text)) { append(nf.format(now.dayOfMonth)) }
                    },
                    style = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                // Visible settings entry on the first screen, so nobody has to discover the long-press.
                Icon(
                    painterResource(com.perch.core.R.drawable.ic_settings),
                    contentDescription = stringResource(R.string.settings),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onOpenSettings).padding(10.dp).size(28.dp),
                )
                }
                val a = alarm
                if (a != null) {
                    val left = timeLeft(a.time, now)
                    val leftText = when {
                        left.days > 0 -> stringResource(R.string.in_d_h, nf.format(left.days), nf.format(left.hours))
                        left.hours > 0 -> stringResource(R.string.in_h_min, nf.format(left.hours), nf.format(left.minutes))
                        else -> stringResource(R.string.in_min, nf.format(left.minutes))
                    }
                    val at = a.time.format(timeFmt)
                    // From 24 h out, name the day so "in 4 d 12 h" is unambiguous.
                    val whenText = if (left.days > 0) a.time.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).trimEnd('.') + " " + at else at
                    val cd = if (a.label.isBlank()) stringResource(R.string.next_alarm_cd, whenText, leftText)
                    else stringResource(R.string.next_alarm_label_cd, whenText, leftText, a.label)
                    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = cd }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AlarmGlyph(accent, Modifier.size(30.dp))
                        Text(whenText, style = label, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (a.label.isNotBlank()) Text(a.label, style = MaterialTheme.typography.bodyMedium, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(leftText, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Spacer(Modifier)
                }
            }
        }
    }
}

/**
 * The time sized to the space it gets. Oswald has no tabular figures, so each digit sits in a fixed-width slot
 * to stop the clock changing width every minute. [ampm] (12 h only) is a small suffix by the digits.
 * Always laid out left-to-right: digits must not mirror in RTL locales.
 */
@Composable
private fun BigTime(time: String, ampm: String?, color: Color, modifier: Modifier) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.clearAndSetSemantics { contentDescription = spokenTime(time, ampm) }, contentAlignment = Alignment.CenterStart) {
            // Slots: 4 digits at 0.55 em + colon at 0.27 em = 2.47 em wide, plus 0.45 em reserved for AM/PM in 12 h.
            // Sized for the widest case ("12:30") so the size does not jump between 9:59 and 10:00.
            val sizeDp = minOf(maxWidth / (if (ampm != null) 2.92f else 2.47f), maxHeight / 1.2f)
            val fontSize = with(LocalDensity.current) { sizeDp.toSp() }
            // Trim the font's ascent/descent padding and centre the line so the digits sit mid-box at any size.
            val style = NumeralStyle.copy(
                fontSize = fontSize, lineHeight = fontSize, fontWeight = FontWeight.SemiBold, color = color,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                time.forEach { ch ->
                    Box(Modifier.width(sizeDp * if (ch == ':') 0.27f else 0.55f), contentAlignment = Alignment.Center) {
                        Text(ch.toString(), style = style, maxLines = 1, softWrap = false)
                    }
                }
                if (ampm != null) {
                    Text(
                        ampm.uppercase(), style = style.copy(fontSize = fontSize * 0.2f, lineHeight = fontSize * 0.2f),
                        maxLines = 1, softWrap = false, modifier = Modifier.padding(start = sizeDp * 0.08f).align(Alignment.Bottom),
                    )
                }
            }
        }
    }
}

/** Small alarm-clock icon: face, hands and two bells. */
@Composable
private fun AlarmGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.minDimension
        val c = Offset(size.width / 2, size.height * 0.56f)
        val r = w * 0.36f
        val stroke = w * 0.1f
        drawCircle(color, r, c, style = Stroke(stroke))
        drawLine(color, c, Offset(c.x, c.y - r * 0.55f), stroke, StrokeCap.Round)
        drawLine(color, c, Offset(c.x + r * 0.45f, c.y), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.1f, w * 0.22f), Offset(w * 0.28f, w * 0.06f), stroke * 1.2f, StrokeCap.Round)
        drawLine(color, Offset(w * 0.9f, w * 0.22f), Offset(w * 0.72f, w * 0.06f), stroke * 1.2f, StrokeCap.Round)
    }
}
