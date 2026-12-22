package com.macroslop;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Monitors full inventory, drill fuel lore, Heat/Cold thresholds, health/mob damage drops,
 * and chat fail triggers (server restarts, pests/visitors, custom keywords).
 * Can optionally dispatch async Discord Webhook notifications.
 */
public class FailsafeManager {
    private static final Pattern FUEL_PATTERN = Pattern.compile("(?i)Fuel:\\s*([\\d,.]+k?)\\s*/\\s*([\\d,.]+k?)");
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    private String bannerTitle = null;
    private String bannerDetail = null;
    private long bannerUntilMs = 0L;

    private long lastInvWarnMs = 0L;
    private long lastFuelWarnMs = 0L;
    private long lastHeatWarnMs = 0L;
    private long lastWebhookMs = 0L;

    private float lastHealth = -1.0f;
    private float healthWindowDrop = 0.0f;
    private long healthWindowStartMs = 0L;

    public boolean isAnyAutomationRunning() {
        return com.macroslop.core.AutomationManager.isAnyRunning(false);
    }

    public void onClientTick(Minecraft mc, MacroslopConfig config) {
        if (mc == null || mc.player == null || mc.level == null || config == null) {
            lastHealth = -1.0f;
            return;
        }
        long now = System.currentTimeMillis();
        boolean active = isAnyAutomationRunning();

        // Health drop check (detects unexpected mob hits while macroing)
        float hp = mc.player.getHealth();
        if (active && config.failsafeHealthDrop && lastHealth > 0.0f && hp < lastHealth) {
            if (now - healthWindowStartMs > 4000L) {
                healthWindowStartMs = now;
                healthWindowDrop = 0.0f;
            }
            healthWindowDrop += (lastHealth - hp);
            if (healthWindowDrop >= 4.0f) {
                healthWindowDrop = 0.0f;
                triggerAlert("DAMAGE DETECTED", "Lost HP while automating — check mobs!", true, config);
            }
        }
        lastHealth = hp;

        if (!active) return;

        // 1. Full inventory check
        if (config.failsafeFullInventory && (now - lastInvWarnMs) > 15_000L) {
            if (mc.player.getInventory().getFreeSlot() == -1) {
                lastInvWarnMs = now;
                triggerAlert("INVENTORY FULL", "Your inventory has no free slots!", false, config);
            }
        }

        // 2. Drill Fuel check (only when Mining Macro is running and Auto-Refuel is OFF)
        if (config.failsafeDrillFuel && !config.mining.autoRefuelDrill
                && MacroslopClient.getMiningController().isRunning()
                && (now - lastFuelWarnMs) > 20_000L) {
            ItemStack main = mc.player.getMainHandItem();
            int fuel = parseDrillFuel(main);
            if (fuel >= 0 && fuel < config.mining.fuelMinThreshold) {
                lastFuelWarnMs = now;
                triggerAlert("LOW DRILL FUEL",
                        "Drill fuel down to " + fuel + " (threshold " + config.mining.fuelMinThreshold + ")",
                        fuel <= 50, config);
            }
        }

        // 3. Heat / Cold check
        if (config.failsafeHeatCold && (now - lastHeatWarnMs) > 15_000L) {
            int heat = MacroslopClient.getStatsHud().getCurrentHeat();
            int cold = MacroslopClient.getStatsHud().getCurrentCold();
            if (heat >= 85) {
                lastHeatWarnMs = now;
                triggerAlert("HIGH HEAT (" + heat + ")", "Magma Fields heat critical — step out or cool down!", true, config);
            } else if (cold >= 75) {
                lastHeatWarnMs = now;
                triggerAlert("HIGH COLD (-" + cold + ")", "Glacite Tunnels cold critical — warm up at campfire!", true, config);
            }
        }
    }

