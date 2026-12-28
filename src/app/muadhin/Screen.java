package app.muadhin;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;

/** The app's own screens, and the permissions they ask for. */
abstract class Screen extends Activity {
    private static volatile int started;

    /** True while the user is looking at the app, so that an update doesn't close it by itself. */
    static boolean visible() {
        return started > 0;
    }

    @Override
    protected void onStart() {
        super.onStart();
        started++;
    }

    @Override
    protected void onStop() {
        super.onStop();
        started--;
    }

    @Override
    protected void onResume() {
        super.onResume();
        requireUpdate();
    }

    /** Puts the update screen in front of this one if there is a newer version. */
    void requireUpdate() {
        if (this instanceof UpdateActivity || isFinishing() || !SelfUpdate.isRequired(this)) return;
        startActivity(new Intent(this, UpdateActivity.class).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    boolean askedForNotifications() {
        return Reminders.settings(this).getBoolean("asked_notifications", false);
    }

    void askForNotifications() {
        if (Build.VERSION.SDK_INT < 33) return;
        Reminders.settings(this).edit().putBoolean("asked_notifications", true).apply();
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    /** Asks directly if Android still allows that, and opens the phone's settings if not. */
    void allowNotifications() {
        boolean canAsk = Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && (!askedForNotifications()
                || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS));
        if (canAsk) {
            askForNotifications();
        } else {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    /** Opens one of the phone's settings pages for this app. */
    void openSettings(String action) {
        try {
            startActivity(new Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                    .setData(Uri.fromParts("package", getPackageName(), null)));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        }
    }

    /** A card while Android doesn't let the app update itself yet. */
    void addUpdateNote(LinearLayout page) {
        if (SelfUpdate.canInstall(this)) return;
        Ui.note(page, "Allow app updates", "Muadhin needs this to install new versions.",
                "Allow", v -> startActivity(SelfUpdate.permissionSettings(this)));
    }

    /** Cards for whatever stops the reminders from working. */
    void addPermissionNotes(LinearLayout page) {
        boolean reminders = Reminders.plan(this).enabled;
        if (!LiveCountdown.hasPermission(this)) {
            if (reminders || LiveCountdown.isEnabled(this)) {
                Ui.note(page, "Notifications are off", "Reminders and the lock screen countdown need them.",
                        "Allow", v -> allowNotifications());
            }
            return;
        }
        if (!reminders) return;
        if (Build.VERSION.SDK_INT >= 34 && !Reminders.canFillScreen(this)) {
            Ui.note(page, "Reminders can't fill the screen", "Allow it to see them while your phone is locked.",
                    "Allow", v -> openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT));
        }
        if (Build.VERSION.SDK_INT >= 31 && !Reminders.canBeExact(this)) {
            Ui.note(page, "Reminders may come late", "Allow alarms so they come on time.",
                    "Allow", v -> openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM));
        }
    }
}
