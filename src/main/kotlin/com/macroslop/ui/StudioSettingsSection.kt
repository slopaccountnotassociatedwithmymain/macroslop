package com.macroslop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import net.minecraft.client.gui.screens.Screen
import java.util.Locale

private data class SearchSettingItem(
    val keywords: String,
    val title: String,
    val subtitle: String,
    val get: () -> Boolean,
    val set: (Boolean) -> Unit
)

@Composable
fun SettingsSection(
    config: MacroslopConfig,
    activeSubmenu: SettingsSubmenu?,
    onSelectSubmenu: (SettingsSubmenu?) -> Unit,
    searchQuery: String,
    onOpenScreen: (Screen) -> Unit,
    onNavigateTab: (StudioTab) -> Unit,
    onRefresh: () -> Unit,
    hostScreen: Screen
) {
    val p = LocalStudioPalette.current
    val q = searchQuery.trim().lowercase(Locale.ROOT)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (q.isNotEmpty()) {
            SettingsSearchResults(config, q, onRefresh)
        } else if (activeSubmenu == null) {
            // Linear Android-style root Settings list (zero nested sidebars)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioText("Settings", color = p.textPrimary, size = 18, weight = FontWeight.SemiBold)
                StudioText("Configure failsafes, overlays, theme & interface", color = p.textMuted, size = 12)
            }

            val listShape = RoundedCornerShape(p.cardRadius)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(listShape)
                    .background(p.cardBg)
                    .border(1.dp, p.border, listShape)
            ) {
                StudioListRow(
                    title = SettingsSubmenu.FAILSAFES.label,
                    subtitle = SettingsSubmenu.FAILSAFES.desc,
                    icon = SettingsSubmenu.FAILSAFES.icon,
                    meta = if (config.playerAlertEnabled) "Armed" else "Off",
                    onClick = { onSelectSubmenu(SettingsSubmenu.FAILSAFES) }
                )
                StudioListRow(
                    title = SettingsSubmenu.BLOCK_ESP.label,
                    subtitle = SettingsSubmenu.BLOCK_ESP.desc,
                    icon = SettingsSubmenu.BLOCK_ESP.icon,
                    meta = if (config.espEnabled) "On" else "Off",
                    onClick = { onSelectSubmenu(SettingsSubmenu.BLOCK_ESP) }
                )
                StudioListRow(
                    title = SettingsSubmenu.TIMER.label,
                    subtitle = SettingsSubmenu.TIMER.desc,
                    icon = SettingsSubmenu.TIMER.icon,
                    meta = if (config.timer.enabled) "On" else "Off",
                    onClick = { onSelectSubmenu(SettingsSubmenu.TIMER) }
                )
                StudioListRow(
                    title = SettingsSubmenu.INTERFACE.label,
                    subtitle = SettingsSubmenu.INTERFACE.desc,
                    icon = SettingsSubmenu.INTERFACE.icon,
                    meta = config.uiSize.displayName,
                    onClick = { onSelectSubmenu(SettingsSubmenu.INTERFACE) }
                )
                StudioListRow(
                    title = SettingsSubmenu.THEME.label,
                    subtitle = SettingsSubmenu.THEME.desc,
                    icon = SettingsSubmenu.THEME.icon,
                    meta = config.theme.activePreset ?: "Graphite",
                    showDivider = false,
                    onClick = { onSelectSubmenu(SettingsSubmenu.THEME) }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(listShape)
                    .background(p.cardBg)
                    .border(1.dp, p.border, listShape)
            ) {
                StudioListRow(
                    title = "Tuning & Humanization",
                    subtitle = "Camera glides, curves, jitter, overshoot, sprint & turn physics",
                    icon = StudioIcon.TUNING,
                    meta = if (config.naturalGlides) "Natural" else "Easing",
                    onClick = { onNavigateTab(StudioTab.TUNING) }
                )
                StudioListRow(
                    title = "HUD Editor",
                    subtitle = "Drag & resize live overlays in-game",
                    icon = StudioIcon.LAYERS,
                    onClick = { onOpenScreen(MacroslopClient.createHudEditorScreen(hostScreen)) }
                )
                StudioListRow(
                    title = "Commands",
                    subtitle = "All /macroslop commands & quick flags",
                    icon = StudioIcon.TERMINAL,
                    showDivider = false,
                    onClick = { onNavigateTab(StudioTab.COMMANDS) }
                )
            }
        } else {
            // Drilled-down category view with Concept C breadcrumb + back arrow
            StudioBreadcrumb(
                parentLabel = "Settings",
                currentLabel = activeSubmenu.label,
                onBack = { onSelectSubmenu(null) }
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioText(activeSubmenu.label, color = p.textPrimary, size = 18, weight = FontWeight.SemiBold)
                StudioText(activeSubmenu.desc, color = p.textMuted, size = 12, maxLines = 2)
            }

            when (activeSubmenu) {
                SettingsSubmenu.FAILSAFES -> FailsafeSettings(config, onRefresh)
                SettingsSubmenu.BLOCK_ESP -> BlockEspSettings(config, onRefresh)
                SettingsSubmenu.TIMER -> TimerSettings(config, onOpenScreen, onRefresh, hostScreen)
                SettingsSubmenu.INTERFACE -> InterfaceSettings(config, { onSelectSubmenu(it) }, onOpenScreen, onNavigateTab, onRefresh, hostScreen)
                SettingsSubmenu.THEME -> ThemePanel(config, onRefresh)
            }
        }
    }
}

