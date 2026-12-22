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


enum class StudioTab(val label: String) {
    HOME("Overview"),
    MINING("Mining"),
    FISHING("Fishing"),
    MACROS("Macros"),
    RECORDER("Recorder"),
    PRESETS("Presets"),
    KEYBINDS("Keybinds"),
    TUNING("Tuning"),
    SETTINGS("Settings"),
    COMMANDS("Commands")
}

enum class SettingsSubmenu(val label: String, val desc: String, val icon: StudioIcon) {
    FAILSAFES("Failsafes & Alerts", "Inventory, drill fuel, heat/cold, pests & Discord alerts", StudioIcon.SHIELD),
    BLOCK_ESP("Block ESP", "Farm-building highlights for dirt near farmland & flowing water", StudioIcon.EYE),
    TIMER("Timer & Overlays", "Custom TTF speedrun timer, frosted glass & colors", StudioIcon.TIMER),
    INTERFACE("Interface & HUD", "HUD badges, stats overlay, corner placement & UI scale", StudioIcon.LAYERS),
    THEME("Theme & Colors", "Presets, corner radius, text size, font & custom hex palette", StudioIcon.PALETTE)
}

private data class HomeEntry(
    val keywords: String,
    val title: String,
    val subtitle: String,
    val meta: String,
    val liveDot: Color? = null,
    val onClick: () -> Unit
)

