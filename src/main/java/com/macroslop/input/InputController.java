package com.macroslop.input;

import com.macroslop.mixin.KeyMappingAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/**
 * Centralized vanilla input helpers: real KeyMapping clicks, safe key releases, and hotbar helpers.
 * Zero direct packet spoofing or synthetic attack/useItemOn calls.
 */
public final class InputController {
    private InputController() {}

    /**
     * Triggers a genuine vanilla key press on the bound key of {@code mapping} so Minecraft runs
     * its own raycast, reach check, cooldown, and arm swing animation.
     */
    public static void clickVanillaKey(KeyMapping mapping) {
        if (mapping == null) return;
        InputConstants.Key bound = ((KeyMappingAccessor) mapping).macroslop$getBoundKey();
        if (bound != null) {
            KeyMapping.click(bound);
        }
    }

    public static void releaseMovementKeys(Minecraft mc) {
        if (mc == null || mc.options == null) return;
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keySprint.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(false);
    }

    public static void releaseAllKeys(Minecraft mc) {
        if (mc == null || mc.options == null) return;
        releaseMovementKeys(mc);
        mc.options.keyAttack.setDown(false);
        mc.options.keyUse.setDown(false);
    }

    public static boolean selectHotbarSlot(Minecraft mc, int slot) {
        if (mc == null || mc.player == null || slot < 0 || slot > 8) return false;
        if (mc.player.getInventory().getSelectedSlot() != slot) {
            mc.player.getInventory().setSelectedSlot(slot);
        }
        return true;
    }

    public static String getCleanHoverName(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        String clean = ChatFormatting.stripFormatting(stack.getHoverName().getString());
        return clean != null ? clean.toLowerCase(Locale.ROOT) : "";
    }

    public static int findHotbarSlotByKeyword(Minecraft mc, String keyword) {
        if (mc == null || mc.player == null || keyword == null || keyword.isEmpty()) return -1;
        String low = keyword.toLowerCase(Locale.ROOT);
        for (int i = 0; i < 9; i++) {
            ItemStack st = mc.player.getInventory().getItem(i);
            if (!st.isEmpty() && getCleanHoverName(st).contains(low)) {
                return i;
            }
        }
        return -1;
    }
}
