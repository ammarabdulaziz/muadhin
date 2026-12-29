package app.muadhin;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Redraws at each adhaan, iqaamah and midnight, and after a restart, app update or clock change. */
public final class TickReceiver extends BroadcastReceiver {
    static final String ACTION_TICK = "app.muadhin.TICK";
    /** Only the countdown's words change, every minute while it shows. */
    static final String ACTION_COUNTDOWN = "app.muadhin.COUNTDOWN";
    /** Only the minutes left on the widgets change. */
    static final String ACTION_MINUTE = "app.muadhin.MINUTE";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_COUNTDOWN.equals(intent.getAction())) {
            LiveCountdown.update(context, PrayerState.now(context, System.currentTimeMillis()));
        } else if (ACTION_MINUTE.equals(intent.getAction())) {
            Updater.updateMinutes(context);
        } else {
            Updater.updateAll(context);
        }
    }
}
