package com.example.notifly;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.core.content.ContextCompat;

public final class UiHelper {

    public static final long DURATION_SHORT = 160L;
    public static final long DURATION_NORMAL = 220L;

    private UiHelper() { }

    public static int themeColor(Context context, int attr) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, value, true)) {
            if (value.resourceId != 0) {
                return ContextCompat.getColor(context, value.resourceId);
            }
            return value.data;
        }
        return 0;
    }

    public static boolean areAnimationsEnabled(Context context) {
        if (context == null) return false;
        try {
            float scale = Settings.Global.getFloat(
                    context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1.0f
            );
            return scale != 0f && ValueAnimator.areAnimatorsEnabled();
        } catch (Exception e) {
            return ValueAnimator.areAnimatorsEnabled();
        }
    }

    public static void applyOpenTransition(Activity activity) {
        if (activity == null || !areAnimationsEnabled(activity)) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_OPEN,
                    R.anim.slide_in_right,
                    R.anim.slide_out_left
            );
        } else {
            activity.overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
        }
    }

    public static void applyCloseTransition(Activity activity) {
        if (activity == null || !areAnimationsEnabled(activity)) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_CLOSE,
                    R.anim.slide_in_left,
                    R.anim.slide_out_right
            );
        } else {
            activity.overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void applyPressEffect(View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            if (!areAnimationsEnabled(v.getContext())) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate()
                        .scaleX(0.96f)
                        .scaleY(0.96f)
                        .setDuration(100L)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(150L)
                        .setInterpolator(new OvershootInterpolator(1.2f))
                        .start();
            }
            return false;
        });
    }

    public static void animateFadeSlideIn(View view, long delayMs) {
        if (view == null) return;
        if (!areAnimationsEnabled(view.getContext())) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        view.setAlpha(0f);
        view.setTranslationY(dp(view.getContext(), 12));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(DURATION_NORMAL)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    public static void animateViewVisible(View view) {
        if (view == null) return;
        if (view.getVisibility() == View.VISIBLE && view.getAlpha() == 1f) return;
        view.setVisibility(View.VISIBLE);
        if (!areAnimationsEnabled(view.getContext())) {
            view.setAlpha(1f);
            return;
        }
        view.setAlpha(0f);
        view.animate()
                .alpha(1f)
                .setDuration(DURATION_SHORT)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    public static void animateMessageIn(View view) {
        if (view == null) return;
        if (!areAnimationsEnabled(view.getContext())) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        view.setAlpha(0f);
        view.setTranslationY(dp(view.getContext(), 10));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(DURATION_NORMAL)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    public static int clampPriority(int priority) {
        return Math.max(1, Math.min(5, priority));
    }

    public static int getPriorityFgColor(Context context, int priority) {
        switch (clampPriority(priority)) {
            case 1:
                return ContextCompat.getColor(context, R.color.nf_priority_1_fg);
            case 2:
                return ContextCompat.getColor(context, R.color.nf_priority_2_fg);
            case 4:
                return ContextCompat.getColor(context, R.color.nf_priority_4_fg);
            case 5:
                return ContextCompat.getColor(context, R.color.nf_priority_5_fg);
            case 3:
            default:
                return ContextCompat.getColor(context, R.color.nf_priority_3_fg);
        }
    }

    public static int getPriorityBgColor(Context context, int priority) {
        switch (clampPriority(priority)) {
            case 1:
                return ContextCompat.getColor(context, R.color.nf_priority_1_bg);
            case 2:
                return ContextCompat.getColor(context, R.color.nf_priority_2_bg);
            case 4:
                return ContextCompat.getColor(context, R.color.nf_priority_4_bg);
            case 5:
                return ContextCompat.getColor(context, R.color.nf_priority_5_bg);
            case 3:
            default:
                return ContextCompat.getColor(context, R.color.nf_priority_3_bg);
        }
    }

    public static String getPriorityLabel(Context context, int priority) {
        switch (clampPriority(priority)) {
            case 1:
                return context.getString(R.string.priority_label_1);
            case 2:
                return context.getString(R.string.priority_label_2);
            case 4:
                return context.getString(R.string.priority_label_4);
            case 5:
                return context.getString(R.string.priority_label_5);
            case 3:
            default:
                return context.getString(R.string.priority_label_3);
        }
    }

    public static float dp(Context context, int dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }

    public static String safeErrorMessage(Context context, Throwable t) {
        if (t != null && t.getMessage() != null && !t.getMessage().trim().isEmpty()) {
            return t.getMessage();
        }
        return context.getString(R.string.error_unknown);
    }
}
