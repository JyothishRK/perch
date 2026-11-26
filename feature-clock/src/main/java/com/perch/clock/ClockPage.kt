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
import java.time.format.TextStyle
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity

private val TimeFormat = DateTimeFormatter.ofPattern("HH:mm")

/** StandBy-style clock: huge condensed digits left, day/date and next alarm in a column on the right. */
@Composable
fun ClockPage(onOpenSettings: () -> Unit = {}, vm: ClockViewModel = hiltViewModel()) {
    val now by vm.now.collectAsStateWithLifecycle()
    val alarm by vm.nextAlarm.collectAsStateWithLifecycle()
    val accent = MaterialTheme.colorScheme.primary
    val text = MaterialTheme.colorScheme.onBackground
    val locale = LocalConfiguration.current.locales[0]
    PageScaffold(showCornerClock = false) {
        Row(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            BigTime(now.format(TimeFormat), accent, Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(220.dp).fillMaxHeight().padding(vertical = 16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                val label = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = accent)) {
                            append(now.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).uppercase(locale).trimEnd('.'))
                        }
                        append(" ")
                        withStyle(SpanStyle(color = text)) { append(now.dayOfMonth.toString()) }
                    },
                    style = label,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                // Visible settings entry on the first screen, so nobody has to discover the long-press.
                Icon(
                    painterResource(com.perch.core.R.drawable.ic_settings),
                    contentDescription = "Settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onOpenSettings).padding(10.dp).size(28.dp),
                )
                }
                val a = alarm
                if (a != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AlarmGlyph(accent, Modifier.size(30.dp))
                        Text(a.time.format(TimeFormat), style = label, color = text)
                        Text(timeLeftText(a.time, now), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    Spacer(Modifier)
                }
            }
        }
    }
}

/**
 * HH:mm sized to the space it gets. Oswald has no tabular figures, so each digit sits in a fixed-width slot
 * to stop the clock changing width every minute.
 */
@Composable
private fun BigTime(time: String, color: Color, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        // Slots: 4 digits at 0.55 em + colon at 0.27 em = 2.47 em wide. Oswald caps are ~1.2 em tall with line box.
        val sizeDp = minOf(maxWidth / 2.47f, maxHeight / 1.2f)
        val fontSize = with(LocalDensity.current) { sizeDp.toSp() }
        val style = NumeralStyle.copy(fontSize = fontSize, lineHeight = fontSize, fontWeight = FontWeight.SemiBold, color = color)
        Row(verticalAlignment = Alignment.CenterVertically) {
            time.forEach { ch ->
                Box(Modifier.width(sizeDp * if (ch == ':') 0.27f else 0.55f), contentAlignment = Alignment.Center) {
                    Text(ch.toString(), style = style, maxLines = 1, softWrap = false)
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
