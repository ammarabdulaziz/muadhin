package app.muadhin;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Plays a tone at the phone's notification volume, and never while the phone is on silent or vibrate. */
final class TonePlayer {
    private static final long PAUSE_MS = 1500;
    private static final long RISE_MS = 12_000;
    private static final float RISE_FROM = .08f;
    private static final AudioAttributes ATTRIBUTES = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private AudioFocusRequest focus;
    private long started;
    private long rise;

    TonePlayer(Context context) {
        this.context = context;
    }

    /** The tone chosen for this reminder, for at most the given time. */
    void play(Reminder r, long duration) {
        boolean iqaamah = !r.isEarly() && r.kind != Reminder.ADHAAN;
        String id = Tones.chosen(context, iqaamah);
        Tones.Tone tone = Tones.find(id);
        // The words of the adhaan are only for the adhaan itself, not for half an hour before.
        if (r.isEarly() && tone != null && tone.voice) id = Tones.ADHAAN[0].id;
        boolean rises = !iqaamah && Reminders.settings(context).getBoolean("tone_rises", true);
        play(id, iqaamah, true, rises ? Math.min(RISE_MS, duration / 2) : 0);
    }

    /** Once, at full volume, to listen to it in Settings. */
    void preview(String id, boolean iqaamah) {
        play(id, iqaamah, false, 0);
    }

    static boolean isSilent(Context context) {
        return context.getSystemService(AudioManager.class).getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
    }

    private void play(String id, boolean iqaamah, boolean repeat, long riseFor) {
        stop();
        if (id.equals(Tones.NONE) || isSilent(context)) return;
        AudioManager audio = context.getSystemService(AudioManager.class);
        int session = audio.generateAudioSessionId();
        Tones.Tone tone = Tones.find(id);
        if (tone == null) {
            try {
                player = MediaPlayer.create(context, Uri.parse(id), null, ATTRIBUTES, session);
            } catch (RuntimeException e) {
                player = null;
            }
        }
        if (player == null) { // Also when a sound from the phone has been deleted since.
            if (tone == null) tone = Tones.list(iqaamah)[0];
            player = MediaPlayer.create(context, tone.sound, ATTRIBUTES, session);
        }
        if (player == null) return;
        boolean again = repeat && (tone == null || !tone.voice);
        player.setLooping(false);
        player.setOnCompletionListener(done -> {
            if (again) handler.postDelayed(this::startPlayer, PAUSE_MS);
            else stop();
        });
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(ATTRIBUTES).build();
        audio.requestAudioFocus(focus);
        // One phrase must be heard in full, so it gets loud within its first third.
        rise = again ? riseFor : Math.min(riseFor, player.getDuration() / 3);
        started = SystemClock.elapsedRealtime();
        setVolume();
        startPlayer();
    }

    private void startPlayer() {
        if (player != null) player.start();
    }

    private void setVolume() {
        if (player == null) return;
        float part = rise <= 0 ? 1 : Math.min(1, (SystemClock.elapsedRealtime() - started) / (float) rise);
        // Squared, because ears hear small volumes as louder than they are.
        float volume = RISE_FROM + (1 - RISE_FROM) * part * part;
        player.setVolume(volume, volume);
        if (part < 1) handler.postDelayed(this::setVolume, 100);
    }

    void stop() {
        handler.removeCallbacksAndMessages(null);
        if (player != null) player.release();
        player = null;
        if (focus != null) context.getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
        focus = null;
    }
}
