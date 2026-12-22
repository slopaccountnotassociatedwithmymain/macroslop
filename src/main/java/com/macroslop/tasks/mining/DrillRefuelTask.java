package com.macroslop.tasks.mining;

import com.macroslop.FailsafeManager;
import com.macroslop.MacroslopClient;
import com.macroslop.MacroslopConfig;
import com.macroslop.input.InputController;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Automatic Drill Refuel state machine:
 * /getfromsacks <item> -> Abiphone -> Jotraeline Greatforge -> Drill Anvil (Drill first, Fuel second, Hopper, Take Drill).
 */
public final class DrillRefuelTask {
    public enum Outcome {
        RUNNING,
        COMPLETED,
        ABORTED
    }

    private enum Step {
        SEND_SACK_CMD,
        OPEN_ABIPHONE,
        USE_ABIPHONE,
        WAIT_ABIPHONE_MENU,
        CLICK_JOTRAELINE,
        WAIT_DRILL_ANVIL,
        INSERT_DRILL,
        INSERT_FUEL,
        CLICK_HOPPER,
        TAKE_DRILL,
        CLOSE_AND_RESUME
    }

    private Step step = Step.SEND_SACK_CMD;
    private long stepStartedMs = 0L;
    private long nextActionMs = 0L;
    private long lastFuelCheckMs = 0L;
    private long lastFinishedMs = 0L;
    private int drillHotbarSlot = -1;

    public void resetOnStart() {
        lastFuelCheckMs = 0L;
    }

    public boolean shouldStartAutoRefuel(Minecraft mc, com.macroslop.config.MiningConfig cfg, int savedPickaxeSlot, long now) {
        if (!cfg.autoRefuelDrill) return false;
        if ((now - lastFuelCheckMs) < 1500L) return false;
        if ((now - lastFinishedMs) < 15_000L) return false;
        lastFuelCheckMs = now;

        int drillSlot = mc.player.getInventory().getSelectedSlot();
        int fuel = FailsafeManager.parseDrillFuel(mc.player.getMainHandItem());
        if (fuel < 0 && savedPickaxeSlot >= 0 && savedPickaxeSlot <= 8) {
            int altFuel = FailsafeManager.parseDrillFuel(mc.player.getInventory().getItem(savedPickaxeSlot));
            if (altFuel >= 0) {
                fuel = altFuel;
                drillSlot = savedPickaxeSlot;
            }
        }
        if (fuel < 0 || fuel > cfg.fuelMinThreshold) return false;
        return begin(mc, now, drillSlot, "Drill fuel low (" + fuel + ")");
    }

    public boolean begin(Minecraft mc, long now, int drillSlot, String reason) {
        if (mc == null || mc.player == null) return false;
        InputController.releaseAllKeys(mc);
        MacroslopClient.getController().cancel();
        this.drillHotbarSlot = drillSlot;
        this.step = Step.SEND_SACK_CMD;
        this.stepStartedMs = now;
        this.nextActionMs = now + MiningContext.randomInt(320, 540);
        String msg = (reason != null && !reason.isBlank()) ? reason : "Drill refuel";
        mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §e" + msg + " — Auto-Refueling via Abiphone..."));
        return true;
    }

    public Outcome tick(Minecraft mc, com.macroslop.config.MiningConfig cfg, int savedPickaxeSlot, long now, Consumer<String> onFatalStop) {
        InputController.releaseAllKeys(mc);
        if (mc.player == null || mc.gameMode == null) {
            onFatalStop.accept("Player unavailable");
            return Outcome.ABORTED;
        }
        if (now < nextActionMs && step != Step.WAIT_ABIPHONE_MENU && step != Step.WAIT_DRILL_ANVIL) {
            return Outcome.RUNNING;
        }
        return switch (step) {
            case SEND_SACK_CMD -> stepSendSack(mc, cfg, now);
            case OPEN_ABIPHONE -> stepOpenAbiphone(mc, cfg, savedPickaxeSlot, now);
            case USE_ABIPHONE -> stepUseAbiphone(mc, now);
            case WAIT_ABIPHONE_MENU -> stepWaitScreen(mc, savedPickaxeSlot, now, "abiphone", 6500L,
                    Step.CLICK_JOTRAELINE, 480, 760, "Abiphone menu timed out");
            case CLICK_JOTRAELINE -> stepClickJotraeline(mc, savedPickaxeSlot, now);
            case WAIT_DRILL_ANVIL -> stepWaitScreen(mc, savedPickaxeSlot, now, "drill anvil", 15_000L,
                    Step.INSERT_DRILL, 520, 780, "Drill Anvil timed out");
            case INSERT_DRILL -> stepInsertDrill(mc, savedPickaxeSlot, now);
            case INSERT_FUEL -> stepInsertFuel(mc, cfg, savedPickaxeSlot, now);
            case CLICK_HOPPER -> stepClickHopper(mc, savedPickaxeSlot, now);
            case TAKE_DRILL -> stepTakeDrill(mc, savedPickaxeSlot, now);
            case CLOSE_AND_RESUME -> stepCloseAndFinish(mc, savedPickaxeSlot, now);
        };
    }

