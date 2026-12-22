package com.macroslop.config;

import java.util.*;

public class MiningConfig {
    // Granular Mithril & Titanium toggles
    public boolean mineTitanium = true;
    public boolean titaniumPriority = true;
    public boolean mineMithrilDarkPrismarine = true;
    public boolean mineMithrilPrismarineBricks = true;
    public boolean mineMithrilPrismarine = true;
    public boolean mineMithrilLightBlueWool = true;
    public boolean mineMithrilGrayWool = true;
    public boolean mineMithrilCyanTerracotta = true;

    // Granular Classic Ores (Master + Normal Ores + Raw Ore Blocks + Literal Mineral Blocks)
    public boolean mineClassicOres = true;
    public boolean mineNormalOres = true;
    public boolean mineRawOreBlocks = true;
    public boolean mineLiteralMineralBlocks = true;

    // Gemstones (Crystal Hollows / future RecTec progression)
    public boolean mineGemstones = false;
    public boolean mineGemstonePanes = true;
    public boolean gemRuby = true;
    public boolean gemAmber = true;
    public boolean gemTopaz = true;
    public boolean gemJade = true;
    public boolean gemSapphire = true;
    public boolean gemAmethyst = true;
    public boolean gemJasper = true;
    public boolean gemOpal = true;

    // Hardstone & Glacite Tunnels
    public boolean mineHardstone = false;
    public boolean mineGlacite = false;
    public boolean mineUmber = false;
    public boolean mineTungsten = false;

    // Mode, Priority & Smooth Humanized Mechanics
    public MiningMode mode = MiningMode.VEIN_MINER;
    public MiningPriorityPreset priorityPreset = MiningPriorityPreset.TITANIUM_FIRST;
    public boolean nextBlockLookahead = true;
    public boolean veinClustering = true;
    public boolean centerToBlock = false;
    public boolean precisionMinerTrack = true;
    public boolean autoTreasureChest = true;
    public boolean autoCommissionPriority = true;

    // Crystal Hollows Gemstone Powder Mining
    public PowderPattern powderPattern = PowderPattern.SWEEPING;
    public float powderSweepWidthDeg = 28.0f;
    public float powderSweepSpeed = 1.6f;
    public float powderCircleHeightDeg = 12.0f;
    public float powderTunnelPitch = 8.0f;
    public float powderVerticalSwayDeg = 1.5f;
    public float powderWallDist = 2.5f;
    public boolean powderHeadYPriority = true;
    public boolean powderSneakWhileMoving = true;
    public boolean powderAvoidLava = true;
    public boolean powderAvoidDrops = true;
    public boolean powderSeekDenseWall = true;
    public int powderDensityRadius = 50;
    public int powderChestScanRadius = 10;
    public int powderParticleWaitMs = 550;
    public int powderMaxLaneBlocks = 0;
    // Powder Grind own allowed-to-mine blocks (independent of Vein Miner targets)
    public boolean powderMineHardstone = true;
    public boolean powderMineStoneOres = true;
    public boolean powderMineMithril = false;
    public boolean powderMineGemstones = false;

    // Mines of Divan (Gold Mining & Metal Detector Treasure Finding)
    public DivanSubMode divanMode = DivanSubMode.GOLD_MINING;
    public boolean divanSpreadOptimize = true;
    public boolean divanIncludeGoldOres = false;
    public int divanDetectorSlot = -1; // -1 = auto-detect Metal Detector
    public boolean divanShowTreasureBox = true;
    public boolean autoClaimPigeon = false;
    public int pigeonSlot = -1;
    public int abilitySwapSlot = -1;
    public int fuelMinThreshold = 1500;

    // Golden & Diamond Goblin Alert + Auto-Click + Abiphone Drill Auto-Refuel
    public boolean goblinAlertEnabled = true;
    public boolean goblinAlertSound = true;
    public boolean autoKillGoblin = false;
    public float goblinWaitSec = 3.0f;
    public boolean autoRefuelDrill = false;
    public String refuelSackItem = "OIL_BARREL";
    public int abiphoneSlot = -1; // -1 = auto-detect Abiphone in hotbar

    public float reach = 4.5f;
    public float rotateDurationSec = 0.22f;
    public int maxBreakTimeoutSec = 5;
    public boolean highlightTarget = true;

    // Movement, Local Vein Walk & Custom Routes
    public boolean localVeinWalk = true;
    public int localWalkRadius = 12;
    public boolean showPathPreview = true;
    public boolean useRoute = false;
    public int selectedRouteIndex = 0;
    public int aoteSlot = -1; // -1 = auto-detect AOTE/AOTV in hotbar, 0..8 = manual slot
    public List<MiningRoute> routes = new ArrayList<>();

    // Route Recording, Validator, Runtime HUD & Multi-Route Scheduler
    public float routeRecordMinSpacing = 5.5f;
    public boolean validateRouteOnStart = true;
    public int maxLegFailures = 2;
    public boolean showRouteHud = true;
    public boolean routeSchedulerEnabled = false;
    public List<Integer> scheduledRouteIndices = new ArrayList<>();
    public int routeRotateLoops = 2;
    public int routeRotateMinutes = 0;
    public boolean schedulerAutoRefuelBetweenRoutes = false;
    public boolean schedulerReturnDropoff = false;
    public String schedulerDropoffCommand = "";
    public boolean schedulerPauseOnProximity = true;