@Composable
private fun RotationSettings(config: MacroslopConfig, onRefresh: () -> Unit) {
    StudioGroupCard("Camera Glide Physics") {
        StudioToggleRow("Natural Spring Glides", config.naturalGlides, { config.naturalGlides = it; config.save(); onRefresh() }, "Curved human-like camera motion")
        StudioSliderRow("Glide Time", config.durationSeconds, 0.08f, 1.50f, String.format(Locale.ROOT, "%.2fs", config.durationSeconds),
            { config.durationSeconds = roundStep(it, 0.05f); onRefresh() }, { config.save() })
        StudioSliderRow("Max Speed", config.maxTurnSpeedDegPerSec, 60f, 600f, "${config.maxTurnSpeedDegPerSec.toInt()}°/s",
            { config.maxTurnSpeedDegPerSec = roundStep(it, 10f); onRefresh() }, { config.save() })
        StudioSliderRow("Arc Curve", config.arcStrength, 0f, 1f, "${(config.arcStrength * 100f).toInt()}%",
            { config.arcStrength = roundStep(it, 0.05f); onRefresh() }, { config.save() })
        StudioSliderRow("Walk Smooth", config.walkTurnSmoothness, 0.06f, 0.55f, String.format(Locale.ROOT, "%.2fs", config.walkTurnSmoothness),
            { config.walkTurnSmoothness = roundStep(it, 0.01f); onRefresh() }, { config.save() })
        StudioButton("Fallback Easing: ${config.easing.displayName}", {
            config.easing = config.easing.next(); config.save(); onRefresh()
        }, modifier = Modifier.fillMaxWidth())
    }

    StudioGroupCard("Humanization & Controls") {
        StudioSliderRow("Hand Jitter", config.humanJitterStrength, 0f, 1f, "${(config.humanJitterStrength * 100f).toInt()}%",
            { config.humanJitterStrength = roundStep(it, 0.05f); onRefresh() }, { config.save() })
        StudioSliderRow("Overshoot", config.overshootStrength, 0f, 1f, "${(config.overshootStrength * 100f).toInt()}%",
            { config.overshootStrength = roundStep(it, 0.05f); onRefresh() }, { config.save() })
        StudioToggleRow("Mouse GCD Step", config.useMouseGcd, { config.useMouseGcd = it; config.save(); onRefresh() }, "Match hardware mouse sensitivity steps")
        StudioToggleRow("Cancel on Mouse Move", config.cancelOnMouseMove, { config.cancelOnMouseMove = it; config.save(); onRefresh() }, "Stop active glide if you move mouse")
        StudioToggleRow("Cardinal Pitch 0°", config.cardinalLevelsPitch, { config.cardinalLevelsPitch = it; config.save(); onRefresh() }, "Level pitch to 0° on cardinal snap")
    }
}

@Composable
private fun MovementSettings(config: MacroslopConfig, onRefresh: () -> Unit) {
    StudioGroupCard("Sprint & Key Holder") {
        StudioToggleRow("Auto Re-Sprint (Hold Ctrl)", config.continuousSprint, { config.continuousSprint = it; config.save(); onRefresh() }, "Re-sprint automatically after hitting blocks")
        StudioToggleRow("Double-Tap Hold", config.doubleTapHoldEnabled, { config.doubleTapHoldEnabled = it; config.save(); onRefresh() }, "Lock key on double-tap while Preset is active")
        StudioSliderRow("Tap Window", config.doubleTapWindowMs.toFloat(), 120f, 600f, "${config.doubleTapWindowMs}ms",
            { config.doubleTapWindowMs = roundStep(it, 10f).toInt(); onRefresh() }, { config.save() })
        StudioToggleRow("Pause Hold on GUI Open", config.keyHolderReleaseOnGui, { config.keyHolderReleaseOnGui = it; config.save(); onRefresh() }, "Release held keys when menus open")
    }
}

