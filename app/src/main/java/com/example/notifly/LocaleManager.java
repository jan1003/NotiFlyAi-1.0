package com.example.notifly;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import java.util.Locale;

/**
 * Выбор языка приложения.
 *
 * <p>Поддерживаются: русский (ru), английский (en), немецкий (de), армянский (hy).
 * Выбор хранится в {@link SharedPreferences} и применяется ко всем Activity,
 * сервисам и приёмникам через {@link #wrap(Context)} в {@code attachBaseContext}.</p>
 */
public final class LocaleManager {

    public static final String PREFS_NAME = "app_prefs";
    public static final String LANGUAGE_PREFERENCE_KEY = "selected_language";

    /** Поддерживаемые языки — коды локалей. */
    public static final String RUSSIAN = "ru";
    public static final String ENGLISH = "en";
    public static final String GERMAN = "de";
    public static final String ARMENIAN = "hy";

    /** Порядок отображения в экране настроек. */
    public static final String[] LANGUAGES = {RUSSIAN, ENGLISH, GERMAN, ARMENIAN};

    private LocaleManager() { }

    /** Язык по умолчанию — русский, если пользователь ещё ничего не выбирал. */
    public static String getLanguage(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String stored = prefs.getString(LANGUAGE_PREFERENCE_KEY, RUSSIAN);
        return isValid(stored) ? stored : RUSSIAN;
    }

    /** Сохраняет выбранный язык. */
    public static void setLanguage(Context context, String language) {
        String value = isValid(language) ? language : RUSSIAN;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(LANGUAGE_PREFERENCE_KEY, value)
                .apply();
    }

    /** @return код языка для отображения (строка из ресурсов). */
    public static int getLanguageLabelRes(String language) {
        if (ENGLISH.equals(language)) return R.string.language_english;
        if (GERMAN.equals(language)) return R.string.language_german;
        if (ARMENIAN.equals(language)) return R.string.language_armenian;
        return R.string.language_russian;
    }

    public static boolean isValid(String language) {
        for (String valid : LANGUAGES) {
            if (valid.equals(language)) return true;
        }
        return false;
    }

    /**
     * Оборачивает контекст с учётом сохранённого языка приложения.
     * Вызывать из {@code Activity.attachBaseContext} / {@code Service.attachBaseContext}.
     */
    public static Context wrap(Context base) {
        Locale locale = new Locale(getLanguage(base));
        Locale.setDefault(locale);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(locale);
        return base.createConfigurationContext(config);
    }
}