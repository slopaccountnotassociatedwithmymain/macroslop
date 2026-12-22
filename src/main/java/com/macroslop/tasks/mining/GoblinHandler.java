package com.macroslop.tasks.mining;

import com.macroslop.MacroslopClient;
import com.macroslop.MacroslopConfig;
import com.macroslop.RoundedRectRenderer;
import com.macroslop.input.InputController;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Golden & Diamond Goblin spawn alert (HUD + Chat + Bell chime within 24m) and strictly legit
 * auto-clicker (<= 2.85m vanilla entity reach + verified EntityHitResult + vanilla left-click).
 */
public final class GoblinHandler {
    private static final double GOBLIN_MAX_REACH = 2.85;
    private static final double GOBLIN_ALERT_RADIUS = 24.0;

    private final Map<Integer, Long> firstSeen = new HashMap<>();
    private final Map<Integer, Long> lastSeen = new HashMap<>();
    private final Map<Integer, Long> alertedIds = new HashMap<>();
    private long lastAlertScanMs = 0L;
    private String alertTitle = null;
    private String alertDetail = "";
    private boolean alertIsDiamond = false;
    private long alertUntilMs = 0L;

    private int targetId = -1;
    private long engageStartMs = 0L;
    private long lastClickMs = 0L;

    public void resetOnStart() {
        firstSeen.clear();
        lastSeen.clear();
        targetId = -1;
    }

    public void resetOnStop() {
        targetId = -1;
    }

    public void scanAlerts(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now) {
        if ((now - lastAlertScanMs) < 500L) return;
        lastAlertScanMs = now;
        alertedIds.entrySet().removeIf(e -> (now - e.getValue()) > 30_000L);

        Vec3 eye = mc.player.getEyePosition();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == null || e == mc.player || !e.isAlive() || e.isRemoved()) continue;
            String raw = e.hasCustomName() && e.getCustomName() != null
                    ? e.getCustomName().getString() : e.getDisplayName().getString();
            if (!isGoblinName(raw)) continue;
            double dist = eye.distanceTo(e.position());
            if (dist > GOBLIN_ALERT_RADIUS || alertedIds.containsKey(e.getId())) continue;

            alertedIds.put(e.getId(), now);
            String clean = ChatFormatting.stripFormatting(raw);
            boolean isDiamond = clean != null && clean.toLowerCase(Locale.ROOT).contains("diamond goblin");
            alertTitle = isDiamond ? "◆ DIAMOND GOBLIN ◆" : "★ GOLDEN GOBLIN ★";
            alertDetail = String.format(Locale.ROOT, "%.1fm away  •  %d, %d, %d",
                    dist, Mth.floor(e.getX()), Mth.floor(e.getY()), Mth.floor(e.getZ()));
            alertIsDiamond = isDiamond;
            alertUntilMs = now + 6500L;

