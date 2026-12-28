package app.muadhin;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Runs when the user clears the countdown, so it stays away until the next adhaan or iqaamah. */
public final class DismissReceiver extends BroadcastReceiver {
    static final String EXTRA_COUNTDOWN = "countdown";

    @Override
    public void onReceive(Context context, Intent intent) {
        LiveCountdown.setDismissed(context, intent.getStringExtra(EXTRA_COUNTDOWN));
    }
}
