package com.macroslop;

import com.macroslop.config.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MacroslopConfig {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("macroslop.json");
    private static final Path LEGACY_CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("smoothlook.json");

    public float durationSeconds = 0.35f;
    public Easing easing = Easing.EASE_IN_OUT_CUBIC;
    public boolean naturalGlides = true;
    public float arcStrength = 0.55f;
    public float humanJitterStrength = 0.45f;
    public float overshootStrength = 0.35f;
    public boolean useMouseGcd = true;
    public float maxTurnSpeedDegPerSec = 240.0f;
    public float walkTurnSmoothness = 0.22f;
    public float miningDriftStrength = 0.35f;
    public boolean cancelOnMouseMove = true;
    public boolean cardinalLevelsPitch = false;

    // Farm Building Block ESP (not player ESP)
    public boolean espEnabled = false;
    public boolean espDirtNearFarmland = true;
    public boolean espFlowingWater = true;
    public boolean espThroughWalls = true;
    public int espRadius = 24;
    public int espDirtColor = 0xFFFF9800;
    public int espWaterColor = 0xFF00E5FF;

    public FishingConfig fishing = new FishingConfig();

    public TimerConfig timer = new TimerConfig();

    public MiningConfig mining = new MiningConfig();

    public List<Preset> presets = new ArrayList<>();
    public List<Macro> macros = new ArrayList<>();

    // Key Holder & Movement QoL settings
    public boolean continuousSprint = true;
    public boolean autoStepTalisman = false;
    public boolean doubleTapHoldEnabled = true;
    public int doubleTapWindowMs = 300;
    public boolean keyHolderReleaseOnGui = true;
    public boolean keyHolderShowHud = true;
    public HudPosition hudPosition = HudPosition.TOP_LEFT;
    public UiSize uiSize = UiSize.LARGE;
    public boolean macroStopOnTeleport = true;
    public boolean returnViewOnResume = true;

    // Nearby Player Proximity Alert (while any macro is active)

    public boolean playerAlertEnabled = true;
    public int playerAlertRadius = 25;
    public boolean playerAlertSound = true;
    public boolean playerAlertAutoPause = false;

    // Failsafes, Recovery & Session Stats HUD (v8.0.0)
    public boolean autoResumeAfterGui = false;
    public int autoResumeDelayMs = 1000;
    public boolean antiStuckNudge = false;
    public boolean failsafeFullInventory = true;
    public boolean failsafeServerRestart = true;
    public boolean failsafeHealthDrop = true;
    public boolean failsafePestVisitor = true;
    public boolean failsafePestAutoPause = true;
    public boolean failsafeDrillFuel = true;
    public boolean failsafeHeatCold = true;
    public String failsafeCustomKeywords = "";
    public boolean discordAlertsEnabled = false;
    public String discordWebhookUrl = "";
    public boolean showStatsHud = false;

    public ActivityProfile activeProfile = ActivityProfile.MINING;
    public Map<ActivityProfile, ProfileSnapshot> profiles = new EnumMap<>(ActivityProfile.class);

    public ThemeConfig theme = new ThemeConfig();
    public HudLayoutConfig hudLayout = new HudLayoutConfig();

    public static MacroslopConfig createDefault() {
        MacroslopConfig cfg = new MacroslopConfig();

        Preset p1 = new Preset("Preset 1", 90.0f, 0.0f, RotationMode.BOTH);
        p1.heldKeys.add(KeyHolderController.HoldableKey.LEFT.name());
        p1.heldKeys.add(KeyHolderController.HoldableKey.ATTACK.name());
        p1.hasAltForm = true;
        p1.alt = new PresetForm(90.0f, 0.0f, RotationMode.BOTH);
        p1.alt.heldKeys.add(KeyHolderController.HoldableKey.RIGHT.name());
        p1.alt.heldKeys.add(KeyHolderController.HoldableKey.ATTACK.name());
        cfg.presets.add(p1);

        cfg.presets.add(new Preset("Preset 2 (East)", -90.0f, 0.0f, RotationMode.BOTH));
        cfg.presets.add(new Preset("Preset 3 (South)", 0.0f, 0.0f, RotationMode.BOTH));
        cfg.presets.add(new Preset("Preset 4 (Level)", 0.0f, 0.0f, RotationMode.PITCH_ONLY));

        Macro example = new Macro("Example Loop", true);
        example.steps.add(MacroStep.holdKeys(3000, KeyHolderController.HoldableKey.LEFT, KeyHolderController.HoldableKey.ATTACK));
        example.steps.add(MacroStep.waitMs(200));
        example.steps.add(MacroStep.holdKeys(3000, KeyHolderController.HoldableKey.RIGHT, KeyHolderController.HoldableKey.ATTACK));
        example.steps.add(MacroStep.waitMs(200));
        cfg.macros.add(example);

        return cfg;
    }

    public void normalize() {
        if (easing == null) easing = Easing.EASE_IN_OUT_CUBIC;
        if (hudPosition == null) hudPosition = HudPosition.TOP_LEFT;
        if (uiSize == null) uiSize = UiSize.LARGE;
        if (theme == null) theme = new ThemeConfig();
        theme.normalize();
        if (hudLayout == null) hudLayout = new HudLayoutConfig();
        hudLayout.normalize();
        if (activeProfile == null) activeProfile = ActivityProfile.MINING;
        if (profiles == null) profiles = new EnumMap<>(ActivityProfile.class);
        for (ActivityProfile ap : ActivityProfile.values()) {
            ProfileSnapshot ps = profiles.get(ap);
            if (ps == null) {
                boolean wantStats = (ap == ActivityProfile.MINING || ap == ActivityProfile.FISHING);
                profiles.put(ap, new ProfileSnapshot(0, 0, true, wantStats, false));
            }
        }
        autoResumeDelayMs = Math.max(250, Math.min(5000, autoResumeDelayMs));
        if (failsafeCustomKeywords == null) failsafeCustomKeywords = "";
        if (discordWebhookUrl == null) discordWebhookUrl = "";
        durationSeconds = Math.max(0.05f, Math.min(2.0f, durationSeconds));
        arcStrength = Math.max(0.0f, Math.min(1.0f, arcStrength));
        humanJitterStrength = Math.max(0.0f, Math.min(1.0f, humanJitterStrength));
        overshootStrength = Math.max(0.0f, Math.min(1.0f, overshootStrength));
        maxTurnSpeedDegPerSec = Math.max(60.0f, Math.min(720.0f, maxTurnSpeedDegPerSec));
        walkTurnSmoothness = Math.max(0.06f, Math.min(0.60f, walkTurnSmoothness));
        miningDriftStrength = Math.max(0.0f, Math.min(1.0f, miningDriftStrength));
        doubleTapWindowMs = Math.max(120, Math.min(600, doubleTapWindowMs));
        playerAlertRadius = Math.max(5, Math.min(64, playerAlertRadius));
        espRadius = Math.max(8, Math.min(48, espRadius));
        if ((espDirtColor >>> 24) == 0) espDirtColor = 0xFFFF9800;
        if ((espWaterColor >>> 24) == 0) espWaterColor = 0xFF00E5FF;
        if (fishing == null) fishing = new FishingConfig();
        fishing.normalize();
        if (timer == null) timer = new TimerConfig();
        timer.normalize();
        if (mining == null) mining = new MiningConfig();
        mining.normalize();
        if (presets == null) presets = new ArrayList<>();
        if (presets.isEmpty()) {
            presets.add(new Preset("Preset 1", 0.0f, 0.0f, RotationMode.BOTH));
        }
        while (presets.size() > 12) {
            presets.remove(presets.size() - 1);
        }
        for (int i = 0; i < presets.size(); i++) {
            Preset p = presets.get(i);
            if (p == null) {
                p = new Preset("Preset " + (i + 1), 0.0f, 0.0f, RotationMode.BOTH);
                presets.set(i, p);
            }
            p.normalize(i + 1);
        }

        if (macros == null) macros = new ArrayList<>();
        while (macros.size() > 12) {
            macros.remove(macros.size() - 1);
        }
        for (int i = 0; i < macros.size(); i++) {
            Macro m = macros.get(i);
            if (m == null) {
                m = new Macro("Macro " + (i + 1), false);
                macros.set(i, m);
            }
            m.normalize(i + 1);
        }
    }

    public static MacroslopConfig load() {
        Path source = Files.exists(CONFIG_PATH) ? CONFIG_PATH
                : (Files.exists(LEGACY_CONFIG_PATH) ? LEGACY_CONFIG_PATH : CONFIG_PATH);
        if (Files.exists(source)) {
            try {
                String json = Files.readString(source);
                MacroslopConfig cfg = GSON.fromJson(json, MacroslopConfig.class);
                if (cfg != null) {
                    cfg.normalize();
                    return cfg;
                }
            } catch (Exception ignored) {
            }
        }
        MacroslopConfig def = createDefault();
        def.save();
        return def;
    }

    public void save() {
        normalize();
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Path tmp = CONFIG_PATH.resolveSibling("macroslop.json.tmp");
            Files.writeString(tmp, GSON.toJson(this));
            try {
                Files.move(tmp, CONFIG_PATH, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, CONFIG_PATH, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ignored) {
        }
    }
}