@Composable
fun HomeSection(
    config: MacroslopConfig,
    searchQuery: String,
    onNavigateTab: (StudioTab) -> Unit,
    onOpenSettings: (SettingsSubmenu) -> Unit,
    onOpenSearchInSettings: (String) -> Unit,
    onOpenScreen: (Screen) -> Unit,
    onRefresh: () -> Unit,
    hostScreen: Screen
) {
    val p = LocalStudioPalette.current
    val miner = MacroslopClient.getMiningController()
    val fish = MacroslopClient.getFishingController()
    val mcCtrl = MacroslopClient.getMacroController()
    val rec = MacroslopClient.getRecorderController()
    val holder = MacroslopClient.getKeyHolder()
    val q = searchQuery.trim().lowercase(Locale.ROOT)

    val workspaceItems = listOf(
        HomeEntry("mining mithril titanium gemstones ores pickobulus routes",
            "Mining", if (miner.isRunning()) "${miner.blocksMined} mined" else "Mithril, ores, routes & Pickobulus",
            if (miner.isRunning()) "Active" else "",
            liveDot = if (miner.isRunning()) p.success else null) { onNavigateTab(StudioTab.MINING) },
        HomeEntry("fishing rod bobber hologram sea creature",
            "Fishing", if (fish.isRunning()) "${fish.catchCount} caught" else "Auto-fish, bite detection & Sea Creatures",
            if (fish.isRunning()) "Active" else "",
            liveDot = if (fish.isRunning()) p.success else null) { onNavigateTab(StudioTab.FISHING) },
        HomeEntry("macros steps loops coords lagback water",
            "Macros", "${config.macros.size} saved • Step builder",
            if (mcCtrl.isRunning()) (if (mcCtrl.isPaused()) "Paused" else "Active") else "${config.macros.size}",
            liveDot = when {
                mcCtrl.isPaused() -> p.amber
                mcCtrl.isRunning() -> p.success
                else -> null
            }) { onNavigateTab(StudioTab.MACROS) },
        HomeEntry("recorder record playback speed humanize trim",
            "Macro Recorder", "${rec.recordings.size} recordings • Humanized replay",
            when {
                rec.isRecording() || rec.isArmed() -> "Rec"
                rec.isPlaying() -> "Play"
                else -> "${rec.recordings.size}"
            },
            liveDot = when {
                rec.isRecording() || rec.isArmed() -> p.danger
                rec.isPlaying() -> p.success
                else -> null
            }) { onNavigateTab(StudioTab.RECORDER) },
        HomeEntry("presets key holder double tap alt form yaw pitch",
            "Presets", "${config.presets.size} presets • View & key holders",
            if (holder.isPresetActive()) "Active" else "${config.presets.size}",
            liveDot = if (holder.isPresetActive()) p.success else null) { onNavigateTab(StudioTab.PRESETS) },
        HomeEntry("keybinds hotkeys shortcuts mouse button rebind",
            "Keybinds", "In-mod shortcuts & mouse buttons", "") { onNavigateTab(StudioTab.KEYBINDS) },
        HomeEntry("tuning humanization natural movement glides curves arcs jitter overshoot gcd sprint",
            "Tuning", "Humanization, natural glides, movement & turn physics",
            if (config.naturalGlides) "Natural" else "Easing") { onNavigateTab(StudioTab.TUNING) }
    ).filter { q.isEmpty() || "${it.title} ${it.subtitle} ${it.keywords}".lowercase(Locale.ROOT).contains(q) }

    val settingsItems = listOf(
        HomeEntry("failsafe alert proximity player fuel heat cold pest discord webhook",
            "Failsafes & Alerts", "Inventory, fuel, heat/cold & Discord",
            if (config.playerAlertEnabled) "Armed" else "Off") { onOpenSettings(SettingsSubmenu.FAILSAFES) },
        HomeEntry("block esp farm dirt farmland flowing water highlight",
            "Block ESP", "Dirt near farmland & flowing water",
            if (config.espEnabled) "On" else "Off") { onOpenSettings(SettingsSubmenu.BLOCK_ESP) },
        HomeEntry("timer speedrun frosted glass font stats overlay",
            "Timer & Overlays", "Custom TTF speedrun timer & badges",
            if (config.timer.enabled) "On" else "Off") { onOpenSettings(SettingsSubmenu.TIMER) },
        HomeEntry("interface hud position size profile settings",
            "Interface & HUD", "HUD corner, stats overlay & UI scale", "") { onOpenSettings(SettingsSubmenu.INTERFACE) },
        HomeEntry("theme colors palette graphite slate warm hex radius font text size",
            "Theme & Colors", "Presets, corner radius, text size, font & hex colors",
            config.theme.activePreset ?: "Graphite") { onOpenSettings(SettingsSubmenu.THEME) },
        HomeEntry("hud editor drag resize move overlays",
            "HUD Editor", "Drag & resize overlays live in-game", "") { onOpenScreen(MacroslopClient.createHudEditorScreen(hostScreen)) },
        HomeEntry("commands /macroslop setview mine fish timer esp",
            "Commands", "All /macroslop commands & quick flags", "") { onNavigateTab(StudioTab.COMMANDS) }
    ).filter { q.isEmpty() || "${it.title} ${it.subtitle} ${it.keywords}".lowercase(Locale.ROOT).contains(q) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StudioText("Overview", color = p.textPrimary, size = 17, weight = FontWeight.SemiBold)
                StudioText("Wheel: ${MacroslopClient.getKeyShortLabel(MacroslopClient.getRadialWheelKey()).ifEmpty { "B" }}", color = p.textMuted, size = 11, mono = true)
            }
            StudioButton(
                label = "Size: ${config.uiSize.displayName}",
                onClick = {
                    config.uiSize = config.uiSize.next()
                    config.save()
                    onRefresh()
                },
                height = 30.dp,
                fontSize = 12
            )
        }

        if (workspaceItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioText("Workspace", color = p.textMuted, size = 12, weight = FontWeight.Medium)
                StudioTwoColGrid(workspaceItems.size, spacing = 10.dp) { idx, mod ->
                    val it = workspaceItems[idx]
                    StudioHomeCard(it.title, it.subtitle, it.onClick, it.meta, it.liveDot, mod)
                }
            }
        }

        if (settingsItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioText("Settings", color = p.textMuted, size = 12, weight = FontWeight.Medium)
                StudioTwoColGrid(settingsItems.size, spacing = 10.dp) { idx, mod ->
                    val it = settingsItems[idx]
                    StudioHomeCard(it.title, it.subtitle, it.onClick, it.meta, it.liveDot, mod)
                }
            }
        }

        if (q.isNotEmpty()) {
            if (workspaceItems.isEmpty() && settingsItems.isEmpty()) {
                StudioText("No matching sections", color = p.textMuted, size = 12)
            }
            StudioButton(
                label = "Search all settings for \"${searchQuery.trim()}\" >",
                tone = BtnTone.PRIMARY,
                modifier = Modifier.fillMaxWidth(),
                onClick = { onOpenSearchInSettings(searchQuery.trim()) }
            )
        }
    }
}

