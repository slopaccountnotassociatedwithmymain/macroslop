package com.macroslop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.macroslop.ModernUi
import com.macroslop.MacroslopClient
import com.macroslop.MacroslopConfig
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import org.polyfrost.compose.minecraft.screen.ComposeScreen
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * WYSIWYG PolyCompose HUD Editor:
 * Renders the ACTUAL live Minecraft HUD elements underneath, with pixel-aligned
 * transparent PolyCompose drag handles, corner resize handles, scroll-wheel resize,
 * and center-snap crosshairs directly on top.
 */
class StudioHudEditorScreen(private val parentScreen: Screen? = null) : ComposeScreen() {

    private enum class HudElement(val label: String, val maxScale: Float) {
        TIMER("Speedrun Timer", 3.5f),
        STATUS("Status Badges", 2.2f),
        STATS("Session Stats & Coords", 2.2f),
        ALERT("Player Proximity Alert", 2.2f)
    }

    private val timerRect = IntArray(4)
    private val statusRect = IntArray(4)
    private val statsRect = IntArray(4)
    private val alertRect = IntArray(4)

    private var selected by mutableStateOf(HudElement.TIMER)
    private var revision by mutableIntStateOf(0)
    private var snappedX by mutableStateOf(false)
    private var snappedY by mutableStateOf(false)
    private var frameGuiW by mutableIntStateOf(1)
    private var frameGuiH by mutableIntStateOf(1)

    override fun blurAlpha(): Float = 0.0f

    override fun onClose() {
        MacroslopClient.getConfig()?.save()
        client.gui.setScreen(parentScreen)
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        // Subtle dim backdrop so world stays visible
        graphics.fill(0, 0, this.width, this.height, 0x66080A0F)
        frameGuiW = this.width.coerceAtLeast(1)
        frameGuiH = this.height.coerceAtLeast(1)

        val cfg = MacroslopClient.getConfig()
        if (cfg != null) {
            if (cfg.hudLayout == null) cfg.hudLayout = com.macroslop.config.HudLayoutConfig()

            // 1. REAL Speedrun Timer preview (exact look, untouched)
            MacroslopClient.getTimerController().renderPreview(graphics, cfg, timerRect)

            // 2. REAL Stacked Status Badges preview
            val r0 = ModernUi.drawStatusBadge(graphics, this.font, cfg, "Mining: Scanning Vein  •  142 mined", ModernUi.secondary(), 0)
            val r1 = ModernUi.drawStatusBadge(graphics, this.font, cfg, "Preset 1 [MAIN]  •  W + LMB", ModernUi.primary(), 1)
            val sx0 = minOf(r0[0], r1[0])
            val sy0 = minOf(r0[1], r1[1])
            val sx1 = maxOf(r0[0] + r0[2], r1[0] + r1[2])
            val sy1 = maxOf(r0[1] + r0[3], r1[1] + r1[3])
            statusRect[0] = sx0
            statusRect[1] = sy0
            statusRect[2] = (sx1 - sx0).coerceAtLeast(16)
            statusRect[3] = (sy1 - sy0).coerceAtLeast(16)

            // 3. REAL Session Stats & Coords preview
            MacroslopClient.getStatsHud().renderPreview(graphics, cfg, statsRect)

            // 4. REAL Player Proximity Alert preview
            MacroslopClient.getPlayerAlert().renderPreview(graphics, cfg, alertRect)
        }

        // Render PolyCompose transparent drag/resize overlay & toolbar on top
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontalAmount: Double, verticalAmount: Double): Boolean {
        val cfg = MacroslopClient.getConfig()
        if (cfg != null && verticalAmount != 0.0) {
            // Pick hovered element first, otherwise currently selected element
            var target: HudElement? = null
            for (el in listOf(HudElement.ALERT, HudElement.STATS, HudElement.STATUS, HudElement.TIMER)) {
                val r = rectFor(el)
                if (mouseX >= r[0] - 4 && mouseX <= r[0] + r[2] + 4 && mouseY >= r[1] - 4 && mouseY <= r[1] + r[3] + 4) {
                    target = el
                    break
                }
            }
            val el = target ?: selected
            selected = el
            val lay = getLayout(cfg, el)
            val r = rectFor(el)
            if (!lay.custom) {
                lay.normX = (r[0].toFloat() / frameGuiW).coerceIn(0f, 0.98f)
                lay.normY = (r[1].toFloat() / frameGuiH).coerceIn(0f, 0.98f)
                if (el == HudElement.TIMER && cfg.timer != null) lay.scale = cfg.timer.scale
                lay.custom = true
            }
            val step = if (verticalAmount > 0.0) 0.1f else -0.1f
            val next = (lay.scale + step).coerceIn(0.6f, el.maxScale)
            lay.scale = (next * 20f).roundToInt() / 20f
            if (el == HudElement.TIMER && cfg.timer != null) {
                cfg.timer.scale = lay.scale
            }
            cfg.save()
            revision++
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)
    }

