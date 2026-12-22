package com.macroslop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.macroslop.MacroslopConfig
import org.polyfrost.compose.backend.PolyFontSource
import org.polyfrost.compose.text.MinecraftFontFamily
import kotlin.math.roundToInt

/**
 * Concept A "Matte Graphite Studio" design tokens & Compose primitives.
 * Neutral Graphite surface ramp & motion timing adapted from unslop by Damir Sokolovsky (@heydamir).
 */
object StudioFonts {
    private fun loadResourceBytes(path: String): ByteArray {
        val stream = StudioFonts::class.java.classLoader.getResourceAsStream(path)
            ?: return ByteArray(0)
        return stream.use { it.readBytes() }
    }

    val sans: FontFamily by lazy {
        try {
            FontFamily(
                PolyFontSource("macroslop_sans_reg", { loadResourceBytes("assets/macroslop/font/ui_sans_regular.ttf") }, FontWeight.Normal, FontStyle.Normal),
                PolyFontSource("macroslop_sans_med", { loadResourceBytes("assets/macroslop/font/ui_sans_medium.ttf") }, FontWeight.Medium, FontStyle.Normal),
                PolyFontSource("macroslop_sans_bold", { loadResourceBytes("assets/macroslop/font/ui_sans_bold.ttf") }, FontWeight.SemiBold, FontStyle.Normal),
                PolyFontSource("macroslop_sans_bold2", { loadResourceBytes("assets/macroslop/font/ui_sans_bold.ttf") }, FontWeight.Bold, FontStyle.Normal)
            )
        } catch (_: Throwable) {
            FontFamily.SansSerif
        }
    }

    val mono: FontFamily by lazy {
        try {
            FontFamily(
                PolyFontSource("macroslop_mono_reg", { loadResourceBytes("assets/macroslop/font/timer_mono_clean.ttf") }, FontWeight.Normal, FontStyle.Normal),
                PolyFontSource("macroslop_mono_bold", { loadResourceBytes("assets/macroslop/font/timer_mono_bold.ttf") }, FontWeight.Bold, FontStyle.Normal)
            )
        } catch (_: Throwable) {
            FontFamily.Monospace
        }
    }
}

data class StudioPalette(
    val shellBg: Color,
    val sidebarBg: Color,
    val cardBg: Color,
    val raisedBg: Color,
    val inputBg: Color,
    val border: Color,
    val primary: Color,
    val secondary: Color,
    val success: Color,
    val danger: Color,
    val amber: Color,
    val purple: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val btnRadius: Dp,
    val cardRadius: Dp,
    val shellRadius: Dp,
    val sansFamily: FontFamily,
    val monoFamily: FontFamily,
    val revision: Int = 0
) {
    companion object {
        fun fromConfig(cfg: MacroslopConfig, revision: Int = 0): StudioPalette {
            val t = cfg.theme ?: com.macroslop.config.ThemeConfig()
            val shell = Color(t.shellBg)
            val card = Color(t.cardBg)
            val brd = Color(t.border)
            val pri = Color(t.primary)
            val sec = Color(t.secondary)
            val suc = Color(t.success)
            val dng = Color(t.danger)
            val txt = Color(t.textPrimary)
            val muted = Color(t.textMuted)
            val r = t.cornerRadius.coerceIn(3.0f, 14.0f)

            return StudioPalette(
                shellBg = shell,
                sidebarBg = mix(shell, Color.Black, 0.24f),
                cardBg = card,
                raisedBg = mix(card, Color.White, 0.055f),
                inputBg = mix(shell, Color.Black, 0.30f),
                border = brd,
                primary = pri,
                secondary = sec,
                success = suc,
                danger = dng,
                amber = Color(0xFFF59E0B),
                purple = Color(0xFFA855F7),
                textPrimary = txt,
                textSecondary = mix(txt, muted, 0.35f),
                textMuted = muted,
                btnRadius = r.dp,
                cardRadius = (r + 3.0f).dp,
                shellRadius = (r + 6.0f).dp,
                sansFamily = if (t.useSmoothFont) StudioFonts.mono else MinecraftFontFamily,
                monoFamily = if (t.useSmoothFont) StudioFonts.mono else MinecraftFontFamily,
                revision = revision
            )
        }

        fun mix(c1: Color, c2: Color, t: Float): Color {
            val f = t.coerceIn(0f, 1f)
            return Color(
                red = c1.red + (c2.red - c1.red) * f,
                green = c1.green + (c2.green - c1.green) * f,
                blue = c1.blue + (c2.blue - c1.blue) * f,
                alpha = c1.alpha + (c2.alpha - c1.alpha) * f
            )
        }
    }
}