@Composable
private fun MiningTuningSettings(config: MacroslopConfig, onRefresh: () -> Unit) {
    val mcCfg = config.mining
    StudioGroupCard("Mining Physics & Limits") {
        StudioSliderRow("Reach", mcCfg.reach, 3.0f, 5.5f, String.format(Locale.ROOT, "%.1fm", mcCfg.reach),
            { mcCfg.reach = roundStep(it, 0.1f); onRefresh() }, { config.save() })
        StudioSliderRow("Aim Time", mcCfg.rotateDurationSec, 0.08f, 1.00f, String.format(Locale.ROOT, "%.2fs", mcCfg.rotateDurationSec),
            { mcCfg.rotateDurationSec = roundStep(it, 0.05f); onRefresh() }, { config.save() })
        StudioSliderRow("Vein Walk Radius", mcCfg.localWalkRadius.toFloat(), 6f, 24f, "${mcCfg.localWalkRadius}m",
            { mcCfg.localWalkRadius = it.toInt(); onRefresh() }, { config.save() })
        StudioSliderRow("Wrist Drift", config.miningDriftStrength, 0f, 1f, "${(config.miningDriftStrength * 100f).toInt()}%",
            { config.miningDriftStrength = roundStep(it, 0.05f); onRefresh() }, { config.save() })
        StudioSliderRow("Break Timeout", mcCfg.maxBreakTimeoutSec.toFloat(), 1f, 15f, "${mcCfg.maxBreakTimeoutSec}s",
            { mcCfg.maxBreakTimeoutSec = it.toInt(); onRefresh() }, { config.save() })
    }
    StudioGroupCard("Pathing & Safety") {
        StudioToggleRow("Local Vein Walk", mcCfg.localVeinWalk, { mcCfg.localVeinWalk = it; config.save(); onRefresh() }, "Walk to nearby vein blocks automatically")
        StudioToggleRow("3D Path Preview", mcCfg.showPathPreview, { mcCfg.showPathPreview = it; config.save(); onRefresh() }, "Render route & local A* lines")
        StudioToggleRow("Pause on GUI Open", mcCfg.stopOnGuiOpen, { mcCfg.stopOnGuiOpen = it; config.save(); onRefresh() }, "Release mining while menus are open")
        StudioToggleRow("Stop on Teleport", mcCfg.stopOnTeleport, { mcCfg.stopOnTeleport = it; config.save(); onRefresh() }, "Stop on warp or dimension change")
    }
}

@Composable
private fun MacroSettings(config: MacroslopConfig, onRefresh: () -> Unit) {
    StudioGroupCard("Playback Behavior") {
        StudioToggleRow("Auto-Stop on Teleport", config.macroStopOnTeleport, { config.macroStopOnTeleport = it; config.save(); onRefresh() }, "Stop macro on warp or >15m jump")
        StudioToggleRow("Return View on Unpause", config.returnViewOnResume, { config.returnViewOnResume = it; config.save(); onRefresh() }, "Glide back to pre-pause camera angle")
    }
    StudioGroupCard("Player Proximity Alerts") {
        StudioToggleRow("Nearby Player Alert", config.playerAlertEnabled, { config.playerAlertEnabled = it; config.save(); onRefresh() }, "Large warning banner while macroing")
        StudioSliderRow("Alert Radius", config.playerAlertRadius.toFloat(), 5f, 64f, "${config.playerAlertRadius}m",
            { config.playerAlertRadius = it.toInt(); onRefresh() }, { config.save() })
        StudioToggleRow("Player Alert Sound", config.playerAlertSound, { config.playerAlertSound = it; config.save(); onRefresh() }, "Play bell chime on alert")
        StudioToggleRow("Auto-Pause on Player", config.playerAlertAutoPause, { config.playerAlertAutoPause = it; config.save(); onRefresh() }, "Pause or stop macro when player nears")
    }
}