    private fun rectFor(el: HudElement): IntArray = when (el) {
        HudElement.TIMER -> timerRect
        HudElement.STATUS -> statusRect
        HudElement.STATS -> statsRect
        HudElement.ALERT -> alertRect
    }

    private fun getLayout(cfg: MacroslopConfig, el: HudElement): com.macroslop.config.HudElementLayout {
        if (cfg.hudLayout == null) cfg.hudLayout = com.macroslop.config.HudLayoutConfig()
        return when (el) {
            HudElement.TIMER -> cfg.hudLayout.timerHud
            HudElement.STATUS -> cfg.hudLayout.statusHud
            HudElement.STATS -> cfg.hudLayout.statsHud
            HudElement.ALERT -> cfg.hudLayout.alertHud
        }
    }

    private fun resetElement(cfg: MacroslopConfig, el: HudElement) {
        if (cfg.hudLayout == null) cfg.hudLayout = com.macroslop.config.HudLayoutConfig()
        when (el) {
            HudElement.TIMER -> {
                cfg.hudLayout.timerHud = com.macroslop.config.HudElementLayout(false, 0.44f, 0.04f, 1.0f)
                cfg.timer?.let { it.scale = 1.6f }
            }
            HudElement.STATUS -> cfg.hudLayout.statusHud = com.macroslop.config.HudElementLayout(false, 0.015f, 0.02f, 1.0f)
            HudElement.STATS -> cfg.hudLayout.statsHud = com.macroslop.config.HudElementLayout(false, 0.015f, 0.16f, 1.0f)
            HudElement.ALERT -> cfg.hudLayout.alertHud = com.macroslop.config.HudElementLayout(false, 0.25f, 0.14f, 1.0f)
        }
        cfg.save()
        revision++
    }

    @Composable
    override fun compose() {
        val config = MacroslopClient.getConfig() ?: return
        val rev = revision
        val palette = remember(rev) { StudioPalette.fromConfig(config, rev) }

        CompositionLocalProvider(LocalStudioPalette provides palette) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val screenWpx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val screenHpx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                val guiW = frameGuiW.toFloat().coerceAtLeast(1f)
                val guiH = frameGuiH.toFloat().coerceAtLeast(1f)

                // Center alignment crosshairs
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(if (snappedX) palette.primary.copy(alpha = 0.70f) else Color.White.copy(alpha = 0.14f))
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(if (snappedY) palette.primary.copy(alpha = 0.70f) else Color.White.copy(alpha = 0.14f))
                )

