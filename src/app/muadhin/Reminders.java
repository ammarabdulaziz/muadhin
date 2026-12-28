package app.muadhin;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.time.LocalDate;

/** The user's reminder choices, and the one alarm that brings the next reminder. */
final class Reminders {
    /** A reminder held up by more than this is skipped: it would only be confusing. */
    private static final long GRACE_MS = 2 * 60_000L;
    private static final long TEST_DELAY_MS = 10_000L;

    private Reminders() {}

    static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static Reminder.Plan plan(Context context) {
        SharedPreferences settings = settings(context);
        Reminder.Plan plan = new Reminder.Plan();
        plan.enabled = settings.getBoolean("reminders", true);
        for (int prayer = 0; prayer < plan.on.length; prayer++) {
            for (int kind = 0; kind < Reminder.KINDS; kind++) {
                plan.on[prayer][kind] = settings.getBoolean(onKey(prayer, kind), true);
            }
        }
        for (int kind = Reminder.FIRST; kind < Reminder.KINDS; kind++) {
            plan.before[kind] = settings.getInt(beforeKey(kind), plan.before[kind]);
            plan.kept[kind] = settings.getBoolean(keptKey(kind), plan.kept[kind]);
            // The countdown appears silently, so a snooze can only come after that.
            if (kind >= Reminder.EARLY_FIRST) plan.before[kind] = Math.min(plan.before[kind], showFrom(context) - 1);
        }
        plan.stopped = settings.getString("stopped", null);
        plan.snoozed = settings.getString("snoozed", null);
        plan.snoozedUntil = settings.getLong("snoozed_until", 0);
        return plan;
    }

    /** No more reminders for this adhaan or iqaamah. The next one still comes. See Reminder.target. */
    static void stop(Context context, String target) {
        settings(context).edit().putString("stopped", target).apply();
    }

    /** Reminders for this adhaan or iqaamah wait until the given time. */
    static void snooze(Context context, String target, long until) {
        settings(context).edit().putString("snoozed", target).putLong("snoozed_until", until).apply();
    }

    /** When Snooze would bring the next one for this adhaan or iqaamah, or 0 if there is none left. */
    static long nextFor(Context context, String target, long now) {
        if (!isOn(context)) return 0;
        LocalDate date = PrayerState.today();
        return Reminder.nextFor(target, now, plan(context),
                PrayerStore.load(context, date), PrayerStore.load(context, date.plusDays(1)));
    }

    /** What the Snooze button says, with or without the time it takes. */
    static String snoozeLabel(Context context, long now, long until) {
        return settings(context).getBoolean("snooze_says_when", true)
                ? Words.snooze(Math.max(1, Math.round((until - now) / 60_000f))) : "Snooze";
    }

    /** How many minutes before adhaan the countdown appears. */
    static int showFrom(Context context) {
        return settings(context).getInt("show_from", 30);
    }

    static String onKey(int prayer, int kind) {
        return "remind_" + prayer + "_" + kind;
    }

    static String beforeKey(int kind) {
        return "remind_before_" + kind;
    }

    static String keptKey(int kind) {
        return "remind_kept_" + kind;
    }

    static int ringSeconds(Context context) {
        return settings(context).getInt("vibrate_seconds", 30);
    }

    /** Switched on and allowed to show. Without a notification there would be no way to stop one. */
    static boolean isOn(Context context) {
        return plan(context).enabled && LiveCountdown.hasPermission(context);
    }

    static boolean canFillScreen(Context context) {
        return Build.VERSION.SDK_INT < 34
                || context.getSystemService(NotificationManager.class).canUseFullScreenIntent();
    }

    static boolean canBeExact(Context context) {
        return Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    /** Call after changing a choice, so a moment that has just passed doesn't ring because of it. */
    static void changed(Context context) {
        markDone(context, System.currentTimeMillis());
        Updater.updateAll(context);
    }

    /** Sets the alarm for the next reminder. Safe to call at any time, also while one is due. */
    static void schedule(Context context, PrayerStore.Day today, PrayerStore.Day tomorrow, long now) {
        Reminder next = isOn(context) ? Reminder.after(waitingSince(context, now), plan(context), today, tomorrow) : null;
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent intent = alarmIntent(context, AlertReceiver.ACTION_REMIND, 5);
        if (next == null) alarms.cancel(intent);
        else setAlarm(context, Math.max(next.at, now), intent);
    }

    /** The reminder that should show right now, or null. Each one is handed out once. */
    static synchronized Reminder takeDue(Context context, long now) {
        if (!isOn(context)) return null;
        LocalDate date = PrayerState.today();
        Reminder due = Reminder.after(waitingSince(context, now), plan(context),
                PrayerStore.load(context, date), PrayerStore.load(context, date.plusDays(1)));
        if (due == null || due.at > now + 1000) return null;
        markDone(context, due.at);
        return due;
    }

    static void test(Context context, boolean iqaamah) {
        setAlarm(context, System.currentTimeMillis() + TEST_DELAY_MS, alarmIntent(context,
                iqaamah ? AlertReceiver.ACTION_TEST_IQAAMAH : AlertReceiver.ACTION_TEST_ADHAAN, 8));
    }

    private static long waitingSince(Context context, long now) {
        long done = settings(context).getLong("reminded_until", 0);
        if (done > now + 60_000) done = 0; // The clock was turned back.
        return Math.max(done, now - GRACE_MS);
    }

    private static void markDone(Context context, long until) {
        settings(context).edit().putLong("reminded_until", until).apply();
    }

    private static PendingIntent alarmIntent(Context context, String action, int code) {
        return PendingIntent.getBroadcast(context, code, new Intent(context, AlertReceiver.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** An alarm-clock alarm: the only kind every phone delivers on the minute, even in deep sleep. */
    private static void setAlarm(Context context, long at, PendingIntent intent) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (canBeExact(context)) {
            try {
                alarms.setAlarmClock(new AlarmManager.AlarmClockInfo(at, Updater.openApp(context)), intent);
                return;
            } catch (SecurityException e) {
                // Exact alarms were switched off in between: fall through to an inexact one.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent);
    }
}
