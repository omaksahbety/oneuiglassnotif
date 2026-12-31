package com.a53.notifcenter;

/** Glass keys, ranges and presets, shared by the panel and the settings screen. */
final class Prefs {
    static final String[] KEYS = {"radius", "blur", "depth", "strength", "dispersion", "saturation", "tint", "dim"};
    static final String[] NAMES = {"Corner radius (dp)", "Blur", "Edge depth (dp)", "Refraction (dp)",
            "Colour fringe", "Saturation (%)", "Glass tint (%)", "Background dim (%)"};
    static final int[] MAX = {48, 30, 40, 60, 20, 250, 60, 70};
    static final String[] PRESETS = {"Video", "Apple", "Clear", "Frosted"};
    static final int[][] VALUES = {
            {27, 4, 14, 26, 3, 120, 4, 0},
            {30, 10, 18, 32, 3, 160, 14, 12},
            {30, 1, 22, 44, 6, 120, 4, 5},
            {28, 24, 12, 18, 0, 150, 28, 25},
    };

    static int def(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return VALUES[0][i];
        return 0;
    }
}
