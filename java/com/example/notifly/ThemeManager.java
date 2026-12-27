package com.example.notifly;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Color;

public class ThemeManager {
    public static final String PREFS_NAME = "notifly_prefs";
    public static final String KEY_THEME = "selected_theme";
    
    // Theme colors
    public static final String THEME_BLUE = "blue";
    public static final String THEME_GREEN = "green";
    public static final String THEME_PURPLE = "purple";
    public static final String THEME_ORANGE = "orange";
    public static final String THEME_RED = "red";
    
    private static SharedPreferences prefs;
    
    public static void init(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
    
    public static String getSelectedTheme(Context context) {
        return prefs.getString(KEY_THEME, THEME_BLUE);
    }
    
    public static void setTheme(Context context, String theme) {
        prefs.edit().putString(KEY_THEME, theme).apply();
    }
    
    public static int getPrimaryColor(String theme) {
        switch (theme) {
            case THEME_GREEN: return Color.parseColor("#2E7D32");
            case THEME_PURPLE: return Color.parseColor("#7B1FA2");
            case THEME_ORANGE: return Color.parseColor("#EF6C00");
            case THEME_RED: return Color.parseColor("#C62828");
            default: return Color.parseColor("#3B5BDB"); // blue
        }
    }
    
    public static int getPrimaryDarkColor(String theme) {
        switch (theme) {
            case THEME_GREEN: return Color.parseColor("#1B5E20");
            case THEME_PURPLE: return Color.parseColor("#4A148C");
            case THEME_ORANGE: return Color.parseColor("#E65100");
            case THEME_RED: return Color.parseColor("#B71C1C");
            default: return Color.parseColor("#192E78"); // blue
        }
    }
    
    public static int getAccentColor(String theme) {
        switch (theme) {
            case THEME_GREEN: return Color.parseColor("#81C784");
            case THEME_PURPLE: return Color.parseColor("#E1BEE7");
            case THEME_ORANGE: return Color.parseColor("#FFB74D");
            case THEME_RED: return Color.parseColor("#E57373");
            default: return Color.parseColor("#64B5F6"); // blue
        }
    }
}