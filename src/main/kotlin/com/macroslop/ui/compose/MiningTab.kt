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
fun MiningSection(
    config: MacroslopConfig,
    onOpenScreen: (Screen) -> Unit,
    onRefresh: () -> Unit,
    hostScreen: Screen
) {
    val p = LocalStudioPalette.current
    val mcCfg = config.mining
    val miner = MacroslopClient.getMiningController()
    var subTab by remember { mutableIntStateOf(0) }
    var targetSubTab by remember { mutableIntStateOf(0) }
    var pendingThrowName by remember { mutableStateOf("") }
    var cdText by remember(mcCfg.abilityCooldownSec) { mutableStateOf(mcCfg.abilityCooldownSec.toString()) }
    var refuelItemText by remember(mcCfg.refuelSackItem) { mutableStateOf(mcCfg.refuelSackItem ?: "OIL_BARREL") }
    var dropoffCmdText by remember { mutableStateOf(mcCfg.schedulerDropoffCommand ?: "") }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubTabBar(
            tabs = listOf("Vein Miner", "Powder Grind", "Mines of Divan", "Targets", "Routes", "Pickobulus"),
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
                    StudioGroupCard("Mining") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StudioText("Mining Mode", color = p.textPrimary, size = 13)
                            StudioSegmentedControl(
                                options = listOf("Vein", "Powder", "Divan"),
                                selectedIndex = when (mcCfg.mode) {
                                    com.macroslop.config.MiningMode.POWDER_GRIND -> 1
                                    com.macroslop.config.MiningMode.MINES_OF_DIVAN -> 2
                                    else -> 0
                                },
                                onSelect = { idx ->
                                    mcCfg.mode = when (idx) {
                                        1 -> com.macroslop.config.MiningMode.POWDER_GRIND
                                        2 -> com.macroslop.config.MiningMode.MINES_OF_DIVAN
                                        else -> com.macroslop.config.MiningMode.VEIN_MINER
                                    }
                                    config.save(); onRefresh()
                                }
                            )
                        }
                        StudioToggleRow(
                            title = "Vein Miner",
                            subtitle = if (miner.isRunning()) "Running • ${miner.state.label}" else "Start automated vein mining",
                            checked = miner.isRunning(),
                            onCheckedChange = { miner.toggle(config); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Next-Block Lookahead",
                            subtitle = "Pre-selects next vein block for continuous camera flow",
                            checked = mcCfg.nextBlockLookahead,
                            onCheckedChange = { mcCfg.nextBlockLookahead = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Vein Clustering",
                            checked = mcCfg.veinClustering,
                            onCheckedChange = { mcCfg.veinClustering = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Precision Miner Tracking",
                            subtitle = "Follow particle target on active block",
                            checked = mcCfg.precisionMinerTrack,
                            onCheckedChange = { mcCfg.precisionMinerTrack = it; config.save(); onRefresh() }
                        )
                        StudioSliderRow(
                            label = "Reach Distance",
                            value = mcCfg.reach,
                            min = 3.0f,
                            max = 5.5f,
                            valueText = String.format(Locale.ROOT, "%.1f blocks", mcCfg.reach),
                            onValueChange = { mcCfg.reach = roundStep(it, 0.1f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StudioButton(
                                label = "Priority: ${mcCfg.priorityPreset.displayName}",
                                modifier = Modifier.weight(1f),
                                onClick = { mcCfg.priorityPreset = mcCfg.priorityPreset.next(); config.save(); onRefresh() }
                            )
                            StudioButton(
                                label = "Pigeon: ${if (mcCfg.pigeonSlot < 0) "Off" else "Slot ${mcCfg.pigeonSlot + 1}"}",
                                tone = if (mcCfg.autoClaimPigeon) BtnTone.PRIMARY else BtnTone.DEFAULT,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (mcCfg.pigeonSlot >= 8) { mcCfg.pigeonSlot = -1; mcCfg.autoClaimPigeon = false }
                                    else { mcCfg.pigeonSlot++; mcCfg.autoClaimPigeon = true }
                                    config.save(); onRefresh()
                                }
                            )
                            StudioButton(
                                label = "Reset Stats",
                                onClick = { miner.resetStats(); onRefresh() }
                            )
                        }
                    }

                    StudioGroupCard("Target Blocks") {
                        val mithrilOn = listOf(
                            mcCfg.mineTitanium, mcCfg.mineMithrilDarkPrismarine, mcCfg.mineMithrilPrismarineBricks,
                            mcCfg.mineMithrilPrismarine, mcCfg.mineMithrilLightBlueWool,
                            mcCfg.mineMithrilGrayWool, mcCfg.mineMithrilCyanTerracotta
                        ).count { it }
                        val oreGroups = listOf(mcCfg.mineNormalOres, mcCfg.mineRawOreBlocks, mcCfg.mineLiteralMineralBlocks).count { it }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StudioHomeCard(
                                title = "Mithril & Ti",
                                subtitle = "Configure Mithril & Titanium tiers",
                                meta = "$mithrilOn/7",
                                modifier = Modifier.weight(1f),
                                onClick = { targetSubTab = 0; subTab = 3 }
                            )
                            StudioHomeCard(
                                title = "Ores & Blocks",
                                subtitle = "Classic ores, raw & mineral blocks",
                                meta = if (!mcCfg.mineClassicOres) "Off" else "$oreGroups/3",
                                modifier = Modifier.weight(1f),
                                onClick = { targetSubTab = 1; subTab = 3 }
                            )
                        }
                        StudioHomeCard(
                            title = "Gemstones & Glacite Tunnels",
                            subtitle = "Gemstones, Hardstone & Glacite",
                            meta = if (mcCfg.mineGemstones) "On" else "Off",
                            onClick = { targetSubTab = 2; subTab = 3 }
                        )
                    }

                    GoblinsAndRefuelCard(
                        config = config,
                        mcCfg = mcCfg,
                        refuelItemText = refuelItemText,
                        onRefuelItemChange = { v ->
                            refuelItemText = v.uppercase(Locale.ROOT).filter { it.isLetterOrDigit() || it == '_' }.take(40)
                            mcCfg.refuelSackItem = refuelItemText.ifBlank { "OIL_BARREL" }
                            config.save()
                        },
                        onRefresh = onRefresh
                    )
                }
                1 -> {
                    StudioGroupCard("Powder Grind Control") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StudioText("Active Mining Mode", color = p.textPrimary, size = 13)
                            StudioSegmentedControl(
                                options = listOf("Vein", "Powder", "Divan"),
                                selectedIndex = when (mcCfg.mode) {
                                    com.macroslop.config.MiningMode.POWDER_GRIND -> 1
                                    com.macroslop.config.MiningMode.MINES_OF_DIVAN -> 2
                                    else -> 0
                                },
                                onSelect = { idx ->
                                    mcCfg.mode = when (idx) {
                                        1 -> com.macroslop.config.MiningMode.POWDER_GRIND
                                        2 -> com.macroslop.config.MiningMode.MINES_OF_DIVAN
                                        else -> com.macroslop.config.MiningMode.VEIN_MINER
                                    }
                                    config.save(); onRefresh()
                                }
                            )
                        }
                        val powderRunning = miner.isRunning() && mcCfg.mode == com.macroslop.config.MiningMode.POWDER_GRIND
                        StudioToggleRow(
                            title = "Powder Grind",
                            subtitle = if (powderRunning) "Running • ${miner.state.label} • ${miner.chestsOpened} chests" else "Switch to Powder Grind & start Crystal Hollows tunnel digging",
                            checked = powderRunning,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    mcCfg.mode = com.macroslop.config.MiningMode.POWDER_GRIND
                                    config.save()
                                    if (!miner.isRunning()) miner.start(config)
                                } else {
                                    miner.stop("Stopped")
                                }
                                onRefresh()
                            }
                        )
                    }

                    StudioGroupCard("Allowed Powder Blocks") {
                        StudioToggleRow(
                            title = "Hardstone",
                            subtitle = "Stone, Infested Stone, Cobblestone, Andesite, Diorite, Granite, Deepslate, Clay",
                            checked = mcCfg.powderMineHardstone,
                            onCheckedChange = { mcCfg.powderMineHardstone = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Normal Stone Ores",
                            subtitle = "Coal, Iron, Gold, Redstone, Lapis, Emerald, Diamond, Copper & Quartz ores in CH",
                            checked = mcCfg.powderMineStoneOres,
                            onCheckedChange = { mcCfg.powderMineStoneOres = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Mithril & Titanium",
                            subtitle = "Off = go around Mithril veins instead of mining them",
                            checked = mcCfg.powderMineMithril,
                            onCheckedChange = { mcCfg.powderMineMithril = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Gemstones",
                            subtitle = "Off = go around / jump over Gemstones instead of mining them",
                            checked = mcCfg.powderMineGemstones,
                            onCheckedChange = { mcCfg.powderMineGemstones = it; config.save(); onRefresh() }
                        )
                    }

                    StudioGroupCard("Tunnel & Chest Settings") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StudioText("Head Pattern", color = p.textPrimary, size = 13)
                            StudioSegmentedControl(
                                options = listOf("Sweeping", "Circle"),
                                selectedIndex = if (mcCfg.powderPattern == com.macroslop.config.PowderPattern.CIRCLE) 1 else 0,
                                onSelect = { idx ->
                                    mcCfg.powderPattern = if (idx == 1) com.macroslop.config.PowderPattern.CIRCLE else com.macroslop.config.PowderPattern.SWEEPING
                                    config.save(); onRefresh()
                                }
                            )
                        }
                        StudioToggleRow(
                            title = "Auto Treasure Chests",
                            subtitle = "Pathfind to chests, track variable lockpick particles or click if none",
                            checked = mcCfg.autoTreasureChest,
                            onCheckedChange = { mcCfg.autoTreasureChest = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Head-Y Mining Spread Priority",
                            subtitle = "When blocked at feet, mine attached head-Y blocks first so Mining Spread clears feet too",
                            checked = mcCfg.powderHeadYPriority,
                            onCheckedChange = { mcCfg.powderHeadYPriority = it; config.save(); onRefresh() }
                        )
                        StudioSliderRow(
                            label = "Wall Standoff Distance",
                            value = mcCfg.powderWallDist,
                            min = 1.0f,
                            max = 4.5f,
                            valueText = String.format(Locale.ROOT, "%.1fm", mcCfg.powderWallDist),
                            onValueChange = { mcCfg.powderWallDist = roundStep(it, 0.1f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioToggleRow(
                            title = "Shift While Moving",
                            subtitle = "Hold Sneak while sweeping tunnels (auto-releases for safe 1-block step-downs)",
                            checked = mcCfg.powderSneakWhileMoving,
                            onCheckedChange = { mcCfg.powderSneakWhileMoving = it; config.save(); onRefresh() }
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StudioText("Direction Mode", color = p.textPrimary, size = 13)
                            StudioSegmentedControl(
                                options = listOf("Highest Density", "One Direction"),
                                selectedIndex = if (mcCfg.powderSeekDenseWall) 0 else 1,
                                onSelect = { idx ->
                                    mcCfg.powderSeekDenseWall = (idx == 0)
                                    config.save(); onRefresh()
                                }
                            )
                        }
                        StudioSliderRow(
                            label = "Density Scan Radius",
                            value = mcCfg.powderDensityRadius.toFloat(),
                            min = 15f,
                            max = 64f,
                            valueText = "${mcCfg.powderDensityRadius} blocks",
                            onValueChange = { mcCfg.powderDensityRadius = roundStep(it, 5f).toInt(); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioToggleRow(
                            title = "Avoid Lava & Liquids",
                            subtitle = "Turn cleanly before walking into lava or water",
                            checked = mcCfg.powderAvoidLava,
                            onCheckedChange = { mcCfg.powderAvoidLava = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Avoid Cliffs & Drops",
                            subtitle = "Turn cleanly before 2+ block drop-offs",
                            checked = mcCfg.powderAvoidDrops,
                            onCheckedChange = { mcCfg.powderAvoidDrops = it; config.save(); onRefresh() }
                        )
                        StudioSliderRow(
                            label = "Horizontal Arc Width",
                            value = mcCfg.powderSweepWidthDeg,
                            min = 10f,
                            max = 55f,
                            valueText = "±${mcCfg.powderSweepWidthDeg.toInt()}°",
                            onValueChange = { mcCfg.powderSweepWidthDeg = roundStep(it, 1f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Head Movement Speed",
                            value = mcCfg.powderSweepSpeed,
                            min = 0.1f,
                            max = 10.0f,
                            valueText = String.format(Locale.ROOT, "%.1fx", mcCfg.powderSweepSpeed),
                            onValueChange = { mcCfg.powderSweepSpeed = roundStep(it, 0.1f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        if (mcCfg.powderPattern == com.macroslop.config.PowderPattern.CIRCLE) {
                            StudioSliderRow(
                                label = "Circle Height",
                                value = mcCfg.powderCircleHeightDeg,
                                min = 4f,
                                max = 28f,
                                valueText = "±${mcCfg.powderCircleHeightDeg.toInt()}°",
                                onValueChange = { mcCfg.powderCircleHeightDeg = roundStep(it, 1f); onRefresh() },
                                onValueChangeFinished = { config.save() }
                            )
                        }
                        StudioSliderRow(
                            label = "Tunnel Pitch",
                            value = mcCfg.powderTunnelPitch,
                            min = -15f,
                            max = 30f,
                            valueText = "${mcCfg.powderTunnelPitch.toInt()}°",
                            onValueChange = { mcCfg.powderTunnelPitch = roundStep(it, 1f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Vertical Human Sway",
                            value = mcCfg.powderVerticalSwayDeg,
                            min = 0f,
                            max = 12f,
                            valueText = if (mcCfg.powderVerticalSwayDeg < 0.1f) "Off" else String.format(Locale.ROOT, "±%.1f°", mcCfg.powderVerticalSwayDeg),
                            onValueChange = { mcCfg.powderVerticalSwayDeg = roundStep(it, 0.5f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Chest Scan Radius",
                            value = mcCfg.powderChestScanRadius.toFloat(),
                            min = 5f,
                            max = 16f,
                            valueText = "${mcCfg.powderChestScanRadius} blocks",
                            onValueChange = { mcCfg.powderChestScanRadius = roundStep(it, 1f).toInt(); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Particle Observe Wait",
                            value = mcCfg.powderParticleWaitMs.toFloat(),
                            min = 200f,
                            max = 1200f,
                            valueText = "${mcCfg.powderParticleWaitMs}ms",
                            onValueChange = { mcCfg.powderParticleWaitMs = roundStep(it, 50f).toInt(); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Auto-Turn Lane Length",
                            value = mcCfg.powderMaxLaneBlocks.toFloat(),
                            min = 0f,
                            max = 120f,
                            valueText = if (mcCfg.powderMaxLaneBlocks <= 0) "Auto" else "${mcCfg.powderMaxLaneBlocks}m",
                            onValueChange = { mcCfg.powderMaxLaneBlocks = roundStep(it, 10f).toInt(); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioToggleRow(
                            title = "3D & HUD Debug Overlay",
                            subtitle = "Show planned A* paths, wall distance, focus block, chest particles & 50m density scores",
                            checked = mcCfg.debugOverlay,
                            onCheckedChange = { mcCfg.debugOverlay = it; config.save(); onRefresh() }
                        )
                    }

                    GoblinsAndRefuelCard(
                        config = config,
                        mcCfg = mcCfg,
                        refuelItemText = refuelItemText,
                        onRefuelItemChange = { v ->
                            refuelItemText = v.uppercase(Locale.ROOT).filter { it.isLetterOrDigit() || it == '_' }.take(40)
                            mcCfg.refuelSackItem = refuelItemText.ifBlank { "OIL_BARREL" }
                            config.save()
                        },
                        onRefresh = onRefresh
                    )
                }
                2 -> {
                    StudioGroupCard("Mines of Divan Control") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StudioText("Divan Activity", color = p.textPrimary, size = 13)
                            StudioSegmentedControl(
                                options = listOf("Gold Mining", "Treasure Finding"),
                                selectedIndex = if (mcCfg.divanMode == com.macroslop.config.DivanSubMode.TREASURE_FINDING) 1 else 0,
                                onSelect = { idx ->
                                    mcCfg.divanMode = if (idx == 1) com.macroslop.config.DivanSubMode.TREASURE_FINDING else com.macroslop.config.DivanSubMode.GOLD_MINING
                                    config.save(); onRefresh()
                                }
                            )
                        }
                        val divanRunning = miner.isRunning() && mcCfg.mode == com.macroslop.config.MiningMode.MINES_OF_DIVAN
                        StudioToggleRow(
                            title = "Mines of Divan Macro",
                            subtitle = if (divanRunning) "Running • ${miner.state.label}" else "Switch to Mines of Divan & start ${mcCfg.divanMode.displayName}",
                            checked = divanRunning,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    mcCfg.mode = com.macroslop.config.MiningMode.MINES_OF_DIVAN
                                    config.save()
                                    if (!miner.isRunning()) miner.start(config)
                                } else {
                                    miner.stop("Stopped")
                                }
                                onRefresh()
                            }
                        )
                    }

                    if (mcCfg.divanMode == com.macroslop.config.DivanSubMode.GOLD_MINING) {
                        StudioGroupCard("Divan Gold Mining") {
                            StudioToggleRow(
                                title = "Mining Spread Cluster Optimization",
                                subtitle = "Prioritize Gold Blocks with the most adjacent Gold neighbors",
                                checked = mcCfg.divanSpreadOptimize,
                                onCheckedChange = { mcCfg.divanSpreadOptimize = it; config.save(); onRefresh() }
                            )
                            StudioToggleRow(
                                title = "Include Gold Ores & Raw Gold",
                                subtitle = "Also mine Gold Ore & Raw Gold Blocks in addition to Gold Blocks",
                                checked = mcCfg.divanIncludeGoldOres,
                                onCheckedChange = { mcCfg.divanIncludeGoldOres = it; config.save(); onRefresh() }
                            )
                            StudioToggleRow(
                                title = "Walk Between Gold Pillars",
                                subtitle = "Use A* pathfinding to move cleanly between Gold sections",
                                checked = mcCfg.localVeinWalk,
                                onCheckedChange = { mcCfg.localVeinWalk = it; config.save(); onRefresh() }
                            )
                        }
                    } else {
                        StudioGroupCard("Metal Detector Treasure Finder") {
                            StudioToggleRow(
                                title = "Highlight Triangulated Treasure",
                                subtitle = "Render a 3D gold box at the solved Metal Detector treasure coordinates",
                                checked = mcCfg.divanShowTreasureBox,
                                onCheckedChange = { mcCfg.divanShowTreasureBox = it; config.save(); onRefresh() }
                            )
                            StudioToggleRow(
                                title = "3D & HUD Debug Overlay",
                                subtitle = "Show multi-modal A* / AOTE path lines & live telemetry",
                                checked = mcCfg.debugOverlay,
                                onCheckedChange = { mcCfg.debugOverlay = it; config.save(); onRefresh() }
                            )
                            StudioButton(
                                label = if (mcCfg.divanDetectorSlot < 0) "Metal Detector Slot: Auto" else "Metal Detector Slot: ${mcCfg.divanDetectorSlot + 1}",
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    mcCfg.divanDetectorSlot = if (mcCfg.divanDetectorSlot >= 8) -1 else mcCfg.divanDetectorSlot + 1
                                    config.save(); onRefresh()
                                }
                            )
                            val detText = if (miner.lastDetectorDist > 0.0) String.format(Locale.ROOT, "Last reading: %.1fm  •  Found: %d", miner.lastDetectorDist, miner.treasuresFound)
                                else "Hold Metal Detector in Mines of Divan • Found: ${miner.treasuresFound}"
                            StudioText(detText, color = p.textMuted, size = 11, mono = true, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                }
                3 -> {
                    // Inline PolyCompose Mining Targets (replaces old Java MiningBlocksScreen)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StudioText("Mining Targets", color = p.textPrimary, size = 16, weight = FontWeight.SemiBold)
                        StudioSegmentedControl(
                            options = listOf("Mithril & Ti", "Ores", "Gemstones", "Hollows"),
                            selectedIndex = targetSubTab,
                            onSelect = { targetSubTab = it }
                        )
                    }
                    when (targetSubTab) {
                        0 -> {
                            StudioGroupCard("Titanium & Mithril Tiers") {
                                StudioToggleRow("Titanium", mcCfg.mineTitanium, { mcCfg.mineTitanium = it; config.save(); onRefresh() }, "Polished Diorite")
                                StudioToggleRow("Titanium Priority", mcCfg.titaniumPriority, { mcCfg.titaniumPriority = it; config.save(); onRefresh() }, "Always mine Titanium first")
                                StudioToggleRow("Light Blue Wool", mcCfg.mineMithrilLightBlueWool, { mcCfg.mineMithrilLightBlueWool = it; config.save(); onRefresh() }, "High-tier Blue Mithril")
                                StudioToggleRow("Dark Prismarine", mcCfg.mineMithrilDarkPrismarine, { mcCfg.mineMithrilDarkPrismarine = it; config.save(); onRefresh() }, "Medium Mithril (Dark)")
                                StudioToggleRow("Prismarine Bricks", mcCfg.mineMithrilPrismarineBricks, { mcCfg.mineMithrilPrismarineBricks = it; config.save(); onRefresh() }, "Medium Mithril (Bricks)")
                                StudioToggleRow("Prismarine", mcCfg.mineMithrilPrismarine, { mcCfg.mineMithrilPrismarine = it; config.save(); onRefresh() }, "Medium Mithril (Standard)")
                                StudioToggleRow("Gray Wool", mcCfg.mineMithrilGrayWool, { mcCfg.mineMithrilGrayWool = it; config.save(); onRefresh() }, "Low-tier Gray Mithril")
                                StudioToggleRow("Cyan Terracotta", mcCfg.mineMithrilCyanTerracotta, { mcCfg.mineMithrilCyanTerracotta = it; config.save(); onRefresh() }, "Low-tier Clay Mithril")
                            }
                        }
                        1 -> {
                            StudioGroupCard("Classic Ores, Raw Ore & Mineral Blocks") {
                                StudioToggleRow("Enable Classic Ores & Blocks", mcCfg.mineClassicOres, { mcCfg.mineClassicOres = it; config.save(); onRefresh() }, "Master switch for all ore & mineral block targets below")
                                StudioToggleRow("Normal Ores (Stone & Deepslate)", mcCfg.mineNormalOres, { mcCfg.mineNormalOres = it; config.save(); onRefresh() }, "Coal, Iron, Gold, Lapis, Redstone, Emerald, Diamond, Copper, Quartz")
                                StudioToggleRow("Raw Ore Blocks (Modern MC)", mcCfg.mineRawOreBlocks, { mcCfg.mineRawOreBlocks = it; config.save(); onRefresh() }, "Raw Iron Block, Raw Gold Block, Raw Copper Block")
                                StudioToggleRow("Literal Mineral Blocks", mcCfg.mineLiteralMineralBlocks, { mcCfg.mineLiteralMineralBlocks = it; config.save(); onRefresh() }, "Coal, Iron, Gold, Lapis, Redstone, Emerald, Diamond & Copper Blocks")
                            }
                        }
                        2 -> {
                            StudioGroupCard("Crystal Hollows Gemstones") {
                                StudioToggleRow("Enable Gemstones", mcCfg.mineGemstones, { mcCfg.mineGemstones = it; config.save(); onRefresh() }, "Mine stained glass & panes")
                                StudioToggleRow("Include Panes", mcCfg.mineGemstonePanes, { mcCfg.mineGemstonePanes = it; config.save(); onRefresh() }, "Target thin stained glass panes")
                                StudioToggleRow("Ruby", mcCfg.gemRuby, { mcCfg.gemRuby = it; config.save(); onRefresh() }, "Red Glass")
                                StudioToggleRow("Amber", mcCfg.gemAmber, { mcCfg.gemAmber = it; config.save(); onRefresh() }, "Orange Glass")
                                StudioToggleRow("Topaz", mcCfg.gemTopaz, { mcCfg.gemTopaz = it; config.save(); onRefresh() }, "Yellow Glass")
                                StudioToggleRow("Jade", mcCfg.gemJade, { mcCfg.gemJade = it; config.save(); onRefresh() }, "Lime Glass")
                                StudioToggleRow("Sapphire", mcCfg.gemSapphire, { mcCfg.gemSapphire = it; config.save(); onRefresh() }, "Light Blue Glass")
                                StudioToggleRow("Amethyst", mcCfg.gemAmethyst, { mcCfg.gemAmethyst = it; config.save(); onRefresh() }, "Purple Glass")
                                StudioToggleRow("Jasper", mcCfg.gemJasper, { mcCfg.gemJasper = it; config.save(); onRefresh() }, "Magenta Glass")
                                StudioToggleRow("Opal", mcCfg.gemOpal, { mcCfg.gemOpal = it; config.save(); onRefresh() }, "White Glass")
                            }
                        }
                        else -> {
                            StudioGroupCard("Crystal Hollows & Glacite Tunnels") {
                                StudioToggleRow("Hardstone (Stone / Infested)", mcCfg.mineHardstone, { mcCfg.mineHardstone = it; config.save(); onRefresh() }, "Target Stone during Crystal Hollows mining")
                                StudioToggleRow("Glacite (Packed Ice)", mcCfg.mineGlacite, { mcCfg.mineGlacite = it; config.save(); onRefresh() }, "Glacite Tunnels icy veins")
                                StudioToggleRow("Umber (Terracotta / Red Sandstone)", mcCfg.mineUmber, { mcCfg.mineUmber = it; config.save(); onRefresh() }, "Glacite Tunnels brown/red clay formations")
                                StudioToggleRow("Tungsten (Clay / Cobblestone)", mcCfg.mineTungsten, { mcCfg.mineTungsten = it; config.save(); onRefresh() }, "Glacite Tunnels gray metallic veins")
                            }
                        }
                    }
                }
                4 -> {
                    StudioGroupCard("Navigation & Travel") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioButton(
                                label = "Route: ${if (mcCfg.useRoute) "ON" else "OFF"}",
                                tone = if (mcCfg.useRoute) BtnTone.SUCCESS else BtnTone.DEFAULT,
                                modifier = Modifier.weight(1f),
                                onClick = { mcCfg.useRoute = !mcCfg.useRoute; config.save(); onRefresh() }
                            )
                            StudioButton(
                                label = "Walk: ${if (mcCfg.localVeinWalk) "ON" else "OFF"}",
                                tone = if (mcCfg.localVeinWalk) BtnTone.PRIMARY else BtnTone.DEFAULT,
                                modifier = Modifier.weight(1f),
                                onClick = { mcCfg.localVeinWalk = !mcCfg.localVeinWalk; config.save(); onRefresh() }
                            )
                            StudioButton(
                                label = "3D Path: ${if (mcCfg.showPathPreview) "ON" else "OFF"}",
                                tone = if (mcCfg.showPathPreview) BtnTone.PRIMARY else BtnTone.DEFAULT,
                                modifier = Modifier.weight(1f),
                                onClick = { mcCfg.showPathPreview = !mcCfg.showPathPreview; config.save(); onRefresh() }
                            )
                            StudioButton(
                                label = if (mcCfg.aoteSlot < 0) "AOTE: Auto" else "AOTE: ${mcCfg.aoteSlot + 1}",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    mcCfg.aoteSlot = if (mcCfg.aoteSlot >= 8) -1 else mcCfg.aoteSlot + 1
                                    config.save(); onRefresh()
                                }
                            )
                        }
                        val recording = MacroslopClient.getRouteRecorder().isRecording
                        StudioButton(
                            label = if (recording) "Stop Route Recording (F7)" else "Record Route (F7)",
                            tone = if (recording) BtnTone.DANGER else BtnTone.PRIMARY,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                MacroslopClient.getRouteRecorder().toggle(config)
                                onRefresh()
                            }
                        )
                        StudioSliderRow(
                            label = "Recorder Min Spacing",
                            value = mcCfg.routeRecordMinSpacing,
                            min = 2.5f,
                            max = 14.0f,
                            valueText = String.format(Locale.ROOT, "%.1fm", mcCfg.routeRecordMinSpacing),
                            onValueChange = { mcCfg.routeRecordMinSpacing = roundStep(it, 0.5f); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                    }

                    StudioGroupCard("Saved Routes (${mcCfg.routes.size})") {
                        if (mcCfg.routes.isEmpty()) {
                            StudioText("No custom routes yet. Click '+ New Route' below to add vein spots.", color = p.textMuted, size = 11, maxLines = 2)
                        } else {
                            mcCfg.routes.forEachIndexed { idx, route ->
                                val isSel = idx == mcCfg.selectedRouteIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(p.btnRadius))
                                        .background(if (isSel) StudioPalette.mix(p.cardBg, p.primary, 0.14f) else p.sidebarBg)
                                        .border(1.dp, if (isSel) StudioPalette.mix(p.border, p.primary, 0.6f) else p.border, RoundedCornerShape(p.btnRadius))
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        StudioText("${idx + 1}. ${route.name}", color = p.textPrimary, size = 11, weight = FontWeight.Medium)
                                        StudioText("${route.waypoints.size} spots${if (route.loop) " • Loop" else ""}", color = p.textMuted, size = 10)
                                    }
                                    StudioButton(
                                        label = if (isSel) "Active" else "Select",
                                        tone = if (isSel) BtnTone.PRIMARY else BtnTone.DEFAULT,
                                        enabled = !isSel,
                                        height = 24.dp,
                                        onClick = { mcCfg.selectedRouteIndex = idx; mcCfg.useRoute = true; config.save(); onRefresh() }
                                    )
                                    StudioButton(
                                        label = "Edit",
                                        height = 24.dp,
                                        onClick = { onOpenScreen(RouteEditorScreen(hostScreen, route)) }
                                    )
                                    StudioButton(
                                        label = "x",
                                        tone = BtnTone.DANGER,
                                        height = 24.dp,
                                        onClick = { mcCfg.routes.removeAt(idx); mcCfg.normalize(); config.save(); onRefresh() }
                                    )
                                }
                            }
                        }
                        StudioButton(
                            label = "+ New Route",
                            tone = BtnTone.PRIMARY,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val nr = com.macroslop.config.MiningRoute("Route ${mcCfg.routes.size + 1}", true)
                                mcCfg.routes.add(nr)
                                mcCfg.selectedRouteIndex = mcCfg.routes.size - 1
                                mcCfg.useRoute = true
                                config.save()
                                onOpenScreen(RouteEditorScreen(hostScreen, nr))
                            }
                        )
                    }

                    StudioGroupCard("Route Validator & Runtime HUD") {
                        StudioToggleRow(
                            title = "Validate Route On Start",
                            subtitle = "Check reachability, hazards, length & ETA before mining",
                            checked = mcCfg.validateRouteOnStart,
                            onCheckedChange = { mcCfg.validateRouteOnStart = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Show Route HUD",
                            subtitle = "2-line runtime card: route, node i/n, next node, leg, ETA, repaths, failures",
                            checked = mcCfg.showRouteHud,
                            onCheckedChange = { mcCfg.showRouteHud = it; config.save(); onRefresh() }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StudioButton(
                                label = "Max Leg Failures: ${mcCfg.maxLegFailures}",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    mcCfg.maxLegFailures = if (mcCfg.maxLegFailures >= 5) 1 else mcCfg.maxLegFailures + 1
                                    config.save(); onRefresh()
                                }
                            )
                            StudioButton(
                                label = "Validate Now",
                                tone = BtnTone.PRIMARY,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val mc = Minecraft.getInstance()
                                    val player = mc?.player
                                    val route = MiningMacroController.getSelectedRoute(mcCfg)
                                    if (mc != null && mc.level != null && player != null) {
                                        if (route == null || route.waypoints.size < 2) {
                                            player.sendOverlayMessage(Component.literal("§e[Route Validator] §fSelect a route with 2+ spots first"))
                                        } else {
                                            val rep = RouteValidator.validate(mc, route, mcCfg)
                                            if (rep.unreachableCount() > 0 || rep.hazardCount() > 0) {
                                                player.sendOverlayMessage(Component.literal(String.format(Locale.ROOT,
                                                    "§e[Route Validator] §f%s: §c%d unreachable§f, §6%d hazards§f (%.0fm, ~%.0fs)",
                                                    route.name, rep.unreachableCount(), rep.hazardCount(), rep.totalLength(), rep.totalEtaSec())))
                                            } else {
                                                player.sendOverlayMessage(Component.literal(String.format(Locale.ROOT,
                                                    "§a[Route Validator] §f%s: OK (%.0fm, ~%.0fs)",
                                                    route.name, rep.totalLength(), rep.totalEtaSec())))
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }

                    StudioGroupCard("Multi-Route Scheduler") {
                        StudioToggleRow(
                            title = "Enable Route Scheduler",
                            subtitle = "Rotate through selected routes by loops or minutes",
                            checked = mcCfg.routeSchedulerEnabled,
                            onCheckedChange = { mcCfg.routeSchedulerEnabled = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Pause On Nearby Player",
                            subtitle = "Auto-pause/resume route when a player enters alert range",
                            checked = mcCfg.schedulerPauseOnProximity,
                            onCheckedChange = { mcCfg.schedulerPauseOnProximity = it; config.save(); onRefresh() }
                        )
                        StudioToggleRow(
                            title = "Auto Refuel Between Routes",
                            subtitle = "Run Abiphone refuel when rotating to next route",
                            checked = mcCfg.schedulerAutoRefuelBetweenRoutes,
                            onCheckedChange = { mcCfg.schedulerAutoRefuelBetweenRoutes = it; config.save(); onRefresh() }
                        )
                        StudioSliderRow(
                            label = "Rotate After Loops",
                            value = mcCfg.routeRotateLoops.toFloat(),
                            min = 0f,
                            max = 50f,
                            valueText = if (mcCfg.routeRotateLoops <= 0) "Off" else "${mcCfg.routeRotateLoops} loops",
                            onValueChange = { mcCfg.routeRotateLoops = roundStep(it, 1f).toInt(); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioSliderRow(
                            label = "Rotate After Minutes",
                            value = mcCfg.routeRotateMinutes.toFloat(),
                            min = 0f,
                            max = 180f,
                            valueText = if (mcCfg.routeRotateMinutes <= 0) "Off" else "${mcCfg.routeRotateMinutes} min",
                            onValueChange = { mcCfg.routeRotateMinutes = roundStep(it, 1f).toInt(); onRefresh() },
                            onValueChangeFinished = { config.save() }
                        )
                        StudioToggleRow(
                            title = "Return Dropoff Command",
                            subtitle = "Run this command before switching to the next route",
                            checked = mcCfg.schedulerReturnDropoff,
                            onCheckedChange = { mcCfg.schedulerReturnDropoff = it; config.save(); onRefresh() }
                        )
                        StudioTextField(
                            value = dropoffCmdText,
                            onValueChange = { v ->
                                val filtered = v.filter { it.code in 32..126 }.take(160)
                                dropoffCmdText = filtered
                                mcCfg.schedulerDropoffCommand = filtered.trim()
                                config.save()
                            },
                            placeholder = "Dropoff command (no slash needed)",
                            mono = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (mcCfg.routes.isEmpty()) {
                            StudioText("Add or record routes to choose which ones the scheduler rotates through.", color = p.textMuted, size = 11, maxLines = 2)
                        } else {
                            mcCfg.routes.forEachIndexed { idx, route ->
                                val schedList = mcCfg.scheduledRouteIndices
                                val included = schedList != null && schedList.contains(idx)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StudioText(
                                        text = "${idx + 1}. ${route.name} (${route.waypoints.size} spots)",
                                        color = p.textPrimary,
                                        size = 11,
                                        weight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StudioButton(
                                        label = if (included) "Scheduled" else "Include",
                                        tone = if (included) BtnTone.PRIMARY else BtnTone.DEFAULT,
                                        height = 24.dp,
                                        onClick = {
                                            val list = schedList ?: ArrayList<Int>().also { mcCfg.scheduledRouteIndices = it }
                                            if (included) list.remove(idx) else if (!list.contains(idx)) list.add(idx)
                                            config.save(); onRefresh()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                else -> {
                    StudioGroupCard("Pickobulus Ability") {
                        StudioToggleRow(
                            title = "Auto Pickobulus",
                            subtitle = "Cast pickaxe ability automatically on cooldown",
                            checked = mcCfg.autoAbility,
                            onCheckedChange = { mcCfg.autoAbility = it; config.save(); onRefresh() }
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            StudioButton(
                                label = "Trigger: ${mcCfg.abilityTrigger.displayName}",
                                modifier = Modifier.weight(1.4f),
                                onClick = { mcCfg.abilityTrigger = mcCfg.abilityTrigger.next(); config.save(); onRefresh() }
                            )
                            StudioTextField(
                                value = cdText,
                                onValueChange = { v ->
                                    cdText = v.filter { it.isDigit() }.take(4)
                                    cdText.toIntOrNull()?.let { mcCfg.abilityCooldownSec = it.coerceIn(10, 600); config.save() }
                                },
                                placeholder = "CD (s)",
                                mono = true,
                                modifier = Modifier.width(68.dp)
                            )
                            StudioButton(
                                label = if (mcCfg.abilitySwapSlot < 0) "Drill: Off" else "Drill: ${mcCfg.abilitySwapSlot + 1}",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    mcCfg.abilitySwapSlot = if (mcCfg.abilitySwapSlot >= 8) -1 else mcCfg.abilitySwapSlot + 1
                                    config.save(); onRefresh()
                                }
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val noPreset = mcCfg.selectedAbilityPreset < 0
                            StudioButton(
                                label = if (noPreset) "Aim: Current View" else "Use Current Aim",
                                tone = if (noPreset) BtnTone.PRIMARY else BtnTone.DEFAULT,
                                modifier = Modifier.weight(1f),
                                onClick = { mcCfg.selectedAbilityPreset = -1; config.save(); onRefresh() }
                            )
                            StudioButton(
                                label = "Test Throw Now",
                                tone = BtnTone.SUCCESS,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    Minecraft.getInstance().gui.setScreen(null)
                                    miner.triggerPickobulusNow(config)
                                }
                            )
                        }
                    }

                    StudioGroupCard("Throw Angle Presets") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            StudioTextField(
                                value = pendingThrowName,
                                onValueChange = { pendingThrowName = it.take(24) },
                                placeholder = "Throw name (e.g. Left Vein)...",
                                modifier = Modifier.weight(1f)
                            )
                            StudioButton(
                                label = "+ Save View",
                                tone = BtnTone.PRIMARY,
                                onClick = {
                                    val mc = Minecraft.getInstance()
                                    val pitch = mc.player?.let { Mth.clamp(it.xRot, -90f, 90f) } ?: 0f
                                    val yaw = mc.player?.let { Mth.wrapDegrees(it.yRot) } ?: 0f
                                    val name = pendingThrowName.trim().ifEmpty { "Throw ${mcCfg.abilityPresets.size + 1}" }
                                    mcCfg.abilityPresets.add(com.macroslop.config.PickobulusPreset(name, pitch, yaw))
                                    mcCfg.selectedAbilityPreset = mcCfg.abilityPresets.size - 1
                                    pendingThrowName = ""
                                    config.save()
                                    onRefresh()
                                }
                            )
                        }
                        if (mcCfg.abilityPresets.isEmpty()) {
                            StudioText("No throw presets saved yet.", color = p.textMuted, size = 11)
                        } else {
                            mcCfg.abilityPresets.forEachIndexed { idx, preset ->
                                val isSel = idx == mcCfg.selectedAbilityPreset
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(p.btnRadius))
                                        .background(if (isSel) StudioPalette.mix(p.cardBg, p.amber, 0.14f) else p.sidebarBg)
                                        .border(1.dp, if (isSel) StudioPalette.mix(p.border, p.amber, 0.6f) else p.border, RoundedCornerShape(p.btnRadius))
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        StudioText("${idx + 1}. ${preset.name}", color = p.textPrimary, size = 11, weight = FontWeight.Medium)
                                        StudioText(String.format(Locale.ROOT, "P %.1f° / Y %.1f°", preset.pitch, preset.yaw), color = p.textMuted, size = 10, mono = true)
                                    }
                                    StudioButton(
                                        label = if (isSel) "Active" else "Select",
                                        tone = if (isSel) BtnTone.PRIMARY else BtnTone.DEFAULT,
                                        enabled = !isSel,
                                        height = 24.dp,
                                        onClick = { mcCfg.selectedAbilityPreset = idx; config.save(); onRefresh() }
                                    )
                                    StudioButton(
                                        label = "x",
                                        tone = BtnTone.DANGER,
                                        height = 24.dp,
                                        onClick = { mcCfg.abilityPresets.removeAt(idx); mcCfg.normalize(); config.save(); onRefresh() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoblinsAndRefuelCard(
    config: MacroslopConfig,
    mcCfg: com.macroslop.config.MiningConfig,
    refuelItemText: String,
    onRefuelItemChange: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val p = LocalStudioPalette.current
    StudioGroupCard("Goblins & Automatic Drill Refuel") {
        StudioToggleRow(
            title = "Goblin Spawn Alert (HUD + Chat + Sound)",
            subtitle = "Alerts whenever a Golden or Diamond Goblin spawns within 24 blocks",
            checked = mcCfg.goblinAlertEnabled,
            onCheckedChange = { mcCfg.goblinAlertEnabled = it; config.save(); onRefresh() }
        )
        if (mcCfg.goblinAlertEnabled) {
            StudioToggleRow(
                title = "Goblin Alert Chime Sound",
                subtitle = "Play bell chime when a Golden/Diamond Goblin appears",
                checked = mcCfg.goblinAlertSound,
                onCheckedChange = { mcCfg.goblinAlertSound = it; config.save(); onRefresh() }
            )
        }
        StudioToggleRow(
            title = "Auto-Click Golden & Diamond Goblins",
            subtitle = "Strict vanilla <=2.85m reach + crosshair EntityHitResult check + real vanilla click",
            checked = mcCfg.autoKillGoblin,
            onCheckedChange = { mcCfg.autoKillGoblin = it; config.save(); onRefresh() }
        )
        if (mcCfg.autoKillGoblin) {
            StudioSliderRow(
                label = "Goblin Wait Before Clicking",
                value = mcCfg.goblinWaitSec,
                min = 0.5f,
                max = 6.0f,
                valueText = String.format(Locale.ROOT, "%.1fs", mcCfg.goblinWaitSec),
                onValueChange = { mcCfg.goblinWaitSec = roundStep(it, 0.5f); onRefresh() },
                onValueChangeFinished = { config.save() }
            )
        }
        StudioToggleRow(
            title = "Auto-Refuel Drill (Abiphone)",
            subtitle = "Runs /getfromsacks, calls Jotraeline, shift-clicks Drill then Fuel, clicks Hopper & takes Drill back",
            checked = mcCfg.autoRefuelDrill,
            onCheckedChange = { mcCfg.autoRefuelDrill = it; config.save(); onRefresh() }
        )
        if (mcCfg.autoRefuelDrill) {
            StudioSliderRow(
                label = "Refuel Fuel Threshold",
                value = mcCfg.fuelMinThreshold.toFloat(),
                min = 200f,
                max = 10000f,
                valueText = "${mcCfg.fuelMinThreshold} fuel",
                onValueChange = { mcCfg.fuelMinThreshold = roundStep(it, 100f).toInt(); onRefresh() },
                onValueChangeFinished = { config.save() }
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1.4f)) {
                    StudioText("Sack Fuel Item (/getfromsacks)", color = p.textPrimary, size = 12)
                    Spacer(Modifier.height(3.dp))
                    StudioTextField(
                        value = refuelItemText,
                        onValueChange = onRefuelItemChange,
                        placeholder = "OIL_BARREL",
                        mono = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    StudioText("Abiphone Hotbar", color = p.textPrimary, size = 12)
                    Spacer(Modifier.height(3.dp))
                    StudioButton(
                        label = if (mcCfg.abiphoneSlot < 0) "Auto-Detect" else "Slot ${mcCfg.abiphoneSlot + 1}",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            mcCfg.abiphoneSlot = if (mcCfg.abiphoneSlot >= 8) -1 else mcCfg.abiphoneSlot + 1
                            config.save(); onRefresh()
                        }
                    )
                }
            }
        }
    }
}

