package com.macroslop;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MacroslopClient implements ClientModInitializer {
    public static final int MAX_PRESETS = 12;
    public static final int QUICK_MACRO_BINDS = 4;

    private static MacroslopConfig config;
    private static final RotationController controller = new RotationController();
    private static final KeyHolderController keyHolder = new KeyHolderController();
    private static final MacroController macroController = new MacroController();
    private static final FarmBlockEspController farmEsp = new FarmBlockEspController();
    private static final FishingMacroController fishingController = new FishingMacroController();
    private static final SpeedrunTimerController timerController = new SpeedrunTimerController();
    private static final MiningMacroController miningController = new MiningMacroController();
    private static final MacroRecorderController recorderController = new MacroRecorderController();
    private static final PlayerProximityAlert playerAlert = new PlayerProximityAlert();
    private static final SessionRatesHud statsHud = new SessionRatesHud();
    private static final FailsafeManager failsafes = new FailsafeManager();
    private static final FreecamController freecamController = new FreecamController();
    private static final RouteRecorderController routeRecorder = new RouteRecorderController();

    private static KeyMapping openUiKey;
    private static KeyMapping radialWheelKey;
    private static KeyMapping togglePresetKey;
    private static KeyMapping swapFormKey;
    private static KeyMapping releaseAllKey;
    private static KeyMapping macroToggleKey;
    private static KeyMapping macroPauseKey;
    private static KeyMapping macroLockMouseKey;
    private static KeyMapping macroReturnViewKey;
    private static KeyMapping toggleEspKey;
    private static KeyMapping fishingToggleKey;
    private static KeyMapping miningToggleKey;
    private static KeyMapping pickobulusNowKey;
    private static KeyMapping miningQuickWaypointKey;
    private static KeyMapping miningPriorityCycleKey;
    private static KeyMapping recordMacroKey;
    private static KeyMapping playRecordingKey;
    private static KeyMapping timerToggleKey;
    private static KeyMapping timerResetKey;
    private static KeyMapping freecamToggleKey;
    private static KeyMapping routeRecordKey;
    private static final KeyMapping[] quickMacroKeys = new KeyMapping[QUICK_MACRO_BINDS];
    private static final KeyMapping[] presetKeys = new KeyMapping[MAX_PRESETS];
    private static KeyMapping cardinalKey;
    private static KeyMapping cancelKey;

    private static final Map<KeyHolderController.HoldableKey, KeyMapping> holdSingleKeys =
            new EnumMap<>(KeyHolderController.HoldableKey.class);

    public static MacroslopConfig getConfig() {
        return config;
    }

    public static RotationController getController() {
        return controller;
    }

    public static KeyHolderController getKeyHolder() {
        return keyHolder;
    }

    public static MacroController getMacroController() {
        return macroController;
    }

    public static FarmBlockEspController getFarmEsp() {
        return farmEsp;
    }

    public static FishingMacroController getFishingController() {
        return fishingController;
    }

    public static SpeedrunTimerController getTimerController() {
        return timerController;
    }

    public static MiningMacroController getMiningController() {
        return miningController;
    }

    public static MacroRecorderController getRecorderController() {
        return recorderController;
    }

    public static PlayerProximityAlert getPlayerAlert() {
        return playerAlert;
    }

    public static SessionRatesHud getStatsHud() {
        return statsHud;
    }

    public static FailsafeManager getFailsafes() {
        return failsafes;
    }

    public static FreecamController getFreecamController() {
        return freecamController;
    }

    public static RouteRecorderController getRouteRecorder() {
        return routeRecorder;
    }

    public static void switchProfile(com.macroslop.config.ActivityProfile target) {
        if (config == null || target == null) return;
        config.normalize();
        if (config.activeProfile != null) {
            config.profiles.put(config.activeProfile, new com.macroslop.config.ProfileSnapshot(
                    keyHolder.getSelectedPresetIndex(),
                    macroController.getSelectedMacroIndex(),
                    config.keyHolderShowHud,
                    config.showStatsHud,
                    config.timer.enabled
            ));
        }
        stopOtherAutomation("profile");
        config.activeProfile = target;
        com.macroslop.config.ProfileSnapshot snap = config.profiles.get(target);
        if (snap != null) {
            if (snap.presetIndex >= 0 && snap.presetIndex < config.presets.size()) {
                keyHolder.selectPreset(snap.presetIndex, config);
            }
            if (snap.macroIndex >= 0 && snap.macroIndex < config.macros.size()) {
                macroController.selectMacro(snap.macroIndex, config);
            }
            config.keyHolderShowHud = snap.showHudBadges;
            config.showStatsHud = snap.showStatsHud;
            config.timer.enabled = snap.showTimer;
        }
        config.save();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal(
                    "§b[Macroslop] §fSwitched Profile: §e" + target.displayName));
        }
    }

    public record KeybindEntry(String label, String subtitle, KeyMapping mapping) {}

    public static KeyMapping getMiningToggleKey() { return miningToggleKey; }
    public static KeyMapping getFishingToggleKey() { return fishingToggleKey; }
    public static KeyMapping getMacroToggleKey() { return macroToggleKey; }
    public static KeyMapping getRadialWheelKey() { return radialWheelKey; }
    public static KeyMapping getFreecamToggleKey() { return freecamToggleKey; }

    public static String getKeyShortLabel(KeyMapping key) {
        if (key == null || key.isUnbound()) return "";
        String s = key.getTranslatedKeyMessage().getString().trim();
        if (s.isEmpty() || s.equalsIgnoreCase("Not Bound") || s.equals("---")) return "";
        if (s.startsWith("Button ")) return "M" + s.substring(7);
        if (s.startsWith("Keypad ")) return "KP" + s.substring(7).toUpperCase(java.util.Locale.ROOT);
        if (s.equalsIgnoreCase("Left Button")) return "LMB";
        if (s.equalsIgnoreCase("Right Button")) return "RMB";
        if (s.equalsIgnoreCase("Middle Button")) return "MMB";
        if (s.equalsIgnoreCase("Left Shift")) return "LSHFT";
        if (s.equalsIgnoreCase("Right Shift")) return "RSHFT";
        if (s.equalsIgnoreCase("Left Control")) return "LCTRL";
        if (s.equalsIgnoreCase("Right Control")) return "RCTRL";
        return s.length() > 5 ? s.substring(0, 5).toUpperCase(java.util.Locale.ROOT) : s.toUpperCase(java.util.Locale.ROOT);
    }

    public static void stopOtherAutomation(String activeOwner) {
        com.macroslop.core.AutomationManager.stopOthers(activeOwner);
    }

    public static List<KeybindEntry> getGeneralKeybinds() {
        List<KeybindEntry> list = new ArrayList<>();
        list.add(new KeybindEntry("Open Macroslop Menu", "Opens the main control hub", openUiKey));
        list.add(new KeybindEntry("Open Radial Wheel", "Quick preset wheel selector", radialWheelKey));
        list.add(new KeybindEntry("Start / Stop Active Preset", "Toggles the selected preset", togglePresetKey));
        list.add(new KeybindEntry("Swap Primary / Alt Form", "Instant preset form switch", swapFormKey));
        list.add(new KeybindEntry("Snap Nearest Cardinal", "Smoothly faces N / E / S / W", cardinalKey));
        list.add(new KeybindEntry("Cancel Smooth Rotation", "Stops active camera glide", cancelKey));
        list.add(new KeybindEntry("Release All Held Keys", "Drops all held & double-tapped keys", releaseAllKey));
        return list;
    }

    public static List<KeybindEntry> getMacroKeybinds() {
        List<KeybindEntry> list = new ArrayList<>();
        list.add(new KeybindEntry("Start / Stop Selected Macro", "Toggles the active step macro", macroToggleKey));
        list.add(new KeybindEntry("Pause / Resume Macro", "Restores view on unpause if enabled", macroPauseKey));
        list.add(new KeybindEntry("Lock Mouse During Macro", "Blocks manual camera input", macroLockMouseKey));
        list.add(new KeybindEntry("Return View To Saved Angle", "Smoothly glides back to saved angle", macroReturnViewKey));
        list.add(new KeybindEntry("Arm / Stop Macro Recording", "Starts capturing on first action", recordMacroKey));
        list.add(new KeybindEntry("Play / Stop Recording", "Plays selected raw recording", playRecordingKey));
        for (int i = 0; i < QUICK_MACRO_BINDS; i++) {
            list.add(new KeybindEntry("Quick Macro Slot " + (i + 1), "Runs step macro #" + (i + 1), quickMacroKeys[i]));
        }
        return list;
    }

    public static List<KeybindEntry> getFeatureKeybinds() {
        List<KeybindEntry> list = new ArrayList<>();
        list.add(new KeybindEntry("Start / Stop Mining Macro", "Dwarven Mines mithril & ore miner", miningToggleKey));
        list.add(new KeybindEntry("Cast Pickobulus Now", "One-shot ability throw test", pickobulusNowKey));
        list.add(new KeybindEntry("Quick Add Route Waypoint", "Drops a route waypoint at feet (Shift = Etherwarp)", miningQuickWaypointKey));
        list.add(new KeybindEntry("Cycle Mining Priority", "Titanium -> Mithril -> Gemstones -> Ores", miningPriorityCycleKey));
        list.add(new KeybindEntry("Start / Stop Route Recording", "Auto-places waypoints while you walk (F7)", routeRecordKey));
        list.add(new KeybindEntry("Start / Stop Fishing Macro", "Auto hologram & bobber fisher", fishingToggleKey));
        list.add(new KeybindEntry("Toggle Farm Block ESP", "Dirt-near-farmland & flowing water", toggleEspKey));
        list.add(new KeybindEntry("Toggle Macro Freecam", "Fly camera freely & watch your macro run in 3rd-person", freecamToggleKey));
        list.add(new KeybindEntry("Speedrun Timer Start / Pause", "Starts or pauses the HUD timer", timerToggleKey));
        list.add(new KeybindEntry("Speedrun Timer Reset", "Resets timer to 0:00.00", timerResetKey));
        for (KeyHolderController.HoldableKey hk : KeyHolderController.HoldableKey.values()) {
            KeyMapping km = holdSingleKeys.get(hk);
            if (km != null) {
                list.add(new KeybindEntry("Toggle Hold: " + hk.label, "Locks or releases " + hk.shortLabel, km));
            }
        }
        return list;
    }

    public static List<KeybindEntry> getPresetKeybinds() {
        List<KeybindEntry> list = new ArrayList<>();
        for (int i = 0; i < MAX_PRESETS; i++) {
            String pName = (config != null && config.presets != null && i < config.presets.size())
                    ? config.presets.get(i).name
                    : ("Preset " + (i + 1));
            list.add(new KeybindEntry("Activate " + pName, "Preset hotkey #" + (i + 1), presetKeys[i]));
        }
        return list;
    }

    public static List<KeybindEntry> getAllKeybinds() {
        List<KeybindEntry> all = new ArrayList<>();
        all.addAll(getGeneralKeybinds());
        all.addAll(getMacroKeybinds());
        all.addAll(getFeatureKeybinds());
        all.addAll(getPresetKeybinds());
        return all;
    }

    @Override
    public void onInitializeClient() {
        config = MacroslopConfig.load();
        RoundedRectRenderer.init();

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("macroslop", "general"));

        openUiKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.open_ui",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_V,
                category
        ));

        radialWheelKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.radial_wheel",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_B,
                category
        ));

        togglePresetKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.preset_toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_H,
                category
        ));

        swapFormKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.swap_form",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_G,
                category
        ));

        releaseAllKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.keyholder_release_all",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        macroToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.macro_toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_M,
                category
        ));

        macroPauseKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.macro_pause",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_P,
                category
        ));

        macroLockMouseKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.macro_lock_mouse",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_K,
                category
        ));

        macroReturnViewKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.macro_return_view",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_J,
                category
        ));

        toggleEspKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.toggle_esp",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        fishingToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.fishing_toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        miningToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.mining_toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        pickobulusNowKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.pickobulus_now",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        miningQuickWaypointKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.mining_quick_wp",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        miningPriorityCycleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.mining_priority_cycle",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        recordMacroKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.record_macro",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        playRecordingKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.play_recording",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        timerToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.timer_toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        timerResetKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.timer_reset",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        for (int i = 0; i < QUICK_MACRO_BINDS; i++) {
            quickMacroKeys[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                    "key.macroslop.macro_" + (i + 1),
                    InputConstants.Type.KEYBOARD,
                    InputConstants.UNKNOWN.getValue(),
                    category
            ));
        }

        for (int i = 0; i < MAX_PRESETS; i++) {
            presetKeys[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                    "key.macroslop.preset_" + (i + 1),
                    InputConstants.Type.KEYBOARD,
                    InputConstants.UNKNOWN.getValue(),
                    category
            ));
        }

        cardinalKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.cardinal",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        cancelKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.cancel",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        freecamToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.freecam_toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_F6,
                category
        ));

        routeRecordKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.macroslop.route_record",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_F7,
                category
        ));

        for (KeyHolderController.HoldableKey hk : KeyHolderController.HoldableKey.values()) {
            KeyMapping km = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                    "key.macroslop.hold_" + hk.name().toLowerCase(Locale.ROOT),
                    InputConstants.Type.KEYBOARD,
                    InputConstants.UNKNOWN.getValue(),
                    category
            ));
            holdSingleKeys.put(hk, km);
        }

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            String msg = message.getString();
            macroController.onChatMessage(msg);
            miningController.onChatMessage(msg);
            fishingController.onChatMessage(msg, config);
            failsafes.onChatMessage(msg, config);
            PathWalker.onChatMessage(msg);
        });
        ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, timestamp) -> {
            String msg = message.getString();
            macroController.onChatMessage(msg);
            miningController.onChatMessage(msg);
            fishingController.onChatMessage(msg, config);
            failsafes.onChatMessage(msg, config);
            PathWalker.onChatMessage(msg);
        });

        LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register((context, hitResult) -> {
            farmEsp.emitGizmos(config);
            miningController.emitGizmos(config);
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            keyHolder.onClientTick(client, config);
            macroController.onClientTick(client, config);
            farmEsp.onClientTick(client, config);
            fishingController.onClientTick(client, config);
            miningController.onClientTick(client, config);
            routeRecorder.onClientTick(client, config);
            recorderController.onClientTick(client, config);
            statsHud.onClientTick(client);
            playerAlert.onClientTick(client, config);
            failsafes.onClientTick(client, config);
            freecamController.onClientTick(client);
            if (client.player == null) return;

            // Continuous Sprint: while holding Sprint key (Ctrl) and moving forward,
            // automatically re-sprint after bumping into blocks/walls
            if (config.continuousSprint
                    && client.gui.screen() == null
                    && client.options.keySprint.isDown()
                    && client.options.keyUp.isDown()
                    && !client.player.isSprinting()
                    && !client.player.isShiftKeyDown()
                    && !client.player.isUsingItem()
                    && !client.player.horizontalCollision) {
                client.player.setSprinting(true);
            }

            while (openUiKey.consumeClick()) {
                client.gui.setScreen(createMainScreen(null));
            }

            while (radialWheelKey.consumeClick()) {
                client.gui.setScreen(new RadialWheelScreen(radialWheelKey));
            }

            while (togglePresetKey.consumeClick()) {
                keyHolder.toggleActivePreset(config);
            }

            while (swapFormKey.consumeClick()) {
                keyHolder.swapForm(config);
            }

            while (releaseAllKey.consumeClick()) {
                com.macroslop.core.AutomationManager.stopAll();
            }

            while (macroToggleKey.consumeClick()) {
                macroController.toggleSelected(config);
            }

            while (macroPauseKey.consumeClick()) {
                macroController.togglePause(config);
            }

            while (macroLockMouseKey.consumeClick()) {
                macroController.toggleMouseLock();
            }

            while (macroReturnViewKey.consumeClick()) {
                macroController.returnToPerspective(config);
            }

            while (toggleEspKey.consumeClick()) {
                config.espEnabled = !config.espEnabled;
                config.save();
                farmEsp.requestImmediateScan();
                client.player.sendOverlayMessage(Component.literal(
                        "§b[Macroslop] §fFarm Block ESP: " + (config.espEnabled ? "§aON" : "§cOFF")));
            }

            while (fishingToggleKey.consumeClick()) {
                fishingController.toggle(config);
            }

            while (miningToggleKey.consumeClick()) {
                miningController.toggle(config);
            }

            while (pickobulusNowKey.consumeClick()) {
                miningController.triggerPickobulusNow(config);
            }

            while (miningQuickWaypointKey.consumeClick()) {
                miningController.quickAddWaypoint(config);
            }

            while (routeRecordKey.consumeClick()) {
                routeRecorder.toggle(config);
            }

            while (freecamToggleKey.consumeClick()) {
                freecamController.toggle();
            }

            while (miningPriorityCycleKey.consumeClick()) {
                miningController.cyclePriorityPreset(config);
            }

            while (recordMacroKey.consumeClick()) {
                recorderController.toggleRecording();
            }

            while (playRecordingKey.consumeClick()) {
                recorderController.togglePlayback(config);
            }

            while (timerToggleKey.consumeClick()) {
                timerController.toggleStartPause(config);
            }

            while (timerResetKey.consumeClick()) {
                timerController.reset();
            }

            for (int i = 0; i < QUICK_MACRO_BINDS; i++) {
                while (quickMacroKeys[i].consumeClick()) {
                    macroController.toggleMacro(i, config);
                }
            }

            for (int i = 0; i < MAX_PRESETS; i++) {
                while (presetKeys[i].consumeClick()) {
                    if (i < config.presets.size()) {
                        keyHolder.selectPreset(i, config);
                    }
                }
            }

            while (cardinalKey.consumeClick()) {
                controller.startNearestCardinal(config);
            }

            while (cancelKey.consumeClick()) {
                controller.cancel();
            }

            for (Map.Entry<KeyHolderController.HoldableKey, KeyMapping> entry : holdSingleKeys.entrySet()) {
                while (entry.getValue().consumeClick()) {
                    keyHolder.toggleSingle(entry.getKey());
                }
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            for (String root : new String[]{"macroslop"}) {
                dispatcher.register(ClientCommands.literal(root)
                        .executes(ctx -> {
                            Minecraft mc = Minecraft.getInstance();
                            mc.execute(() -> mc.gui.setScreen(createMainScreen(null)));
                            return 1;
                        })
                        .then(ClientCommands.literal("hud")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    mc.execute(() -> mc.gui.setScreen(createHudEditorScreen(null)));
                                    return 1;
                                }))
                        .then(ClientCommands.literal("keys")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    mc.execute(() -> mc.gui.setScreen(createKeybindsScreen(null)));
                                    return 1;
                                }))
                        .then(ClientCommands.literal("route")
                                .then(ClientCommands.literal("add")
                                        .executes(ctx -> {
                                            Minecraft mc = Minecraft.getInstance();
                                            mc.execute(() -> miningController.quickAddWaypoint(config));
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("profile")
                                .then(ClientCommands.argument("name", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String raw = StringArgumentType.getString(ctx, "name");
                                            Minecraft mc = Minecraft.getInstance();
                                            mc.execute(() -> {
                                                for (com.macroslop.config.ActivityProfile ap : com.macroslop.config.ActivityProfile.values()) {
                                                    if (ap.name().equalsIgnoreCase(raw) || ap.displayName.equalsIgnoreCase(raw)) {
                                                        switchProfile(ap);
                                                        return;
                                                    }
                                                }
                                                if (mc.player != null) {
                                                    mc.player.sendOverlayMessage(Component.literal(
                                                            "§c[Macroslop] §fUnknown profile. Use: mining, farming, fishing, custom"));
                                                }
                                            });
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("esp")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    mc.execute(() -> {
                                        config.espEnabled = !config.espEnabled;
                                        config.save();
                                        farmEsp.requestImmediateScan();
                                        if (mc.player != null) {
                                            mc.player.sendOverlayMessage(Component.literal(
                                                    "§b[Macroslop] §fFarm Block ESP: " + (config.espEnabled ? "§aON" : "§cOFF")));
                                        }
                                    });
                                    return 1;
                                }))
                        .then(ClientCommands.literal("fish")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    mc.execute(() -> fishingController.toggle(config));
                                    return 1;
                                }))
                        .then(ClientCommands.literal("mine")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    mc.execute(() -> miningController.toggle(config));
                                    return 1;
                                }))
                        .then(ClientCommands.literal("rec")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    mc.execute(recorderController::toggleRecording);
                                    return 1;
                                }))
                        .then(ClientCommands.literal("play")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    mc.execute(() -> recorderController.togglePlayback(config));
                                    return 1;
                                }))
                        .then(ClientCommands.literal("timer")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    mc.execute(() -> timerController.toggleStartPause(config));
                                    return 1;
                                })
                                .then(ClientCommands.literal("reset")
                                        .executes(ctx -> {
                                            Minecraft mc = Minecraft.getInstance();
                                            mc.execute(timerController::reset);
                                            return 1;
                                        }))
                                .then(ClientCommands.literal("toggle")
                                        .executes(ctx -> {
                                            Minecraft mc = Minecraft.getInstance();
                                            mc.execute(() -> {
                                                config.timer.enabled = !config.timer.enabled;
                                                config.save();
                                            });
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("setview")
                                .then(ClientCommands.argument("pitch", FloatArgumentType.floatArg(-90.0f, 90.0f))
                                        .then(ClientCommands.argument("yaw", FloatArgumentType.floatArg(-360.0f, 360.0f))
                                                .executes(ctx -> {
                                                    float pitch = FloatArgumentType.getFloat(ctx, "pitch");
                                                    float yaw = FloatArgumentType.getFloat(ctx, "yaw");
                                                    Minecraft mc = Minecraft.getInstance();
                                                    mc.execute(() -> {
                                                        controller.startTo(yaw, pitch, true, true, config.durationSeconds);
                                                        if (mc.player != null) {
                                                            mc.player.sendOverlayMessage(Component.literal(
                                                                    String.format(Locale.ROOT, "§b[Macroslop] §fRotating to Pitch %.1f° / Yaw %.1f°", pitch, yaw)));
                                                        }
                                                    });
                                                    return 1;
                                                })
                                                .then(ClientCommands.argument("duration", FloatArgumentType.floatArg(0.05f, 2.0f))
                                                        .executes(ctx -> {
                                                            float pitch = FloatArgumentType.getFloat(ctx, "pitch");
                                                            float yaw = FloatArgumentType.getFloat(ctx, "yaw");
                                                            float dur = FloatArgumentType.getFloat(ctx, "duration");
                                                            Minecraft mc = Minecraft.getInstance();
                                                            mc.execute(() -> {
                                                                controller.startTo(yaw, pitch, true, true, dur);
                                                                if (mc.player != null) {
                                                                    mc.player.sendOverlayMessage(Component.literal(
                                                                            String.format(Locale.ROOT, "§b[Macroslop] §fRotating to Pitch %.1f° / Yaw %.1f° (%.2fs)", pitch, yaw, dur)));
                                                                }
                                                            });
                                                            return 1;
                                                        }))))));
            }
        });
    }

    public static Screen createMainScreen(Screen parent) {
        return new com.macroslop.ui.StudioComposeScreen(parent);
    }

    public static Screen createHudEditorScreen(Screen parent) {
        return new com.macroslop.ui.StudioHudEditorScreen(parent);
    }

    public static Screen createKeybindsScreen(Screen parent) {
        return new com.macroslop.ui.StudioComposeScreen(parent, com.macroslop.ui.StudioTab.KEYBINDS);
    }
}
