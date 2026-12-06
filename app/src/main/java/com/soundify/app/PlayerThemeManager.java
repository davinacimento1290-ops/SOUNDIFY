package com.soundify.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.Map;
import java.util.WeakHashMap;

/** Central palette resolver for the independent music-player surface. */
final class PlayerThemeManager {
    static final class Palette {
        final int background;
        final int surface;
        final int text;
        final int muted;
        final int accent;
        Palette(int background, int surface, int text, int muted, int accent) {
            this.background = background;
            this.surface = surface;
            this.text = text;
            this.muted = muted;
            this.accent = accent;
        }
    }

    private static final int[] ACCENTS = {
        Color.rgb(56, 189, 248), Color.rgb(99, 102, 241), Color.rgb(168, 85, 247),
        Color.rgb(236, 72, 153), Color.rgb(34, 197, 94), Color.rgb(249, 115, 22)
    };
    private static final int OLD_ACCENT = Color.rgb(103, 232, 249);
    private static final int OLD_MUTED = Color.rgb(160, 180, 205);
    private static final Map<View, Integer> ORIGINAL_TEXT_COLORS = new WeakHashMap<>();

    private PlayerThemeManager() { }

    static Palette resolve(Context context, SharedPreferences preferences) {
        String mode = preferences.getString("player_theme_mode", "system");
        boolean systemLight = (context.getResources().getConfiguration().uiMode
            & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_NO;
        boolean light = "light".equals(mode) || ("system".equals(mode) && systemLight);
        int accentIndex = Math.max(0, Math.min(ACCENTS.length - 1,
            preferences.getInt("player_theme_accent", 0)));
        boolean dynamic = preferences.getBoolean("player_theme_dynamic_color", false);
        int accent = dynamic
            ? preferences.getInt("player_theme_dynamic_accent_color", ACCENTS[accentIndex])
            : ACCENTS[accentIndex];
        if (light) {
            return new Palette(Color.rgb(242, 246, 252), Color.WHITE, Color.rgb(18, 29, 45),
                Color.rgb(91, 107, 128), accent);
        }
        if (dynamic) {
            float[] hsv = new float[3];
            Color.colorToHSV(accent, hsv);
            hsv[1] = 0.52f;
            hsv[2] = 0.105f;
            int background = Color.HSVToColor(hsv);
            hsv[2] = 0.19f;
            int surface = Color.HSVToColor(hsv);
            return new Palette(background, surface, Color.WHITE,
                Color.rgb(175, 190, 210), accent);
        }
        return new Palette(Color.rgb(7, 13, 25), Color.rgb(14, 27, 45), Color.WHITE,
            Color.rgb(160, 180, 205), accent);
    }

    static void apply(Context context, SharedPreferences preferences, View... roots) {
        Palette palette = resolve(context, preferences);
        for (View root : roots) {
            if (root == null) continue;
            GradientDrawable background = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{palette.surface, palette.background});
            background.setCornerRadius(18f * context.getResources().getDisplayMetrics().density);
            root.setBackground(background);
            recolor(root, palette);
        }
    }

    private static void recolor(View view, Palette palette) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            Integer original = ORIGINAL_TEXT_COLORS.get(view);
            if (original == null) {
                original = text.getCurrentTextColor();
                ORIGINAL_TEXT_COLORS.put(view, original);
            }
            if (original == OLD_ACCENT) text.setTextColor(palette.accent);
            else if (original == Color.WHITE) text.setTextColor(palette.text);
            else if (original == OLD_MUTED) text.setTextColor(palette.muted);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) recolor(group.getChildAt(i), palette);
        }
    }
}
