package app.muadhin;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.util.SizeF;
import android.widget.RemoteViews;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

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

        updateWidgets(context, manager, medium, small, state, now);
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

    /** Only the widgets, when the minutes left change. */
    static void updateMinutes(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        long now = System.currentTimeMillis();
        updateWidgets(context, manager,
                manager.getAppWidgetIds(new ComponentName(context, MediumWidgetProvider.class)),
                manager.getAppWidgetIds(new ComponentName(context, SmallWidgetProvider.class)),
                PrayerState.now(context, now), now);
    }

    private static void updateWidgets(Context context, AppWidgetManager manager, int[] medium, int[] small,
            PrayerState state, long now) {
        for (int id : medium) manager.updateAppWidget(id, build(context, manager, id, 320, 160, state, now));
        for (int id : small) manager.updateAppWidget(id, build(context, manager, id, 150, 150, state, now));
        boolean any = medium.length + small.length > 0 && state != null;
        scheduleMinute(context, any ? state.nextTime - (Words.minutes(state.nextTime - now) - 1) * 60_000L : 0);
    }

    /** Drawn for each size the widget can have on this phone, upright and on its side. */
    private static RemoteViews build(Context context, AppWidgetManager manager, int id, int width, int height,
            PrayerState state, long now) {
        Bundle options = manager.getAppWidgetOptions(id);
        if (Build.VERSION.SDK_INT >= 31) {
            ArrayList<SizeF> sizes = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
            if (sizes != null && !sizes.isEmpty()) {
                Map<SizeF, RemoteViews> views = new HashMap<>();
                for (SizeF size : sizes) {
                    if (views.size() == 8) break; // Android takes at most 16; phones have one or two.
                    views.put(size, build(context, state, now, size.getWidth(), size.getHeight()));
                }
                return new RemoteViews(views);
            }
        }
        int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
        int minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        int maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        if (minWidth <= 0 || minHeight <= 0) return build(context, state, now, width, height);
        return new RemoteViews(build(context, state, now, Math.max(minWidth, maxWidth), minHeight),
                build(context, state, now, minWidth, Math.max(minHeight, maxHeight)));
    }

    private static RemoteViews build(Context context, PrayerState state, long now, float width, float height) {
        return WidgetViews.build(context, state, now, layout(context), background(context, state), openApp(context),
                width, height);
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

    static int background(Context context, PrayerState state) {
        int palette = state == null ? PrayerState.NIGHT : state.palette;
        switch (style(context)) {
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

    /** One of WidgetViews.LAYOUTS. Every widget has the same one, whatever its size. */
    static int layout(Context context) {
        int layout = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getInt("layout", WidgetViews.BAR);
        return layout < WidgetViews.LAYOUTS.length ? layout : WidgetViews.BAR;
    }

    static void setLayout(Context context, int layout) {
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit().putInt("layout", layout).apply();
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

    /** Doesn't wake the phone: while it sleeps nobody sees the widget, and it is redrawn as soon as it wakes. */
    private static void scheduleMinute(Context context, long at) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        PendingIntent intent = PendingIntent.getBroadcast(context, 12,
                new Intent(context, TickReceiver.class).setAction(TickReceiver.ACTION_MINUTE),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (at == 0) {
            alarms.cancel(intent);
            return;
        }
        try {
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                alarms.setExact(AlarmManager.RTC, at, intent);
                return;
            }
        } catch (SecurityException e) {
            // As in setAlarm.
        }
        alarms.set(AlarmManager.RTC, at, intent);
    }

    private static void cancelTick(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms != null) alarms.cancel(tickIntent(context));
    }
}
