package app.muadhin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Chronometer;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** The first screen: the next adhaan or iqaamah, then the day's times. */
public final class MainActivity extends Screen {
    private static final String[] ALL_NAMES = {"Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable redraw = this::render;
    private boolean loading;
    private boolean failed;

    private TextView date;
    private TextView heading;
    private TextView time;
    private TextView half;
    private Chronometer countdown;
    private LinearLayout notes;
    private TextView listTitle;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = Ui.page(this);

        LinearLayout top = Ui.row(this);
        date = Ui.text(this, Ui.BODY, R.color.muted, "");
        top.addView(date, Ui.margins(Ui.size(0, Ui.WRAP, 1), 0, 0, 12, 0, this));
        top.addView(Ui.secondary(this, "Settings", R.color.white,
                v -> startActivity(new Intent(this, SettingsActivity.class))));
        page.addView(top, Ui.fill());

        heading = Ui.text(this, Ui.HEAD, R.color.white, "");
        page.addView(heading, Ui.margins(Ui.fill(), 0, 20, 0, 0, this));
        LinearLayout clock = new LinearLayout(this);
        time = Ui.text(this, Ui.TIME, R.color.white, "");
        half = Ui.text(this, Ui.NUMBER, R.color.muted, "");
        clock.addView(time);
        clock.addView(half, Ui.margins(Ui.wrap(), 8, 0, 0, 0, this));
        page.addView(clock, Ui.fill());
        countdown = Ui.style(new Chronometer(this), Ui.NUMBER, R.color.dawn);
        countdown.setFontFeatureSettings("tnum");
        page.addView(countdown, Ui.margins(Ui.fill(), 0, 4, 0, 0, this));

        notes = Ui.column(this);
        page.addView(notes, Ui.margins(Ui.fill(), 0, 8, 0, 0, this));
        listTitle = Ui.text(this, Ui.HEAD, R.color.white, "");
        page.addView(listTitle, Ui.margins(Ui.fill(), 0, 24, 0, 8, this));
        list = Ui.column(this);
        page.addView(list, Ui.fill());

        boolean wanted = LiveCountdown.isEnabled(this) || Reminders.plan(this).enabled;
        if (wanted && !LiveCountdown.hasPermission(this) && !askedForNotifications()) askForNotifications();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Context context = getApplicationContext();
        SelfUpdate.schedule(context);
        new Thread(() -> {
            SelfUpdate.check(context);
            runOnUiThread(() -> {
                if (Screen.visible()) requireUpdate();
            });
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        LocalDate today = PrayerState.today();
        if (PrayerStore.load(this, today) == null || PrayerStore.load(this, today.plusDays(1)) == null) {
            download();
        } else {
            // Picks up a permission changed in the phone's settings.
            Updater.updateAll(getApplicationContext());
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(redraw);
        countdown.stop();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        Updater.updateAll(getApplicationContext());
        render();
    }

    private void download() {
        if (loading) return;
        loading = true;
        failed = false;
        render();
        Context context = getApplicationContext();
        new Thread(() -> {
            boolean ok = PrayerStore.download(context, false);
            runOnUiThread(() -> {
                loading = false;
                failed = !ok;
                if (!isDestroyed()) render();
            });
        }).start();
    }

    private void render() {
        handler.removeCallbacks(redraw);
        LocalDate day = PrayerState.today();
        long now = System.currentTimeMillis();
        PrayerState state = PrayerState.compute(
                PrayerStore.load(this, day), PrayerStore.load(this, day.plusDays(1)), now);

        String line = day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()));
        if (state != null && !state.hijri.isEmpty()) line += "\n" + state.hijri;
        date.setText(line + "\n" + getString(R.string.location_name));

        notes.removeAllViews();
        if (failed) {
            Ui.note(notes, "Couldn't get the prayer times", "Check your internet, then try again.",
                    "Try again", v -> download());
        }
        addPermissionNotes(notes);
        addUpdateNote(notes);

        list.removeAllViews();
        if (state == null) {
            heading.setText(loading ? "Getting the prayer times" : "No prayer times yet");
            time.setText("--:--");
            half.setText("");
            countdown.setVisibility(View.GONE);
            listTitle.setText("");
            return;
        }

        boolean tomorrow = state.listDay.date.isAfter(day);
        heading.setText(Updater.NAMES[state.next] + (state.iqaamah ? " iqaamah" : tomorrow ? " adhaan, tomorrow" : " adhaan"));
        String[] parts = Updater.formatTime(this, state.nextTime).split(" ", 2);
        time.setText(parts[0]);
        half.setText(parts.length > 1 ? parts[1] : "");
        countdown.setVisibility(View.VISIBLE);
        countdown.setFormat(Updater.countdownFormat(state));
        countdown.setCountDown(true);
        countdown.setBase(SystemClock.elapsedRealtime() + state.nextTime - now);
        countdown.start();

        listTitle.setText(tomorrow ? "Tomorrow" : "Today");
        int next = PrayerStore.PRAYERS[state.next];
        int prayer = 0;
        for (int i = 0; i < PrayerStore.KEYS.length; i++) {
            boolean sunrise = i == PrayerStore.SUNRISE;
            long at = state.listDay.times[i];
            String detail = sunrise ? "Fajr ends"
                    : "Iqaamah at " + Updater.formatTime(this, PrayerState.iqaamahTime(state.listDay, prayer++));
            boolean past = i != next && at <= now;
            int color = past ? R.color.line : i == next ? R.color.dawn : sunrise ? R.color.white : R.color.lilac;
            list.addView(new Stop(this, Updater.formatTime(this, at), ALL_NAMES[i], detail, color, past,
                    i == PrayerStore.KEYS.length - 1), Ui.fill());
        }
        handler.postDelayed(redraw, Math.max(1000, state.nextBoundary - now));
    }

    /** One time on the day's line. */
    private static final class Stop extends LinearLayout {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int dot;
        private final boolean last;

        Stop(Context context, String time, String name, String detail, int dot, boolean past, boolean last) {
            super(context);
            this.dot = context.getColor(dot);
            this.last = last;
            int color = past ? R.color.muted : R.color.white;
            setWillNotDraw(false);
            setMinimumHeight(Ui.dp(context, 60));
            setPaddingRelative(Ui.dp(context, 28), Ui.dp(context, 10), 0, Ui.dp(context, 8));
            setGravity(Gravity.TOP);
            TextView at = Ui.text(context, Ui.NUMBER, color, time);
            at.setSingleLine();
            at.setMinWidth(Math.round(at.getTextSize() * 5.6f)); // Room for "12:34 PM" at any font size.
            addView(at);
            LinearLayout words = Ui.column(context);
            words.addView(Ui.text(context, Ui.STRONG, color, name));
            words.addView(Ui.text(context, Ui.SMALL, R.color.muted, detail));
            addView(words, Ui.margins(Ui.size(0, Ui.WRAP, 1), 12, 0, 0, 0, context));
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            float x = Ui.dp(getContext(), 7);
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) x = getWidth() - x;
            float y = Ui.dp(getContext(), 21);
            paint.setStrokeWidth(Ui.dp(getContext(), 2));
            paint.setColor(getContext().getColor(R.color.line));
            // The part above the dot belongs to the row before, so its line isn't drawn over that dot.
            if (getTop() > 0) canvas.drawLine(x, 0, x, y, paint);
            if (!last) canvas.drawLine(x, y, x, getHeight(), paint);
            paint.setColor(dot);
            canvas.drawCircle(x, y, Ui.dp(getContext(), 6), paint);
        }
    }
}
