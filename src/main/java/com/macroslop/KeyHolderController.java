package com.macroslop;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class KeyHolderController {
    public enum HoldableKey {
        FORWARD("Forward", "W"),
        BACK("Back", "S"),
        LEFT("Left", "A"),
        RIGHT("Right", "D"),
        ATTACK("Attack", "LMB"),
        USE("Use", "RMB"),
        JUMP("Jump", "Space"),
        SNEAK("Sneak", "Shift"),
        SPRINT("Sprint", "Ctrl");

        public final String label;
        public final String shortLabel;

        HoldableKey(String label, String shortLabel) {
            this.label = label;
            this.shortLabel = shortLabel;
        }

        public KeyMapping resolve(Options opt) {
            return switch (this) {
                case FORWARD -> opt.keyUp;
                case BACK -> opt.keyDown;
                case LEFT -> opt.keyLeft;
                case RIGHT -> opt.keyRight;
                case ATTACK -> opt.keyAttack;
                case USE -> opt.keyUse;
                case JUMP -> opt.keyJump;
                case SNEAK -> opt.keyShift;
                case SPRINT -> opt.keySprint;
            };
        }
    }

    // Selected preset (chosen from wheel or UI) & whether it is actively running
    private int selectedPresetIndex = 0;
    private boolean presetActive = false;
    private boolean usingAltForm = false;

    // Keys currently forced down by this controller
    private final Set<HoldableKey> currentlyHeld = EnumSet.noneOf(HoldableKey.class);
    // Keys individually quick-toggled via Key Holder single-key keybinds
    private final Set<HoldableKey> quickToggled = EnumSet.noneOf(HoldableKey.class);
    // Keys locked via double-tap while a preset is active
    private final Set<HoldableKey> doubleTapHeld = EnumSet.noneOf(HoldableKey.class);
    private final Map<HoldableKey, Long> lastPhysicalPressMs = new EnumMap<>(HoldableKey.class);

    public int getSelectedPresetIndex() {
        return selectedPresetIndex;
    }

    public boolean isPresetActive() {
        return presetActive;
    }

    public boolean isUsingAltForm() {
        return usingAltForm;
    }

    public com.macroslop.config.Preset getSelectedPreset(MacroslopConfig config) {
        if (config == null || config.presets == null || config.presets.isEmpty()) return null;
        if (selectedPresetIndex < 0 || selectedPresetIndex >= config.presets.size()) {
            selectedPresetIndex = 0;
        }
        return config.presets.get(selectedPresetIndex);
    }

    /**
     * Selects a preset (e.g. from the Radial Wheel). Resets to Primary Form and arms it;
     * it starts working when the player presses the Start/Stop Active Preset keybind.
     */
    public void selectPreset(int index, MacroslopConfig config) {
        if (config == null || index < 0 || index >= config.presets.size()) return;
        boolean wasActive = presetActive;
        releasePresetOnly();
        selectedPresetIndex = index;
        usingAltForm = false;
        // If another preset was already running, keep stopped until user presses start button
        // (per spec: "when a preset is chosen, it'll start working when i press the button")
        if (wasActive) {
            MacroslopClient.getController().cancel();
        }
    }

    /**
     * Toggles the currently selected preset ON or OFF (Start / Stop button).
     */
    public void toggleActivePreset(MacroslopConfig config) {
        com.macroslop.config.Preset preset = getSelectedPreset(config);
        if (preset == null) return;

        if (presetActive) {
            releasePresetOnly();
            MacroslopClient.getController().cancel();
        } else {
            presetActive = true;
            if (!preset.hasAltForm) usingAltForm = false;
            com.macroslop.config.PresetForm form = preset.getForm(usingAltForm);
            MacroslopClient.getController().startForm(form, config);
            applyNow(config);
        }
    }

    /**
     * Instantly swaps between Primary Form and Alternative Form on the selected preset.
     */
    public void swapForm(MacroslopConfig config) {
        com.macroslop.config.Preset preset = getSelectedPreset(config);
        if (preset == null || !preset.hasAltForm) return;

        usingAltForm = !usingAltForm;
        if (presetActive) {
            com.macroslop.config.PresetForm form = preset.getForm(usingAltForm);
            MacroslopClient.getController().startForm(form, config);
            applyNow(config);
        }
    }

    /**
     * Explicitly sets Primary (useAlt=false) or Alternative (useAlt=true) Form on the selected preset.
     */
    public void setForm(boolean useAlt, MacroslopConfig config) {
        com.macroslop.config.Preset preset = getSelectedPreset(config);
        if (preset == null) return;
        if (useAlt && !preset.hasAltForm) return;
        usingAltForm = useAlt;
        if (presetActive) {
            com.macroslop.config.PresetForm form = preset.getForm(usingAltForm);
            MacroslopClient.getController().startForm(form, config);
            applyNow(config);
        }
    }

    public void setPresetActive(boolean active, MacroslopConfig config) {
        if (active && !presetActive) {
            toggleActivePreset(config);
        } else if (!active && presetActive) {
            toggleActivePreset(config);
        }
    }

    public void toggleSingle(HoldableKey key) {
        if (quickToggled.contains(key)) {
            quickToggled.remove(key);
            releaseKeyIfUnused(key);
        } else {
            quickToggled.add(key);
        }
    }

    private void releasePresetOnly() {
        presetActive = false;
        doubleTapHeld.clear();
        lastPhysicalPressMs.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) {
            for (HoldableKey k : EnumSet.copyOf(currentlyHeld)) {
                if (!quickToggled.contains(k)) {
                    k.resolve(mc.options).setDown(false);
                    currentlyHeld.remove(k);
                }
            }
        }
    }

    public void releaseAll() {
        presetActive = false;
        quickToggled.clear();
        doubleTapHeld.clear();
        lastPhysicalPressMs.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) {
            for (HoldableKey k : currentlyHeld) {
                k.resolve(mc.options).setDown(false);
            }
        }
        currentlyHeld.clear();
    }

    private void releaseKeyIfUnused(HoldableKey key) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null && currentlyHeld.remove(key)) {
            key.resolve(mc.options).setDown(false);
        }
    }

    /**
     * Called from KeyMappingMixin on physical keyboard/mouse press/release.
     * Implements: Normal (hold) -> Double-tap -> Toggled (held) -> Single press -> Normal (hold).
     */
    public void onPhysicalKeyEvent(InputConstants.Key key, boolean down, MacroslopConfig config) {
        if (!down) return;
        if (!presetActive || !config.doubleTapHoldEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null || mc.player == null || mc.gui.screen() != null) return;

        HoldableKey matched = matchHoldableKey(mc.options, key);
        if (matched == null) return;

        if (doubleTapHeld.contains(matched)) {
            // Toggled mode -> back to Normal mode on next press
            doubleTapHeld.remove(matched);
            lastPhysicalPressMs.put(matched, 0L);
            return;
        }

        long now = System.currentTimeMillis();
        long prev = lastPhysicalPressMs.getOrDefault(matched, 0L);
        if (prev > 0L && (now - prev) <= config.doubleTapWindowMs) {
            // Double-tap detected -> enter Toggled (held) mode
            doubleTapHeld.add(matched);
            lastPhysicalPressMs.put(matched, 0L);
        } else {
            lastPhysicalPressMs.put(matched, now);
        }
    }

    /**
     * Called at TAIL of KeyMapping.set(..., false) so releasing the 2nd tap of a double-tap
     * (or a preset-held key) never causes a 1-tick key release flicker.
     */
    public void reapplyIfHeld(InputConstants.Key key) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null || mc.gui.screen() != null) return;
        HoldableKey matched = matchHoldableKey(mc.options, key);
        if (matched != null && (doubleTapHeld.contains(matched) || currentlyHeld.contains(matched))) {
            matched.resolve(mc.options).setDown(true);
            currentlyHeld.add(matched);
        }
    }

    private HoldableKey matchHoldableKey(Options options, InputConstants.Key key) {
        for (HoldableKey hk : HoldableKey.values()) {
            if (hk.resolve(options).matches(key)) {
                return hk;
            }
        }
        return null;
    }

    private Set<HoldableKey> desiredKeys(MacroslopConfig config) {
        Set<HoldableKey> set = EnumSet.copyOf(quickToggled);
        if (presetActive) {
            com.macroslop.config.Preset preset = getSelectedPreset(config);
            if (preset != null) {
                set.addAll(preset.getForm(usingAltForm).getHeldKeySet());
            }
            set.addAll(doubleTapHeld);
        }
        return set;
    }

    public void onClientTick(Minecraft mc, MacroslopConfig config) {
        if (mc.player == null || mc.level == null) {
            if (!currentlyHeld.isEmpty() || presetActive || !quickToggled.isEmpty()) {
                releaseAll();
            }
            return;
        }

        if (config.keyHolderReleaseOnGui && mc.gui.screen() != null) {
            if (!currentlyHeld.isEmpty()) {
                for (HoldableKey k : currentlyHeld) {
                    k.resolve(mc.options).setDown(false);
                }
                currentlyHeld.clear();
            }
            return;
        }

        applyNow(config);
    }

    private void applyNow(MacroslopConfig config) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null) return;

        Set<HoldableKey> desired = desiredKeys(config);

        for (HoldableKey k : EnumSet.copyOf(currentlyHeld)) {
            if (!desired.contains(k)) {
                k.resolve(mc.options).setDown(false);
                currentlyHeld.remove(k);
            }
        }

        for (HoldableKey k : desired) {
            k.resolve(mc.options).setDown(true);
            currentlyHeld.add(k);
        }
    }

    public boolean isHudVisible(MacroslopConfig config) {
        if (!config.keyHolderShowHud) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) return false;
        return presetActive || !currentlyHeld.isEmpty();
    }

    public void renderHud(GuiGraphicsExtractor graphics, MacroslopConfig config) {
        if (!config.keyHolderShowHud) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) return;

        com.macroslop.config.Preset preset = getSelectedPreset(config);
        boolean anyHeld = !currentlyHeld.isEmpty();
        if (!presetActive && !anyHeld && preset == null) return;
        if (!presetActive && !anyHeld) return;

        StringBuilder sb = new StringBuilder();
        if (presetActive && preset != null) {
            sb.append("▶ ").append(preset.name);
            if (preset.hasAltForm) {
                sb.append(usingAltForm ? " [ALT]" : " [MAIN]");
            }
        }
        if (anyHeld) {
            if (!sb.isEmpty()) sb.append("  •  ");
            List<String> names = new ArrayList<>();
            for (HoldableKey k : currentlyHeld) {
                names.add(doubleTapHeld.contains(k) ? k.shortLabel + "*" : k.shortLabel);
            }
            sb.append(String.join(" + ", names));
        }

        String text = sb.toString();
        int accent = usingAltForm ? ModernUi.AMBER : ModernUi.primary();
        ModernUi.drawStatusBadge(graphics, mc.font, config, text, accent, ModernUi.nextStatusSlot());
    }
}