val LocalStudioPalette = compositionLocalOf {
    StudioPalette.fromConfig(MacroslopConfig())
}

enum class BtnTone { DEFAULT, PRIMARY, SUCCESS, DANGER, ACCENT_SOLID, GHOST }

@Composable
fun StudioText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalStudioPalette.current.textPrimary,
    size: Int = 13,
    weight: FontWeight = FontWeight.Normal,
    mono: Boolean = false,
    maxLines: Int = 1
) {
    val p = LocalStudioPalette.current
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color,
            fontSize = size.sp,
            fontWeight = weight,
            fontFamily = if (mono) p.monoFamily else p.sansFamily,
            lineHeight = (size + 5).sp
        )
    )
}

@Composable
fun StudioButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: BtnTone = BtnTone.DEFAULT,
    enabled: Boolean = true,
    keycap: String = "",
    height: Dp = 32.dp,
    fontSize: Int = 13
) {
    val p = LocalStudioPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val (bg, brd, txt) = when {
        !enabled -> Triple(p.cardBg.copy(alpha = 0.55f), p.border.copy(alpha = 0.55f), p.textMuted.copy(alpha = 0.55f))
        tone == BtnTone.ACCENT_SOLID -> Triple(
            if (hovered) Color(0xFFFFFFFF) else Color(0xFFE6E9EF),
            if (hovered) Color(0xFFFFFFFF) else Color(0xFFD5DAE3),
            Color(0xFF101216)
        )
        tone == BtnTone.PRIMARY -> Triple(
            StudioPalette.mix(p.cardBg, p.primary, if (hovered) 0.18f else 0.10f),
            StudioPalette.mix(p.border, p.primary, if (hovered) 0.72f else 0.45f),
            if (hovered) Color.White else p.textPrimary
        )
        tone == BtnTone.SUCCESS -> Triple(
            StudioPalette.mix(p.cardBg, p.success, if (hovered) 0.18f else 0.09f),
            StudioPalette.mix(p.border, p.success, if (hovered) 0.70f else 0.42f),
            if (hovered) Color.White else StudioPalette.mix(p.success, p.textPrimary, 0.30f)
        )
        tone == BtnTone.DANGER -> Triple(
            if (hovered) StudioPalette.mix(p.cardBg, p.danger, 0.20f) else p.cardBg,
            StudioPalette.mix(p.border, p.danger, if (hovered) 0.72f else 0.34f),
            if (hovered) Color.White else StudioPalette.mix(p.danger, p.textPrimary, 0.32f)
        )
        tone == BtnTone.GHOST -> Triple(
            if (hovered) p.raisedBg else Color.Transparent,
            if (hovered) p.border else Color.Transparent,
            if (hovered) p.textPrimary else p.textMuted
        )
        else -> Triple(
            if (hovered) p.raisedBg else p.cardBg,
            if (hovered) StudioPalette.mix(p.border, Color.White, 0.16f) else p.border,
            if (hovered) Color.White else p.textPrimary
        )
    }

    val shape = RoundedCornerShape(p.btnRadius)
    Row(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(bg)
            .border(1.dp, brd, shape)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (keycap.isNotEmpty()) Arrangement.SpaceBetween else Arrangement.Center
    ) {
        StudioText(
            text = label,
            color = txt,
            size = fontSize,
            weight = if (tone == BtnTone.ACCENT_SOLID) FontWeight.SemiBold else FontWeight.Medium
        )
        if (keycap.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (tone == BtnTone.ACCENT_SOLID) Color.Black.copy(alpha = 0.10f) else p.sidebarBg)
                    .border(1.dp, if (tone == BtnTone.ACCENT_SOLID) Color.Black.copy(alpha = 0.16f) else p.border, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                StudioText(text = keycap, color = txt, size = 11, mono = true, weight = FontWeight.Medium)
            }
        }
    }
}

