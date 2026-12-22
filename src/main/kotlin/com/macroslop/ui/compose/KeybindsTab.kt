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
fun KeybindsSection(
    searchQuery: String,
    listeningEntry: MacroslopClient.KeybindEntry?,
    onStartListening: (MacroslopClient.KeybindEntry?) -> Unit,
    onRefresh: () -> Unit
) {
    val p = LocalStudioPalette.current
    var subTab by remember { mutableIntStateOf(0) }
    val q = searchQuery.trim().lowercase(Locale.ROOT)

    val entries = remember(subTab, q) {
        if (q.isNotEmpty()) {
            MacroslopClient.getAllKeybinds().filter { e ->
                e.label().lowercase(Locale.ROOT).contains(q) ||
                    e.subtitle().lowercase(Locale.ROOT).contains(q) ||
                    e.mapping().translatedKeyMessage.string.lowercase(Locale.ROOT).contains(q)
            }
        } else {
            when (subTab) {
                0 -> MacroslopClient.getGeneralKeybinds()
                1 -> MacroslopClient.getMacroKeybinds()
                2 -> MacroslopClient.getFeatureKeybinds()
                else -> MacroslopClient.getPresetKeybinds()
            }
        }
    }

    fun hasConflict(target: MacroslopClient.KeybindEntry): Boolean {
        if (target.mapping().isUnbound) return false
        val keyStr = target.mapping().saveString()
        val mc = Minecraft.getInstance()
        val allMc = mc.options?.keyMappings ?: return false
        return allMc.any { km -> km != target.mapping() && !km.isUnbound && keyStr == km.saveString() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubTabBar(
            tabs = listOf("General", "Macros & Rec", "Features", "Presets"),
            selectedIndex = if (q.isEmpty()) subTab else -1,
            onSelect = { subTab = it; onStartListening(null) }
        )

        if (listeningEntry != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioPalette.mix(p.cardBg, p.amber, 0.18f))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                StudioText("Listening for \"${listeningEntry.label()}\" — press any key or mouse button (ESC = Unbind)", color = p.amber, size = 11)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (entries.isEmpty()) {
                StudioText("No matching keybinds.", color = p.textMuted, size = 11)
            } else {
                entries.forEach { entry ->
                    val isListening = entry == listeningEntry
                    val conflict = hasConflict(entry)
                    val keyLabel = when {
                        isListening -> "> Press Key <"
                        entry.mapping().isUnbound -> "None"
                        conflict -> "! ${entry.mapping().translatedKeyMessage.string}"
                        else -> entry.mapping().translatedKeyMessage.string
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(p.btnRadius))
                            .background(if (isListening) StudioPalette.mix(p.cardBg, p.amber, 0.16f) else p.cardBg)
                            .border(1.dp, if (isListening) p.amber else p.border, RoundedCornerShape(p.btnRadius))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            StudioText(entry.label(), color = p.textPrimary, size = 11, weight = FontWeight.Medium)
                            StudioText(entry.subtitle(), color = p.textMuted, size = 10)
                        }
                        StudioButton(
                            label = keyLabel,
                            tone = when {
                                isListening || conflict -> BtnTone.DANGER
                                !entry.mapping().isUnbound -> BtnTone.PRIMARY
                                else -> BtnTone.DEFAULT
                            },
                            height = 24.dp,
                            fontSize = 10,
                            modifier = Modifier.widthIn(min = 82.dp),
                            onClick = { onStartListening(entry) }
                        )
                        StudioButton(
                            label = "Reset",
                            enabled = !entry.mapping().isDefault,
                            height = 24.dp,
                            fontSize = 10,
                            onClick = {
                                entry.mapping().setKey(entry.mapping().defaultKey)
                                KeyMapping.resetMapping()
                                Minecraft.getInstance().options?.save()
                                onRefresh()
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            StudioButton(
                label = "Reset Tab Defaults",
                tone = BtnTone.DANGER,
                onClick = {
                    entries.forEach { it.mapping().setKey(it.mapping().defaultKey) }
                    KeyMapping.resetMapping()
                    Minecraft.getInstance().options?.save()
                    onStartListening(null)
                    onRefresh()
                }
            )
        }
    }
}

