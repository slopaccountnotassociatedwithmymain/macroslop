package com.macroslop.core;

import com.macroslop.MacroslopClient;
import com.macroslop.MacroslopConfig;

/**
 * Single source of truth for querying, pausing, and stopping all active automation controllers.
 */
public final class AutomationManager {
    private AutomationManager() {}

    public static boolean isAnyRunning() {
        return isAnyRunning(true);
    }

    public static boolean isAnyRunning(boolean includeKeyHolder) {
        return MacroslopClient.getMacroController().isRunning()
                || MacroslopClient.getMiningController().isRunning()
                || MacroslopClient.getFishingController().isRunning()
                || MacroslopClient.getRecorderController().isPlaying()
                || (includeKeyHolder && MacroslopClient.getKeyHolder().isPresetActive());
    }

    public static void stopOthers(String activeOwner) {
        MacroslopConfig config = MacroslopClient.getConfig();
        MacroslopClient.getController().cancel();
        if (!"macro".equals(activeOwner) && MacroslopClient.getMacroController().isRunning()) {
            MacroslopClient.getMacroController().stop();
        }
        if (!"mining".equals(activeOwner) && MacroslopClient.getMiningController().isRunning()) {
            MacroslopClient.getMiningController().stop("Switched Task");
        }
        if (!"fishing".equals(activeOwner) && MacroslopClient.getFishingController().isRunning()) {
            MacroslopClient.getFishingController().stop("Switched Task");
        }
        if (!"recorder".equals(activeOwner) && MacroslopClient.getRecorderController().isPlaying()) {
            MacroslopClient.getRecorderController().stopPlayback();
        }
        if (!"macro".equals(activeOwner) && !"keyholder".equals(activeOwner)
                && MacroslopClient.getKeyHolder().isPresetActive()) {
            MacroslopClient.getKeyHolder().setPresetActive(false, config);
        }
    }

    public static void stopAll() {
        MacroslopClient.getController().cancel();
        MacroslopClient.getMacroController().stop();
        MacroslopClient.getFishingController().stop();
        MacroslopClient.getMiningController().stop();
        MacroslopClient.getRecorderController().stopPlayback();
        if (MacroslopClient.getRecorderController().isRecording()) {
            MacroslopClient.getRecorderController().stopRecording();
        }
        if (MacroslopClient.getRouteRecorder().isRecording()) {
            MacroslopClient.getRouteRecorder().stop(MacroslopClient.getConfig());
        }
        MacroslopClient.getKeyHolder().releaseAll();
    }

    public static void pauseAllForFailsafe(String reason, MacroslopConfig config) {
        if (MacroslopClient.getMacroController().isRunning() && !MacroslopClient.getMacroController().isPaused()) {
            MacroslopClient.getMacroController().togglePause(config);
        }
        if (MacroslopClient.getMiningController().isRunning()) {
            MacroslopClient.getMiningController().stop(reason);
        }
        if (MacroslopClient.getFishingController().isRunning()) {
            MacroslopClient.getFishingController().stop(reason);
        }
        if (MacroslopClient.getRecorderController().isPlaying()) {
            MacroslopClient.getRecorderController().stopPlayback();
        }
        if (MacroslopClient.getKeyHolder().isPresetActive()) {
            MacroslopClient.getKeyHolder().setPresetActive(false, config);
        }
    }
}