@Composable
private fun FailsafeSettings(config: MacroslopConfig, onRefresh: () -> Unit) {
    var hookUrl by remember(config.discordWebhookUrl) { mutableStateOf(config.discordWebhookUrl ?: "") }
    var keywords by remember(config.failsafeCustomKeywords) { mutableStateOf(config.failsafeCustomKeywords ?: "") }

    StudioGroupCard("Failsafe Triggers") {
        StudioToggleRow("Full Inventory Alert", config.failsafeFullInventory, { config.failsafeFullInventory = it; config.save(); onRefresh() }, "Warn when inventory has 0 free slots")
        StudioToggleRow("Server Restart Alert", config.failsafeServerRestart, { config.failsafeServerRestart = it; config.save(); onRefresh() }, "Pause & alert on reboot warning")
        StudioToggleRow("HP / Mob Drop Alert", config.failsafeHealthDrop, { config.failsafeHealthDrop = it; config.save(); onRefresh() }, "Pause if player loses 4+ HP quickly")
        StudioToggleRow("Pest / Visitor Alert", config.failsafePestVisitor, { config.failsafePestVisitor = it; config.save(); onRefresh() }, "Notify on garden pests or visitors")
        StudioToggleRow("Auto-Pause on Pest", config.failsafePestAutoPause, { config.failsafePestAutoPause = it; config.save(); onRefresh() }, "Pause macro if pest spawns")
        StudioToggleRow("Drill Fuel & Heat/Cold", config.failsafeDrillFuel && config.failsafeHeatCold, {
            config.failsafeDrillFuel = it; config.failsafeHeatCold = it; config.save(); onRefresh()
        }, "Warn on low drill fuel, high heat or cold")
        StudioToggleRow("Auto-Resume After GUI", config.autoResumeAfterGui, { config.autoResumeAfterGui = it; config.save(); onRefresh() }, "Resume macro 1s after closing GUI")
        StudioToggleRow("Anti-Stuck Nudge", config.antiStuckNudge, { config.antiStuckNudge = it; config.save(); onRefresh() }, "Brief jump nudge if macro stalls")
    }
    StudioGroupCard("Discord Webhook & Chat Keywords") {
        StudioToggleRow("Discord Webhook Alerts", config.discordAlertsEnabled, { config.discordAlertsEnabled = it; config.save(); onRefresh() }, "Send async alert messages to Discord")
        StudioTextField(
            value = hookUrl,
            onValueChange = { hookUrl = it.take(180); config.discordWebhookUrl = hookUrl.trim(); config.save() },
            placeholder = "https://discord.com/api/webhooks/...",
            mono = true
        )
        StudioTextField(
            value = keywords,
            onValueChange = { keywords = it.take(120); config.failsafeCustomKeywords = keywords; config.save() },
            placeholder = "Chat keywords (comma-separated, e.g. admin,check,mod)"
        )
    }
}