@Composable
fun StudioGroupCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalStudioPalette.current
    val shape = RoundedCornerShape(p.cardRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.cardBg)
            .border(1.dp, p.border, shape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            StudioText(text = title, color = p.textPrimary, size = 13, weight = FontWeight.SemiBold)
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
fun StudioToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalStudioPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val trackColor by animateColorAsState(
        targetValue = if (checked) p.primary else StudioPalette.mix(p.shellBg, p.border, 0.90f),
        animationSpec = tween(140)
    )
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 2.dp,
        animationSpec = tween(140)
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(p.btnRadius))
            .background(if (hovered) p.raisedBg.copy(alpha = 0.7f) else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null) { onCheckedChange(!checked) }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            StudioText(text = title, color = if (hovered) Color.White else p.textPrimary, size = 13, weight = FontWeight.Normal)
            if (!subtitle.isNullOrBlank()) {
                StudioText(text = subtitle, color = p.textMuted, size = 11, maxLines = 1)
            }
        }
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(20.dp)
                .clip(CircleShape)
                .background(trackColor),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = knobOffset)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
fun StudioSliderRow(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    valueText: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val p = LocalStudioPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var trackWidthPx by remember { mutableIntStateOf(1) }

    val frac = if (max > min) ((value - min) / (max - min)).coerceIn(0f, 1f) else 0f

    fun updateFromPx(px: Float) {
        val f = (px / trackWidthPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        onValueChange(min + f * (max - min))
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(p.btnRadius))
            .background(if (hovered) p.raisedBg.copy(alpha = 0.55f) else Color.Transparent)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StudioText(
            text = label,
            color = p.textPrimary,
            size = 13,
            modifier = Modifier.weight(0.42f).padding(end = 10.dp)
        )

        Box(
            modifier = Modifier
                .weight(0.40f)
                .height(22.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(min, max) {
                    detectTapGestures { offset ->
                        updateFromPx(offset.x)
                        onValueChangeFinished()
                    }
                }
                .pointerInput(min, max) {
                    detectHorizontalDragGestures(
                        onDragEnd = { onValueChangeFinished() },
                        onDragCancel = { onValueChangeFinished() }
                    ) { change, _ ->
                        change.consume()
                        updateFromPx(change.position.x)
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(StudioPalette.mix(p.shellBg, p.border, 0.90f))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(p.primary)
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val thumbSize = 14.dp
                val offsetX = (maxWidth - thumbSize) * frac
                Box(
                    modifier = Modifier
                        .offset(x = offsetX)
                        .size(thumbSize)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }

        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .widthIn(min = 64.dp)
                .clip(RoundedCornerShape(p.btnRadius))
                .background(p.inputBg)
                .border(1.dp, p.border, RoundedCornerShape(p.btnRadius))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            StudioText(text = valueText, color = p.textPrimary, size = 12, mono = true)
        }
    }
}

@Composable
fun StudioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    prefix: String? = null,
    leadingIcon: StudioIcon? = null
) {
    val p = LocalStudioPalette.current
    val shape = RoundedCornerShape(p.btnRadius)
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .background(p.inputBg)
            .border(1.dp, p.border, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            StudioVectorIcon(leadingIcon, color = p.textMuted, size = 14.dp)
            Spacer(Modifier.width(8.dp))
        }
        if (!prefix.isNullOrEmpty()) {
            StudioText(text = prefix, color = p.textMuted, size = 12, modifier = Modifier.padding(end = 8.dp))
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                StudioText(text = placeholder, color = p.textMuted, size = 13, mono = mono)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = p.textPrimary,
                    fontSize = 13.sp,
                    fontFamily = if (mono) p.monoFamily else p.sansFamily
                ),
                cursorBrush = SolidColor(p.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun StudioHomeCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    meta: String = "",
    liveDot: Color? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalStudioPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(p.cardRadius)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (hovered) p.raisedBg else p.cardBg)
            .border(1.dp, if (hovered) StudioPalette.mix(p.border, Color.White, 0.16f) else p.border, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            StudioText(
                text = title,
                color = if (hovered) Color.White else p.textPrimary,
                size = 13,
                weight = FontWeight.Medium
            )
            StudioText(text = subtitle, color = p.textMuted, size = 11, maxLines = 1)
        }
        Spacer(Modifier.width(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (liveDot != null) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(liveDot))
            }
            if (meta.isNotEmpty()) {
                StudioText(
                    text = meta,
                    color = if (liveDot != null) p.textPrimary else p.textMuted,
                    size = 11,
                    mono = true
                )
            }
            StudioText(text = ">", color = if (hovered) p.textPrimary else p.textMuted, size = 12, mono = true)
        }
    }
}

