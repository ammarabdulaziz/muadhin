package app.muadhin;

import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Takes the place of the app's screens while a newer version is out. Reminders, the countdown and
 * the widgets don't depend on it and carry on.
 */
public final class UpdateActivity extends Screen {
    private static UpdateActivity current;

    private TextView text;
    private TextView status;
    private Button update;
    private LinearLayout stuck;
    /** The user went to the phone's settings to allow installing, so carry on when they are back. */
    private boolean asking;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        current = this;
        LinearLayout page = Ui.page(this);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.addView(new View(this), Ui.size(0, 0, 1));
        TextView title = Ui.text(this, Ui.TITLE, R.color.white, "Update Muadhin");
        title.setGravity(Gravity.CENTER);
        page.addView(title, Ui.fill());
        text = Ui.text(this, Ui.BODY, R.color.muted, "");
        text.setGravity(Gravity.CENTER);
        page.addView(text, Ui.margins(Ui.fill(), 0, 12, 0, 0, this));
        page.addView(new View(this), Ui.size(0, 0, 1));
        status = Ui.text(this, Ui.SMALL, R.color.lilac, "");
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(status, Ui.margins(Ui.fill(), 0, 24, 0, 16, this));
        update = Ui.primary(this, "Update now", v -> start());
        page.addView(update);
        stuck = Ui.column(this);
        stuck.addView(Ui.secondaryWide(this, "Download it in the browser", v -> openBrowser()));
        stuck.addView(Ui.secondaryWide(this, "Continue for now", v -> {
            SelfUpdate.letIn();
            leave();
        }));
        stuck.setVisibility(View.GONE);
        page.addView(stuck, Ui.margins(Ui.fill(), 0, 8, 0, 0, this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!SelfUpdate.isRequired(this)) {
            leave();
            return;
        }
        getSystemService(NotificationManager.class).cancel(Notices.UPDATE); // It says the same as this screen.
        String notes = SelfUpdate.notes(this);
        text.setText("Version " + SelfUpdate.availableVersion(this) + " is ready. Update to keep using the app."
                + (notes.isEmpty() ? "" : "\n\n" + notes)
                + "\n\nYour reminders and widget keep working until then.");
        if (asking) {
            asking = false;
            if (SelfUpdate.canInstall(this)) start();
            else status.setText("Muadhin needs that permission to update.");
        }
    }

    private void start() {
        if (!SelfUpdate.canInstall(this)) {
            asking = true;
            startActivity(SelfUpdate.permissionSettings(this));
            return;
        }
        working("Downloading…");
        Context context = getApplicationContext();
        new Thread(() -> {
            // There may be an even newer one by now, or none if it was taken back.
            if (SelfUpdate.check(context) == SelfUpdate.Result.UP_TO_DATE) {
                runOnUiThread(this::leave);
                return;
            }
            boolean ok = SelfUpdate.install(context);
            runOnUiThread(() -> {
                if (!ok) failed("Couldn't download it. Check your internet, then try again.", true);
                else if (!update.isEnabled()) working("Installing. If Play Protect asks, tap Scan app, then Install. "
                        + "If Muadhin closes, open it again.");
            });
        }).start();
    }

    private void working(String message) {
        status.setText(message);
        update.setEnabled(false);
        update.setAlpha(.5f);
        stuck.setVisibility(View.GONE);
    }

    private void failed(String message, boolean mayContinue) {
        status.setText(message);
        update.setEnabled(true);
        update.setAlpha(1);
        stuck.setVisibility(mayContinue ? View.VISIBLE : View.GONE);
    }

    /** Android's answer, on the main thread. The app can't be used without updating unless updating failed. */
    static void onFailed(int installStatus) {
        if (current == null) return;
        if (installStatus == PackageInstaller.STATUS_FAILURE_ABORTED) {
            current.failed("The update was cancelled.", false);
        } else {
            current.failed("Your phone didn't install it.", true);
        }
    }

    private void openBrowser() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SelfUpdate.DOWNLOAD)));
        } catch (ActivityNotFoundException e) {
            status.setText("This phone has no browser.");
        }
    }

    private void leave() {
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    /** Back closes the app: the screens behind this one are not available. */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        moveTaskToBack(true);
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
    }
}
