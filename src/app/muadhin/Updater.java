package app.muadhin;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.RemoteViews;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Redraws the widgets and lock screen countdown, and schedules the next redraw and reminder. */
final class Updater {
    static final int STYLE_CLEAR = 0;
    static final int STYLE_DARK = 1;
    static final int STYLE_TINTED = 2;
    static final int STYLE_SKY = 3;

    static final String[] NAMES = {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"};
    /** Backgrounds in PrayerState palette order: night, dawn, day, afternoon, dusk. */
    static final int[] PALETTE = {R.drawable.bg_night, R.drawable.bg_dawn, R.drawable.bg_day,
            R.drawable.bg_afternoon, R.drawable.bg_dusk};
    private static final int[] TINTED = {R.drawable.tint_night, R.drawable.tint_dawn, R.drawable.tint_day,
            R.drawable.tint_afternoon, R.drawable.tint_dusk};
    private static final int[] ROW = {R.id.row_0, R.id.row_1, R.id.row_2, R.id.row_3, R.id.row_4};
    private static final int[] NAME = {R.id.name_0, R.id.name_1, R.id.name_2, R.id.name_3, R.id.name_4};
    private static final int[] TIME = {R.id.time_0, R.id.time_1, R.id.time_2, R.id.time_3, R.id.time_4};
    private static final String SETTINGS = "settings";
    private static final long RETRY_MS = 15 * 60_000L;

    private Updater() {}

    static void updateAll(Context context) {
        updateAll(context, true);
    }

    static void updateAll(Context context, boolean refreshIfMissing) {
        SelfUpdate.schedule(context);
        SelfUpdate.clearOldNotice(context);
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] medium = manager.getAppWidgetIds(new ComponentName(context, MediumWidgetProvider.class));
        int[] small = manager.getAppWidgetIds(new ComponentName(context, SmallWidgetProvider.class));
        LocalDate date = PrayerState.today();
        PrayerStore.Day today = PrayerStore.load(context, date);
        PrayerStore.Day tomorrow = PrayerStore.load(context, date.plusDays(1));
        long now = System.currentTimeMillis();
        PrayerState state = PrayerState.compute(today, tomorrow, now);

        for (int id : medium) {
            manager.updateAppWidget(id, build(context, R.layout.widget_medium, state, now, true));
        }
        for (int id : small) {
            manager.updateAppWidget(id, build(context, R.layout.widget_small, state, now, false));
        }
        LiveCountdown.update(context, state);
        Reminders.schedule(context, today, tomorrow, now);

        // The redraws also keep the saved times fresh, which the reminders need.
        if (medium.length + small.length == 0 && !LiveCountdown.isOn(context) && !Reminders.isOn(context)) {
            cancelTick(context);
            return;
        }
        scheduleTick(context, state != null ? state.nextBoundary : now + RETRY_MS);
        if (refreshIfMissing && (today == null || tomorrow == null)) RefreshJobService.schedule(context);
    }

    private static RemoteViews build(Context context, int layout, PrayerState state, long now, boolean list) {
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        views.setOnClickPendingIntent(android.R.id.background, openApp(context));
        int primary = context.getColor(R.color.w_primary);
        int tertiary = context.getColor(R.color.w_tertiary);
        int style = style(context);

        if (state == null) {
            views.setInt(android.R.id.background, "setBackgroundResource", background(style, PrayerState.NIGHT));
            views.setTextViewText(R.id.hijri, "");
            views.setTextViewText(R.id.next_label, "NEXT ADHAAN");
            views.setTextViewText(R.id.next_name, "Loading");
            views.setTextViewText(R.id.next_time, "Waiting for internet");
            views.setViewVisibility(R.id.countdown, View.GONE);
            if (list) {
                for (int i = 0; i < ROW.length; i++) {
                    views.setTextViewText(NAME[i], NAMES[i]);
                    views.setTextViewText(TIME[i], "--:--");
                    views.setTextColor(NAME[i], tertiary);
                    views.setTextColor(TIME[i], tertiary);
                    views.setInt(ROW[i], "setBackgroundResource", R.drawable.pill_none);
                }
            }
            return views;
        }

        views.setInt(android.R.id.background, "setBackgroundResource", background(style, state.palette));
        views.setTextViewText(R.id.hijri, state.hijri);
        views.setTextViewText(R.id.next_label, label(state));
        views.setTextViewText(R.id.next_name, NAMES[state.next]);
        views.setTextViewText(R.id.next_time, formatTime(context, state.nextTime));
        views.setViewVisibility(R.id.countdown, View.VISIBLE);
        views.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + state.nextTime - now,
                countdownFormat(state), true);
        views.setChronometerCountDown(R.id.countdown, true);

        if (list) {
            for (int i = 0; i < ROW.length; i++) {
                boolean current = i == state.next;
                int color = state.past[i] && !current ? tertiary : primary;
                views.setTextViewText(NAME[i], NAMES[i]);
                views.setTextViewText(TIME[i],
                        formatTime(context, state.listDay.times[PrayerStore.PRAYERS[i]]));
                views.setTextColor(NAME[i], color);
                views.setTextColor(TIME[i], color);
                views.setInt(ROW[i], "setBackgroundResource",
                        current ? R.drawable.pill : R.drawable.pill_none);
            }
        }
        return views;
    }

    /** Small heading above the prayer name. */
    static String label(PrayerState state) {
        if (state.iqaamah) return "IQAAMAH";
        return state.listDay.date.isAfter(PrayerState.today()) ? "ADHAAN TOMORROW" : "NEXT ADHAAN";
    }

    /** Chronometer format, for example "Adhaan in 1:12:08". */
    static String countdownFormat(PrayerState state) {
        return state.iqaamah ? "Iqaamah in %s" : "Adhaan in %s";
    }

    static PendingIntent openApp(Context context) {
        Intent intent = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static int background(int style, int palette) {
        switch (style) {
            case STYLE_DARK: return R.drawable.glass_dark;
            case STYLE_TINTED: return TINTED[palette];
            case STYLE_SKY: return PALETTE[palette];
            default: return R.drawable.glass_clear;
        }
    }

    static int style(Context context) {
        return context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getInt("style", STYLE_CLEAR);
    }

    static void setStyle(Context context, int style) {
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit().putInt("style", style).apply();
    }

    static String formatTime(Context context, long millis) {
        String pattern = DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a";
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
                .withZone(PrayerStore.ZONE).format(Instant.ofEpochMilli(millis));
    }

    private static PendingIntent tickIntent(Context context) {
        Intent intent = new Intent(context, TickReceiver.class).setAction(TickReceiver.ACTION_TICK);
        return PendingIntent.getBroadcast(context, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void scheduleTick(Context context, long at) {
        setAlarm(context, at, tickIntent(context));
    }

    /** On time, also while the phone sleeps. Android 12 and later allow about one of these a minute. */
    static void setAlarm(Context context, long at, PendingIntent intent) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        try {
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent);
                return;
            }
        } catch (SecurityException e) {
            // Exact alarms were switched off in between: fall through to an inexact one.
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent);
    }

    private static void cancelTick(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms != null) alarms.cancel(tickIntent(context));
    }
}