@Composable
fun StudioChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalStudioPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(p.btnRadius)

    val bg = when {
        active -> p.raisedBg
        hovered -> p.raisedBg.copy(alpha = 0.65f)
        else -> p.cardBg
    }
    val brd = when {
        active -> StudioPalette.mix(p.border, p.primary, if (hovered) 0.72f else 0.48f)
        hovered -> StudioPalette.mix(p.border, Color.White, 0.14f)
        else -> p.border
    }
    val txt = if (active || hovered) p.textPrimary else p.textMuted

    Row(
        modifier = modifier
            .height(30.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, brd, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (active) {
            Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(p.primary))
            Spacer(Modifier.width(5.dp))
        }
        StudioText(text = label, color = txt, size = 11, weight = FontWeight.Medium)
    }
}

@Composable
fun StudioSubTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    accent: Color = LocalStudioPalette.current.primary
) {
    val p = LocalStudioPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                Column(
                    modifier = Modifier
                        .clickable(interactionSource = interaction, indication = null) { onSelect(idx) }
                        .padding(top = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    StudioText(
                        text = label,
                        color = if (selected || hovered) p.textPrimary else p.textMuted,
                        size = 13,
                        weight = if (selected) FontWeight.Medium else FontWeight.Normal
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(if (selected) 40.dp else 0.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (selected) accent else Color.Transparent)
                    )
                }
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
    }
}

@Composable
fun StudioRailItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: StudioIcon? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalStudioPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(p.btnRadius)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(shape)
            .background(if (selected) p.raisedBg else (if (hovered) p.raisedBg.copy(alpha = 0.5f) else Color.Transparent))
            .border(1.dp, if (selected) p.border else Color.Transparent, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) p.primary else Color.Transparent)
        )
        Spacer(Modifier.width(8.dp))
        if (icon != null) {
            StudioVectorIcon(
                icon = icon,
                color = if (selected || hovered) p.textPrimary else p.textMuted,
                size = 15.dp
            )
            Spacer(Modifier.width(9.dp))
        }
        StudioText(
            text = label,
            color = if (selected || hovered) p.textPrimary else p.textMuted,
            size = 13,
            weight = if (selected) FontWeight.Medium else FontWeight.Normal
        )
    }
}

enum class StudioIcon {
    HOME, MINING, FISHING, MACROS, RECORDER, PRESETS, KEYBINDS, TUNING, SETTINGS,
    SEARCH, SHIELD, TIMER, PALETTE, LAYERS, PANEL_RIGHT, BACK, TERMINAL, EYE
}

