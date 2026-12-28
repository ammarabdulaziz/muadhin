package app.muadhin;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.widget.RemoteViews;

/**
 * Muadhin shows one notification at a time: the countdown, a reminder, the note a missed reminder
 * leaves, or news of an update. A new one replaces the old one, and once the user clears or stops one,
 * nothing shows until the next is due.
 */
final class Notices {
    static final int COUNTDOWN = 1;
    static final int UPDATE = 2;
    /** Belongs to the running reminder and is hidden behind it, so it doesn't count. See AlertService. */
    static final int REMINDER_SERVICE = 3;
    static final int MISSED = 4;
    static final int REMINDER = 5;
    private static final int[] VISIBLE = {COUNTDOWN, UPDATE, MISSED, REMINDER};

    private Notices() {}

    /** Call right before showing one: takes away any other. */
    static void makeRoomFor(Context context, int id) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        for (int other : VISIBLE) if (other != id) manager.cancel(other);
    }

    /**
     * Puts the two lines in, the bigger one bigger. Android only shows a notification in the Now Bar and on
     * the Always On Display if it uses Android's own layout, so there the small line goes in the heading.
     */
    static void write(Context context, Notification.Builder builder, Words words, boolean live) {
        if (!words.smallFirst) {
            builder.setContentTitle(words.main).setContentText(words.small);
        } else if (live && Build.VERSION.SDK_INT >= 36) {
            builder.setContentTitle(words.main).setSubText(words.small);
        } else {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.notice);
            views.setTextViewText(R.id.small, words.small);
            views.setTextViewText(R.id.main, words.main);
            // The title and text are for watches, cars and screen readers, which don't draw the layout.
            builder.setContentTitle(words.main).setContentText(words.small)
                    .setStyle(new Notification.DecoratedCustomViewStyle())
                    .setCustomContentView(views).setCustomBigContentView(views).setCustomHeadsUpContentView(views);
        }
    }

    /** Keeps the countdown away until the next adhaan, iqaamah or reminder. */
    static void hideCountdown(Context context, long now) {
        PrayerState state = PrayerState.now(context, now);
        if (state != null) LiveCountdown.setDismissed(context, state.countdownKey());
        LiveCountdown.update(context, state);
    }
}
