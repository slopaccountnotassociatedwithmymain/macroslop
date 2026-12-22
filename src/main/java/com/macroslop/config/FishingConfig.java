package com.macroslop.config;


public class FishingConfig {
    public FishingDetectionMode detectionMode = FishingDetectionMode.HOLOGRAM_ONLY;
    public int reactionMinMs = 80;
    public int reactionMaxMs = 220;
    public int recastMinMs = 250;
    public int recastMaxMs = 550;
    public int maxCastTimeoutSec = 35;
    public boolean autoRecast = true;
    public boolean autoSelectRod = true;
    public boolean stopOnGuiOpen = true;
    public boolean stopOnTeleport = true;
    public boolean playAlertOnCatch = false;
    public boolean seaCreatureAlert = true;
    public boolean seaCreaturePause = true;
    public int weaponSwapSlot = -1;

    public void normalize() {
        if (detectionMode == null) detectionMode = FishingDetectionMode.HOLOGRAM_ONLY;
        reactionMinMs = Math.max(0, Math.min(2000, reactionMinMs));
        reactionMaxMs = Math.max(reactionMinMs, Math.min(2500, reactionMaxMs));
        recastMinMs = Math.max(100, Math.min(3000, recastMinMs));
        recastMaxMs = Math.max(recastMinMs, Math.min(4000, recastMaxMs));
        maxCastTimeoutSec = Math.max(0, Math.min(300, maxCastTimeoutSec));
        if (weaponSwapSlot < -1 || weaponSwapSlot > 8) weaponSwapSlot = -1;
    }
}
