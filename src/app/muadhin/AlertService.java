package app.muadhin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

import java.util.Arrays;

/**
 * One reminder while it rings. Android fills the screen with AlertActivity if the phone is locked,
 * and shows a pop-up with Stop and Snooze if it is in use, the same as for the phone's own alarms.
 */
public final class AlertService extends Service {
    private static final String CHANNEL = "reminders";
    private static final String CHANNEL_SERVICE = "reminders_running";
    private static final String CHANNEL_QUIET = "reminders_past";
    /** Two calm buzzes, then a pause: on, off, on, off. */
    private static final long[] BEAT = {500, 400, 500, 1200};

    /** The reminder showing now, or null. Changed only on the main thread. */
    private static volatile AlertService running;
    /** Asked for, but Android has not started it yet. */
    private static volatile boolean starting;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeUp = () -> finish(false);
    private final TonePlayer player = new TonePlayer(this);
    private Reminder reminder;
    private boolean test;
    private boolean screenOnAtStart;
    private Vibrator vibrator;
    private PowerManager.WakeLock wakeLock;

    /** The power button stops it too. */
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Android sends this late. If the phone was locked just before the reminder, and the reminder
            // then lit the screen, this is about the locking and not about a button pressed now.
            boolean litAgain = getSystemService(PowerManager.class).isInteractive();
            if (!screenOnAtStart && (litAgain || !AlertActivity.showing())) return;
            // The screen may also have gone off by itself behind the pop-up, so then leave a note.
            finish(AlertActivity.showing());
        }
    };

    static void start(Context context, Reminder r, boolean test) {
        Intent intent = new Intent(context, AlertService.class).putExtra("at", r.at).putExtra("prayer", r.prayer)
                .putExtra("kind", r.kind).putExtra("adhaan", r.adhaan).putExtra("iqaamah", r.iqaamah).putExtra("test", test);
        starting = true;
        try {
            context.startForegroundService(intent);
        } catch (IllegalStateException e) {
            // Only when the user has switched exact alarms off. A plain notification is still allowed.
            Log.w("Muadhin", "Reminder could not ring", e);
            starting = false;
            if (!test) leaveNote(context, r);
        }
    }

    /** No more for this adhaan or iqaamah. Stopping at adhaan itself doesn't stop the ones before iqaamah. */
    static void stop() {
        AlertService now = running;
        if (now == null) return;
        if (!now.test && now.reminder.kind != Reminder.ADHAAN) Reminders.stop(now, now.reminder.target());
        now.finish(true);
        Updater.updateAll(now.getApplicationContext());
    }

    /** Comes back at the given time. */
    static void snooze(long until) {
        AlertService now = running;
        if (now == null) return;
        if (!now.test) Reminders.snooze(now, now.reminder.target(), until);
        now.finish(true);
        Updater.updateAll(now.getApplicationContext());
    }

    /**
     * Swiped away, or silenced with a hardware button. That is easily done by accident, so the next
     * reminder still comes.
     */
    static void hush() {
        if (running != null) running.finish(true);
    }

    /** The reminder takes the place of every other notification. */
    static boolean isBusy() {
        return starting || running != null;
    }

    static Reminder current() {
        return running == null ? null : running.reminder;
    }

    static boolean isTest() {
        return running != null && running.test;
    }

    static Words words(Context context, Reminder r) {
        return Words.of(r, millis -> Updater.formatTime(context, millis));
    }

    /** When Snooze would bring the next reminder by itself, or 0 if this is the last one. */
    static long nextStep(Context context) {
        Reminder r = current();
        if (r == null) return 0;
        if (!isTest()) return Reminders.nextFor(context, r.target(), Math.max(r.at, System.currentTimeMillis()));
        int before = Reminders.plan(context).before[Reminder.SECOND];
        return r.minutesLeft() > before ? r.until() - before * 60_000L : 0;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        vibrator = getSystemService(Vibrator.class);
        wakeLock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Muadhin:reminder");
        wakeLock.setReferenceCounted(false);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        reminder = new Reminder(intent.getLongExtra("at", 0), intent.getIntExtra("prayer", 0),
                intent.getIntExtra("kind", 0), intent.getLongExtra("adhaan", 0),
                intent.getLongExtra("iqaamah", 0));
        test = intent.getBooleanExtra("test", false);
        screenOnAtStart = getSystemService(PowerManager.class).isInteractive();
        running = this;
        starting = false;
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notices.REMINDER_SERVICE, serviceNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
        } else {
            startForeground(Notices.REMINDER_SERVICE, serviceNotification());
        }
        Notices.makeRoomFor(this, Notices.REMINDER);
        getSystemService(NotificationManager.class).notify(Notices.REMINDER, notification());
        AlertActivity.refresh();

        long duration = Reminders.ringSeconds(this) * 1000L;
        wakeLock.acquire(duration + 5_000);
        vibrator.vibrate(VibrationEffect.createWaveform(waveform(duration), -1), new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        player.play(reminder, duration);
        handler.removeCallbacks(timeUp);
        handler.postDelayed(timeUp, duration);
        return START_NOT_STICKY;
    }

    /** The beat repeated up to the given length, so the phone stops by itself even if this app is gone. */
    static long[] waveform(long duration) {
        long[] all = new long[(int) (duration / 100) + 2]; // Starts with a pause of zero length.
        int used = 1;
        for (long left = duration; left > 0; used++) {
            all[used] = Math.min(BEAT[(used - 1) % BEAT.length], left);
            left -= all[used];
        }
        return Arrays.copyOf(all, used);
    }

    /**
     * Android wants one for the service itself, and that one can't be swiped away. It is made the header
     * of the reminder's group, which hides it. The group also keeps the reminder on screen: Android 16
     * bundles loose notifications and marks them silent, which stops them
     * from filling the screen and takes a pop-up away after three seconds.
     */
    private Notification serviceNotification() {
        NotificationChannel channel = new NotificationChannel(CHANNEL_SERVICE, "Reminder is on",
                NotificationManager.IMPORTANCE_MIN);
        channel.setDescription("Shown by Android while a reminder rings");
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        return new Notification.Builder(this, CHANNEL_SERVICE)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(getColor(R.color.violet))
                .setContentTitle("Reminder is on")
                .setGroup(CHANNEL)
                .setGroupSummary(true)
                .setContentIntent(open())
                .build();
    }

    private PendingIntent open() {
        return PendingIntent.getActivity(this, 7,
                new Intent(this, AlertActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification notification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Reminders",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Full-screen reminders before and at adhaan, and before iqaamah");
        channel.setSound(null, null);
        channel.enableVibration(false); // This service rings and vibrates, so that it can also stop.
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);

        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(getColor(R.color.violet))
                .setCategory(Notification.CATEGORY_ALARM)
                .setGroup(CHANNEL)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(open())
                .setFullScreenIntent(open(), true)
                .setDeleteIntent(press(AlertReceiver.ACTION_HUSH, 12, 0))
                .addAction(new Notification.Action.Builder(null, "Stop", press(AlertReceiver.ACTION_STOP, 6, 0)).build());
        long next = nextStep(this);
        if (next > 0) {
            builder.addAction(new Notification.Action.Builder(null, Reminders.snoozeLabel(this, reminder.at, next),
                    press(AlertReceiver.ACTION_SNOOZE, 13, next)).build());
        }
        Notices.write(this, builder, words(this, reminder), false);
        return builder.build();
    }

    private PendingIntent press(String action, int code, long until) {
        return PendingIntent.getBroadcast(this, code, new Intent(this, AlertReceiver.class).setAction(action)
                        .addFlags(Intent.FLAG_RECEIVER_FOREGROUND).putExtra(AlertReceiver.EXTRA_UNTIL, until),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** When nobody stopped the reminder. The countdown says the same as the note, so it goes first. */
    private static void leaveNote(Context context, Reminder r) {
        LiveCountdown.setDismissed(context, null);
        if (!LiveCountdown.update(context, PrayerState.now(context, System.currentTimeMillis()))) {
            showQuiet(context, r);
        }
    }

    /** Goes away by itself at the adhaan or iqaamah it is about. */
    private static void showQuiet(Context context, Reminder r) {
        long left = r.until() - System.currentTimeMillis();
        if (left <= 0 || !LiveCountdown.hasPermission(context)) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL_QUIET, "Missed reminders",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("A silent note when a reminder stopped by itself");
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);
        Notices.makeRoomFor(context, Notices.MISSED);
        // Only times here: nothing changes this note while it shows.
        String name = Updater.NAMES[r.prayer];
        manager.notify(Notices.MISSED, new Notification.Builder(context, CHANNEL_QUIET)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(context.getColor(R.color.violet))
                .setContentTitle((r.isEarly() ? name + " at " : name + " iqaamah at ")
                        + Updater.formatTime(context, r.until()))
                .setContentText(r.isEarly() ? "Iqaamah at " + Updater.formatTime(context, r.iqaamah)
                        : "Adhaan was at " + Updater.formatTime(context, r.adhaan))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(Updater.openApp(context))
                .setAutoCancel(true)
                .setTimeoutAfter(left)
                .build());
    }

    private void finish(boolean seen) {
        if (running != this) return;
        running = null;
        handler.removeCallbacks(timeUp);
        vibrator.cancel();
        player.stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
        getSystemService(NotificationManager.class).cancel(Notices.REMINDER);
        long now = System.currentTimeMillis();
        if (test) LiveCountdown.update(this, PrayerState.now(this, now));
        else if (seen) Notices.hideCountdown(this, Math.max(now, reminder.at));
        else leaveNote(this, reminder);
        AlertActivity.refresh();
        if (wakeLock.isHeld()) wakeLock.release();
        stopSelf();
    }

    /** Android allows this kind of service about three minutes, longer than any reminder. */
    @Override
    public void onTimeout(int startId) {
        finish(false);
    }

    @Override
    public void onDestroy() {
        finish(false);
        unregisterReceiver(screenOff);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
