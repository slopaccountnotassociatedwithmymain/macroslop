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
fun FishingSection(config: MacroslopConfig, onRefresh: () -> Unit) {
    val p = LocalStudioPalette.current
    val fc = config.fishing
    val fish = MacroslopClient.getFishingController()
    var subTab by remember { mutableIntStateOf(0) }

    var rMin by remember(fc.reactionMinMs) { mutableStateOf(fc.reactionMinMs.toString()) }
    var rMax by remember(fc.reactionMaxMs) { mutableStateOf(fc.reactionMaxMs.toString()) }
    var cMin by remember(fc.recastMinMs) { mutableStateOf(fc.recastMinMs.toString()) }
    var cMax by remember(fc.recastMaxMs) { mutableStateOf(fc.recastMaxMs.toString()) }
    var timeout by remember(fc.maxCastTimeoutSec) { mutableStateOf(fc.maxCastTimeoutSec.toString()) }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubTabBar(listOf("Controls & Stats", "Timing & Safety"), subTab, { subTab = it })
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (subTab == 0) {
                StudioGroupCard("Fishing Controls") {
                    StudioToggleRow(
                        title = "Auto-Fishing",
                        subtitle = if (fish.isRunning()) "Running • ${fish.state.label}" else "Idle",
                        checked = fish.isRunning(),
                        onCheckedChange = { fish.toggle(config); onRefresh() }
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioButton(
                            label = "Detection: ${fc.detectionMode.displayName}",
                            modifier = Modifier.weight(1f),
                            onClick = { fc.detectionMode = fc.detectionMode.next(); config.save(); onRefresh() }
                        )
                        StudioButton(label = "Reset Stats", onClick = { fish.resetStats(); onRefresh() })
                    }
                    val mc = Minecraft.getInstance()
                    val hasRod = FishingMacroController.isHoldingRod(mc) || FishingMacroController.findRodHotbarSlot(mc) >= 0
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StudioText(if (hasRod) "Rod Ready" else "No Rod In Hotbar", color = if (hasRod) p.success else p.danger, size = 11, mono = true)
                        StudioText(String.format(Locale.ROOT, "Catches: %d (%.0f/hr)", fish.catchCount, fish.catchesPerHour), color = p.textMuted, size = 11, mono = true)
                    }
                }
                StudioGroupCard("Automation & Sea Creatures") {
                    StudioToggleRow("Auto-Recast", fc.autoRecast, { fc.autoRecast = it; config.save(); onRefresh() }, "Automatically recast after catching")
                    StudioToggleRow("Auto-Select Rod", fc.autoSelectRod, { fc.autoSelectRod = it; config.save(); onRefresh() }, "Switch to fishing rod in hotbar")
                    StudioToggleRow("Sea Creature Alert", fc.seaCreatureAlert, { fc.seaCreatureAlert = it; config.save(); onRefresh() }, "Chime & swap to weapon slot on spawn")
                    StudioToggleRow("Pause on Sea Creature", fc.seaCreaturePause, { fc.seaCreaturePause = it; config.save(); onRefresh() }, "Stop recasting until you clear the mob")
                }
            } else {
                StudioGroupCard("Delays & Weapon Swap") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            StudioText("React Min (ms)", color = p.textMuted, size = 10)
                            StudioTextField(rMin, { v -> rMin = v.filter(Char::isDigit).take(5); rMin.toIntOrNull()?.let { fc.reactionMinMs = it.coerceIn(0, 2000); config.save() } }, "80", mono = true)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            StudioText("React Max (ms)", color = p.textMuted, size = 10)
                            StudioTextField(rMax, { v -> rMax = v.filter(Char::isDigit).take(5); rMax.toIntOrNull()?.let { fc.reactionMaxMs = it.coerceIn(fc.reactionMinMs, 2500); config.save() } }, "220", mono = true)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            StudioText("Recast Min (ms)", color = p.textMuted, size = 10)
                            StudioTextField(cMin, { v -> cMin = v.filter(Char::isDigit).take(5); cMin.toIntOrNull()?.let { fc.recastMinMs = it.coerceIn(100, 3000); config.save() } }, "250", mono = true)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            StudioText("Recast Max (ms)", color = p.textMuted, size = 10)
                            StudioTextField(cMax, { v -> cMax = v.filter(Char::isDigit).take(5); cMax.toIntOrNull()?.let { fc.recastMaxMs = it.coerceIn(fc.recastMinMs, 4000); config.save() } }, "550", mono = true)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            StudioText("Max Cast Timeout (sec, 0=off)", color = p.textMuted, size = 10)
                            StudioTextField(timeout, { v -> timeout = v.filter(Char::isDigit).take(4); timeout.toIntOrNull()?.let { fc.maxCastTimeoutSec = it.coerceIn(0, 300); config.save() } }, "35", mono = true)
                        }
                        StudioButton(
                            label = if (fc.weaponSwapSlot < 0) "Weapon Slot: Off" else "Weapon Slot: ${fc.weaponSwapSlot + 1}",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                fc.weaponSwapSlot = if (fc.weaponSwapSlot >= 8) -1 else fc.weaponSwapSlot + 1
                                config.save(); onRefresh()
                            }
                        )
                    }
                }
                StudioGroupCard("Audio & Safety") {
                    StudioToggleRow("Catch Sound Alert", fc.playAlertOnCatch, { fc.playAlertOnCatch = it; config.save(); onRefresh() }, "Play subtle chime when a bite is reeled")
                    StudioToggleRow("Pause on GUI Open", fc.stopOnGuiOpen, { fc.stopOnGuiOpen = it; config.save(); onRefresh() }, "Pause casting while menus are open")
                    StudioToggleRow("Stop on Teleport", fc.stopOnTeleport, { fc.stopOnTeleport = it; config.save(); onRefresh() }, "Stop fishing on warp or dimension change")
                }
            }
        }
    }
}

