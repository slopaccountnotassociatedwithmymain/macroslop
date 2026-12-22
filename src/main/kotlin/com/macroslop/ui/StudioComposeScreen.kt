package com.macroslop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mojang.blaze3d.platform.InputConstants
import com.macroslop.*
import kotlinx.coroutines.delay
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.util.Mth
import org.polyfrost.compose.minecraft.screen.ComposeScreen
import java.util.Locale

class StudioComposeScreen @JvmOverloads constructor(
    private val parentScreen: Screen? = null,
    initialTab: StudioTab = StudioTab.HOME,
    initialSettingsSubmenu: SettingsSubmenu? = null
) : ComposeScreen() {

    private var activeTabState by mutableStateOf(initialTab)
    private var settingsSubmenuState by mutableStateOf(initialSettingsSubmenu)
    private var searchQueryState by mutableStateOf("")
    private var listeningKeybindState by mutableStateOf<MacroslopClient.KeybindEntry?>(null)
    private var revisionState by mutableIntStateOf(0)

    override fun blurAlpha(): Float = 1.0f

    override fun onClose() {
        listeningKeybindState = null
        MacroslopClient.getConfig()?.save()
        client.gui.setScreen(parentScreen)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val listening = listeningKeybindState
        if (listening != null) {
            if (event.key() == InputConstants.KEY_ESCAPE) {
                listening.mapping().setKey(InputConstants.UNKNOWN)
            } else {
                listening.mapping().setKey(InputConstants.getKey(event))
            }
            KeyMapping.resetMapping()
            Minecraft.getInstance().options?.save()
            listeningKeybindState = null
            revisionState++
            return true
        }
        return super.keyPressed(event)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val listening = listeningKeybindState
        if (listening != null) {
            val mouseKey = InputConstants.Type.MOUSE.getOrCreate(event.button())
            listening.mapping().setKey(mouseKey)
            KeyMapping.resetMapping()
            Minecraft.getInstance().options?.save()
            listeningKeybindState = null
            revisionState++
            return true
        }
        return super.mouseClicked(event, doubleClick)
    }

    private fun stopAllAutomation() {
        com.macroslop.core.AutomationManager.stopAll()
        revisionState++
    }

    @Composable
    override fun compose() {
        val config = MacroslopClient.getConfig() ?: return
        var liveTick by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(150)
                liveTick++
            }
        }

        // Read revisionState so any mutation triggers immediate recomposition everywhere
        val rev = revisionState
        val palette = remember(rev) { StudioPalette.fromConfig(config, rev) }
        val baseDensity = LocalDensity.current
        val textScale = config.theme.textScale.coerceIn(0.80f, 1.80f)
        val uiScale = config.theme.uiScale.coerceIn(0.75f, 1.50f)
        val scaledDensity = Density(
            density = baseDensity.density * uiScale,
            fontScale = baseDensity.fontScale * textScale
        )

        CompositionLocalProvider(
            LocalStudioPalette provides palette,
            LocalDensity provides scaledDensity
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x6606080B)),
                contentAlignment = Alignment.Center
            ) {
                val (targetW, targetH) = when (config.uiSize) {
                    com.macroslop.config.UiSize.COMPACT -> 900.dp to 560.dp
                    com.macroslop.config.UiSize.STANDARD, null -> 1080.dp to 660.dp
                    com.macroslop.config.UiSize.LARGE -> 1240.dp to 760.dp
                    com.macroslop.config.UiSize.FULL -> (maxWidth - 24.dp) to (maxHeight - 24.dp)
                }
                val winW = minOf(targetW, (maxWidth - 24.dp).coerceAtLeast(620.dp))
                val winH = minOf(targetH, (maxHeight - 24.dp).coerceAtLeast(400.dp))
                val inspectorOpen = config.theme.inspectorOpen && winW >= 780.dp
                val shellShape = RoundedCornerShape(palette.shellRadius)

                Row(
                    modifier = Modifier
                        .size(winW, winH)
                        .shadow(24.dp, shellShape, clip = false)
                        .clip(shellShape)
                        .background(palette.shellBg)
                        .border(1.dp, palette.border, shellShape)
                ) {
                    // Pane 1: Left Navigation Rail
                    LeftRail(
                        config = config,
                        activeTab = activeTabState,
                        onSelectTab = {
                            activeTabState = it
                            if (it == StudioTab.SETTINGS) settingsSubmenuState = null
                            listeningKeybindState = null
                        },
                        onSwitchProfile = {
                            MacroslopClient.switchProfile(config.activeProfile.next())
                            revisionState++
                        },
                        onOpenHudEditor = {
                            client.gui.setScreen(MacroslopClient.createHudEditorScreen(this@StudioComposeScreen))
                        }
                    )

                    Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(palette.border))

                    // Pane 2: Center Workspace (+ Concept C top command bar & bottom bar when inspector collapsed)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        // Top global command/search bar (Concept C hybrid)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val hint = when (activeTabState) {
                                StudioTab.KEYBINDS -> "Search keybinds"
                                StudioTab.SETTINGS -> "Search settings"
                                StudioTab.TUNING -> "Search tuning & humanization"
                                else -> "Search settings, routes, keybinds"
                            }
                            StudioTextField(
                                value = searchQueryState,
                                onValueChange = { searchQueryState = it },
                                placeholder = hint,
                                leadingIcon = StudioIcon.SEARCH,
                                modifier = Modifier.weight(1f)
                            )
                            if (searchQueryState.isNotEmpty()) {
                                StudioButton(
                                    label = "Clear",
                                    tone = BtnTone.GHOST,
                                    height = 30.dp,
                                    fontSize = 12,
                                    onClick = { searchQueryState = "" }
                                )
                            }
                            if (winW >= 880.dp) {
                                val wheelKey = MacroslopClient.getKeyShortLabel(MacroslopClient.getRadialWheelKey()).ifEmpty { "B" }
                                StudioKeycapHint(wheelKey, "wheel")
                            }
                            // Collapsible Right Status Sidebar toggle
                            if (winW >= 780.dp) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(palette.btnRadius))
                                        .background(if (inspectorOpen) palette.raisedBg else palette.cardBg)
                                        .border(1.dp, if (inspectorOpen) StudioPalette.mix(palette.border, palette.primary, 0.45f) else palette.border, RoundedCornerShape(palette.btnRadius))
                                        .clickable {
                                            config.theme.inspectorOpen = !config.theme.inspectorOpen
                                            config.save()
                                            revisionState++
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    StudioVectorIcon(
                                        StudioIcon.PANEL_RIGHT,
                                        color = if (inspectorOpen) palette.textPrimary else palette.textMuted,
                                        size = 15.dp
                                    )
                                }
                            }
                            if (!inspectorOpen) {
                                StudioButton(
                                    label = "x",
                                    tone = BtnTone.GHOST,
                                    height = 30.dp,
                                    fontSize = 13,
                                    onClick = { onClose() }
                                )
                            }
                        }
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))

                        // Active center section
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when (activeTabState) {
                                StudioTab.HOME -> HomeSection(
                                    config = config,
                                    searchQuery = searchQueryState,
                                    onNavigateTab = { activeTabState = it; searchQueryState = "" },
                                    onOpenSettings = { sub ->
                                        settingsSubmenuState = sub
                                        activeTabState = StudioTab.SETTINGS
                                        searchQueryState = ""
                                    },
                                    onOpenSearchInSettings = { q ->
                                        searchQueryState = q
                                        activeTabState = StudioTab.SETTINGS
                                    },
                                    onOpenScreen = { client.gui.setScreen(it) },
                                    onRefresh = { revisionState++ },
                                    hostScreen = this@StudioComposeScreen
                                )
                                StudioTab.MINING -> MiningSection(
                                    config = config,
                                    onOpenScreen = { client.gui.setScreen(it) },
                                    onRefresh = { revisionState++ },
                                    hostScreen = this@StudioComposeScreen
                                )
                                StudioTab.FISHING -> FishingSection(
                                    config = config,
                                    onRefresh = { revisionState++ }
                                )
                                StudioTab.MACROS -> MacrosSection(
                                    config = config,
                                    initialSubTab = 0,
                                    onOpenScreen = { client.gui.setScreen(it) },
                                    onStopAll = { stopAllAutomation() },
                                    onRefresh = { revisionState++ },
                                    hostScreen = this@StudioComposeScreen
                                )
                                StudioTab.RECORDER -> MacrosSection(
                                    config = config,
                                    initialSubTab = 1,
                                    onOpenScreen = { client.gui.setScreen(it) },
                                    onStopAll = { stopAllAutomation() },
                                    onRefresh = { revisionState++ },
                                    hostScreen = this@StudioComposeScreen
                                )
                                StudioTab.PRESETS -> PresetsSection(
                                    config = config,
                                    onOpenScreen = { client.gui.setScreen(it) },
                                    onRefresh = { revisionState++ },
                                    hostScreen = this@StudioComposeScreen
                                )
                                StudioTab.KEYBINDS -> KeybindsSection(
                                    searchQuery = searchQueryState,
                                    listeningEntry = listeningKeybindState,
                                    onStartListening = { listeningKeybindState = it },
                                    onRefresh = { revisionState++ }
                                )
                                StudioTab.TUNING -> TuningSection(
                                    config = config,
                                    onRefresh = { revisionState++ }
                                )
                                StudioTab.SETTINGS -> SettingsSection(
                                    config = config,
                                    activeSubmenu = settingsSubmenuState,
                                    onSelectSubmenu = { settingsSubmenuState = it; searchQueryState = "" },
                                    searchQuery = searchQueryState,
                                    onOpenScreen = { client.gui.setScreen(it) },
                                    onNavigateTab = { activeTabState = it; searchQueryState = "" },
                                    onRefresh = { revisionState++ },
                                    hostScreen = this@StudioComposeScreen
                                )
                                StudioTab.COMMANDS -> CommandsSection(
                                    onNavigateTab = { activeTabState = it }
                                )
                            }
                        }

                        // Concept C Bottom Status Bar when Right Inspector is collapsed
                        if (!inspectorOpen) {
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))
                            BottomStatusBar(
                                config = config,
                                activeTab = activeTabState,
                                liveTick = liveTick,
                                onOpenHudEditor = { client.gui.setScreen(MacroslopClient.createHudEditorScreen(this@StudioComposeScreen)) },
                                onStopAll = { stopAllAutomation() },
                                onRefresh = { revisionState++ }
                            )
                        }
                    }

                    // Pane 3: Collapsible Live Right Inspector
                    if (inspectorOpen) {
                        Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(palette.border))
                        RightInspector(
                            config = config,
                            activeTab = activeTabState,
                            liveTick = liveTick,
                            onClose = { onClose() },
                            onCollapse = {
                                config.theme.inspectorOpen = false
                                config.save()
                                revisionState++
                            },
                            onStopAll = { stopAllAutomation() },
                            onOpenTheme = {
                                settingsSubmenuState = SettingsSubmenu.THEME
                                activeTabState = StudioTab.SETTINGS
                                searchQueryState = ""
                            },
                            onRefresh = { revisionState++ }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LeftRail(
    config: MacroslopConfig,
    activeTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit,
    onSwitchProfile: () -> Unit,
    onOpenHudEditor: () -> Unit
) {
    val p = LocalStudioPalette.current
    val navTabs = listOf(
        StudioTab.HOME to StudioIcon.HOME,
        StudioTab.MINING to StudioIcon.MINING,
        StudioTab.FISHING to StudioIcon.FISHING,
        StudioTab.MACROS to StudioIcon.MACROS,
        StudioTab.RECORDER to StudioIcon.RECORDER,
        StudioTab.PRESETS to StudioIcon.PRESETS,
        StudioTab.KEYBINDS to StudioIcon.KEYBINDS,
        StudioTab.TUNING to StudioIcon.TUNING,
        StudioTab.SETTINGS to StudioIcon.SETTINGS
    )

    Column(
        modifier = Modifier
            .width(206.dp)
            .fillMaxHeight()
            .background(p.sidebarBg)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                StudioText("Macroslop", color = p.textPrimary, size = 14, weight = FontWeight.SemiBold)
                StudioText("v10.5", color = p.textMuted, size = 11, mono = true)
            }

            Spacer(Modifier.height(6.dp))
            navTabs.forEach { (tab, icon) ->
                StudioRailItem(
                    label = tab.label,
                    selected = tab == activeTab,
                    icon = icon,
                    onClick = { onSelectTab(tab) }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
            Spacer(Modifier.height(2.dp))
            StudioButton(
                label = "Profile: ${config.activeProfile.displayName}",
                onClick = onSwitchProfile,
                modifier = Modifier.fillMaxWidth(),
                height = 32.dp,
                fontSize = 12
            )
            StudioButton(
                label = "HUD Editor",
                onClick = onOpenHudEditor,
                modifier = Modifier.fillMaxWidth(),
                height = 32.dp,
                fontSize = 12
            )
            val fc = MacroslopClient.getFreecamController()
            val fcOn = fc.isActive()
            StudioButton(
                label = if (fcOn) "Freecam: ON" else "Macro Freecam",
                keycap = MacroslopClient.getKeyShortLabel(MacroslopClient.getFreecamToggleKey()),
                tone = if (fcOn) BtnTone.PRIMARY else BtnTone.DEFAULT,
                onClick = { fc.toggle(); Minecraft.getInstance().gui.setScreen(null) },
                modifier = Modifier.fillMaxWidth(),
                height = 32.dp,
                fontSize = 12
            )
        }
    }
}

@Composable
private fun BottomStatusBar(
    config: MacroslopConfig,
    activeTab: StudioTab,
    liveTick: Int,
    onOpenHudEditor: () -> Unit,
    onStopAll: () -> Unit,
    onRefresh: () -> Unit
) {
    val p = LocalStudioPalette.current
    @Suppress("UNUSED_VARIABLE")
    val tick = liveTick

    val mc = Minecraft.getInstance()
    val miner = MacroslopClient.getMiningController()
    val fish = MacroslopClient.getFishingController()
    val macroCtrl = MacroslopClient.getMacroController()
    val rec = MacroslopClient.getRecorderController()
    val holder = MacroslopClient.getKeyHolder()

    val isMiningCtx = activeTab == StudioTab.MINING ||
        (activeTab != StudioTab.FISHING && activeTab != StudioTab.MACROS && activeTab != StudioTab.RECORDER &&
            config.activeProfile == com.macroslop.config.ActivityProfile.MINING)
    val isFishingCtx = activeTab == StudioTab.FISHING ||
        (activeTab != StudioTab.MINING && activeTab != StudioTab.MACROS && activeTab != StudioTab.RECORDER &&
            config.activeProfile == com.macroslop.config.ActivityProfile.FISHING)

    val anyRunning = miner.isRunning() || fish.isRunning() || macroCtrl.isRunning() || rec.isPlaying() || holder.isPresetActive()
    val dotColor = when {
        rec.isRecording() || rec.isArmed() -> p.danger
        macroCtrl.isPaused() -> p.amber
        anyRunning -> p.success
        else -> p.textMuted
    }
    val pitch = mc.player?.xRot ?: 0f
    val yaw = mc.player?.let { Mth.wrapDegrees(it.yRot) } ?: 0f
    val summary = when {
        miner.isRunning() -> "Mining  •  ${formatIntComma(miner.blocksPerHour.toInt())} blk/h"
        fish.isRunning() -> "Fishing  •  ${fish.catchCount} caught"
        macroCtrl.isRunning() -> if (macroCtrl.isPaused()) "Macro Paused" else "Macro Running"
        rec.isRecording() -> "Recording"
        else -> "Ready  •  P ${String.format(Locale.ROOT, "%.1f°", pitch)}  Y ${String.format(Locale.ROOT, "%.1f°", yaw)}"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(StudioPalette.mix(p.shellBg, Color.Black, 0.14f))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
            StudioText(summary, color = p.textSecondary, size = 12, mono = true)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (anyRunning || rec.isRecording()) {
                StudioButton("Stop All", onStopAll, tone = BtnTone.DANGER, height = 30.dp, fontSize = 12)
            }
            StudioButton("HUD Editor", onOpenHudEditor, height = 30.dp, fontSize = 12)
            when {
                isMiningCtx -> {
                    val running = miner.isRunning()
                    StudioButton(
                        label = if (running) "Stop Mining" else "Start Mining",
                        keycap = MacroslopClient.getKeyShortLabel(MacroslopClient.getMiningToggleKey()),
                        tone = if (running) BtnTone.DANGER else BtnTone.ACCENT_SOLID,
                        height = 30.dp,
                        fontSize = 12,
                        onClick = { miner.toggle(config); onRefresh() }
                    )
                }
                isFishingCtx -> {
                    val running = fish.isRunning()
                    StudioButton(
                        label = if (running) "Stop Fishing" else "Start Fishing",
                        keycap = MacroslopClient.getKeyShortLabel(MacroslopClient.getFishingToggleKey()),
                        tone = if (running) BtnTone.DANGER else BtnTone.ACCENT_SOLID,
                        height = 30.dp,
                        fontSize = 12,
                        onClick = { fish.toggle(config); onRefresh() }
                    )
                }
                else -> {
                    val running = macroCtrl.isRunning()
                    val sel = macroCtrl.getSelectedMacro(config)
                    StudioButton(
                        label = if (running) "Stop Macro" else "Run Macro",
                        keycap = MacroslopClient.getKeyShortLabel(MacroslopClient.getMacroToggleKey()),
                        tone = if (running) BtnTone.DANGER else BtnTone.ACCENT_SOLID,
                        enabled = running || (sel != null && sel.steps.isNotEmpty()),
                        height = 30.dp,
                        fontSize = 12,
                        onClick = { macroCtrl.toggleSelected(config); onRefresh() }
                    )
                }
            }
        }
    }
}

