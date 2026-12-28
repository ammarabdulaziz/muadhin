package app.muadhin;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

/**
 * The countdown on the lock screen and Always On Display. Apps cannot draw there themselves, so this
 * is an ongoing notification that asks to be a Live Update (Android 16+), which Samsung phones show
 * in the Now Bar.
 */
final class LiveCountdown {
    private static final String CHANNEL = "countdown";
    /** Notification.EXTRA_REQUEST_PROMOTED_ONGOING, which is newer than the SDK this builds against. */
    private static final String REQUEST_PROMOTED = "android.requestPromotedOngoing";

    /** Notification.EXTRA_SHORT_CRITICAL_TEXT: the few words beside the icon in the status bar. */
    private static final String SHORT_TEXT = "android.shortCriticalText";

    private LiveCountdown() {}

    static boolean isEnabled(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("live", true);
    }

    static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                .putBoolean("live", enabled).remove("dismissed").apply();
    }

    /**
     * Hides this one countdown; the next adhaan or iqaamah shows again. See PrayerState.countdownKey.
     * Null brings a hidden one back.
     */
    static void setDismissed(Context context, String countdownKey) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                .putString("dismissed", countdownKey).apply();
    }

    private static boolean isDismissed(Context context, PrayerState state) {
        return state.countdownKey().equals(context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getString("dismissed", null));
    }

    static boolean hasPermission(Context context) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        return manager != null && manager.areNotificationsEnabled();
    }

    /** Switched on and allowed to show. */
    static boolean isOn(Context context) {
        return isEnabled(context) && hasPermission(context);
    }

    /** Shows, changes or removes the countdown. Returns whether the user can see it now. */
    static boolean update(Context context, PrayerState state) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return false;
        long now = System.currentTimeMillis();
        long appears = state == null || state.iqaamah ? 0 : state.nextTime - Reminders.showFrom(context) * 60_000L;
        if (state == null || !isOn(context) || isDismissed(context, state)) {
            manager.cancel(Notices.COUNTDOWN);
            scheduleNext(context, 0);
            return false;
        }
        if (now < appears || AlertService.isBusy()) {
            manager.cancel(Notices.COUNTDOWN);
            scheduleNext(context, now < appears ? appears : 0); // A reminder brings it back when it ends.
            return false;
        }
        // The words change on the minute.
        scheduleNext(context, state.nextTime - (Words.minutes(state.nextTime - now) - 1) * 60_000L);

        // Default importance but silent: low-importance notifications can be hidden on the lock screen.
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Adhaan and iqaamah countdown",
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Time left on the lock screen and Always On Display");
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);

        Words words = Words.countdown(state.next, state.iqaamah, state.azaanTime, state.nextTime, now,
                millis -> Updater.formatTime(context, millis));
        String key = state.countdownKey();
        PendingIntent onCleared = PendingIntent.getBroadcast(context, 2,
                new Intent(context, DismissReceiver.class).putExtra(DismissReceiver.EXTRA_COUNTDOWN, key),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Bundle extras = new Bundle();
        extras.putBoolean(REQUEST_PROMOTED, true);
        extras.putString(SHORT_TEXT, Words.duration(Math.max(1, Words.minutes(state.nextTime - now))));
        Notices.makeRoomFor(context, Notices.COUNTDOWN);
        Notification.Builder builder = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentIntent(Updater.openApp(context))
                .setDeleteIntent(onCleared)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .addExtras(extras);
        Notices.write(context, builder, words, true);
        if (Reminders.isOn(context)) {
            builder.addAction(action(context, AlertReceiver.ACTION_STOP_COUNTDOWN, 9, "Stop", key, 0));
            long next = Reminders.nextFor(context, key, now);
            if (next > 0) {
                builder.addAction(action(context, AlertReceiver.ACTION_SNOOZE_COUNTDOWN, 10,
                        Reminders.snoozeLabel(context, now, next), key, next));
            }
        }
        manager.notify(Notices.COUNTDOWN, builder.build());
        return manager.getNotificationChannel(CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    private static Notification.Action action(Context context, String action, int code, String label, String key,
            long until) {
        return new Notification.Action.Builder(null, label, PendingIntent.getBroadcast(context, code,
                new Intent(context, AlertReceiver.class).setAction(action).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        .putExtra(AlertReceiver.EXTRA_TARGET, key).putExtra(AlertReceiver.EXTRA_UNTIL, until),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build();
    }

    /** One alarm for the next change of words, apart from the widgets' redraws, which are far rarer. */
    private static void scheduleNext(Context context, long at) {
        PendingIntent intent = PendingIntent.getBroadcast(context, 11,
                new Intent(context, TickReceiver.class).setAction(TickReceiver.ACTION_COUNTDOWN),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (at == 0) context.getSystemService(AlarmManager.class).cancel(intent);
        else Updater.setAlarm(context, at, intent);
    }
}
