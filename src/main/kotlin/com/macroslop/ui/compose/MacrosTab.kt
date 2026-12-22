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
fun MacrosSection(
    config: MacroslopConfig,
    initialSubTab: Int,
    onOpenScreen: (Screen) -> Unit,
    onStopAll: () -> Unit,
    onRefresh: () -> Unit,
    hostScreen: Screen
) {
    val p = LocalStudioPalette.current
    val mcCtrl = MacroslopClient.getMacroController()
    val rec = MacroslopClient.getRecorderController()
    val selected = mcCtrl.getSelectedMacro(config)
    var subTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab) }
    var copiedLabel by remember { mutableStateOf("Copy Selected Macro JSON") }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubTabBar(
            tabs = listOf("All Macros", "Recordings", "Live Controls", "Import / Share"),
            selectedIndex = subTab,
            onSelect = { subTab = it },
            accent = if (subTab == 1) p.danger else p.secondary
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (subTab) {
                0 -> {
                    StudioGroupCard("Step Macros (${config.macros.size}/12)") {
                        if (config.macros.isEmpty()) {
                            StudioText("No macros yet. Click '+ New Macro' below to create one.", color = p.textMuted, size = 11, maxLines = 2)
                        } else {
                            config.macros.forEachIndexed { idx, macro ->
                                val isSel = idx == mcCtrl.selectedMacroIndex
                                val firstStep = if (macro.steps.isEmpty()) "Empty" else macro.steps[0].formatSummary()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(p.btnRadius))
                                        .background(if (isSel) StudioPalette.mix(p.cardBg, p.secondary, 0.12f) else p.sidebarBg)
                                        .border(1.dp, if (isSel) StudioPalette.mix(p.border, p.secondary, 0.6f) else p.border, RoundedCornerShape(p.btnRadius))
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        StudioText("${idx + 1}. ${macro.name}${if (macro.loop) " [LOOP]" else ""}", color = p.textPrimary, size = 11, weight = FontWeight.Medium)
                                        StudioText("${macro.steps.size} step(s) • $firstStep", color = p.textMuted, size = 10)
                                    }
                                    StudioButton(if (isSel) "Active" else "Select", { mcCtrl.selectMacro(idx, config); onRefresh() }, tone = if (isSel) BtnTone.SUCCESS else BtnTone.DEFAULT, enabled = !isSel, height = 24.dp, fontSize = 10)
                                    StudioButton("Dup", {
                                        if (config.macros.size < 12) {
                                            macro.copy()?.let { config.macros.add(idx + 1, it); config.save(); onRefresh() }
                                        }
                                    }, enabled = config.macros.size < 12, height = 24.dp, fontSize = 10)
                                    StudioButton("Edit", { onOpenScreen(MacroEditorScreen(hostScreen, macro)) }, tone = BtnTone.PRIMARY, height = 24.dp, fontSize = 10)
                                    StudioButton("x", {
                                        if (idx == mcCtrl.selectedMacroIndex) mcCtrl.stop()
                                        config.macros.removeAt(idx); config.save(); onRefresh()
                                    }, tone = BtnTone.DANGER, height = 24.dp, fontSize = 10)
                                }
                            }
                        }
                        StudioButton(
                            label = "+ New Macro (${config.macros.size}/12)",
                            tone = BtnTone.PRIMARY,
                            enabled = config.macros.size < 12,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (config.macros.size < 12) {
                                    val nm = com.macroslop.config.Macro("Macro ${config.macros.size + 1}", false)
                                    nm.steps.add(com.macroslop.config.MacroStep.holdKeys(1000, KeyHolderController.HoldableKey.FORWARD))
                                    config.macros.add(nm)
                                    config.save()
                                    onOpenScreen(MacroEditorScreen(hostScreen, nm))
                                }
                            }
                        )
                    }
                }
                1 -> RecorderSubTabContent(config, rec, onRefresh)
                2 -> {
                    StudioGroupCard("Live Playback Controls") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StudioButton(
                                label = if (mcCtrl.isRunning()) "Stop Macro" else "Start Selected Macro",
                                tone = if (mcCtrl.isRunning()) BtnTone.DANGER else BtnTone.SUCCESS,
                                enabled = selected != null && selected.steps.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                                onClick = { mcCtrl.toggleSelected(config); onRefresh() }
                            )
                            StudioButton(
                                label = if (mcCtrl.isPaused()) "Resume (P)" else "Pause (P)",
                                tone = BtnTone.PRIMARY,
                                enabled = mcCtrl.isRunning(),
                                modifier = Modifier.weight(1f),
                                onClick = { mcCtrl.togglePause(config); onRefresh() }
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StudioButton(
                                label = "Mouse Lock (K): ${if (mcCtrl.isMouseLockFlagSet()) "ON" else "OFF"}",
                                tone = if (mcCtrl.isMouseLockFlagSet()) BtnTone.PRIMARY else BtnTone.DEFAULT,
                                enabled = mcCtrl.isRunning(),
                                modifier = Modifier.weight(1f),
                                onClick = { mcCtrl.toggleMouseLock(); onRefresh() }
                            )
                            StudioButton(
                                label = "Return Perspective (J)",
                                enabled = mcCtrl.hasSavedPerspective(),
                                modifier = Modifier.weight(1f),
                                onClick = { mcCtrl.returnToPerspective(config) }
                            )
                        }
                        StudioButton(
                            label = "Emergency Stop All & Release Keys",
                            tone = BtnTone.DANGER,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onStopAll
                        )
                    }
                }
                else -> {
                    StudioGroupCard("Import & Share") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StudioButton(
                                label = "Import from Clipboard",
                                tone = BtnTone.PRIMARY,
                                enabled = config.macros.size < 12,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val mc = Minecraft.getInstance()
                                    val imported = com.macroslop.config.Macro.fromJson(mc.keyboardHandler.clipboard)
                                    if (imported != null) {
                                        config.macros.add(imported)
                                        config.save()
                                        onOpenScreen(MacroEditorScreen(hostScreen, imported))
                                    } else {
                                        mc.player?.sendSystemMessage(Component.literal("§c[Macroslop] §fClipboard does not contain valid Macro JSON."))
                                    }
                                }
                            )
                            StudioButton(
                                label = copiedLabel,
                                tone = BtnTone.SUCCESS,
                                enabled = selected != null,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (selected != null) {
                                        Minecraft.getInstance().keyboardHandler.clipboard = selected.toJson()
                                        copiedLabel = "Copied to Clipboard!"
                                    }
                                }
                            )
                        }
                        StudioText("Copy any macro as JSON to back it up or share with friends.", color = p.textMuted, size = 11, maxLines = 2)
                    }
                }
            }
        }
    }
}