    // Pickobulus / Pickaxe Ability
    public boolean autoAbility = true;
    public AbilityTriggerMode abilityTrigger = AbilityTriggerMode.CHAT_AND_COOLDOWN;
    public int abilityCooldownSec = 110;
    public int selectedAbilityPreset = 0;
    public List<PickobulusPreset> abilityPresets = new ArrayList<>();

    // Safety & Debug
    public boolean stopOnGuiOpen = true;
    public boolean stopOnTeleport = true;
    public boolean debugOverlay = false;

    public void normalize() {
        if (mode == null) mode = MiningMode.VEIN_MINER;
        if (priorityPreset == null) priorityPreset = MiningPriorityPreset.TITANIUM_FIRST;
        if (pigeonSlot < -1 || pigeonSlot > 8) pigeonSlot = -1;
        if (abilitySwapSlot < -1 || abilitySwapSlot > 8) abilitySwapSlot = -1;
        if (abiphoneSlot < -1 || abiphoneSlot > 8) abiphoneSlot = -1;
        fuelMinThreshold = Math.max(0, Math.min(50000, fuelMinThreshold));
        goblinWaitSec = Math.max(0.5f, Math.min(6.0f, goblinWaitSec));
        if (refuelSackItem == null || refuelSackItem.isBlank()) refuelSackItem = "OIL_BARREL";
        reach = Math.max(3.0f, Math.min(5.5f, reach));
        rotateDurationSec = Math.max(0.05f, Math.min(1.5f, rotateDurationSec));
        maxBreakTimeoutSec = Math.max(1, Math.min(30, maxBreakTimeoutSec));
        localWalkRadius = Math.max(6, Math.min(24, localWalkRadius));
        if (powderPattern == null) powderPattern = PowderPattern.SWEEPING;
        if (divanMode == null) divanMode = DivanSubMode.GOLD_MINING;
        if (divanDetectorSlot < -1 || divanDetectorSlot > 8) divanDetectorSlot = -1;
        powderSweepWidthDeg = Math.max(10.0f, Math.min(55.0f, powderSweepWidthDeg));
        powderSweepSpeed = Math.max(0.1f, Math.min(10.0f, powderSweepSpeed));
        powderCircleHeightDeg = Math.max(4.0f, Math.min(28.0f, powderCircleHeightDeg));
        powderTunnelPitch = Math.max(-15.0f, Math.min(25.0f, powderTunnelPitch));
        powderVerticalSwayDeg = Math.max(0.0f, Math.min(12.0f, powderVerticalSwayDeg));
        powderWallDist = Math.max(1.0f, Math.min(4.5f, powderWallDist));
        powderDensityRadius = Math.max(15, Math.min(64, powderDensityRadius));
        powderChestScanRadius = Math.max(5, Math.min(16, powderChestScanRadius));
        powderParticleWaitMs = Math.max(200, Math.min(1200, powderParticleWaitMs));
        powderMaxLaneBlocks = Math.max(0, Math.min(160, powderMaxLaneBlocks));
        if (aoteSlot < -1 || aoteSlot > 8) aoteSlot = -1;
        if (routes == null) routes = new ArrayList<>();
        for (int i = 0; i < routes.size(); i++) {
            MiningRoute r = routes.get(i);
            if (r == null) {
                r = new MiningRoute("Route " + (i + 1), true);
                routes.set(i, r);
            }
            r.normalize(i + 1);
        }
        if (routes.isEmpty()) {
            selectedRouteIndex = 0;
        } else {
            selectedRouteIndex = Math.max(0, Math.min(routes.size() - 1, selectedRouteIndex));
        }
        routeRecordMinSpacing = Math.max(2.5f, Math.min(14.0f, routeRecordMinSpacing));
        maxLegFailures = Math.max(1, Math.min(5, maxLegFailures));
        routeRotateLoops = Math.max(0, Math.min(50, routeRotateLoops));
        routeRotateMinutes = Math.max(0, Math.min(180, routeRotateMinutes));
        if (schedulerDropoffCommand == null) schedulerDropoffCommand = "";
        if (scheduledRouteIndices == null) {
            scheduledRouteIndices = new ArrayList<>();
        } else {
            List<Integer> cleaned = new ArrayList<>();
            for (Integer idx : scheduledRouteIndices) {
                if (idx != null && idx >= 0 && idx < routes.size() && !cleaned.contains(idx)) {
                    cleaned.add(idx);
                }
            }
            scheduledRouteIndices = cleaned;
        }
        if (abilityTrigger == null) abilityTrigger = AbilityTriggerMode.CHAT_AND_COOLDOWN;
        abilityCooldownSec = Math.max(10, Math.min(600, abilityCooldownSec));
        if (abilityPresets == null) abilityPresets = new ArrayList<>();
        for (int i = 0; i < abilityPresets.size(); i++) {
            PickobulusPreset p = abilityPresets.get(i);
            if (p == null) {
                p = new PickobulusPreset("Throw " + (i + 1), 0.0f, 0.0f);
                abilityPresets.set(i, p);
            }
            p.normalize(i + 1);
        }
        if (abilityPresets.isEmpty()) {
            selectedAbilityPreset = -1;
        } else {
            selectedAbilityPreset = Math.max(-1, Math.min(abilityPresets.size() - 1, selectedAbilityPreset));
        }
    }
}
