package com.macroslop.config;


public enum PowderPattern {
    SWEEPING("Sweeping"),
    CIRCLE("Circle");

    public final String displayName;
    PowderPattern(String displayName) { this.displayName = displayName; }

    public PowderPattern next() {
        return this == SWEEPING ? CIRCLE : SWEEPING;
    }
}