                // Top instruction bar
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(palette.btnRadius))
                        .background(palette.shellBg.copy(alpha = 0.90f))
                        .border(1.dp, palette.border, RoundedCornerShape(palette.btnRadius))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    StudioText(
                        text = "Drag to move  •  Scroll wheel or drag corner to resize  •  Esc to save",
                        color = palette.textPrimary,
                        size = 11
                    )
                }

                // Transparent pixel-exact drag & corner-resize boxes aligned to the REAL MC HUD rects
                HudElement.entries.forEach { el ->
                    val lay = getLayout(config, el)
                    val r = rectFor(el)
                    if (r[2] <= 0 || r[3] <= 0) return@forEach

                    val isSel = selected == el
                    val scale = if (el == HudElement.TIMER && !lay.custom && config.timer != null) {
                        config.timer.scale
                    } else {
                        lay.scale
                    }

                    val xPx = (r[0].toFloat() / guiW) * screenWpx
                    val yPx = (r[1].toFloat() / guiH) * screenHpx
                    val wPx = (r[2].toFloat() / guiW) * screenWpx
                    val hPx = (r[3].toFloat() / guiH) * screenHpx

                    val wDp = with(density) { wPx.toDp() }.coerceAtLeast(24.dp)
                    val hDp = with(density) { hPx.toDp() }.coerceAtLeast(18.dp)
                    val borderCol = if (isSel) palette.primary else Color.White.copy(alpha = 0.35f)
                    val shape = RoundedCornerShape(4.dp)

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                            .size(wDp, hDp)
                            .border(if (isSel) 1.5.dp else 1.dp, borderCol, shape)
                            .pointerInput(el, screenWpx, screenHpx, guiW, guiH) {
                                detectDragGestures(
                                    onDragStart = {
                                        selected = el
                                        if (!lay.custom) {
                                            lay.normX = (r[0].toFloat() / guiW).coerceIn(0f, 0.98f)
                                            lay.normY = (r[1].toFloat() / guiH).coerceIn(0f, 0.98f)
                                            if (el == HudElement.TIMER && config.timer != null) lay.scale = config.timer.scale
                                            lay.custom = true
                                        }
                                    },
                                    onDragEnd = {
                                        snappedX = false
                                        snappedY = false
                                        config.save()
                                        revision++
                                    },
                                    onDragCancel = {
                                        snappedX = false
                                        snappedY = false
                                        config.save()
                                    }
                                ) { change, dragAmount ->
                                    change.consume()
                                    val curX = lay.normX * screenWpx + dragAmount.x
                                    val curY = lay.normY * screenHpx + dragAmount.y
                                    val centerX = (screenWpx - wPx) * 0.5f
                                    val centerY = (screenHpx - hPx) * 0.5f
                                    snappedX = abs(curX - centerX) <= 10f
                                    snappedY = abs(curY - centerY) <= 10f
                                    val nx = (if (snappedX) centerX else curX).coerceIn(4f, (screenWpx - wPx - 4f).coerceAtLeast(4f))
                                    val ny = (if (snappedY) centerY else curY).coerceIn(4f, (screenHpx - hPx - 4f).coerceAtLeast(4f))
                                    lay.normX = nx / screenWpx
                                    lay.normY = ny / screenHpx
                                    lay.custom = true
                                    revision++
                                }
                            }
                    ) {
                        // Label tag for selected element
                        if (isSel) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .offset(y = (-18).dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.shellBg.copy(alpha = 0.92f))
                                    .border(1.dp, palette.primary.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                StudioText(
                                    text = String.format(Locale.ROOT, "%s (%.2fx)", el.label, scale),
                                    color = palette.primary,
                                    size = 10,
                                    mono = true
                                )
                            }
                        }

                        // Corner Resize Handle (bottom-right)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(16.dp)
                                .pointerInput(el) {
                                    detectDragGestures(
                                        onDragStart = {
                                            selected = el
                                            if (!lay.custom) {
                                                lay.normX = (r[0].toFloat() / guiW).coerceIn(0f, 0.98f)
                                                lay.normY = (r[1].toFloat() / guiH).coerceIn(0f, 0.98f)
                                                if (el == HudElement.TIMER && config.timer != null) lay.scale = config.timer.scale
                                                lay.custom = true
                                            }
                                        },
                                        onDragEnd = { config.save(); revision++ },
                                        onDragCancel = { config.save() }
                                    ) { change, dragAmount ->
                                        change.consume()
                                        val delta = (dragAmount.x + dragAmount.y) * 0.004f
                                        val next = (lay.scale + delta).coerceIn(0.6f, el.maxScale)
                                        lay.scale = (next * 20f).roundToInt() / 20f
                                        if (el == HudElement.TIMER && config.timer != null) {
                                            config.timer.scale = lay.scale
                                        }
                                        lay.custom = true
                                        revision++
                                    }
                                },
                            contentAlignment = Alignment.BottomEnd
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(1.dp)
                                    .size(9.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (isSel) palette.primary else Color.White.copy(alpha = 0.7f))
                            )
                        }
                    }
                }

                // Bottom toolbar
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp)
                        .clip(RoundedCornerShape(palette.cardRadius))
                        .background(palette.shellBg.copy(alpha = 0.94f))
                        .border(1.dp, palette.border, RoundedCornerShape(palette.cardRadius))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioText(selected.label, color = palette.textSecondary, size = 12, modifier = Modifier.padding(horizontal = 4.dp))
                    StudioButton("-", {
                        val lay = getLayout(config, selected)
                        val r = rectFor(selected)
                        if (!lay.custom) {
                            lay.normX = (r[0].toFloat() / guiW).coerceIn(0f, 0.98f)
                            lay.normY = (r[1].toFloat() / guiH).coerceIn(0f, 0.98f)
                            if (selected == HudElement.TIMER && config.timer != null) lay.scale = config.timer.scale
                            lay.custom = true
                        }
                        lay.scale = ((lay.scale - 0.1f).coerceIn(0.6f, selected.maxScale) * 20f).roundToInt() / 20f
                        if (selected == HudElement.TIMER && config.timer != null) config.timer.scale = lay.scale
                        config.save(); revision++
                    }, height = 30.dp, fontSize = 13)
                    StudioButton("+", {
                        val lay = getLayout(config, selected)
                        val r = rectFor(selected)
                        if (!lay.custom) {
                            lay.normX = (r[0].toFloat() / guiW).coerceIn(0f, 0.98f)
                            lay.normY = (r[1].toFloat() / guiH).coerceIn(0f, 0.98f)
                            if (selected == HudElement.TIMER && config.timer != null) lay.scale = config.timer.scale
                            lay.custom = true
                        }
                        lay.scale = ((lay.scale + 0.1f).coerceIn(0.6f, selected.maxScale) * 20f).roundToInt() / 20f
                        if (selected == HudElement.TIMER && config.timer != null) config.timer.scale = lay.scale
                        config.save(); revision++
                    }, height = 30.dp, fontSize = 13)
                    StudioButton("Reset Selected", { resetElement(config, selected) }, height = 30.dp, fontSize = 12)
                    StudioButton("Reset All", {
                        config.hudLayout = com.macroslop.config.HudLayoutConfig()
                        config.timer?.let { it.scale = 1.6f }
                        config.save(); revision++
                    }, tone = BtnTone.DANGER, height = 30.dp, fontSize = 12)
                    StudioButton("Done", { onClose() }, tone = BtnTone.ACCENT_SOLID, height = 30.dp, fontSize = 12)
                }
            }
        }
    }
}
