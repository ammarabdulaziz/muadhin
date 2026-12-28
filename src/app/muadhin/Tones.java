package app.muadhin;

import android.content.Context;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;

/** The tones to choose from. All are real recordings or made by Android's sound designers. */
final class Tones {
    static final String NONE = "none";

    static final class Tone {
        /** Saved in Settings, so it must never change. */
        final String id;
        final String name;
        final String detail;
        final int sound;
        /** A voice plays once. Other tones repeat until the reminder ends. */
        final boolean voice;

        Tone(String id, String name, String detail, int sound, boolean voice) {
            this.id = id;
            this.name = name;
            this.detail = detail;
            this.sound = sound;
            this.voice = voice;
        }
    }

    static final Tone[] ADHAAN = {
            new Tone("rise", "Rise", "9 seconds", R.raw.tone_rise, false),
            new Tone("voice_one", "Voice, one phrase", "5 seconds", R.raw.tone_voice_one, true),
            new Tone("voice_two", "Voice, two phrases", "11 seconds", R.raw.tone_voice_two, true),
            new Tone("voice_slow", "Voice, slow", "16 seconds", R.raw.tone_voice_slow, true),
            new Tone("voice_mosque", "Voice, large mosque", "18 seconds. Recorded by ejaz215, freesound.org, CC BY 3.0",
                    R.raw.tone_voice_mosque, true),
            new Tone("krypton", "Krypton", "7 seconds", R.raw.tone_krypton, false),
            new Tone("osmium", "Osmium", "6 seconds", R.raw.tone_osmium, false),
            new Tone("awaken", "Awaken", "8 seconds", R.raw.tone_awaken, false),
            new Tone("orbit", "Orbit", "8 seconds", R.raw.tone_orbit, false),
            new Tone("platinum", "Platinum", "8 seconds", R.raw.tone_platinum, false),
    };
    static final Tone[] IQAAMAH = {
            new Tone("ariel", "Ariel", "2 seconds", R.raw.tone_ariel, false),
            new Tone("voice_iqaamah", "Voice", "9 seconds", R.raw.tone_voice_iqaamah, true),
            new Tone("helium", "Helium", "2 seconds", R.raw.tone_helium, false),
            new Tone("carbon", "Carbon", "3 seconds", R.raw.tone_carbon, false),
            new Tone("salacia", "Salacia", "1 second", R.raw.tone_salacia, false),
            new Tone("iapetus", "Iapetus", "2 seconds", R.raw.tone_iapetus, false),
            new Tone("tethys", "Tethys", "1 second", R.raw.tone_tethys, false),
            new Tone("ceres", "Ceres", "1 second", R.raw.tone_ceres, false),
            new Tone("titan", "Titan", "1 second", R.raw.tone_titan, false),
            new Tone("nudge", "Nudge", "6 seconds", R.raw.tone_nudge, false),
    };

    private Tones() {}

    static Tone[] list(boolean iqaamah) {
        return iqaamah ? IQAAMAH : ADHAAN;
    }

    /** One of the ids above, NONE, or the address of a sound on the phone. */
    static String chosen(Context context, boolean iqaamah) {
        return Reminders.settings(context).getString(key(iqaamah), list(iqaamah)[0].id);
    }

    static void choose(Context context, boolean iqaamah, String id) {
        Reminders.settings(context).edit().putString(key(iqaamah), id).apply();
    }

    private static String key(boolean iqaamah) {
        return iqaamah ? "tone_iqaamah" : "tone_adhaan";
    }

    /** The app's own tone with this id, or null. */
    static Tone find(String id) {
        for (Tone[] list : new Tone[][] {ADHAAN, IQAAMAH}) for (Tone tone : list) if (tone.id.equals(id)) return tone;
        return null;
    }

    static boolean fromPhone(String id) {
        return !id.equals(NONE) && find(id) == null;
    }

    static String name(Context context, String id) {
        if (id.equals(NONE)) return "No sound";
        Tone tone = find(id);
        if (tone != null) return tone.name;
        try {
            Ringtone ringtone = RingtoneManager.getRingtone(context, Uri.parse(id));
            if (ringtone != null) return ringtone.getTitle(context);
        } catch (RuntimeException e) {
            // The sound is gone. TonePlayer then plays the default.
        }
        return "Sound from your phone";
    }
}
