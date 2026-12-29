package app.muadhin;

import android.app.NotificationManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Everything that can be changed. Each choice is saved and applied at once. */
public final class SettingsActivity extends Screen {
    private static final String[][] STYLES = {
            {"Clear Glass", "Frosted and see-through"},
            {"Smoked Glass", "Darker glass, easier to read on light wallpapers"},
            {"Tinted Glass", "See-through, tinted to the time of day"},
            {"Sky", "Solid gradient that follows the sky"},
    };

    private LinearLayout notes;
    private Switch live;
    private LayoutPicker layouts;
    private LinearLayout liveNote;
    private LinearLayout updateNote;
    private TextView versionStatus;
    private static final String[] COLUMNS = {"before adhaan", "at adhaan", "before iqaamah"};
    private static final int[][] COLUMN_KINDS = {{Reminder.EARLY_FIRST, Reminder.EARLY_SECOND}, {Reminder.ADHAAN},
            {Reminder.FIRST, Reminder.SECOND}};

    private LinearLayout more;
    private boolean showPrayers;
    private final TextView[] toneNames = new TextView[2];
    private boolean checking;
    /** Set while a switch is being moved by the app, not by a finger. */
    private boolean drawing;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = Ui.page(this);
        LinearLayout top = Ui.row(this);
        top.addView(Ui.text(this, Ui.TITLE, R.color.white, "Settings"), Ui.size(0, Ui.WRAP, 1));
        top.addView(Ui.secondary(this, "Back", R.color.white, v -> finish()));
        page.addView(top, Ui.fill());
        notes = Ui.column(this);
        page.addView(notes, Ui.fill());

        addReminders(page);
        addIqaamahTimes(page);
        addLockScreen(page);
        addWidget(page);
        addPrayerTimes(page);
        addUpdates(page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Picks up a permission changed in the phone's settings.
        Updater.updateAll(getApplicationContext());
        render();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        Updater.updateAll(getApplicationContext());
        render();
    }

    private void render() {
        notes.removeAllViews();
        addPermissionNotes(notes);
        nameTones();
        layouts.refresh();

        drawing = true;
        live.setChecked(LiveCountdown.isOn(this));
        drawing = false;
        liveNote.removeAllViews();
        if (Build.VERSION.SDK_INT >= 36 && LiveCountdown.isOn(this)
                && !getSystemService(NotificationManager.class).canPostPromotedNotifications()) {
            Ui.note(liveNote, "Live notifications are off", "The countdown needs them to stay on the lock screen.",
                    "Allow", v -> openSettings(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS));
        }
        renderUpdates(null);
    }

    // ---- Reminders ----

    private void addReminders(LinearLayout page) {
        Context context = getApplicationContext();
        Reminder.Plan plan = Reminders.plan(this);
        Ui.group(page, "Reminders", R.drawable.help_full_screen,
                "While your phone is locked, a reminder fills the screen. While you use it, it pops up at the top.");
        more = Ui.column(this);
        Ui.option(page, "Full-screen reminders", "Before and at adhaan, and before iqaamah", plan.enabled, (v, on) -> {
            Reminders.settings(this).edit().putBoolean("reminders", on).apply();
            Reminders.changed(context);
            renderReminders();
            render();
            if (on && !LiveCountdown.hasPermission(this)) allowNotifications();
        });
        page.addView(more, Ui.fill());
        renderReminders();
    }

