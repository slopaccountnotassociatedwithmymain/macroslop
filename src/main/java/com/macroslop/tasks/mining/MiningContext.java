package com.macroslop.tasks.mining;

import com.macroslop.MacroslopClient;
import com.macroslop.MacroslopConfig;
import com.macroslop.MiningMacroController;
import com.macroslop.PathWalker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Shared mutable state, session stats, and thread-safe {@code volatile} chat/particle snapshots
 * shared across all mining sub-tasks ({@code DrillRefuelTask}, {@code GoblinHandler},
 * {@code TreasureChestSolver}, {@code DivanTreasureTask}, {@code PowderGrindTask},
 * {@code RouteRunnerTask}, {@code VeinMinerTask}, and {@code MiningHudRenderer}).
 */
public final class MiningContext {
    public final PathWalker pathWalker = new PathWalker();

    public boolean running = false;
    public MiningMacroController.State state = MiningMacroController.State.IDLE;

    // Active vein target & lookahead
    public BlockPos currentTarget = null;
    public BlockPos lastMinedPos = null;
    public Block currentTargetBlock = null;
    public Vec3 currentAimPoint = null;
    public BlockPos nextTarget = null;
    public Vec3 nextAimPoint = null;
    public long targetStartMs = 0L;
    public long waitUntilMs = 0L;
    public int offTargetTicks = 0;

    // Shared hotbar, ability, and route/scheduler telemetry
    public int savedPickaxeSlot = -1;
    public boolean abilityReady = false;
    public long lastAbilityMs = 0L;
    public long suppressTpCheckUntilMs = 0L;

    public int routeWaypointIndex = 0;
    public com.macroslop.config.MiningWaypoint activeWaypoint = null;
    public int activeWaypointIdx = -1;
    public com.macroslop.config.MiningWaypoint currentArrivedWaypoint = null;
    public int currentArrivedWaypointIdx = -1;
    public long legStartMs = 0L;
    public int totalRouteFailures = 0;
    public int totalRouteRepaths = 0;
    public int schedulerLoopsCompleted = 0;
    public long schedulerRouteStartMs = 0L;
    public boolean pendingPostRefuelAdvance = false;

    // Shared maps/sets
    public final Map<BlockPos, Long> ignoredUntil = new HashMap<>();
    public final Set<BlockPos> minedAtCurrentWaypoint = new HashSet<>();
    public final Map<BlockPos, Long> openedChests = new HashMap<>();

    // Powder & Divan shared HUD/gizmo refs
    public BlockPos chestPos = null;
    public BlockPos divanTreasureTarget = null;
    public BlockPos powderFocusBlock = null;
    public double lastWallDistDebug = 0.0;
    public final double[] lastDensityCardinals = new double[4];

    // Thread-boundary volatile snapshots written by network/chat threads, read by client tick
    public volatile boolean outOfManaDetected = false;
    public volatile Vec3 chestParticlePos = null;
    public volatile long chestParticleMs = 0L;
    public volatile int chestParticlesSeen = 0;
    public volatile boolean chestUnlockedByChat = false;
    public volatile long magicalForceDetectedMs = 0L;
    public volatile double lastDetectorDist = -1.0;
    public volatile long lastDetectorMs = 0L;
    public volatile boolean divanTreasureClaimed = false;

    // Session stats
    public int blocksMined = 0;
    public int titaniumMined = 0;
    public int chestsOpened = 0;
    public int treasuresFound = 0;
    public long sessionStartMs = 0L;

    public void resetSessionCounters() {
        blocksMined = 0;
        titaniumMined = 0;
        chestsOpened = 0;
        treasuresFound = 0;
        sessionStartMs = running ? System.currentTimeMillis() : 0L;
    }

    public double getBlocksPerHour() {
        if (blocksMined <= 0 || sessionStartMs <= 0L) return 0.0;
        double hours = Math.max(1.0 / 3600.0, (System.currentTimeMillis() - sessionStartMs) / 3_600_000.0);
        return blocksMined / hours;
    }

    public int getAbilitySecondsLeft(MacroslopConfig config) {
        if (abilityReady || config == null || config.mining == null) return 0;
        if (lastAbilityMs <= 0L) return 0;
        long elapsedSec = (System.currentTimeMillis() - lastAbilityMs) / 1000L;
        return Math.max(0, config.mining.abilityCooldownSec - (int) elapsedSec);
    }

    public static void aimAtPointNatural(Minecraft mc, Vec3 point, float baseDurationSec) {
        float[] ang = computeAngles(mc.player.getEyePosition(), point);
        MacroslopClient.getController().startNaturalTo(ang[0], ang[1], variedDuration(baseDurationSec));
    }

    public static float variedDuration(float baseSec) {
        float factor = randomFloat(0.78f, 1.28f);
        return Mth.clamp(baseSec * factor, 0.06f, 1.60f);
    }

    public static int randomInt(int min, int max) {
        if (max <= min) return min;
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    public static float randomFloat(float min, float max) {
        if (max <= min) return min;
        return min + ThreadLocalRandom.current().nextFloat() * (max - min);
    }

    public static float[] computeAngles(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, horiz));
        return new float[]{Mth.wrapDegrees(yaw), Mth.clamp(pitch, -90.0f, 90.0f)};
    }

    public static boolean hasLineOfSightToPoint(Minecraft mc, Vec3 target) {
        if (mc == null || mc.level == null || mc.player == null) return false;
        Vec3 eye = mc.player.getEyePosition();
        BlockHitResult hit = mc.level.clip(new ClipContext(
                eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.MISS) return true;
        return hit.getLocation().distanceTo(target) < 0.75;
    }

    public static boolean isWithinReach(Minecraft mc, BlockPos pos, float reach) {
        Vec3 eye = mc.player.getEyePosition();
        double dx = (pos.getX() + 0.5) - eye.x;
        double dy = (pos.getY() + 0.5) - eye.y;
        double dz = (pos.getZ() + 0.5) - eye.z;
        return dx * dx + dy * dy + dz * dz <= (reach + 0.35) * (reach + 0.35);
    }

    public static int resolveAoteSlot(Minecraft mc, com.macroslop.config.MiningConfig cfg) {
        if (mc == null || mc.player == null || cfg == null) return -1;
        if (cfg.aoteSlot >= 0 && cfg.aoteSlot <= 8) return cfg.aoteSlot;
        for (int i = 0; i < 9; i++) {
            ItemStack st = mc.player.getInventory().getItem(i);
            if (st == null || st.isEmpty()) continue;
            String name = ChatFormatting.stripFormatting(st.getHoverName().getString());
            if (name == null) continue;
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("aspect of the end") || lower.contains("aspect of the void")) {
                return i;
            }
        }
        return -1;
    }

    public static com.macroslop.config.MiningRoute getSelectedRoute(com.macroslop.config.MiningConfig cfg) {
        if (cfg == null || cfg.routes == null || cfg.routes.isEmpty()) return null;
        int idx = Math.max(0, Math.min(cfg.routes.size() - 1, cfg.selectedRouteIndex));
        return cfg.routes.get(idx);
    }
}