@Composable
private fun RightInspector(
    config: MacroslopConfig,
    activeTab: StudioTab,
    liveTick: Int,
    onClose: () -> Unit,
    onCollapse: () -> Unit,
    onStopAll: () -> Unit,
    onOpenTheme: () -> Unit,
    onRefresh: () -> Unit
) {
    val p = LocalStudioPalette.current
    // Read liveTick to refresh telemetry every 150ms
    @Suppress("UNUSED_VARIABLE")
    val tick = liveTick

    val mc = Minecraft.getInstance()
    val miner = MacroslopClient.getMiningController()
    val fish = MacroslopClient.getFishingController()
    val macroCtrl = MacroslopClient.getMacroController()
    val rec = MacroslopClient.getRecorderController()
    val holder = MacroslopClient.getKeyHolder()

    val isMiningCtx = activeTab == StudioTab.MINING ||
        (activeTab != StudioTab.FISHING && activeTab != StudioTab.MACROS && activeTab != StudioTab.RECORDER &&
            config.activeProfile == com.macroslop.config.ActivityProfile.MINING)
    val isFishingCtx = activeTab == StudioTab.FISHING ||
        (activeTab != StudioTab.MINING && activeTab != StudioTab.MACROS && activeTab != StudioTab.RECORDER &&
            config.activeProfile == com.macroslop.config.ActivityProfile.FISHING)

    val statusTitle = when {
        isMiningCtx -> "Mining Status"
        isFishingCtx -> "Fishing Status"
        activeTab == StudioTab.RECORDER -> "Recorder Status"
        activeTab == StudioTab.MACROS -> "Macro Status"
        else -> "Live Status"
    }

    val dotColor = when {
        rec.isRecording() || rec.isArmed() -> p.danger
        macroCtrl.isPaused() -> p.amber
        miner.isRunning() || fish.isRunning() || macroCtrl.isRunning() || rec.isPlaying() || holder.isPresetActive() -> p.success
        else -> p.textMuted
    }

    val (m1Key, m1Val, m2Key, m2Val) = when {
        isMiningCtx || miner.isRunning() -> {
            when (config.mining.mode) {
                com.macroslop.config.MiningMode.POWDER_GRIND -> listOf(
                    "Chests", "${miner.chestsOpened} (${miner.chestsPerHour.toInt()}/h)",
                    "State", miner.state.label
                )
                com.macroslop.config.MiningMode.MINES_OF_DIVAN -> {
                    if (config.mining.divanMode == com.macroslop.config.DivanSubMode.TREASURE_FINDING) {
                        listOf(
                            "Treasures", miner.treasuresFound.toString(),
                            "Detector", if (miner.lastDetectorDist > 0.0) String.format(Locale.ROOT, "%.1fm", miner.lastDetectorDist) else "--"
                        )
                    } else {
                        listOf(
                            "Gold", "${formatIntComma(miner.blocksPerHour.toInt())} / hr",
                            "State", miner.state.label
                        )
                    }
                }
                else -> listOf(
                    "Blocks", "${formatIntComma(miner.blocksPerHour.toInt())} / hr",
                    "Titanium", miner.titaniumMined.toString()
                )
            }
        }
        isFishingCtx || fish.isRunning() -> listOf(
            "Catches", "${fish.catchesPerHour.toInt()} / hr",
            "Caught", fish.catchCount.toString()
        )
        else -> listOf(
            "Macro", macroCtrl.getSelectedMacro(config)?.name ?: "None",
            "Preset", holder.getSelectedPreset(config)?.name ?: "None"
        )
    }

    val pitch = mc.player?.xRot ?: 0f
    val yaw = mc.player?.let { Mth.wrapDegrees(it.yRot) } ?: 0f

    Column(
        modifier = Modifier
            .width(256.dp)
            .fillMaxHeight()
            .background(StudioPalette.mix(p.shellBg, Color.Black, 0.08f))
    ) {
        // Header + status dot + close
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                StudioText(statusTitle, color = p.textPrimary, size = 14, weight = FontWeight.SemiBold)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioButton(">", onCollapse, tone = BtnTone.GHOST, height = 26.dp, fontSize = 12)
                StudioButton("x", onClose, tone = BtnTone.GHOST, height = 26.dp, fontSize = 12)
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Telemetry cards
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TelemetryRow(m1Key, m1Val)
                    TelemetryRow(m2Key, m2Val)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(p.btnRadius))
                            .background(p.cardBg)
                            .border(1.dp, p.border, RoundedCornerShape(p.btnRadius))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            StudioText("P", color = p.textMuted, size = 12)
                            StudioText(String.format(Locale.ROOT, "%.1f°", pitch), color = p.textPrimary, size = 12, mono = true)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            StudioText("Y", color = p.textMuted, size = 12)
                            StudioText(String.format(Locale.ROOT, "%.1f°", yaw), color = p.textPrimary, size = 12, mono = true)
                        }
                    }
                }

                // Contextual quick chips
                InspectorChips(config, activeTab, isFishingCtx, onRefresh)
            }

            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Primary CTA + Stop All
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        isMiningCtx -> {
                            val running = miner.isRunning()
                            StudioButton(
                                label = if (running) "Stop Mining" else "Start Mining",
                                keycap = MacroslopClient.getKeyShortLabel(MacroslopClient.getMiningToggleKey()),
                                tone = if (running) BtnTone.DANGER else BtnTone.ACCENT_SOLID,
                                modifier = Modifier.fillMaxWidth(),
                                height = 36.dp,
                                fontSize = 13,
                                onClick = { miner.toggle(config); onRefresh() }
                            )
                        }
                        isFishingCtx -> {
                            val running = fish.isRunning()
                            StudioButton(
                                label = if (running) "Stop Fishing" else "Start Fishing",
                                keycap = MacroslopClient.getKeyShortLabel(MacroslopClient.getFishingToggleKey()),
                                tone = if (running) BtnTone.DANGER else BtnTone.ACCENT_SOLID,
                                modifier = Modifier.fillMaxWidth(),
                                height = 36.dp,
                                fontSize = 13,
                                onClick = { fish.toggle(config); onRefresh() }
                            )
                        }
                        else -> {
                            val running = macroCtrl.isRunning()
                            val sel = macroCtrl.getSelectedMacro(config)
                            StudioButton(
                                label = if (running) "Stop Macro" else "Run Macro",
                                keycap = MacroslopClient.getKeyShortLabel(MacroslopClient.getMacroToggleKey()),
                                tone = if (running) BtnTone.DANGER else BtnTone.ACCENT_SOLID,
                                enabled = running || (sel != null && sel.steps.isNotEmpty()),
                                modifier = Modifier.fillMaxWidth(),
                                height = 36.dp,
                                fontSize = 13,
                                onClick = { macroCtrl.toggleSelected(config); onRefresh() }
                            )
                        }
                    }
                    StudioButton(
                        label = "Stop All",
                        tone = BtnTone.DANGER,
                        modifier = Modifier.fillMaxWidth(),
                        height = 30.dp,
                        fontSize = 12,
                        onClick = onStopAll
                    )
                }

                // Theme Swatch Strip
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StudioText("Theme", color = p.textPrimary, size = 12, weight = FontWeight.Medium)
                        StudioText(
                            text = "More >",
                            color = p.textMuted,
                            size = 11,
                            modifier = Modifier.clickable { onOpenTheme() }
                        )
                    }
                    val cur = config.theme.activePreset ?: "Graphite"
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMiniSwatch("Graphite", Color(0xFF121316), Color(0xFF1B1E24), Color(0xFF3B82F6), cur.equals("Graphite", true), Modifier.weight(1f)) {
                            config.theme.applyPreset("Graphite"); config.save(); onRefresh()
                        }
                        ThemeMiniSwatch("Slate", Color(0xFF11151C), Color(0xFF1C2430), Color(0xFF38BDF8), cur.equals("Slate", true), Modifier.weight(1f)) {
                            config.theme.applyPreset("Slate"); config.save(); onRefresh()
                        }
                        ThemeMiniSwatch("Warm", Color(0xFF161513), Color(0xFF23201C), Color(0xFFE09145), cur.equals("Warm", true), Modifier.weight(1f)) {
                            config.theme.applyPreset("Warm"); config.save(); onRefresh()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    val p = LocalStudioPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(p.btnRadius))
            .background(p.cardBg)
            .border(1.dp, p.border, RoundedCornerShape(p.btnRadius))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StudioText(label, color = p.textMuted, size = 12)
        Spacer(Modifier.width(8.dp))
        StudioText(value, color = p.textPrimary, size = 12, mono = true, weight = FontWeight.Medium)
    }
}

