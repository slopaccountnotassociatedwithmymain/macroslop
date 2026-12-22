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
fun RecorderSubTabContent(config: MacroslopConfig, rec: MacroRecorderController, onRefresh: () -> Unit) {
    val p = LocalStudioPalette.current
        val selRec = rec.selected
        StudioGroupCard("Live Recorder (Starts on First Action)") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioButton(
                    label = if (rec.isRecording()) "Stop & Save" else "Record New Macro",
                    tone = if (rec.isRecording()) BtnTone.DANGER else BtnTone.PRIMARY,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (!rec.isRecording()) {
                            Minecraft.getInstance().gui.setScreen(null)
                            rec.startRecording()
                        } else {
                            rec.stopRecording(); onRefresh()
                        }
                    }
                )
                StudioButton(
                    label = if (rec.isPlaying()) "Stop Playback" else "Play Selected",
                    tone = if (rec.isPlaying()) BtnTone.DANGER else BtnTone.SUCCESS,
                    enabled = rec.isPlaying() || selRec != null,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (!rec.isPlaying()) {
                            Minecraft.getInstance().gui.setScreen(null)
                            rec.startPlayback(selRec, config)
                        } else {
                            rec.stopPlayback(); onRefresh()
                        }
                    }
                )
            }
        }

        StudioGroupCard("Saved Recordings (${rec.recordings.size})") {
            if (rec.recordings.isEmpty()) {
                StudioText("No recordings yet. Click 'Record New Macro' above or press your Record keybind.", color = p.textMuted, size = 11, maxLines = 2)
            } else {
                rec.recordings.forEachIndexed { idx, r ->
                    val isSel = idx == rec.selectedIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(p.btnRadius))
                            .background(if (isSel) StudioPalette.mix(p.cardBg, p.danger, 0.12f) else p.sidebarBg)
                            .border(1.dp, if (isSel) StudioPalette.mix(p.border, p.danger, 0.6f) else p.border, RoundedCornerShape(p.btnRadius))
                            .clickable { rec.select(idx); onRefresh() }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            StudioText("${idx + 1}. ${r.name}", color = p.textPrimary, size = 11, weight = FontWeight.Medium)
                            StudioText(String.format(Locale.ROOT, "%.1fs • %d frames%s", r.durationSec(), r.frames.size, if (r.loop) " • Loop" else ""), color = p.textMuted, size = 10)
                        }
                        StudioButton("Play", {
                            rec.select(idx)
                            Minecraft.getInstance().gui.setScreen(null)
                            rec.startPlayback(r, config)
                        }, tone = BtnTone.SUCCESS, height = 24.dp, fontSize = 10)
                        StudioButton(if (r.loop) "Loop: ON" else "Loop: OFF", {
                            r.loop = !r.loop; rec.save(); onRefresh()
                        }, tone = if (r.loop) BtnTone.PRIMARY else BtnTone.DEFAULT, height = 24.dp, fontSize = 10)
                        StudioButton("x", { rec.delete(idx); onRefresh() }, tone = BtnTone.DANGER, height = 24.dp, fontSize = 10)
                    }
                }
            }
        }

        if (selRec != null) {
            var recName by remember(selRec) { mutableStateOf(selRec.name) }
            StudioGroupCard("Selected Recording Options") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val speeds = listOf(0.85f, 0.95f, 1.00f, 1.05f, 1.15f)
                    StudioButton(String.format(Locale.ROOT, "Speed: %.2fx", selRec.playbackSpeed), {
                        val i = speeds.indexOfFirst { kotlin.math.abs(it - selRec.playbackSpeed) < 0.03f }.coerceAtLeast(0)
                        selRec.playbackSpeed = speeds[(i + 1) % speeds.size]
                        rec.save(); onRefresh()
                    }, modifier = Modifier.weight(1f), fontSize = 10)
                    StudioButton("Humanize: ${if (selRec.humanize) "ON" else "OFF"}", {
                        selRec.humanize = !selRec.humanize; rec.save(); onRefresh()
                    }, tone = if (selRec.humanize) BtnTone.PRIMARY else BtnTone.DEFAULT, modifier = Modifier.weight(1f), fontSize = 10)
                    StudioButton("Trim -0.5s", { rec.trimEndSeconds(selRec, 0.5); onRefresh() }, modifier = Modifier.weight(1f), fontSize = 10)
                    StudioButton(if (selRec.endMacroIndex < 0) "End: None" else "End: #${selRec.endMacroIndex + 1}", {
                        val maxIdx = config.macros.size - 1
                        selRec.endMacroIndex = if (selRec.endMacroIndex >= maxIdx) -1 else selRec.endMacroIndex + 1
                        rec.save(); onRefresh()
                    }, tone = if (selRec.endMacroIndex >= 0) BtnTone.PRIMARY else BtnTone.DEFAULT, modifier = Modifier.weight(1f), fontSize = 10)
                }
                StudioTextField(
                    value = recName,
                    onValueChange = { v ->
                        recName = v.take(32)
                        if (recName.trim().isNotEmpty()) { selRec.name = recName.trim(); rec.save() }
                    },
                    placeholder = "Recording name...",
                    prefix = "Rename:"
                )
            }
        }
}