@Composable
private fun BlockEspSettings(config: MacroslopConfig, onRefresh: () -> Unit) {
    val p = LocalStudioPalette.current
    var dirtHex by remember(config.espDirtColor) { mutableStateOf(com.macroslop.config.ThemeConfig.toHex(config.espDirtColor)) }
    var waterHex by remember(config.espWaterColor) { mutableStateOf(com.macroslop.config.ThemeConfig.toHex(config.espWaterColor)) }

    StudioGroupCard("Farm Block ESP") {
        StudioToggleRow("Enable Farm Block ESP", config.espEnabled, {
            config.espEnabled = it; config.save(); MacroslopClient.getFarmEsp().requestImmediateScan(); onRefresh()
        }, "Block-only overlay for farm building (/macroslop esp)")
        StudioToggleRow("Dirt Near Farmland", config.espDirtNearFarmland, {
            config.espDirtNearFarmland = it; config.save(); MacroslopClient.getFarmEsp().requestImmediateScan(); onRefresh()
        }, "4-block horizontal radius around farmland")
        StudioToggleRow("Flowing Water", config.espFlowingWater, {
            config.espFlowingWater = it; config.save(); MacroslopClient.getFarmEsp().requestImmediateScan(); onRefresh()
        }, "Highlight non-source water blocks")
        StudioToggleRow("Through Walls", config.espThroughWalls, { config.espThroughWalls = it; config.save(); onRefresh() }, "Render on top of terrain")
        StudioButton("Scan Radius: ${config.espRadius}m", {
            val radii = listOf(12, 16, 24, 32, 48)
            val i = radii.indexOf(config.espRadius)
            config.espRadius = radii[(i + 1) % radii.size]
            config.save(); MacroslopClient.getFarmEsp().requestImmediateScan(); onRefresh()
        }, modifier = Modifier.fillMaxWidth())

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HexColorInput("Dirt Highlight", dirtHex, Color(config.espDirtColor), { v ->
                dirtHex = v.take(7)
                com.macroslop.config.ThemeConfig.parseHex(dirtHex, 0xFF)?.let { config.espDirtColor = it; config.save(); onRefresh() }
            }, Modifier.weight(1f))
            HexColorInput("Flowing Water", waterHex, Color(config.espWaterColor), { v ->
                waterHex = v.take(7)
                com.macroslop.config.ThemeConfig.parseHex(waterHex, 0xFF)?.let { config.espWaterColor = it; config.save(); onRefresh() }
            }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun TimerSettings(
    config: MacroslopConfig,
    onOpenScreen: (Screen) -> Unit,
    onRefresh: () -> Unit,
    hostScreen: Screen
) {
    val timer = MacroslopClient.getTimerController()
    val tc = config.timer
    var runHex by remember(tc.runningColor) { mutableStateOf(com.macroslop.config.ThemeConfig.toHex(tc.runningColor)) }
    var pauseHex by remember(tc.pausedColor) { mutableStateOf(com.macroslop.config.ThemeConfig.toHex(tc.pausedColor)) }

    StudioGroupCard("Speedrun Timer") {
        StudioToggleRow("Timer HUD", tc.enabled, { tc.enabled = it; config.save(); onRefresh() }, "Monochrome floating TTF overlay")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioButton(if (timer.isRunning()) "Pause Timer" else "Start Timer", { timer.toggleStartPause(config); onRefresh() },
                tone = if (timer.isRunning()) BtnTone.DANGER else BtnTone.SUCCESS, modifier = Modifier.weight(1f))
            StudioButton("Reset Timer", { timer.reset(); onRefresh() }, modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioButton("Font: ${tc.font.displayName}", { tc.font = tc.font.next(); config.save(); onRefresh() }, tone = BtnTone.PRIMARY, modifier = Modifier.weight(1f))
            StudioButton("BG: ${tc.background.displayName}", { tc.background = tc.background.next(); config.save(); onRefresh() }, modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioButton(tc.position.displayName, { tc.position = tc.position.next(); config.save(); onRefresh() }, modifier = Modifier.weight(1f))
            StudioButton(String.format(Locale.ROOT, "Scale: %.1fx", tc.scale), {
                val scales = listOf(1.0f, 1.5f, 2.0f, 2.5f, 3.0f)
                val i = scales.indexOfFirst { kotlin.math.abs(it - tc.scale) < 0.1f }.coerceAtLeast(0)
                tc.scale = scales[(i + 1) % scales.size]
                config.hudLayout?.timerHud?.scale = tc.scale
                config.save(); onRefresh()
            }, modifier = Modifier.weight(1f))
        }
        StudioSliderRow("BG Opacity", tc.bgOpacity, 0f, 1f, "${(tc.bgOpacity * 100f).toInt()}%",
            { tc.bgOpacity = roundStep(it, 0.05f); onRefresh() }, { config.save() })
        StudioToggleRow("Show Centiseconds (.00)", tc.showMillis, { tc.showMillis = it; config.save(); onRefresh() })
        StudioToggleRow("Text Shadow", tc.textShadow, { tc.textShadow = it; config.save(); onRefresh() })
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HexColorInput("Running Color", runHex, Color(tc.runningColor), { v ->
                runHex = v.take(7)
                com.macroslop.config.ThemeConfig.parseHex(runHex, 0xFF)?.let { tc.runningColor = it; config.save(); onRefresh() }
            }, Modifier.weight(1f))
            HexColorInput("Paused Color", pauseHex, Color(tc.pausedColor), { v ->
                pauseHex = v.take(7)
                com.macroslop.config.ThemeConfig.parseHex(pauseHex, 0xFF)?.let { tc.pausedColor = it; config.save(); onRefresh() }
            }, Modifier.weight(1f))
        }
        StudioButton("Move / Resize Timer in HUD Editor >", { onOpenScreen(MacroslopClient.createHudEditorScreen(hostScreen)) }, tone = BtnTone.PRIMARY, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun InterfaceSettings(
    config: MacroslopConfig,
    onSelectSubmenu: (SettingsSubmenu) -> Unit,
    onOpenScreen: (Screen) -> Unit,
    onNavigateTab: (StudioTab) -> Unit,
    onRefresh: () -> Unit,
    hostScreen: Screen
) {
    StudioGroupCard("Interface & Layout") {
        StudioToggleRow("Show HUD Badges", config.keyHolderShowHud, { config.keyHolderShowHud = it; config.save(); onRefresh() }, "Active preset & macro status pills")
        StudioToggleRow("Stats & Coords HUD", config.showStatsHud, { config.showStatsHud = it; config.save(); onRefresh() }, "Pitch/Yaw, XYZ, Rates & Active Commission")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioButton("HUD Corner: ${config.hudPosition.displayName}", { config.hudPosition = config.hudPosition.next(); config.save(); onRefresh() }, modifier = Modifier.weight(1f))
            StudioButton("UI Size: ${config.uiSize.displayName}", { config.uiSize = config.uiSize.next(); config.save(); onRefresh() }, modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioButton("Open HUD Editor >", { onOpenScreen(MacroslopClient.createHudEditorScreen(hostScreen)) }, tone = BtnTone.PRIMARY, modifier = Modifier.weight(1f))
            StudioButton("Theme & Colors >", { onSelectSubmenu(SettingsSubmenu.THEME) }, modifier = Modifier.weight(1f))
        }
        StudioButton("Configure Keybinds >", { onNavigateTab(StudioTab.KEYBINDS) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun ThemePanel(config: MacroslopConfig, onRefresh: () -> Unit) {
    val p = LocalStudioPalette.current
    val t = config.theme

    StudioGroupCard("Shape, Font & Scale") {
        StudioSliderRow(
            label = "Text Size",
            value = t.textScale,
            min = 0.80f,
            max = 1.80f,
            valueText = "${(t.textScale * 100f).toInt()}%",
            onValueChange = { t.textScale = roundStep(it, 0.05f); onRefresh() },
            onValueChangeFinished = { config.save() }
        )
        StudioSliderRow(
            label = "UI Scale",
            value = t.uiScale,
            min = 0.75f,
            max = 1.50f,
            valueText = "${(t.uiScale * 100f).toInt()}%",
            onValueChange = { t.uiScale = roundStep(it, 0.05f); onRefresh() },
            onValueChangeFinished = { config.save() }
        )
        val radLabel = when {
            t.cornerRadius <= 5.0f -> "Sharp (4dp)"
            t.cornerRadius <= 9.5f -> "Studio (8dp)"
            else -> "Soft (11dp)"
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton("Corners: $radLabel", {
                t.cornerRadius = when {
                    t.cornerRadius <= 5.0f -> 8.0f
                    t.cornerRadius <= 9.5f -> 11.0f
                    else -> 4.0f
                }
                config.save(); onRefresh()
            }, modifier = Modifier.weight(1f), fontSize = 12)
            StudioButton("Font: ${if (t.useSmoothFont) "JetBrains Mono" else "Minecraft (Pack)"}", {
                t.useSmoothFont = !t.useSmoothFont; config.save(); onRefresh()
            }, modifier = Modifier.weight(1f), fontSize = 12)
        }
        StudioButton("Window Size: ${config.uiSize.displayName}", {
            config.uiSize = config.uiSize.next(); config.save(); onRefresh()
        }, modifier = Modifier.fillMaxWidth(), fontSize = 12)
    }

    val presets = listOf(
        Triple("Graphite", "Matte carbon & cobalt", Color(0xFF3B82F6)),
        Triple("Slate", "Cool charcoal & sky blue", Color(0xFF38BDF8)),
        Triple("Warm", "Warm stone & amber", Color(0xFFE09145)),
        Triple("SBO Dark", "Classic dark slate & cyan", Color(0xFF38BDF8)),
        Triple("Midnight Blue", "Deep navy & soft cobalt", Color(0xFF60A5FA)),
        Triple("Emerald", "Dark forest & mint green", Color(0xFF10B981)),
        Triple("Amethyst", "Rich purple & magenta", Color(0xFFC084FC)),
        Triple("Crimson", "Dark ruby & coral red", Color(0xFFF43F5E)),
        Triple("Obsidian", "Pure monochrome stealth", Color(0xFFE2E8F0))
    )

    StudioGroupCard("Theme Presets") {
        StudioTwoColGrid(presets.size, spacing = 10.dp) { idx, mod ->
            val (name, desc, accent) = presets[idx]
            val active = name.equals(t.activePreset, ignoreCase = true)
            StudioHomeCard(
                title = name,
                subtitle = desc,
                meta = if (active) "Active" else "",
                liveDot = accent,
                modifier = mod,
                onClick = { t.applyPreset(name); config.save(); onRefresh() }
            )
        }
    }

    data class ColorEntry(val label: String, val alpha: Int, val get: () -> Int, val set: (Int) -> Unit)
    val fields = listOf(
        ColorEntry("Window BG", 0xF5, { t.shellBg }, { t.shellBg = it }),
        ColorEntry("Card BG", 0xF2, { t.cardBg }, { t.cardBg = it }),
        ColorEntry("Borders", 0xFF, { t.border }, { t.border = it }),
        ColorEntry("Primary Accent", 0xFF, { t.primary }, { t.primary = it }),
        ColorEntry("Macro Accent", 0xFF, { t.secondary }, { t.secondary = it }),
        ColorEntry("Success", 0xFF, { t.success }, { t.success = it }),
        ColorEntry("Danger", 0xFF, { t.danger }, { t.danger = it }),
        ColorEntry("Primary Text", 0xFF, { t.textPrimary }, { t.textPrimary = it }),
        ColorEntry("Muted Text", 0xFF, { t.textMuted }, { t.textMuted = it })
    )

    StudioGroupCard("Custom Hex Colors") {
        StudioTwoColGrid(fields.size) { idx, mod ->
            val f = fields[idx]
            var hex by remember(f.get()) { mutableStateOf(com.macroslop.config.ThemeConfig.toHex(f.get())) }
            HexColorInput(
                label = f.label,
                hex = hex,
                previewColor = Color((f.get() and 0xFFFFFF) or 0xFF000000.toInt()),
                onHexChange = { v ->
                    hex = v.take(7)
                    com.macroslop.config.ThemeConfig.parseHex(hex, f.alpha)?.let {
                        f.set(it); t.activePreset = "Custom"; config.save(); onRefresh()
                    }
                },
                modifier = mod
            )
        }
        Spacer(Modifier.height(4.dp))
        StudioButton("Reset to Graphite Default", {
            t.applyPreset("Graphite"); t.cornerRadius = 3.5f; config.save(); onRefresh()
        }, tone = BtnTone.DANGER)
    }
}

@Composable
private fun HexColorInput(
    label: String,
    hex: String,
    previewColor: Color,
    onHexChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalStudioPalette.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        StudioText(label, color = p.textMuted, size = 10)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(p.btnRadius))
                    .background(previewColor)
                    .border(1.dp, p.border, RoundedCornerShape(p.btnRadius))
            )
            StudioTextField(hex, onHexChange, "#RRGGBB", modifier = Modifier.weight(1f), mono = true)
        }
    }
}

@Composable
private fun SettingsSearchResults(config: MacroslopConfig, q: String, onRefresh: () -> Unit) {
    val all = listOf(
        SearchSettingItem("natural spring glides rotation curve", "Natural Spring Glides", "Smooth curved physics turns", { config.naturalGlides }, { config.naturalGlides = it }),
        SearchSettingItem("mouse gcd step sensitivity human", "Mouse GCD Step", "Match hardware mouse sensitivity steps", { config.useMouseGcd }, { config.useMouseGcd = it }),
        SearchSettingItem("cancel mouse move rotation", "Cancel on Mouse Move", "Stop glide if you move mouse", { config.cancelOnMouseMove }, { config.cancelOnMouseMove = it }),
        SearchSettingItem("sprint re-sprint ctrl movement", "Auto Re-Sprint (Ctrl)", "Keep sprinting after hitting blocks", { config.continuousSprint }, { config.continuousSprint = it }),
        SearchSettingItem("double tap hold preset movement", "Double-Tap Hold", "Lock key on double tap", { config.doubleTapHoldEnabled }, { config.doubleTapHoldEnabled = it }),
        SearchSettingItem("pause hold gui menus safety", "Pause Hold on GUI", "Release keys when menus open", { config.keyHolderReleaseOnGui }, { config.keyHolderReleaseOnGui = it }),
        SearchSettingItem("mining lookahead next block", "Mining: Block Lookahead", "Pre-select next vein block", { config.mining.nextBlockLookahead }, { config.mining.nextBlockLookahead = it }),
        SearchSettingItem("mining clustering sweep vein", "Mining: Vein Clustering", "Prefer adjacent vein blocks", { config.mining.veinClustering }, { config.mining.veinClustering = it }),
        SearchSettingItem("mining precision particle track", "Mining: Precision Miner", "Track particles on active block", { config.mining.precisionMinerTrack }, { config.mining.precisionMinerTrack = it }),
        SearchSettingItem("mining center feet waypoint block", "Mining: Center on Waypoints", "Nudge feet onto waypoint center", { config.mining.centerToBlock }, { config.mining.centerToBlock = it }),
        SearchSettingItem("mining chest treasure powder", "Mining: Auto Chests", "Open Powder treasure chests", { config.mining.autoTreasureChest }, { config.mining.autoTreasureChest = it }),
        SearchSettingItem("mining commission priority titanium", "Mining: Comm Priority", "Auto-focus Ti on Ti commission", { config.mining.autoCommissionPriority }, { config.mining.autoCommissionPriority = it }),
        SearchSettingItem("fishing sea creature alert pause", "Fishing: Sea Creature Alert", "Chime & swap slot on creature", { config.fishing.seaCreatureAlert }, { config.fishing.seaCreatureAlert = it }),
        SearchSettingItem("macro auto resume gui unpause", "Auto-Resume After GUI", "Resume 1s after closing GUI", { config.autoResumeAfterGui }, { config.autoResumeAfterGui = it }),
        SearchSettingItem("macro anti stuck nudge jump", "Anti-Stuck Nudge", "Brief jump nudge if stalled", { config.antiStuckNudge }, { config.antiStuckNudge = it }),
        SearchSettingItem("player alert nearby sound pause", "Nearby Player Alert", "Warning banner while macroing", { config.playerAlertEnabled }, { config.playerAlertEnabled = it }),
        SearchSettingItem("failsafe full inventory slots", "Full Inventory Alert", "Alert when 0 free slots", { config.failsafeFullInventory }, { config.failsafeFullInventory = it }),
        SearchSettingItem("failsafe drill fuel lore", "Drill Fuel Failsafe", "Alert on low drill fuel", { config.failsafeDrillFuel }, { config.failsafeDrillFuel = it }),
        SearchSettingItem("failsafe pest visitor pause", "Pest / Visitor Alert", "Alert on pest/visitor chat", { config.failsafePestVisitor }, { config.failsafePestVisitor = it }),
        SearchSettingItem("discord webhook alert remote", "Discord Alerts", "Send webhook on alerts", { config.discordAlertsEnabled }, { config.discordAlertsEnabled = it }),
        SearchSettingItem("hud badges status interface", "Show HUD Badges", "Active macro & preset pills", { config.keyHolderShowHud }, { config.keyHolderShowHud = it }),
        SearchSettingItem("hud stats coords pitch yaw rates", "Stats & Coords HUD", "XYZ, Angles, Rates & Comm", { config.showStatsHud }, { config.showStatsHud = it }),
        SearchSettingItem("timer hud livesplit monochrome", "Timer HUD", "Show monochrome speedrun timer", { config.timer.enabled }, { config.timer.enabled = it }),
        SearchSettingItem("esp dirt farmland water block", "Farm Block ESP", "Highlight dirt & flowing water", { config.espEnabled }, { config.espEnabled = it; MacroslopClient.getFarmEsp().requestImmediateScan() })
    ).filter { it.keywords.contains(q) || it.title.lowercase(Locale.ROOT).contains(q) || it.subtitle.lowercase(Locale.ROOT).contains(q) }

    StudioGroupCard("Search Results (${all.size})") {
        if (all.isEmpty()) {
            StudioText("No matching settings for \"$q\".", color = LocalStudioPalette.current.textMuted, size = 11)
        } else {
            all.forEach { item ->
                StudioToggleRow(item.title, item.get(), { item.set(it); config.save(); onRefresh() }, item.subtitle)
            }
        }
    }
}

@Composable
fun CommandsSection(onNavigateTab: (StudioTab) -> Unit) {
    val p = LocalStudioPalette.current
    var subTab by remember { mutableIntStateOf(0) }

    val commands = listOf(
        "/macroslop" to "Open Macroslop",
        "/macroslop hud  •  /macroslop keys" to "Open HUD Editor or Keybinds directly",
        "/macroslop route add  •  /macroslop profile <name>" to "Drop route waypoint or switch profile",
        "/macroslop timer [reset|toggle]" to "Start/pause, reset, or hide the speedrun timer",
        "/macroslop fish  •  /macroslop mine" to "Start / stop Fishing Macro or Mining Macro",
        "/macroslop rec  •  /macroslop play" to "Arm live recorder or replay selected recording",
        "/macroslop esp" to "Toggle Farm Block ESP (dirt near farmland & flowing water)",
        "/macroslop setview <pitch> <yaw> [sec]" to "Smoothly rotate camera to pitch & yaw",
    )

    val hotkeys = listOf(
        "V  (Open UI)" to "Open the Macroslop Hub",
        "B  (Hold Radial Wheel)" to "Pick Presets or Macros (Right-Click / Tab to swap)",
        "H  (Start / Stop Preset)" to "Activate or stop the chosen Preset",
        "G  (Swap Form)" to "Swap Preset between Primary and Alternative Form",
        "M  (Start / Stop Macro)" to "Run or stop the chosen Macro",
        "P  (Pause)  •  K (Lock Mouse)  •  J (Return View)" to "Live Macro playback controls"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubTabBar(listOf("Commands", "Hotkeys"), subTab, { subTab = it })
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (subTab == 1) {
                StudioButton("Open Interactive Keybinds Editor >", { onNavigateTab(StudioTab.KEYBINDS) }, tone = BtnTone.PRIMARY, modifier = Modifier.fillMaxWidth())
            }
            StudioGroupCard(if (subTab == 0) "Chat Commands" else "Default Hotkeys") {
                val rows = if (subTab == 0) commands else hotkeys
                rows.forEach { (cmd, desc) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(p.btnRadius))
                            .background(p.sidebarBg)
                            .border(1.dp, p.border, RoundedCornerShape(p.btnRadius))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        StudioText(cmd, color = if (subTab == 0) p.success else p.primary, size = 11, mono = true)
                        StudioText(desc, color = p.textMuted, size = 10, maxLines = 2)
                    }
                }
            }
        }
    }
}