    /** Everything below the switch. Drawn again when a snooze is deleted or brought back. */
    private void renderReminders() {
        Context context = getApplicationContext();
        Reminder.Plan plan = Reminders.plan(this);
        more.removeAllViews();
        Ui.group(more, "Before adhaan", R.drawable.help_before_adhaan,
                "The countdown appears silently. Snooze it, or leave it, and it reminds you at the times you set here.");
        Ui.amount(more, "Show from", Reminders.showFrom(this), 5, 60, 5, Words::duration, value -> {
            Reminders.settings(this).edit().putInt("show_from", value).apply();
            Reminders.changed(context);
            renderReminders(); // The snoozes must stay below it.
        });
        if (!plan.enabled) return;
        addSnooze(plan, Reminder.EARLY_FIRST, "First snooze", Reminders.showFrom(this) - 1);
        addSnooze(plan, Reminder.EARLY_SECOND, "Last snooze", Reminders.showFrom(this) - 1);

        Ui.group(more, "Before iqaamah", R.drawable.help_before_iqaamah,
                "After adhaan it counts down to iqaamah, and reminds you at the times you set here.");
        addSnooze(plan, Reminder.FIRST, "First snooze", 45);
        addSnooze(plan, Reminder.SECOND, "Last snooze", 45);
        Ui.hint(more, "If iqaamah is " + Reminder.SHORT_GAP + " minutes or less after adhaan, only the last one comes.");
        more.addView(Ui.secondaryWide(this, showPrayers ? "Hide prayers" : "Choose for each prayer", v -> {
            showPrayers = !showPrayers;
            renderReminders();
        }));
        if (showPrayers) addPrayers(plan);

        Ui.group(more, "Snooze button", R.drawable.help_snooze,
                "Top: it says when the reminder returns. Bottom: only the word Snooze.");
        Ui.option(more, "Say when it returns", "For example \"Snooze 5 min\"",
                Reminders.settings(this).getBoolean("snooze_says_when", true), (v, on) -> {
                    Reminders.settings(this).edit().putBoolean("snooze_says_when", on).apply();
                    Updater.updateAll(context);
                });

        Ui.group(more, "Sound");
        for (boolean iqaamah : new boolean[] {false, true}) {
            toneNames[iqaamah ? 1 : 0] = Ui.line(more, iqaamah ? "Iqaamah tone" : "Adhaan tone", "",
                    Ui.secondary(this, "Change", R.color.white, v -> startActivity(new Intent(this, ToneActivity.class)
                            .putExtra(ToneActivity.EXTRA_IQAAMAH, iqaamah))));
        }
        nameTones();
        Ui.option(more, "Start quiet", "The adhaan tone gets louder slowly",
                Reminders.settings(this).getBoolean("tone_rises", true),
                (v, on) -> Reminders.settings(this).edit().putBoolean("tone_rises", on).apply());
        Ui.amount(more, "Ring for", Reminders.ringSeconds(this), 5, 120, 5, value -> value + " sec",
                value -> Reminders.settings(this).edit().putInt("vibrate_seconds", value).apply());
        Ui.hint(more, "While your phone is on silent or vibrate, reminders only vibrate.");
        more.addView(Ui.secondaryWide(this, "Try the adhaan reminder", v -> tryReminder(false)));
        more.addView(Ui.secondaryWide(this, "Try the iqaamah reminder", v -> tryReminder(true)));
    }

    private void addSnooze(Reminder.Plan plan, int kind, String name, int max) {
        Context context = getApplicationContext();
        if (!plan.kept[kind]) {
            Ui.addBack(more, name.toLowerCase(java.util.Locale.ROOT), v -> keep(kind, true));
            return;
        }
        LinearLayout row = Ui.amount(more, name, plan.before[kind], 1, max, 1, value -> value + " min", value -> {
            Reminders.settings(this).edit().putInt(Reminders.beforeKey(kind), value).apply();
            Reminders.changed(context);
        });
        Ui.deletable(row, name.toLowerCase(java.util.Locale.ROOT), v -> keep(kind, false));
    }

    private void keep(int kind, boolean kept) {
        Reminders.settings(this).edit().putBoolean(Reminders.keptKey(kind), kept).apply();
        Reminders.changed(getApplicationContext());
        renderReminders();
    }

    private void tryReminder(boolean iqaamah) {
        if (!LiveCountdown.hasPermission(this)) {
            allowNotifications();
            return;
        }
        Reminders.test(getApplicationContext(), iqaamah);
        Toast.makeText(this, "Lock your phone now. It comes in 10 seconds.", Toast.LENGTH_LONG).show();
    }

    private void nameTones() {
        for (int i = 0; i < 2; i++) {
            if (toneNames[i] != null) toneNames[i].setText(Tones.name(this, Tones.chosen(this, i == 1)));
        }
    }