@Composable
fun StudioVectorIcon(
    icon: StudioIcon,
    color: Color,
    size: Dp = 15.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = (w * 0.095f).coerceAtLeast(1.3f)
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (icon) {
            StudioIcon.HOME -> {
                val p = Path().apply {
                    moveTo(w * 0.15f, h * 0.48f)
                    lineTo(w * 0.50f, h * 0.16f)
                    lineTo(w * 0.85f, h * 0.48f)
                }
                drawPath(p, color, style = stroke)
                val body = Path().apply {
                    moveTo(w * 0.25f, h * 0.46f)
                    lineTo(w * 0.25f, h * 0.84f)
                    lineTo(w * 0.75f, h * 0.84f)
                    lineTo(w * 0.75f, h * 0.46f)
                }
                drawPath(body, color, style = stroke)
            }
            StudioIcon.MINING -> {
                drawLine(color, Offset(w * 0.22f, h * 0.80f), Offset(w * 0.66f, h * 0.36f), sw, StrokeCap.Round)
                val head = Path().apply {
                    moveTo(w * 0.32f, h * 0.20f)
                    quadraticTo(w * 0.66f, h * 0.18f, w * 0.82f, h * 0.66f)
                }
                drawPath(head, color, style = stroke)
            }
            StudioIcon.FISHING -> {
                drawLine(color, Offset(w * 0.20f, h * 0.82f), Offset(w * 0.68f, h * 0.20f), sw, StrokeCap.Round)
                val line = Path().apply {
                    moveTo(w * 0.68f, h * 0.20f)
                    lineTo(w * 0.78f, h * 0.62f)
                    quadraticTo(w * 0.78f, h * 0.82f, w * 0.62f, h * 0.76f)
                }
                drawPath(line, color, style = stroke)
            }
            StudioIcon.MACROS, StudioIcon.TERMINAL -> {
                drawRoundRect(color, Offset(w * 0.12f, h * 0.18f), Size(w * 0.76f, h * 0.64f), CornerRadius(w * 0.14f), style = stroke)
                val chevron = Path().apply {
                    moveTo(w * 0.28f, h * 0.38f)
                    lineTo(w * 0.42f, h * 0.50f)
                    lineTo(w * 0.28f, h * 0.62f)
                }
                drawPath(chevron, color, style = stroke)
                drawLine(color, Offset(w * 0.50f, h * 0.62f), Offset(w * 0.70f, h * 0.62f), sw, StrokeCap.Round)
            }
            StudioIcon.RECORDER -> {
                drawCircle(color, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawCircle(color, radius = w * 0.14f, center = Offset(w * 0.5f, h * 0.5f))
            }
            StudioIcon.PRESETS, StudioIcon.LAYERS -> {
                val top = Path().apply {
                    moveTo(w * 0.50f, h * 0.18f)
                    lineTo(w * 0.86f, h * 0.38f)
                    lineTo(w * 0.50f, h * 0.56f)
                    lineTo(w * 0.14f, h * 0.38f)
                    close()
                }
                drawPath(top, color, style = stroke)
                val mid = Path().apply {
                    moveTo(w * 0.14f, h * 0.58f)
                    lineTo(w * 0.50f, h * 0.76f)
                    lineTo(w * 0.86f, h * 0.58f)
                }
                drawPath(mid, color, style = stroke)
            }
            StudioIcon.KEYBINDS -> {
                drawRoundRect(color, Offset(w * 0.10f, h * 0.24f), Size(w * 0.80f, h * 0.52f), CornerRadius(w * 0.14f), style = stroke)
                drawLine(color, Offset(w * 0.28f, h * 0.42f), Offset(w * 0.34f, h * 0.42f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.47f, h * 0.42f), Offset(w * 0.53f, h * 0.42f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.66f, h * 0.42f), Offset(w * 0.72f, h * 0.42f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.32f, h * 0.60f), Offset(w * 0.68f, h * 0.60f), sw, StrokeCap.Round)
            }
            StudioIcon.TUNING -> {
                drawLine(color, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.84f, h * 0.30f), sw, StrokeCap.Round)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.36f, h * 0.30f))
                drawLine(color, Offset(w * 0.16f, h * 0.52f), Offset(w * 0.84f, h * 0.52f), sw, StrokeCap.Round)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.66f, h * 0.52f))
                drawLine(color, Offset(w * 0.16f, h * 0.74f), Offset(w * 0.84f, h * 0.74f), sw, StrokeCap.Round)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.44f, h * 0.74f))
            }
            StudioIcon.SETTINGS -> {
                drawCircle(color, radius = w * 0.18f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawCircle(color, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
            }
            StudioIcon.SEARCH -> {
                drawCircle(color, radius = w * 0.28f, center = Offset(w * 0.44f, h * 0.44f), style = stroke)
                drawLine(color, Offset(w * 0.65f, h * 0.65f), Offset(w * 0.85f, h * 0.85f), sw, StrokeCap.Round)
            }
            StudioIcon.SHIELD -> {
                val p = Path().apply {
                    moveTo(w * 0.50f, h * 0.14f)
                    lineTo(w * 0.82f, h * 0.26f)
                    lineTo(w * 0.82f, h * 0.52f)
                    quadraticTo(w * 0.82f, h * 0.76f, w * 0.50f, h * 0.88f)
                    quadraticTo(w * 0.18f, h * 0.76f, w * 0.18f, h * 0.52f)
                    lineTo(w * 0.18f, h * 0.26f)
                    close()
                }
                drawPath(p, color, style = stroke)
            }
            StudioIcon.TIMER -> {
                drawCircle(color, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.54f), style = stroke)
                drawLine(color, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.62f, h * 0.14f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.50f, h * 0.54f), Offset(w * 0.50f, h * 0.36f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.50f, h * 0.54f), Offset(w * 0.64f, h * 0.62f), sw, StrokeCap.Round)
            }
            StudioIcon.PALETTE -> {
                drawCircle(color, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawCircle(color, radius = w * 0.06f, center = Offset(w * 0.38f, h * 0.40f))
                drawCircle(color, radius = w * 0.06f, center = Offset(w * 0.60f, h * 0.38f))
                drawCircle(color, radius = w * 0.06f, center = Offset(w * 0.36f, h * 0.60f))
            }
            StudioIcon.PANEL_RIGHT -> {
                drawRoundRect(color, Offset(w * 0.12f, h * 0.16f), Size(w * 0.76f, h * 0.68f), CornerRadius(w * 0.14f), style = stroke)
                drawLine(color, Offset(w * 0.62f, h * 0.18f), Offset(w * 0.62f, h * 0.82f), sw, StrokeCap.Round)
            }
            StudioIcon.BACK -> {
                val p = Path().apply {
                    moveTo(w * 0.62f, h * 0.22f)
                    lineTo(w * 0.34f, h * 0.50f)
                    lineTo(w * 0.62f, h * 0.78f)
                }
                drawPath(p, color, style = stroke)
            }
            StudioIcon.EYE -> {
                val top = Path().apply {
                    moveTo(w * 0.12f, h * 0.50f)
                    quadraticTo(w * 0.50f, h * 0.16f, w * 0.88f, h * 0.50f)
                    quadraticTo(w * 0.50f, h * 0.84f, w * 0.12f, h * 0.50f)
                }
                drawPath(top, color, style = stroke)
                drawCircle(color, radius = w * 0.11f, center = Offset(w * 0.5f, h * 0.5f))
            }
        }
    }
}

