package app.muadhin;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.Toast;

/** Choose the tone for adhaan or iqaamah. Tapping one plays and saves it. */
public final class ToneActivity extends Screen {
    static final String EXTRA_IQAAMAH = "iqaamah";
    private static final int PICK = 1;

    private final TonePlayer player = new TonePlayer(this);
    private boolean iqaamah;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        iqaamah = getIntent().getBooleanExtra(EXTRA_IQAAMAH, false);
        LinearLayout page = Ui.page(this);
        LinearLayout top = Ui.row(this);
        top.addView(Ui.text(this, Ui.TITLE, R.color.white, iqaamah ? "Iqaamah tone" : "Adhaan tone"),
                Ui.size(0, Ui.WRAP, 1));
        top.addView(Ui.secondary(this, "Back", R.color.white, v -> finish()));
        page.addView(top, Ui.fill());
        list = Ui.column(this);
        page.addView(list, Ui.margins(Ui.fill(), 0, 12, 0, 0, this));
        if (!iqaamah) Ui.hint(page, "With a voice, reminders before adhaan play Rise instead.");
        Ui.hint(page, "Voices are recordings shared on Wikimedia Commons. The others are from the Android Open Source "
                + "Project, Apache License 2.0.");
        render();
    }

    private void render() {
        list.removeAllViews();
        String chosen = Tones.chosen(this, iqaamah);
        for (Tones.Tone tone : Tones.list(iqaamah)) {
            add(tone.name, tone.detail, tone.id.equals(chosen), () -> choose(tone.id));
        }
        boolean phone = Tones.fromPhone(chosen);
        add("From your phone", phone ? Tones.name(this, chosen) : "Any notification sound", phone, this::pick);
        add("No sound", "Only vibrate", chosen.equals(Tones.NONE), () -> choose(Tones.NONE));
    }

    private void add(String name, String detail, boolean checked, Runnable pick) {
        RadioButton choice = new RadioButton(this);
        choice.setButtonDrawable(null);
        choice.setBackgroundResource(R.drawable.check);
        choice.setContentDescription(name);
        choice.setChecked(checked);
        choice.setLayoutParams(Ui.size(Ui.dp(this, 48), Ui.dp(this, 48), 0));
        View.OnClickListener onClick = v -> pick.run();
        choice.setOnClickListener(onClick);
        Ui.line(list, name, detail, choice);
        ((View) choice.getParent()).setOnClickListener(onClick);
        ((View) choice.getParent()).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private void choose(String id) {
        Tones.choose(this, iqaamah, id);
        render();
        if (!id.equals(Tones.NONE) && TonePlayer.isSilent(this)) {
            Toast.makeText(this, "Your phone is on silent, so you can't hear it now.", Toast.LENGTH_SHORT).show();
        }
        player.preview(id, iqaamah);
    }

    private void pick() {
        player.stop();
        String chosen = Tones.chosen(this, iqaamah);
        Intent intent = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                        Tones.fromPhone(chosen) ? Uri.parse(chosen) : null);
        try {
            startActivityForResult(intent, PICK);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "This phone has no list of sounds.", Toast.LENGTH_SHORT).show();
        }
        render(); // Moves the check mark back if nothing is picked.
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != PICK || result != Activity.RESULT_OK || data == null) return;
        Uri uri = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        if (uri != null) choose(uri.toString());
    }

    @Override
    protected void onStop() {
        super.onStop();
        player.stop();
    }
}
