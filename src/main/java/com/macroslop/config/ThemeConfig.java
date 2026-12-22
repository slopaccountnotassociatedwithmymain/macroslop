package com.macroslop.config;


public class ThemeConfig {
    public String activePreset = "Graphite";
    public float cornerRadius = 8.0f;
    public float textScale = 1.15f;
    public float uiScale = 1.00f;
    public boolean useSmoothFont = true;
    public boolean inspectorOpen = true;
    public int shellBg = 0xF5121316;
    public int cardBg = 0xF2191B1F;
    public int border = 0xFF262930;
    public int primary = 0xFF3B82F6;
    public int secondary = 0xFF2DD4BF;
    public int success = 0xFF4CC38A;
    public int danger = 0xFFE5484D;
    public int textPrimary = 0xFFEDEDED;
    public int textMuted = 0xFF858994;

    public void normalize() {
        if (!Float.isFinite(cornerRadius) || cornerRadius < 3.0f || cornerRadius > 14.0f) {
            cornerRadius = 8.0f;
        }
        if (!Float.isFinite(textScale) || textScale < 0.80f || textScale > 1.80f) {
            textScale = 1.15f;
        }
        if (!Float.isFinite(uiScale) || uiScale < 0.75f || uiScale > 1.50f) {
            uiScale = 1.00f;
        }
        boolean untouchedLegacySbo = (shellBg == 0xF514171D && cardBg == 0xEE1A1E26 && primary == 0xFF38BDF8
                && (activePreset == null || activePreset.isBlank()));
        if (untouchedLegacySbo) {
            applyPreset("Graphite");
        } else if (activePreset == null || activePreset.isBlank()) {
            activePreset = "Custom";
        }
    }

    public void applyPreset(String presetName) {
        this.activePreset = (presetName == null || presetName.isBlank()) ? "Graphite" : presetName;
        switch (this.activePreset) {
            case "Graphite" -> {
                shellBg = 0xF5121316; cardBg = 0xF2191B1F; border = 0xFF262930;
                primary = 0xFF3B82F6; secondary = 0xFF2DD4BF; success = 0xFF4CC38A;
                danger = 0xFFE5484D; textPrimary = 0xFFEDEDED; textMuted = 0xFF858994;
            }
            case "Slate" -> {
                shellBg = 0xF511151C; cardBg = 0xF2181E28; border = 0xFF263040;
                primary = 0xFF38BDF8; secondary = 0xFF2DD4BF; success = 0xFF4CC38A;
                danger = 0xFFE5484D; textPrimary = 0xFFEEF2F8; textMuted = 0xFF7F8EA3;
            }
            case "Warm" -> {
                shellBg = 0xF5161513; cardBg = 0xF21D1B18; border = 0xFF2E2A25;
                primary = 0xFFE09145; secondary = 0xFF4CC38A; success = 0xFF4CC38A;
                danger = 0xFFE5484D; textPrimary = 0xFFEFE9DE; textMuted = 0xFF948D82;
            }
            case "Midnight Blue" -> {
                shellBg = 0xF50F1420; cardBg = 0xEE161D2E; border = 0xFF25324D;
                primary = 0xFF60A5FA; secondary = 0xFF818CF8; success = 0xFF34D399;
                danger = 0xFFF87171; textPrimary = 0xFFF8FAFC; textMuted = 0xFF7C8CA8;
            }
            case "Emerald" -> {
                shellBg = 0xF5101916; cardBg = 0xEE16241F; border = 0xFF243B33;
                primary = 0xFF10B981; secondary = 0xFF2DD4BF; success = 0xFF34D399;
                danger = 0xFFEF4444; textPrimary = 0xFFECFDF5; textMuted = 0xFF76998C;
            }
            case "Amethyst" -> {
                shellBg = 0xF5171320; cardBg = 0xEE211B2E; border = 0xFF362B4D;
                primary = 0xFFC084FC; secondary = 0xFFF472B6; success = 0xFF34D399;
                danger = 0xFFFB7185; textPrimary = 0xFFFAF5FF; textMuted = 0xFF9382AD;
            }
            case "Crimson" -> {
                shellBg = 0xF51B1214; cardBg = 0xEE26191C; border = 0xFF42272D;
                primary = 0xFFF43F5E; secondary = 0xFFFB923C; success = 0xFF10B981;
                danger = 0xFFEF4444; textPrimary = 0xFFFFF1F2; textMuted = 0xFFA37B84;
            }
            case "Obsidian" -> {
                shellBg = 0xF50B0B0D; cardBg = 0xEE141418; border = 0xFF26262E;
                primary = 0xFFE2E8F0; secondary = 0xFF94A3B8; success = 0xFF22C55E;
                danger = 0xFFEF4444; textPrimary = 0xFFFFFFFF; textMuted = 0xFF71717A;
            }
            default -> { // SBO Dark
                shellBg = 0xF514171D; cardBg = 0xEE1A1E26; border = 0xFF282E3A;
                primary = 0xFF38BDF8; secondary = 0xFF2DD4BF; success = 0xFF10B981;
                danger = 0xFFEF4444; textPrimary = 0xFFF1F5F9; textMuted = 0xFF7B8598;
            }
        }
    }

    public static String toHex(int argb) {
        return String.format(java.util.Locale.ROOT, "#%06X", argb & 0xFFFFFF);
    }

    public static Integer parseHex(String hex, int alphaByte) {
        if (hex == null) return null;
        String s = hex.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) return null;
        try {
            int rgb = Integer.parseInt(s, 16);
            return ((alphaByte & 0xFF) << 24) | (rgb & 0xFFFFFF);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
