package dev.hydrogen.tieba.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun AppCircularProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 4.dp,
) {
    if (LocalMotionEnabled.current) CircularProgressIndicator(modifier, color, strokeWidth)
    else StaticBusyMark(modifier, color, strokeWidth)
}

/** A clock, not a frozen percentage. Keep indeterminate semantics even without animation. */
@Composable
private fun StaticBusyMark(modifier: Modifier, color: Color, strokeWidth: Dp) {
    Canvas(modifier.size(20.dp).progressSemantics()) {
        val line = strokeWidth.toPx().coerceAtMost(size.minDimension / 6)
        val r = (size.minDimension - line) / 2
        if (r > 0f) {
            drawCircle(color, r, style = Stroke(line))
            drawLine(color, center, center + Offset(0f, -r * .56f), line, StrokeCap.Round)
            drawLine(color, center, center + Offset(r * .45f, r * .22f), line, StrokeCap.Round)
        }
    }
}

@Composable
internal fun AppLinearProgressIndicator(modifier: Modifier = Modifier) {
    if (LocalMotionEnabled.current) LinearProgressIndicator(modifier)
    else Box(modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
        StaticBusyMark(Modifier.size(16.dp), MaterialTheme.colorScheme.primary, 2.dp)
    }
}

@Composable
internal fun AppLinearProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier) =
    LinearProgressIndicator(progress = progress, modifier = modifier)