            if (cfg.goblinAlertSound) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BELL_BLOCK, isDiamond ? 1.55f : 1.30f, 1.0f));
            }
            String color = isDiamond ? "§b" : "§6";
            String label = isDiamond ? "Diamond Goblin" : "Golden Goblin";
            mc.player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                    "%s§l[GOBLIN ALERT] %s%s §fspotted %s%.1fm §faway! §7(%d, %d, %d)",
                    color, color, label, color, dist,
                    Mth.floor(e.getX()), Mth.floor(e.getY()), Mth.floor(e.getZ()))));
            break;
        }
    }

    public boolean tryEngage(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now) {
        lastSeen.entrySet().removeIf(e -> {
            if (now - e.getValue() > 2500L) {
                firstSeen.remove(e.getKey());
                return true;
            }
            return false;
        });

        Entity goblin = findReachableGoblin(mc, GOBLIN_MAX_REACH);
        if (goblin == null) return false;

        int id = goblin.getId();
        firstSeen.putIfAbsent(id, now);
        lastSeen.put(id, now);
        long reqWaitMs = Math.max(500L, (long) (cfg.goblinWaitSec * 1000.0f));
        if ((now - firstSeen.get(id)) < reqWaitMs) return false;

        InputController.releaseAllKeys(mc);
        targetId = id;
        engageStartMs = now;
        lastClickMs = 0L;
        MiningContext.aimAtPointNatural(mc, goblin.getBoundingBox().getCenter(), 0.16f);
        mc.player.sendOverlayMessage(Component.literal("§6[Macroslop] §eClicking Golden/Diamond Goblin..."));
        return true;
    }

    /** Returns true while still engaging the goblin, false when finished/lost so caller resumes mining. */
    public boolean tickEngaging(Minecraft mc, long now) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyUp.setDown(false);
        mc.options.keyShift.setDown(false);
        mc.options.keyJump.setDown(false);

        Entity target = mc.level != null ? mc.level.getEntity(targetId) : null;
        if (target == null || !target.isAlive() || target.isRemoved() || (now - engageStartMs) > 7000L) {
            clearTarget();
            return false;
        }

        Vec3 center = target.getBoundingBox().getCenter();
        double dist = mc.player.getEyePosition().distanceTo(center);
        if (dist > GOBLIN_MAX_REACH + 0.10 || !MiningContext.hasLineOfSightToPoint(mc, center)) {
            clearTarget();
            return false;
        }

        boolean crosshairOnGoblin = mc.hitResult instanceof EntityHitResult ehr
                && ehr.getEntity().getId() == target.getId();
        if (!crosshairOnGoblin && !MacroslopClient.getController().isActive()) {
            Vec3 organic = center.add(
                    MiningContext.randomFloat(-0.05f, 0.05f),
                    MiningContext.randomFloat(-0.05f, 0.05f),
                    MiningContext.randomFloat(-0.05f, 0.05f));
            MiningContext.aimAtPointNatural(mc, organic, 0.13f);
            return true;
        }

        if (crosshairOnGoblin && !MacroslopClient.getController().isActive()
                && (now - lastClickMs) >= MiningContext.randomInt(220, 360)) {
            InputController.clickVanillaKey(mc.options.keyAttack);
            lastClickMs = now;
        }
        return true;
    }

    public void renderAlertHud(GuiGraphicsExtractor graphics, MacroslopConfig config, Minecraft mc) {
        if (config == null || config.mining == null || !config.mining.goblinAlertEnabled
                || alertTitle == null || mc == null || mc.player == null || mc.gui.screen() != null) {
            return;
        }
        if (System.currentTimeMillis() >= alertUntilMs) {
            alertTitle = null;
            return;
        }
        int sw = mc.getWindow().getGuiScaledWidth();
        int titleW = mc.font.width(alertTitle);
        int subW = mc.font.width(alertDetail);
        int boxW = Math.max(titleW, subW) + 28;
        int boxH = 34;
        int boxX = (sw - boxW) / 2;
        int boxY = 88;
        int borderCol = alertIsDiamond ? 0xFF38BDF8 : 0xFFF59E0B;
        int bgCol = alertIsDiamond ? 0xE60B1E2D : 0xE6261A08;
        RoundedRectRenderer.card(graphics, boxX, boxY, boxW, boxH, 7.0f, bgCol, borderCol);
        graphics.text(mc.font, Component.literal(alertTitle), boxX + (boxW - titleW) / 2, boxY + 6, borderCol, true);
        graphics.text(mc.font, Component.literal(alertDetail), boxX + (boxW - subW) / 2, boxY + 19, 0xFFF3F4F6, true);
    }

    private void clearTarget() {
        firstSeen.remove(targetId);
        lastSeen.remove(targetId);
        targetId = -1;
    }

    private static boolean isGoblinName(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        String clean = ChatFormatting.stripFormatting(raw);
        if (clean == null) return false;
        String lower = clean.toLowerCase(Locale.ROOT);
        return lower.contains("golden goblin") || lower.contains("diamond goblin");
    }

    private static Entity findReachableGoblin(Minecraft mc, double reach) {
        if (mc.level == null || mc.player == null) return null;
        Vec3 eye = mc.player.getEyePosition();
        double maxDist = Math.min(reach, GOBLIN_MAX_REACH);

        List<LivingEntity> nearbyLiving = new ArrayList<>();
        List<ArmorStand> goblinTags = new ArrayList<>();
        Entity directMatch = null;
        double directBestDist = Double.MAX_VALUE;

        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == null || e == mc.player || !e.isAlive() || e.isRemoved()) continue;
            if (e instanceof ArmorStand stand) {
                if (hasGoblinLabel(stand) && stand.position().distanceTo(eye) <= maxDist + 3.0) {
                    goblinTags.add(stand);
                }
            } else if (e instanceof LivingEntity living) {
                double d = eye.distanceTo(living.getBoundingBox().getCenter());
                if (d <= maxDist + 1.5) nearbyLiving.add(living);
                if (d <= maxDist && hasGoblinLabel(living) && d < directBestDist
                        && MiningContext.hasLineOfSightToPoint(mc, living.getBoundingBox().getCenter())) {
                    directBestDist = d;
                    directMatch = living;
                }
            }
        }
        if (directMatch != null) return directMatch;

        Entity tagMatch = null;
        double bestDist = Double.MAX_VALUE;
        for (ArmorStand tag : goblinTags) {
            LivingEntity bestHost = matchTagHost(tag, nearbyLiving);
            if (bestHost != null) {
                double d = eye.distanceTo(bestHost.getBoundingBox().getCenter());
                if (d <= maxDist && d < bestDist
                        && MiningContext.hasLineOfSightToPoint(mc, bestHost.getBoundingBox().getCenter())) {
                    bestDist = d;
                    tagMatch = bestHost;
                }
            }
        }
        return tagMatch;
    }

    private static boolean hasGoblinLabel(Entity e) {
        return isGoblinName(e.getDisplayName().getString())
                || (e.hasCustomName() && e.getCustomName() != null && isGoblinName(e.getCustomName().getString()));
    }

    private static LivingEntity matchTagHost(ArmorStand tag, List<LivingEntity> nearbyLiving) {
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity host : nearbyLiving) {
            double hdx = host.getX() - tag.getX();
            double hdz = host.getZ() - tag.getZ();
            double hDistSq = hdx * hdx + hdz * hdz;
            double dy = tag.getY() - host.getY();
            if (hDistSq <= 1.2 * 1.2 && dy >= -0.5 && dy <= 2.8) {
                double score = hDistSq + Math.abs(dy - 1.7) * 0.2;
                if (score < bestScore) {
                    bestScore = score;
                    best = host;
                }
            }
        }
        return best;
    }
}
