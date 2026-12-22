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
fun PresetsSection(
    config: MacroslopConfig,
    onOpenScreen: (Screen) -> Unit,
    onRefresh: () -> Unit,
    hostScreen: Screen
) {
    val p = LocalStudioPalette.current
    val holder = MacroslopClient.getKeyHolder()
    val selected = holder.getSelectedPreset(config)
    var subTab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubTabBar(listOf("All Presets", "Quick Controls"), subTab, { subTab = it })
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (subTab == 0) {
                StudioGroupCard("View & Key Presets (${config.presets.size}/12)") {
                    config.presets.forEachIndexed { idx, preset ->
                        val isSel = idx == holder.selectedPresetIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(p.btnRadius))
                                .background(if (isSel) StudioPalette.mix(p.cardBg, p.primary, 0.14f) else p.sidebarBg)
                                .border(1.dp, if (isSel) StudioPalette.mix(p.border, p.primary, 0.6f) else p.border, RoundedCornerShape(p.btnRadius))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                StudioText("${idx + 1}. ${preset.name}${if (preset.hasAltForm) " [ALT]" else ""}", color = p.textPrimary, size = 11, weight = FontWeight.Medium)
                                StudioText(String.format(Locale.ROOT, "P %.0f° / Y %.0f° • %s", preset.pitch, preset.yaw, preset.primaryView().formatKeysShort()), color = p.textMuted, size = 10)
                            }
                            StudioButton(if (isSel) "Active" else "Select", { holder.selectPreset(idx, config); onRefresh() }, tone = if (isSel) BtnTone.PRIMARY else BtnTone.DEFAULT, enabled = !isSel, height = 24.dp, fontSize = 10)
                            StudioButton("Edit", { onOpenScreen(PresetEditorScreen(hostScreen, preset)) }, height = 24.dp, fontSize = 10)
                            StudioButton("x", {
                                if (config.presets.size > 1) { config.presets.removeAt(idx); config.save(); onRefresh() }
                            }, tone = BtnTone.DANGER, enabled = config.presets.size > 1, height = 24.dp, fontSize = 10)
                        }
                    }
                    StudioButton(
                        label = "+ New Preset (${config.presets.size}/12)",
                        tone = BtnTone.PRIMARY,
                        enabled = config.presets.size < 12,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (config.presets.size < 12) {
                                val mc = Minecraft.getInstance()
                                val yaw = mc.player?.let { Mth.wrapDegrees(it.yRot) } ?: 0f
                                val pitch = mc.player?.let { Mth.clamp(it.xRot, -90f, 90f) } ?: 0f
                                val np = com.macroslop.config.Preset("Preset ${config.presets.size + 1}", yaw, pitch, com.macroslop.config.RotationMode.BOTH)
                                config.presets.add(np); config.save()
                                onOpenScreen(PresetEditorScreen(hostScreen, np))
                            }
                        }
                    )
                }
            } else {
                StudioGroupCard("Quick Preset Controls") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val active = holder.isPresetActive()
                        StudioButton(
                            label = if (active) "Stop Active Preset" else "Start Selected Preset",
                            tone = if (active) BtnTone.DANGER else BtnTone.SUCCESS,
                            modifier = Modifier.weight(1f),
                            onClick = { holder.toggleActivePreset(config); onRefresh() }
                        )
                        StudioButton(
                            label = "Form: ${if (holder.isUsingAltForm()) "ALT" else "MAIN"} (Swap)",
                            tone = BtnTone.PRIMARY,
                            enabled = selected != null && selected.hasAltForm,
                            modifier = Modifier.weight(1f),
                            onClick = { holder.swapForm(config); onRefresh() }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioButton("Snap Nearest Cardinal", { MacroslopClient.getController().startNearestCardinal(config) }, modifier = Modifier.weight(1f))
                        StudioButton("Release All Held Keys", { holder.releaseAll(); onRefresh() }, tone = BtnTone.DANGER, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

