package app.muadhin;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Runs when a reminder is due, and when Stop or Snooze is pressed on a notification. */
public final class AlertReceiver extends BroadcastReceiver {
    static final String ACTION_REMIND = "app.muadhin.REMIND";
    static final String ACTION_TEST_ADHAAN = "app.muadhin.TEST_ADHAAN";
    static final String ACTION_TEST_IQAAMAH = "app.muadhin.TEST_IQAAMAH";
    static final String ACTION_STOP = "app.muadhin.STOP";
    static final String ACTION_SNOOZE = "app.muadhin.SNOOZE";
    static final String ACTION_HUSH = "app.muadhin.HUSH";
    static final String ACTION_STOP_COUNTDOWN = "app.muadhin.STOP_COUNTDOWN";
    static final String ACTION_SNOOZE_COUNTDOWN = "app.muadhin.SNOOZE_COUNTDOWN";
    static final String EXTRA_TARGET = "target";
    static final String EXTRA_UNTIL = "until";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = String.valueOf(intent.getAction());
        String target = intent.getStringExtra(EXTRA_TARGET);
        long now = System.currentTimeMillis();
        switch (action) {
            case ACTION_STOP:
                AlertService.stop();
                break;
            case ACTION_SNOOZE:
                AlertService.snooze(intent.getLongExtra(EXTRA_UNTIL, 0));
                break;
            case ACTION_HUSH:
                AlertService.hush();
                break;
            case ACTION_STOP_COUNTDOWN:
                Reminders.stop(context, target);
                LiveCountdown.setDismissed(context, target);
                Updater.updateAll(context);
                break;
            case ACTION_SNOOZE_COUNTDOWN:
                Reminders.snooze(context, target, intent.getLongExtra(EXTRA_UNTIL, 0));
                LiveCountdown.setDismissed(context, target);
                Updater.updateAll(context);
                break;
            case ACTION_TEST_ADHAAN:
            case ACTION_TEST_IQAAMAH:
                PrayerState state = PrayerState.now(context, now);
                int prayer = state == null ? 1 : state.next;
                boolean iqaamah = action.equals(ACTION_TEST_IQAAMAH);
                long gap = PrayerStore.iqaamahMinutes(context)[prayer] * 60_000L;
                long until = now + (iqaamah ? Math.min(gap, Reminders.plan(context).before[Reminder.FIRST] * 60_000L) : gap);
                AlertService.start(context, new Reminder(now, prayer, iqaamah ? Reminder.FIRST : Reminder.ADHAAN,
                        until - gap, until), true);
                break;
            case ACTION_REMIND:
                Reminder due = Reminders.takeDue(context, now);
                if (due != null) AlertService.start(context, due, false);
                Updater.updateAll(context); // Sets the alarm for the next one.
                break;
            default:
        }
    }
}
