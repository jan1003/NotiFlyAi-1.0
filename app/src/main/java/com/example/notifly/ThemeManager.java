package com.example.notifly;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

/**
 * Выбор и применение цветовой темы приложения.
 *
 * <p>Пользователь выбирает одну из пяти цветовых схем (синяя, зелёная, фиолетовая,
 * оранжевая, красная). Светлый или тёмный вариант выбирается автоматически
 * по {@code values / values-night}, поэтому 5 тем × 2 режима = 10 тем.</p>
 *
 * <p>Выбор хранится в {@link SharedPreferences}. Каждая Activity должна вызвать
 * {@link #applyTheme(Activity)} <b>до</b> {@code setContentView(...)}.</p>
 */
public final class ThemeManager {

    public static final String PREFS_NAME = "app_prefs";
    public static final String THEME_PREFERENCE_KEY = "selected_theme";
    public static final String LIQUID_GLASS_PREFERENCE_KEY = "liquid_glass_enabled";

    /** Идентификаторы тем — те же значения, что хранятся в SharedPreferences. */
    public static final String BLUE = "blue";
    public static final String GREEN = "green";
    public static final String PURPLE = "purple";
    public static final String ORANGE = "orange";
    public static final String RED = "red";

    /** Порядок отображения в экране настроек. */
    public static final String[] THEMES = {BLUE, GREEN, PURPLE, ORANGE, RED};

    private ThemeManager() { }

    /** Тема по умолчанию, если пользователь ещё ничего не выбирал. */
    public static String getTheme(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String stored = prefs.getString(THEME_PREFERENCE_KEY, BLUE);
        return isValid(stored) ? stored : BLUE;
    }

    /** Сохраняет выбранную тему. */
    public static void setTheme(Context context, String theme) {
        String value = isValid(theme) ? theme : BLUE;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(THEME_PREFERENCE_KEY, value)
                .apply();
    }

    public static boolean isLiquidGlassEnabled(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(LIQUID_GLASS_PREFERENCE_KEY, false);
    }

    public static void setLiquidGlassEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(LIQUID_GLASS_PREFERENCE_KEY, enabled)
                .apply();
    }

    /**
     * Применяет сохранённую тему к Activity. Вызывать до {@code setContentView(...)},
     * иначе тема не подхватится.
     */
    public static void applyTheme(Activity activity) {
        activity.setTheme(getThemeStyleRes(getTheme(activity)));
    }

    /** @return style-resource темы для выбранного идентификатора. */
    public static int getThemeStyleRes(String theme) {
        if (GREEN.equals(theme)) return R.style.Theme_Green;
        if (PURPLE.equals(theme)) return R.style.Theme_Purple;
        if (ORANGE.equals(theme)) return R.style.Theme_Orange;
        if (RED.equals(theme)) return R.style.Theme_Red;
        return R.style.Theme_Blue;
    }

    /** @return название темы для отображения (строка из ресурсов). */
    public static int getThemeLabelRes(String theme) {
        if (GREEN.equals(theme)) return R.string.theme_green;
        if (PURPLE.equals(theme)) return R.string.theme_purple;
        if (ORANGE.equals(theme)) return R.string.theme_orange;
        if (RED.equals(theme)) return R.string.theme_red;
        return R.string.theme_blue;
    }

    /** @return цвет-превью для кружка в экране настроек. */
    public static int getThemeColorRes(String theme) {
        if (GREEN.equals(theme)) return R.color.nf_green_primary;
        if (PURPLE.equals(theme)) return R.color.nf_purple_primary;
        if (ORANGE.equals(theme)) return R.color.nf_orange_primary;
        if (RED.equals(theme)) return R.color.nf_red_primary;
        return R.color.nf_blue_primary;
    }

    public static boolean isValid(String theme) {
        for (String valid : THEMES) {
            if (valid.equals(theme)) return true;
        }
        return false;
    }
}