    public void onChatMessage(String raw, MacroslopConfig config) {
        if (raw == null || raw.isEmpty() || config == null) return;
        String clean = ChatFormatting.stripFormatting(raw);
        if (clean == null) return;
        String lower = clean.toLowerCase(Locale.ROOT);
        boolean active = isAnyAutomationRunning() || MacroslopClient.getKeyHolder().isPresetActive();

        // 1. Server restart warning (always relevant)
        if (config.failsafeServerRestart && (lower.contains("[important] this server will restart")
                || lower.contains("server reboot")
                || lower.contains("evacuating to hub"))) {
            triggerAlert("SERVER RESTART", clean, active, config);
            return;
        }

        // 2. Pest / Visitor chat alert
        if (active && config.failsafePestVisitor && (lower.contains("has appeared in plot")
                || lower.contains("a pest has spawned")
                || lower.contains("new visitor arrived")
                || lower.contains("visitor has arrived on your garden"))) {
            triggerAlert("GARDEN EVENT", clean, config.failsafePestAutoPause, config);
            return;
        }

        // 3. User custom keywords (comma-separated)
        if (active && config.failsafeCustomKeywords != null && !config.failsafeCustomKeywords.isBlank()) {
            String[] parts = config.failsafeCustomKeywords.split(",");
            for (String p : parts) {
                String kw = p.trim().toLowerCase(Locale.ROOT);
                if (!kw.isEmpty() && lower.contains(kw)) {
                    triggerAlert("CHAT TRIGGER: " + kw.toUpperCase(Locale.ROOT), clean, true, config);
                    return;
                }
            }
        }
    }

    public void triggerAlert(String title, String detail, boolean pauseAll, MacroslopConfig config) {
        this.bannerTitle = title;
        this.bannerDetail = detail != null ? detail : "";
        this.bannerUntilMs = System.currentTimeMillis() + 6500L;

        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.35f, 1.0f));
            if (mc.player != null) {
                mc.player.sendSystemMessage(Component.literal("§c§l[" + title + "] §f" + this.bannerDetail));
            }
        }

        if (pauseAll) {
            com.macroslop.core.AutomationManager.pauseAllForFailsafe(title, config);
        }

        if (config != null && config.discordAlertsEnabled) {
            sendDiscordWebhook(config.discordWebhookUrl, title, this.bannerDetail);
        }
    }

    private void sendDiscordWebhook(String url, String title, String detail) {
        if (url == null || !url.startsWith("https://")) return;
        long now = System.currentTimeMillis();
        if (now - lastWebhookMs < 10_000L) return;
        lastWebhookMs = now;

        try {
            String safeContent = ("**" + title + "**: " + detail)
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", " ");
            String json = "{\"content\":\"" + safeContent + "\"}";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url.trim()))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            HTTP.sendAsync(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {
        }
    }

    public static int parseDrillFuel(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return -1;
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return -1;
        for (Component line : lore.lines()) {
            String clean = ChatFormatting.stripFormatting(line.getString());
            if (clean == null) continue;
            Matcher m = FUEL_PATTERN.matcher(clean);
            if (m.find()) {
                return parseShortNumber(m.group(1));
            }
        }
        return -1;
    }

    private static int parseShortNumber(String raw) {
        if (raw == null) return -1;
        String s = raw.replace(",", "").trim().toLowerCase(Locale.ROOT);
        float mult = 1.0f;
        if (s.endsWith("k")) {
            mult = 1000.0f;
            s = s.substring(0, s.length() - 1);
        }
        try {
            return Math.round(Float.parseFloat(s) * mult);
        } catch (Exception e) {
            return -1;
        }
    }

    public void renderHud(GuiGraphicsExtractor g, MacroslopConfig config) {
        if (bannerTitle == null || config == null) return;
        long now = System.currentTimeMillis();
        if (now >= bannerUntilMs) {
            bannerTitle = null;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;

        int sw = mc.getWindow().getGuiScaledWidth();
        String title = "⚠ " + bannerTitle;
        String sub = bannerDetail != null && bannerDetail.length() > 54
                ? bannerDetail.substring(0, 52) + "…"
                : (bannerDetail != null ? bannerDetail : "");
        int w = Math.max(mc.font.width(title), mc.font.width(sub)) + 26;
        int h = sub.isEmpty() ? 22 : 34;
        int x = (sw - w) / 2;
        int y = 92;

        RoundedRectRenderer.shadowRounded(g, x, y + 1.5f, w, h, 7.0f, 8.0f, 0x88000000);
        RoundedRectRenderer.card(g, x, y, w, h, 7.0f, 0xEA2B1608, ModernUi.AMBER);
        int tw = mc.font.width(title);
        g.text(mc.font, Component.literal(title), x + (w - tw) / 2, y + 6, 0xFFFDE68A, true);
        if (!sub.isEmpty()) {
            int subW = mc.font.width(sub);
            g.text(mc.font, Component.literal(sub), x + (w - subW) / 2, y + 19, 0xFFFFFFFF, true);
        }
    }
}
