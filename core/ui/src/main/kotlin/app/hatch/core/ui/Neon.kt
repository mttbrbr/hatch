package app.hatch.core.ui

import android.graphics.Paint as FrameworkPaint
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hatch.core.model.RandomArt

/**
 * Soft neon halo behind the element. [stroke] glows along the outline only (for outlined
 * elements with a transparent inside); otherwise the whole shape glows.
 */
fun Modifier.neonGlow(
    color: Color,
    radius: Dp = 12.dp,
    corner: Dp = 12.dp,
    stroke: Boolean = false,
): Modifier = drawBehind {
    val paint = FrameworkPaint().apply {
        isAntiAlias = true
        this.color = android.graphics.Color.TRANSPARENT
        style = if (stroke) FrameworkPaint.Style.STROKE else FrameworkPaint.Style.FILL
        strokeWidth = 1.dp.toPx()
        setShadowLayer(radius.toPx(), 0f, 0f, color.toArgb())
    }
    val r = corner.toPx()
    drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint) }
}

/** Glowing text shadow for single highlighted glyphs (the "_" in the logo, the cursor). */
fun glowText(color: Color, blur: Float = 18f) = TextStyle(shadow = Shadow(color, blurRadius = blur))

@Composable
fun StatusDot(color: Color, glowing: Boolean, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    Box(
        modifier
            .size(size)
            .then(if (glowing) Modifier.neonGlow(color, 6.dp, size / 2) else Modifier)
            .background(color, CircleShape),
    )
}

/** Small outlined tag such as KEY / PWD / TS. */
@Composable
fun NeonTag(text: String, color: Color, modifier: Modifier = Modifier, outline: Color = color.copy(alpha = 0.4f)) {
    Text(
        text,
        modifier
            .border(1.dp, outline, RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        color = color,
        fontFamily = HatchFonts.mono,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        letterSpacing = 0.8.sp,
    )
}

/** Spaced uppercase kicker above a section. */
@Composable
fun Kicker(text: String, modifier: Modifier = Modifier, color: Color = Hatch.palette.accent) {
    Text(
        text.uppercase(),
        modifier,
        color = color,
        fontFamily = HatchFonts.mono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 1.6.sp,
    )
}

/** "hatch_" wordmark with a glowing cursor. */
@Composable
fun HatchWordmark(modifier: Modifier = Modifier, size: Int = 28) {
    val p = Hatch.palette
    Text(
        buildAnnotatedString {
            append("hatch")
            withStyle(SpanStyle(color = p.accent, shadow = Shadow(p.glow(0.8f), blurRadius = 22f))) { append("_") }
        },
        modifier,
        color = Color.White,
        fontFamily = HatchFonts.display,
        fontWeight = FontWeight.Bold,
        fontSize = size.sp,
        letterSpacing = (-0.5).sp,
    )
}

/** Thin progress bar with a glowing fill. [fraction] null = unknown size. */
@Composable
fun NeonProgress(fraction: Float?, modifier: Modifier = Modifier) {
    val p = Hatch.palette
    Box(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(p.surfaceHighest)) {
        val f = (fraction ?: 0.3f).coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxWidth(f)
                .height(4.dp)
                .neonGlow(p.accent, 6.dp, 2.dp)
                .background(p.accent, RoundedCornerShape(2.dp)),
        )
    }
}

/**
 * SHA256 fingerprint split in groups of four, alternating colors so a single changed
 * character is easier to spot.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FingerprintChunks(fingerprint: String, modifier: Modifier = Modifier, alarm: Boolean = false) {
    val p = Hatch.palette
    val body = fingerprint.removePrefix("SHA256:")
    val chunks = remember(body) { body.chunked(4) }
    val a = if (alarm) p.danger else Color.White
    val b = if (alarm) p.danger.copy(alpha = 0.75f) else p.secondary
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        chunks.forEachIndexed { i, c ->
            Text(c, color = if (i % 2 == 0) a else b, fontFamily = HatchFonts.mono, fontWeight = FontWeight.Medium, fontSize = 13.sp)
        }
    }
}

/**
 * OpenSSH randomart (same as `ssh-keygen -lv`) for a key [blob]. Denser cells glow
 * brighter; S and E mark the walk's start and end.
 */
@Composable
fun RandomArtView(blob: ByteArray, modifier: Modifier = Modifier, alarm: Boolean = false) {
    val p = Hatch.palette
    val tone = if (alarm) p.danger else p.accent
    val lines = remember(blob) {
        val rows = RandomArt.forKey(blob)
        Triple(RandomArt.border(RandomArt.title(blob)), rows, RandomArt.border("[SHA256]"))
    }
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = p.textFaint)) { append(lines.first); append("\n") }
        lines.second.forEach { row ->
            withStyle(SpanStyle(color = p.textFaint)) { append('|') }
            row.forEach { v ->
                val color = when {
                    v >= RandomArt.SYMBOLS.length - 2 -> if (alarm) Color.White else p.secondary
                    v >= 6 -> tone
                    v >= 3 -> tone.copy(alpha = 0.8f)
                    else -> tone.copy(alpha = 0.6f)
                }
                withStyle(SpanStyle(color = color, fontWeight = if (v >= 6) FontWeight.Bold else FontWeight.Normal)) {
                    append(RandomArt.SYMBOLS[v])
                }
            }
            withStyle(SpanStyle(color = p.textFaint)) { append("|\n") }
        }
        withStyle(SpanStyle(color = p.textFaint)) { append(lines.third) }
    }
    Column(modifier) {
        Text(text, fontFamily = HatchFonts.mono, fontSize = 12.sp, lineHeight = 14.sp, softWrap = false)
    }
}