@Composable
fun StudioKeycapHint(key: String, label: String, modifier: Modifier = Modifier) {
    val p = LocalStudioPalette.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 24.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(p.cardBg)
                .border(1.dp, p.border, RoundedCornerShape(5.dp))
                .padding(horizontal = 7.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            StudioText(key.ifBlank { "B" }, color = p.textPrimary, size = 11, mono = true, weight = FontWeight.Medium)
        }
        StudioText(label, color = p.textMuted, size = 11)
    }
}

@Composable
fun StudioSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalStudioPalette.current
    val outerShape = RoundedCornerShape(p.btnRadius)
    val innerRadius = (p.btnRadius - 2.dp).coerceAtLeast(4.dp)
    Row(
        modifier = modifier
            .clip(outerShape)
            .background(p.inputBg)
            .border(1.dp, p.border, outerShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(innerRadius))
                    .background(
                        when {
                            selected -> Color(0xFFE6E9EF)
                            hovered -> p.raisedBg
                            else -> Color.Transparent
                        }
                    )
                    .clickable(interactionSource = interaction, indication = null) { onSelect(idx) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                StudioText(
                    text = label,
                    color = if (selected) Color(0xFF101216) else (if (hovered) p.textPrimary else p.textMuted),
                    size = 12,
                    weight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun StudioBreadcrumb(
    parentLabel: String,
    currentLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalStudioPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(p.btnRadius))
            .clickable(interactionSource = interaction, indication = null, onClick = onBack)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        StudioVectorIcon(StudioIcon.BACK, color = if (hovered) p.textPrimary else p.textMuted, size = 14.dp)
        StudioText(parentLabel, color = if (hovered) p.textPrimary else p.textMuted, size = 12, weight = FontWeight.Medium)
        StudioText("/", color = p.textMuted.copy(alpha = 0.6f), size = 12)
        StudioText(currentLabel, color = p.textPrimary, size = 12, weight = FontWeight.SemiBold, modifier = Modifier.padding(end = 6.dp))
    }
}

@Composable
fun StudioListRow(
    title: String,
    subtitle: String,
    icon: StudioIcon,
    onClick: () -> Unit,
    meta: String = "",
    showDivider: Boolean = true,
    modifier: Modifier = Modifier
) {
    val p = LocalStudioPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (hovered) p.raisedBg else Color.Transparent)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(p.btnRadius))
                    .background(p.inputBg)
                    .border(1.dp, p.border, RoundedCornerShape(p.btnRadius)),
                contentAlignment = Alignment.Center
            ) {
                StudioVectorIcon(icon, color = if (hovered) p.textPrimary else p.textSecondary, size = 16.dp)
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                StudioText(title, color = if (hovered) Color.White else p.textPrimary, size = 13, weight = FontWeight.Medium)
                StudioText(subtitle, color = p.textMuted, size = 11, maxLines = 1)
            }
            Spacer(Modifier.width(12.dp))
            if (meta.isNotEmpty()) {
                StudioText(meta, color = p.textMuted, size = 11, mono = true)
                Spacer(Modifier.width(8.dp))
            }
            StudioText(">", color = if (hovered) p.textPrimary else p.textMuted, size = 13, mono = true)
        }
        if (showDivider) {
            Box(modifier = Modifier.fillMaxWidth().padding(start = 62.dp).height(1.dp).background(p.border.copy(alpha = 0.7f)))
        }
    }
}

@Composable
fun StudioTwoColGrid(
    count: Int,
    spacing: Dp = 8.dp,
    itemContent: @Composable (index: Int, modifier: Modifier) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val twoCol = maxWidth >= 440.dp
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            if (!twoCol) {
                for (i in 0 until count) {
                    itemContent(i, Modifier.fillMaxWidth())
                }
            } else {
                var i = 0
                while (i < count) {
                    val idx1 = i
                    val idx2 = i + 1
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                        itemContent(idx1, Modifier.weight(1f))
                        if (idx2 < count) {
                            itemContent(idx2, Modifier.weight(1f))
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    i += 2
                }
            }
        }
    }
}

fun formatIntComma(v: Int): String = String.format(java.util.Locale.ROOT, "%,d", v)
fun roundStep(v: Float, step: Float): Float = (v / step).roundToInt() * step
