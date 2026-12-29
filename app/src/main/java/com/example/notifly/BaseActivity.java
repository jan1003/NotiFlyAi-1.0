package com.example.notifly;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

public abstract class BaseActivity extends AppCompatActivity {

    /** Все живые Activity, чтобы пересоздавать их при смене темы. */
    private static final List<WeakReference<Activity>> ACTIVE_ACTIVITIES = new ArrayList<>();

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleManager.wrap(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);
        synchronized (ACTIVE_ACTIVITIES) {
            ACTIVE_ACTIVITIES.add(new WeakReference<>(this));
        }
    }

    @Override
    protected void onDestroy() {
        synchronized (ACTIVE_ACTIVITIES) {
            for (int i = ACTIVE_ACTIVITIES.size() - 1; i >= 0; i--) {
                Activity activity = ACTIVE_ACTIVITIES.get(i).get();
                if (activity == null || activity == this) {
                    ACTIVE_ACTIVITIES.remove(i);
                }
            }
        }
        super.onDestroy();
    }

    /**
     * Пересоздаёт все активные Activity, кроме {@code except},
     * чтобы новая тема применилась ко всему стеку экранов.
     */
    public static void recreateAllExcept(Activity except) {
        List<Activity> targets;
        synchronized (ACTIVE_ACTIVITIES) {
            targets = new ArrayList<>();
            for (WeakReference<Activity> ref : ACTIVE_ACTIVITIES) {
                Activity activity = ref.get();
                if (activity != null && activity != except && !activity.isFinishing()
                        && !activity.isDestroyed()) {
                    targets.add(activity);
                }
            }
        }
        for (Activity activity : targets) {
            activity.runOnUiThread(activity::recreate);
        }
    }
}