    private Outcome stepSendSack(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now) {
        String item = (cfg.refuelSackItem != null && !cfg.refuelSackItem.isBlank())
                ? cfg.refuelSackItem.trim() : "OIL_BARREL";
        if (mc.player.connection != null) {
            mc.player.connection.sendCommand("getfromsacks " + item);
        }
        advance(Step.OPEN_ABIPHONE, now, 760, 1080);
        return Outcome.RUNNING;
    }

    private Outcome stepOpenAbiphone(Minecraft mc, com.macroslop.config.MiningConfig cfg, int savedPickaxeSlot, long now) {
        int abiSlot = (cfg.abiphoneSlot >= 0 && cfg.abiphoneSlot <= 8)
                ? cfg.abiphoneSlot : InputController.findHotbarSlotByKeyword(mc, "abiphone");
        if (abiSlot < 0) return abort(mc, savedPickaxeSlot, now, "Abiphone not found on hotbar");
        mc.player.getInventory().setSelectedSlot(abiSlot);
        advance(Step.USE_ABIPHONE, now, 260, 440);
        return Outcome.RUNNING;
    }

    private Outcome stepUseAbiphone(Minecraft mc, long now) {
        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        advance(Step.WAIT_ABIPHONE_MENU, now, 480, 740);
        return Outcome.RUNNING;
    }

    private Outcome stepWaitScreen(Minecraft mc, int savedPickaxeSlot, long now, String keyword,
                                   long timeoutMs, Step next, int minMs, int maxMs, String timeoutMsg) {
        if ((now - stepStartedMs) > timeoutMs) return abort(mc, savedPickaxeSlot, now, timeoutMsg);
        if (now < nextActionMs) return Outcome.RUNNING;
        if (mc.gui.screen() instanceof AbstractContainerScreen<?> screen) {
            String title = ChatFormatting.stripFormatting(screen.getTitle().getString());
            if (title != null && title.toLowerCase(Locale.ROOT).contains(keyword)) {
                advance(next, now, minMs, maxMs);
            }
        }
        return Outcome.RUNNING;
    }

