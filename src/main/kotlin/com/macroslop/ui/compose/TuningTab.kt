package com.macroslop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.macroslop.*
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.util.Mth
import java.util.Locale


@Composable
fun TuningSection(config: MacroslopConfig, onRefresh: () -> Unit) {
    val p = LocalStudioPalette.current
    val mcCfg = config.mining
    val fc = config.fishing
    var subTab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubTabBar(
            tabs = listOf("Camera & Glides", "Humanization", "Movement & Mining", "Macros & Fishing"),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            accent = p.primary
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (subTab) {
                0 -> {
                    StudioGroupCard("Camera Glide Physics") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StudioText("Glide Model", color = p.textPrimary, size = 13)
                            StudioSegmentedControl(
                                options = listOf("Natural Spring", "Classic Easing"),
                                selectedIndex = if (config.naturalGlides) 0 else 1,
                                onSelect = { idx ->
                                    config.naturalGlides = (idx == 0)
                                    config.save(); onRefresh()
                                }
                            )
                        }
                        StudioSliderRow(
                            label = "Glide Duration",
                            value = config.durationSeconds,
                            min = 0.08f,
                            max = 1.50f,
                            valueText = String.format(Locale.ROOT, "%.2fs", config.durationSeconds),
                            onValueChange = { config.durationSeconds = roundStep(it, 0.05f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Max Turn Speed",
                            value = config.maxTurnSpeedDegPerSec,
                            min = 60f,
                            max = 600f,
                            valueText = "${config.maxTurnSpeedDegPerSec.toInt()}°/s",
                            onValueChange = { config.maxTurnSpeedDegPerSec = roundStep(it, 10f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Arc Curvature",
                            value = config.arcStrength,
                            min = 0f,
                            max = 1f,
                            valueText = "${(config.arcStrength * 100f).toInt()}%",
                            onValueChange = { config.arcStrength = roundStep(it, 0.05f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Walk Turn Smoothness",
                            value = config.walkTurnSmoothness,
                            min = 0.06f,
                            max = 0.55f,
                            valueText = String.format(Locale.ROOT, "%.2fs", config.walkTurnSmoothness),
                            onValueChange = { config.walkTurnSmoothness = roundStep(it, 0.01f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioButton(
                            label = "Fallback Easing: ${config.easing.displayName}",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { config.easing = config.easing.next(); config.save(); onRefresh() }
                        )
                    }
                }
                1 -> {
                    StudioGroupCard("Humanization & Imperfections") {
                        StudioSliderRow(
                            label = "Hand Jitter",
                            value = config.humanJitterStrength,
                            min = 0f,
                            max = 1f,
                            valueText = "${(config.humanJitterStrength * 100f).toInt()}%",
                            onValueChange = { config.humanJitterStrength = roundStep(it, 0.05f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Overshoot",
                            value = config.overshootStrength,
                            min = 0f,
                            max = 1f,
                            valueText = "${(config.overshootStrength * 100f).toInt()}%",
                            onValueChange = { config.overshootStrength = roundStep(it, 0.05f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Mining Wrist Drift",
                            value = config.miningDriftStrength,
                            min = 0f,
                            max = 1f,
                            valueText = "${(config.miningDriftStrength * 100f).toInt()}%",
                            onValueChange = { config.miningDriftStrength = roundStep(it, 0.05f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioToggleRow(
                            title = "Mouse GCD Quantization",
                            subtitle = "Align camera deltas to vanilla mouse sensitivity grid",
                            checked = config.useMouseGcd,
                            onCheckedChange = { config.useMouseGcd = it; config.save(); onRefresh() }
                        )
                    }
                }
                2 -> {
                    StudioGroupCard("Sprint & Key Holder") {
                        StudioToggleRow(
                            title = "Auto Re-Sprint (Hold Ctrl)",
                            subtitle = "Re-sprint automatically after hitting blocks",
                            checked = config.continuousSprint,
                            onCheckedChange = { config.continuousSprint = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Auto-Step Talisman",
                            subtitle = "Step over 1-block heights smoothly without pressing Spacebar (also auto-detected)",
                            checked = config.autoStepTalisman,
                            onCheckedChange = { config.autoStepTalisman = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Double-Tap Hold",
                            subtitle = "Lock key on double-tap while Preset is active",
                            checked = config.doubleTapHoldEnabled,
                            onCheckedChange = { config.doubleTapHoldEnabled = it; config.save(); onRefresh() }
                        )
                        StudioSliderRow(
                            label = "Tap Window",
                            value = config.doubleTapWindowMs.toFloat(),
                            min = 120f,
                            max = 600f,
                            valueText = "${config.doubleTapWindowMs}ms",
                            onValueChange = { config.doubleTapWindowMs = roundStep(it, 20f).toInt(); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioToggleRow(
                            title = "Pause Hold on GUI Open",
                            subtitle = "Release held keys when menus open",
                            checked = config.keyHolderReleaseOnGui,
                            onCheckedChange = { config.keyHolderReleaseOnGui = it; config.save(); onRefresh() }
                        )
                    }

                    StudioGroupCard("Mining Turn & Movement Tuning") {
                        StudioSliderRow(
                            label = "Mining Aim Smoothness",
                            value = mcCfg.rotateDurationSec,
                            min = 0.05f,
                            max = 1.00f,
                            valueText = String.format(Locale.ROOT, "%.2fs", mcCfg.rotateDurationSec),
                            onValueChange = { mcCfg.rotateDurationSec = roundStep(it, 0.05f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Vein Walk Radius",
                            value = mcCfg.localWalkRadius.toFloat(),
                            min = 6f,
                            max = 24f,
                            valueText = "${mcCfg.localWalkRadius} blocks",
                            onValueChange = { mcCfg.localWalkRadius = roundStep(it, 1f).toInt(); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioToggleRow("Center on Waypoints", mcCfg.centerToBlock, { mcCfg.centerToBlock = it; config.save(); onRefresh() }, "Nudge feet onto route block center")
                        StudioToggleRow("Auto Treasure Chests", mcCfg.autoTreasureChest, { mcCfg.autoTreasureChest = it; config.save(); onRefresh() }, "Open chests during Powder Grind")
                        StudioToggleRow("Commission Priority", mcCfg.autoCommissionPriority, { mcCfg.autoCommissionPriority = it; config.save(); onRefresh() }, "Auto-focus Titanium on Ti commission")
                        StudioToggleRow("Pause Mining on GUI Open", mcCfg.stopOnGuiOpen, { mcCfg.stopOnGuiOpen = it; config.save(); onRefresh() }, "Release Left-Click while menus are open")
                        StudioToggleRow("Stop Mining on Teleport", mcCfg.stopOnTeleport, { mcCfg.stopOnTeleport = it; config.save(); onRefresh() }, "Stop on warp or dimension change")
                        StudioToggleRow("Highlight Target Block", mcCfg.highlightTarget, { mcCfg.highlightTarget = it; config.save(); onRefresh() }, "Draw 3D outline on active target")
                        StudioButton(
                            label = "Break Timeout: ${mcCfg.maxBreakTimeoutSec}s",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val tos = listOf(3, 5, 8, 12, 18)
                                val i = tos.indexOf(mcCfg.maxBreakTimeoutSec)
                                mcCfg.maxBreakTimeoutSec = tos[(i + 1) % tos.size]
                                config.save(); onRefresh()
                            }
                        )
                    }
                }
                else -> {
                    StudioGroupCard("Macro Movement & Safety") {
                        StudioToggleRow("Stop Macro on Teleport", config.macroStopOnTeleport, { config.macroStopOnTeleport = it; config.save(); onRefresh() }, "Abort macro on warp or server lag teleport")
                        StudioToggleRow("Restore View on Unpause", config.returnViewOnResume, { config.returnViewOnResume = it; config.save(); onRefresh() }, "Smoothly rotate back to saved pitch/yaw")
                        StudioToggleRow("Nearby Player Alert", config.playerAlertEnabled, { config.playerAlertEnabled = it; config.save(); onRefresh() }, "Large warning banner when a player approaches")
                        StudioToggleRow("Auto-Pause on Player", config.playerAlertAutoPause, { config.playerAlertAutoPause = it; config.save(); onRefresh() }, "Pause or stop macro when a player nears")
                    }
                    StudioGroupCard("Fishing Timing") {
                        StudioSliderRow(
                            label = "Min Reaction Delay",
                            value = fc.reactionMinMs.toFloat(),
                            min = 40f,
                            max = 500f,
                            valueText = "${fc.reactionMinMs}ms",
                            onValueChange = {
                                fc.reactionMinMs = roundStep(it, 10f).toInt()
                                if (fc.reactionMaxMs < fc.reactionMinMs) fc.reactionMaxMs = fc.reactionMinMs + 40
                                onRefresh()
                            },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Max Reaction Delay",
                            value = fc.reactionMaxMs.toFloat(),
                            min = 80f,
                            max = 800f,
                            valueText = "${fc.reactionMaxMs}ms",
                            onValueChange = {
                                fc.reactionMaxMs = roundStep(it, 10f).toInt().coerceAtLeast(fc.reactionMinMs)
                                onRefresh()
                            },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Min Recast Delay",
                            value = fc.recastMinMs.toFloat(),
                            min = 100f,
                            max = 1000f,
                            valueText = "${fc.recastMinMs}ms",
                            onValueChange = {
                                fc.recastMinMs = roundStep(it, 20f).toInt()
                                if (fc.recastMaxMs < fc.recastMinMs) fc.recastMaxMs = fc.recastMinMs + 100
                                onRefresh()
                            },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Max Recast Delay",
                            value = fc.recastMaxMs.toFloat(),
                            min = 200f,
                            max = 1500f,
                            valueText = "${fc.recastMaxMs}ms",
                            onValueChange = {
                                fc.recastMaxMs = roundStep(it, 20f).toInt().coerceAtLeast(fc.recastMinMs)
                                onRefresh()
                            },
                            onValueChangeFinished = { config.save() }
                        )
                    }
                }
            }
        }
    }
}