    /** Which reminders come for which prayer. */
    private void addPrayers(Reminder.Plan plan) {
        LinearLayout header = Ui.row(this);
        header.addView(new View(this), Ui.size(0, 1, 1));
        for (String column : COLUMNS) {
            TextView view = Ui.text(this, Ui.SMALL, R.color.muted, column.replace(' ', '\n'));
            view.setGravity(Gravity.CENTER);
            header.addView(view, Ui.size(Ui.dp(this, 76), Ui.WRAP, 0));
        }
        more.addView(header, Ui.margins(Ui.fill(), 0, 8, 0, 4, this));
        for (int prayer = 0; prayer < PrayerStore.PRAYERS.length; prayer++) {
            LinearLayout row = Ui.row(this);
            row.addView(Ui.text(this, Ui.STRONG, R.color.white, Updater.NAMES[prayer]), Ui.size(0, Ui.WRAP, 1));
            for (int column = 0; column < COLUMNS.length; column++) {
                int[] kinds = COLUMN_KINDS[column];
                boolean checked = false;
                String[] keys = new String[kinds.length];
                for (int i = 0; i < kinds.length; i++) {
                    checked |= plan.on[prayer][kinds[i]];
                    keys[i] = Reminders.onKey(prayer, kinds[i]);
                }
                CheckBox cell = new CheckBox(this);
                cell.setButtonDrawable(null);
                cell.setBackgroundResource(R.drawable.check);
                cell.setContentDescription(Updater.NAMES[prayer] + ", " + COLUMNS[column]);
                cell.setChecked(checked);
                cell.setOnCheckedChangeListener((v, on) -> {
                    android.content.SharedPreferences.Editor editor = Reminders.settings(this).edit();
                    for (String key : keys) editor.putBoolean(key, on);
                    editor.apply();
                    Reminders.changed(getApplicationContext());
                });
                row.addView(cell, Ui.size(Ui.dp(this, 76), Ui.dp(this, 48), 0));
            }
            more.addView(row, Ui.fill());
        }
    }

    private void addIqaamahTimes(LinearLayout page) {
        Ui.group(page, "Iqaamah after adhaan");
        int[] minutes = PrayerStore.iqaamahMinutes(this);
        for (int i = 0; i < minutes.length; i++) {
            String key = PrayerStore.iqaamahKey(i);
            Ui.amount(page, Updater.NAMES[i], minutes[i], 1, 60, 1, value -> value + " min", value -> {
                Reminders.settings(this).edit().putInt(key, value).apply();
                Reminders.changed(getApplicationContext());
            });
        }
        Ui.hint(page, "Set these to match your masjid. The widget and countdown follow them too.");
    }

    // ---- Lock screen and widget ----

    private void addLockScreen(LinearLayout page) {
        Ui.group(page, "Lock screen", R.drawable.help_lock_screen,
                "The countdown on your lock screen. It changes by itself, from adhaan to iqaamah.");
        live = Ui.option(page, "Live countdown", "Adhaan and iqaamah on the lock screen and Always On Display",
                LiveCountdown.isOn(this), (v, on) -> {
                    if (drawing) return;
                    LiveCountdown.setEnabled(this, on);
                    if (on && !LiveCountdown.hasPermission(this)) allowNotifications();
                    Updater.updateAll(getApplicationContext());
                    render();
                });
        Ui.hint(page, "Clear the countdown, and it stays away until the next adhaan, iqaamah or reminder. Stop also ends the reminders for that adhaan or iqaamah.");
        liveNote = Ui.column(this);
        page.addView(liveNote, Ui.fill());
    }