@Composable
private fun InspectorChips(
    config: MacroslopConfig,
    activeTab: StudioTab,
    isFishingCtx: Boolean,
    onRefresh: () -> Unit
) {
    val p = LocalStudioPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            isFishingCtx -> {
                val fc = config.fishing
                StudioText("Fishing Options", color = p.textPrimary, size = 12, weight = FontWeight.Medium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("Recast", fc.autoRecast, { fc.autoRecast = !fc.autoRecast; config.save(); onRefresh() }, Modifier.weight(1f))
                    StudioChip("Rod", fc.autoSelectRod, { fc.autoSelectRod = !fc.autoSelectRod; config.save(); onRefresh() }, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("SC Alert", fc.seaCreatureAlert, { fc.seaCreatureAlert = !fc.seaCreatureAlert; config.save(); onRefresh() }, Modifier.weight(1f))
                    StudioChip("SC Pause", fc.seaCreaturePause, { fc.seaCreaturePause = !fc.seaCreaturePause; config.save(); onRefresh() }, Modifier.weight(1f))
                }
            }
            activeTab == StudioTab.MACROS || activeTab == StudioTab.RECORDER || activeTab == StudioTab.PRESETS -> {
                val holder = MacroslopClient.getKeyHolder()
                StudioText("Quick Toggles", color = p.textPrimary, size = 12, weight = FontWeight.Medium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("Preset", holder.isPresetActive(), { holder.toggleActivePreset(config); onRefresh() }, Modifier.weight(1f))
                    StudioChip("Alt Form", holder.isUsingAltForm(), { holder.swapForm(config); onRefresh() }, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("Sprint", config.continuousSprint, { config.continuousSprint = !config.continuousSprint; config.save(); onRefresh() }, Modifier.weight(1f))
                    StudioChip("ESP", config.espEnabled, { config.espEnabled = !config.espEnabled; config.save(); onRefresh() }, Modifier.weight(1f))
                }
            }
            else -> {
                val mc = config.mining
                val mithrilOn = mc.mineMithrilDarkPrismarine || mc.mineMithrilPrismarineBricks ||
                    mc.mineMithrilPrismarine || mc.mineMithrilLightBlueWool ||
                    mc.mineMithrilGrayWool || mc.mineMithrilCyanTerracotta
                StudioText("Target Blocks", color = p.textPrimary, size = 12, weight = FontWeight.Medium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("Mithril", mithrilOn, {
                        val next = !mithrilOn
                        mc.mineMithrilDarkPrismarine = next
                        mc.mineMithrilPrismarineBricks = next
                        mc.mineMithrilPrismarine = next
                        mc.mineMithrilLightBlueWool = next
                        mc.mineMithrilGrayWool = next
                        mc.mineMithrilCyanTerracotta = next
                        config.save(); onRefresh()
                    }, Modifier.weight(1f))
                    StudioChip("Titanium", mc.mineTitanium, { mc.mineTitanium = !mc.mineTitanium; config.save(); onRefresh() }, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioChip("Gemstones", mc.mineGemstones, { mc.mineGemstones = !mc.mineGemstones; config.save(); onRefresh() }, Modifier.weight(1f))
                    StudioChip("Ores", mc.mineClassicOres, { mc.mineClassicOres = !mc.mineClassicOres; config.save(); onRefresh() }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ThemeMiniSwatch(
    label: String,
    bg: Color,
    card: Color,
    accent: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = LocalStudioPalette.current
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(p.btnRadius))
                .background(bg)
                .border(if (selected) 1.5.dp else 1.dp, if (selected) p.primary else p.border, RoundedCornerShape(p.btnRadius))
                .padding(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(2.dp))
                    .background(card)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(7.dp, 3.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(accent)
            )
        }
        StudioText(label, color = if (selected) p.textPrimary else p.textMuted, size = 10)
    }
}
