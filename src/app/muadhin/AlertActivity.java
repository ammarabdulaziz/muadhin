package app.muadhin;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

/** Fills the screen during a reminder, also over the lock screen. A swipe or any button stops it. */
public final class AlertActivity extends Activity {
    private static AlertActivity current;

    private TextView title;
    private TextView text;
    private LinearLayout picker;
    /** The reminder the picker was made for. */
    private Reminder shown;

    static boolean showing() {
        return current != null;
    }

    /** Shows the reminder that is running now, or closes if there is none. */
    static void refresh() {
        if (current != null) current.render();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT < 27) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout page = Ui.column(this);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));
        page.addView(new View(this), Ui.size(0, 0, 1));
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTimeZone(PrayerStore.ZONE.getId());
        Ui.style(clock, Ui.TIME, R.color.white);
        page.addView(clock, Ui.wrap());
        title = Ui.text(this, Ui.TITLE, R.color.white, "");
        title.setGravity(Gravity.CENTER);
        page.addView(title, Ui.margins(Ui.fill(), 0, 20, 0, 0, this));
        text = Ui.text(this, Ui.BODY, R.color.muted, "");
        text.setGravity(Gravity.CENTER);
        page.addView(text, Ui.margins(Ui.fill(), 0, 8, 0, 0, this));
        page.addView(new View(this), Ui.size(0, 0, 1));
        picker = Ui.column(this);
        page.addView(picker, Ui.fill());
        page.addView(Ui.primary(this, "Stop", v -> {
            AlertService.stop();
            finishAndRemoveTask();
        }));

        SwipeAway swipe = new SwipeAway(this, this::hush);
        swipe.addView(page, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        Ui.show(this, swipe);
        current = this;
        render();
    }

    private void render() {
        Reminder reminder = AlertService.current();
        if (reminder == null) {
            finishAndRemoveTask();
            return;
        }
        Words words = AlertService.words(this, reminder);
        title.setText(words.main);
        text.setText(AlertService.isTest() ? "This is only a test" : words.small);
        if (reminder != shown) addPicker(reminder);
        shown = reminder;
    }

    /** Minus and plus above Snooze. Starts at the next reminder, and always ends before the adhaan or iqaamah. */
    private void addPicker(Reminder reminder) {
        picker.removeAllViews();
        long now = Math.max(reminder.at, System.currentTimeMillis());
        int most = Words.minutes(reminder.until() - now) - 1;
        if (most < 1) return;
        long next = AlertService.nextStep(this);
        int start = next > 0 ? Math.max(1, Math.round((next - now) / 60_000f)) : Math.min(5, (most + 1) / 2);
        int[] minutes = {Math.min(most, start)};
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER);
        Ui.stepper(row, "Snooze", minutes[0], 1, most, most > 15 ? 5 : 1, Words::duration, value -> minutes[0] = value);
        picker.addView(row, Ui.margins(Ui.fill(), 0, 0, 0, 12, this));
        Button snooze = Ui.secondaryWide(this, "Snooze", v -> {
            // Unchanged, it means the next reminder, to the second.
            AlertService.snooze(next > 0 && minutes[0] == start ? next
                    : Math.round(System.currentTimeMillis() / 60_000.0 + minutes[0]) * 60_000L);
            finishAndRemoveTask();
        });
        snooze.setMinHeight(Ui.dp(this, 60));
        picker.addView(snooze, Ui.margins(Ui.fill(), 0, 0, 0, 12, this));
    }

    /** Only this one. The next reminder still comes. */
    private void hush() {
        AlertService.hush();
        finishAndRemoveTask();
    }

    /** Volume and any other hardware button. The power button reaches AlertService instead. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        switch (event.getKeyCode()) {
            // Used to move to the Stop button and press it, by keyboard or switch access.
            case KeyEvent.KEYCODE_TAB:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return super.dispatchKeyEvent(event);
            default:
                if (event.getAction() == KeyEvent.ACTION_DOWN) hush();
                return true;
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        hush();
    }

    /** The Home gesture. */
    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        hush();
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
    }
}