    private Outcome stepClickJotraeline(Minecraft mc, int savedPickaxeSlot, long now) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return (now - stepStartedMs) > 3500L ? abort(mc, savedPickaxeSlot, now, "Abiphone menu closed early") : Outcome.RUNNING;
        }
        AbstractContainerMenu menu = screen.getMenu();
        Slot jotraeline = null, firstHead = null;
        for (Slot s : menu.slots) {
            if (s.container == mc.player.getInventory() || s.getItem().isEmpty()) continue;
            String name = InputController.getCleanHoverName(s.getItem());
            if (name.contains("jotraeline") || name.contains("greatforge") || name.contains("drill maintenance")) {
                jotraeline = s;
                break;
            }
            if (firstHead == null && s.getItem().is(Items.PLAYER_HEAD)) firstHead = s;
        }
        Slot target = jotraeline != null ? jotraeline : firstHead;
        if (target != null) {
            mc.gameMode.handleContainerInput(menu.containerId, target.index, 0, ContainerInput.PICKUP, mc.player);
            advance(Step.WAIT_DRILL_ANVIL, now, 620, 920);
        } else if ((now - stepStartedMs) > 3500L) {
            return abort(mc, savedPickaxeSlot, now, "Jotraeline contact not found");
        }
        return Outcome.RUNNING;
    }

    private Outcome stepInsertDrill(Minecraft mc, int savedPickaxeSlot, long now) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return abort(mc, savedPickaxeSlot, now, "Drill Anvil closed before inserting drill");
        }
        AbstractContainerMenu menu = screen.getMenu();
        for (Slot s : menu.slots) {
            if (s.container == mc.player.getInventory() && isDrillStack(s.getItem())) {
                mc.gameMode.handleContainerInput(menu.containerId, s.index, 0, ContainerInput.QUICK_MOVE, mc.player);
                advance(Step.INSERT_FUEL, now, 540, 820);
                return Outcome.RUNNING;
            }
        }
        return (now - stepStartedMs) > 3000L ? abort(mc, savedPickaxeSlot, now, "Drill not found in inventory") : Outcome.RUNNING;
    }

    private Outcome stepInsertFuel(Minecraft mc, com.macroslop.config.MiningConfig cfg, int savedPickaxeSlot, long now) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return abort(mc, savedPickaxeSlot, now, "Drill Anvil closed before inserting fuel");
        }
        AbstractContainerMenu menu = screen.getMenu();
        for (Slot s : menu.slots) {
            if (s.container == mc.player.getInventory() && isFuelStack(s.getItem(), cfg.refuelSackItem)) {
                mc.gameMode.handleContainerInput(menu.containerId, s.index, 0, ContainerInput.QUICK_MOVE, mc.player);
                advance(Step.CLICK_HOPPER, now, 580, 860);
                return Outcome.RUNNING;
            }
        }
        return (now - stepStartedMs) > 3500L ? abort(mc, savedPickaxeSlot, now, "Fuel item not found in inventory") : Outcome.RUNNING;
    }

    private Outcome stepClickHopper(Minecraft mc, int savedPickaxeSlot, long now) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return abort(mc, savedPickaxeSlot, now, "Drill Anvil closed before refueling");
        }
        AbstractContainerMenu menu = screen.getMenu();
        for (Slot s : menu.slots) {
            if (s.container == mc.player.getInventory() || s.getItem().isEmpty()) continue;
            if (s.getItem().is(Items.HOPPER) || InputController.getCleanHoverName(s.getItem()).contains("drill anvil")) {
                mc.gameMode.handleContainerInput(menu.containerId, s.index, 0, ContainerInput.PICKUP, mc.player);
                advance(Step.TAKE_DRILL, now, 640, 920);
                return Outcome.RUNNING;
            }
        }
        return (now - stepStartedMs) > 3500L ? abort(mc, savedPickaxeSlot, now, "Refuel hopper not found") : Outcome.RUNNING;
    }

    private Outcome stepTakeDrill(Minecraft mc, int savedPickaxeSlot, long now) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return abort(mc, savedPickaxeSlot, now, "Drill Anvil closed before taking drill");
        }
        AbstractContainerMenu menu = screen.getMenu();
        Slot outSlot = null;
        if (menu.slots.size() > 13 && menu.slots.get(13).container != mc.player.getInventory()
                && isDrillStack(menu.slots.get(13).getItem())) {
            outSlot = menu.slots.get(13);
        } else {
            for (Slot s : menu.slots) {
                if (s.container != mc.player.getInventory() && isDrillStack(s.getItem())) {
                    outSlot = s;
                    break;
                }
            }
        }
        if (outSlot != null) {
            mc.gameMode.handleContainerInput(menu.containerId, outSlot.index, 0, ContainerInput.QUICK_MOVE, mc.player);
            advance(Step.CLOSE_AND_RESUME, now, 460, 700);
        } else if ((now - stepStartedMs) > 4000L) {
            return abort(mc, savedPickaxeSlot, now, "Refueled drill not found in output slot");
        }
        return Outcome.RUNNING;
    }

    private Outcome stepCloseAndFinish(Minecraft mc, int savedPickaxeSlot, long now) {
        mc.player.closeContainer();
        restoreDrillHotbarSlot(mc, savedPickaxeSlot);
        lastFinishedMs = now;
        mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aDrill refueled! Resuming mining..."));
        return Outcome.COMPLETED;
    }

    private Outcome abort(Minecraft mc, int savedPickaxeSlot, long now, String reason) {
        if (mc.player != null && mc.gui.screen() instanceof AbstractContainerScreen<?>) {
            mc.player.closeContainer();
        }
        restoreDrillHotbarSlot(mc, savedPickaxeSlot);
        lastFinishedMs = now + 20_000L;
        if (mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §cAuto-Refuel aborted: " + reason));
        }
        return Outcome.ABORTED;
    }

    private void advance(Step next, long now, int minMs, int maxMs) {
        this.step = next;
        this.stepStartedMs = now;
        this.nextActionMs = now + MiningContext.randomInt(minMs, maxMs);
    }

    private void restoreDrillHotbarSlot(Minecraft mc, int savedPickaxeSlot) {
        if (mc.player == null) return;
        if (drillHotbarSlot >= 0 && drillHotbarSlot <= 8
                && isDrillStack(mc.player.getInventory().getItem(drillHotbarSlot))) {
            mc.player.getInventory().setSelectedSlot(drillHotbarSlot);
            return;
        }
        for (int i = 0; i < 9; i++) {
            if (isDrillStack(mc.player.getInventory().getItem(i))) {
                mc.player.getInventory().setSelectedSlot(i);
                return;
            }
        }
        if (savedPickaxeSlot >= 0 && savedPickaxeSlot <= 8) {
            mc.player.getInventory().setSelectedSlot(savedPickaxeSlot);
        }
    }

    public static boolean isDrillStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (FailsafeManager.parseDrillFuel(stack) >= 0) return true;
        return InputController.getCleanHoverName(stack).contains("drill");
    }

    public static boolean isFuelStack(ItemStack stack, String sackItemId) {
        if (stack == null || stack.isEmpty()) return false;
        String expected = (sackItemId != null && !sackItemId.isBlank() ? sackItemId : "OIL_BARREL")
                .replace('_', ' ').trim().toLowerCase(Locale.ROOT);
        if (!expected.isEmpty() && InputController.getCleanHoverName(stack).contains(expected)) return true;
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (Component line : lore.lines()) {
                String clean = ChatFormatting.stripFormatting(line.getString());
                if (clean == null) continue;
                String low = clean.toLowerCase(Locale.ROOT);
                if (low.contains("machine fuel") || low.contains("drill fuel")
                        || low.contains("fuel to a refuelable")) {
                    return true;
                }
            }
        }
        return false;
    }
}
