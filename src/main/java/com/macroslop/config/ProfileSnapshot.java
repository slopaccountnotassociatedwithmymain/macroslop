package com.macroslop.config;


public class ProfileSnapshot {
    public int presetIndex = 0;
    public int macroIndex = 0;
    public boolean showHudBadges = true;
    public boolean showStatsHud = false;
    public boolean showTimer = false;

    public ProfileSnapshot() {}

    public ProfileSnapshot(int presetIndex, int macroIndex, boolean showHudBadges, boolean showStatsHud, boolean showTimer) {
        this.presetIndex = Math.max(0, presetIndex);
        this.macroIndex = Math.max(0, macroIndex);
        this.showHudBadges = showHudBadges;
        this.showStatsHud = showStatsHud;
        this.showTimer = showTimer;
    }
}
