package com.macroslop.config;


public enum Easing {
    SMOOTHSTEP("Smoothstep"),
    EASE_IN_OUT_CUBIC("Ease In-Out Cubic"),
    EASE_OUT_CUBIC("Ease Out Cubic"),
    EASE_OUT_EXPO("Ease Out Expo"),
    LINEAR("Linear");

    public final String displayName;

    Easing(String displayName) {
        this.displayName = displayName;
    }

    public float apply(float t) {
        t = Math.max(0.0f, Math.min(1.0f, t));
        return switch (this) {
            case LINEAR -> t;
            case SMOOTHSTEP -> t * t * (3.0f - 2.0f * t);
            case EASE_IN_OUT_CUBIC -> t < 0.5f
                    ? 4.0f * t * t * t
                    : 1.0f - (float) Math.pow(-2.0 * t + 2.0, 3.0) / 2.0f;
            case EASE_OUT_CUBIC -> 1.0f - (float) Math.pow(1.0 - t, 3.0);
            case EASE_OUT_EXPO -> t >= 1.0f ? 1.0f : 1.0f - (float) Math.pow(2.0, -10.0 * t);
        };
    }

    public Easing next() {
        Easing[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