    private void addWidget(LinearLayout page) {
        Ui.group(page, "Widget", R.drawable.help_widget, "The widget on your Home Screen, in each of the four styles.");
        RadioButton[] choices = new RadioButton[STYLES.length];
        for (int i = 0; i < STYLES.length; i++) {
            int style = i;
            RadioButton choice = choices[i] = new RadioButton(this);
            choice.setButtonDrawable(null);
            choice.setBackgroundResource(R.drawable.check);
            choice.setContentDescription(STYLES[i][0]);
            choice.setChecked(i == Updater.style(this));
            choice.setLayoutParams(Ui.size(Ui.dp(this, 48), Ui.dp(this, 48), 0));
            View.OnClickListener pick = v -> {
                for (int other = 0; other < choices.length; other++) choices[other].setChecked(other == style);
                Updater.setStyle(this, style);
                layouts.refresh();
                Updater.updateAll(getApplicationContext());
            };
            choice.setOnClickListener(pick);
            Ui.line(page, STYLES[i][0], STYLES[i][1], choice);
            ((View) choice.getParent()).setOnClickListener(pick);
            ((View) choice.getParent()).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        Ui.hint(page, "Glass styles let your wallpaper show through.");
        Ui.group(page, "Widget layout", R.drawable.help_widget_layout,
                "The ten layouts. Each also has a form for small and large widgets.");
        Ui.hint(page, "Swipe to see them all, then tap the one you want. It is used for every widget size.");
        layouts = new LayoutPicker(this, 24);
        page.setClipToPadding(false);
        page.addView(layouts, Ui.margins(Ui.fill(), -24, 8, -24, 0, this));
        page.addView(Ui.secondaryWide(this, "Add widget to Home Screen", v -> pinWidget()));
    }

    private void pinWidget() {
        AppWidgetManager manager = getSystemService(AppWidgetManager.class);
        if (manager != null && manager.isRequestPinAppWidgetSupported()) {
            manager.requestPinAppWidget(new ComponentName(this, MediumWidgetProvider.class), null, null);
        } else {
            Toast.makeText(this, "Long-press your Home screen, tap Widgets, then find Muadhin.",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---- Prayer times and updates ----

    private void addPrayerTimes(LinearLayout page) {
        Ui.group(page, "Prayer times");
        TextView[] status = new TextView[1];
        View update = Ui.secondary(this, "Update", R.color.white, v -> {
            v.setEnabled(false);
            status[0].setText("Updating…");
            Context context = getApplicationContext();
            new Thread(() -> {
                boolean ok = PrayerStore.download(context, true);
                runOnUiThread(() -> {
                    v.setEnabled(true);
                    status[0].setText(ok ? "Updated just now" : "Couldn't update. Check your internet.");
                });
            }).start();
        });
        status[0] = Ui.line(page, getString(R.string.location_name) + ", Qatar method", "Times from Aladhan", update);
    }

    private void addUpdates(LinearLayout page) {
        Ui.group(page, "App updates");
        Ui.option(page, "Install by itself", "Tries while your phone isn't in use. If Android wants you to confirm, "
                + "you get a notification.", SelfUpdate.isAutomatic(this), (v, on) -> SelfUpdate.setAutomatic(this, on));
        versionStatus = Ui.line(page, "Version " + SelfUpdate.installed(this).versionName, "",
                Ui.secondary(this, "Check", R.color.white, v -> checkForUpdate()));
        updateNote = Ui.column(this);
        page.addView(updateNote, Ui.fill());
    }

    private void checkForUpdate() {
        if (checking) return;
        checking = true;
        Context context = getApplicationContext();
        renderUpdates(null);
        new Thread(() -> {
            SelfUpdate.Result result = SelfUpdate.check(context);
            runOnUiThread(() -> {
                checking = false;
                renderUpdates(result == SelfUpdate.Result.UP_TO_DATE ? "Up to date"
                        : result == SelfUpdate.Result.FAILED ? "Couldn't check. Try again later." : null);
                if (result == SelfUpdate.Result.AVAILABLE) startActivity(new Intent(this, UpdateActivity.class));
            });
        }).start();
    }

    private void renderUpdates(String status) {
        if (status == null) {
            String available = SelfUpdate.availableVersion(this);
            status = checking ? "Checking…" : available == null ? "Looks for new versions by itself"
                    : "Version " + available + " is ready";
        }
        versionStatus.setText(status);
        updateNote.removeAllViews();
        addUpdateNote(updateNote);
    }
}
