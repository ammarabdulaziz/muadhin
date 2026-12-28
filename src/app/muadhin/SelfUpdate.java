package app.muadhin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Updates the app from its GitHub releases. Each release holds Muadhin.apk and a version.json that
 * release.sh writes. Android itself refuses an APK that is older or signed with a different key.
 */
final class SelfUpdate {
    private static final String RELEASES = "https://github.com/ammarabdulaziz/muadhin-releases/releases/";
    static final String DOWNLOAD = RELEASES + "latest/download/Muadhin.apk";
    private static final String CHANNEL = "new_version";
    /** Until 1.5.1. It was silent and easy to miss, and a channel's importance can't be raised later. */
    private static final String OLD_CHANNEL = "updates";
    private static final int PERIODIC_JOB = 4202;
    private static final long INTERVAL_MS = 60 * 60_000L;
    /** The notification comes once a day until the update is installed. */
    private static final long NOTIFY_AGAIN_MS = 23 * 60 * 60_000L;
    private static final long LET_IN_MS = 60 * 60_000L;
    /** How long a silent install may take before the user is told about the update instead. */
    private static final long INSTALL_MS = 20_000L;
    private static final int MAX_APK_BYTES = 30_000_000;

    enum Result { UP_TO_DATE, AVAILABLE, FAILED }

    private static volatile long letInUntil;

    private SelfUpdate() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("updates", Context.MODE_PRIVATE);
    }

    static boolean isAutomatic(Context context) {
        return prefs(context).getBoolean("automatic", true);
    }

    static void setAutomatic(Context context, boolean automatic) {
        prefs(context).edit().putBoolean("automatic", automatic).apply();
    }

    static boolean canInstall(Context context) {
        return context.getPackageManager().canRequestPackageInstalls();
    }

    static Intent permissionSettings(Context context) {
        return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.fromParts("package", context.getPackageName(), null));
    }

    static PackageInfo installed(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Name of a newer version found by an earlier check, or null. */
    static String availableVersion(Context context) {
        return prefs(context).getInt("found_code", 0) > installed(context).versionCode
                ? prefs(context).getString("found_name", null) : null;
    }

    /** What's new in it, in the words given to release.sh. May be empty. */
    static String notes(Context context) {
        return prefs(context).getString("found_notes", "");
    }

    /** The app's screens can't be used until the update is installed. */
    static boolean isRequired(Context context) {
        return availableVersion(context) != null && SystemClock.elapsedRealtime() >= letInUntil;
    }

    /** When updating doesn't work, for example without internet, the user isn't kept out. */
    static void letIn() {
        letInUntil = SystemClock.elapsedRealtime() + LET_IN_MS;
    }

    /** Checks every hour, or as often as Android allows. */
    static void schedule(Context context) {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (jobs == null) return;
        JobInfo pending = jobs.getPendingJob(PERIODIC_JOB);
        if (pending != null && pending.getIntervalMillis() == INTERVAL_MS) return;
        jobs.schedule(new JobInfo.Builder(PERIODIC_JOB, new ComponentName(context, UpdateJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(INTERVAL_MS).setPersisted(true).build());
    }

    /** Looks for a newer version and remembers it. Call off the main thread. */
    static synchronized Result check(Context context) {
        try {
            // GitHub remembers where "latest" points for some minutes, but not for an address it hasn't seen.
            JSONObject latest = new JSONObject(new String(download(RELEASES
                    + "latest/download/version.json?t=" + System.currentTimeMillis(), 100_000), "UTF-8"));
            int code = latest.getInt("versionCode");
            prefs(context).edit().putInt("found_code", code).putString("found_name", latest.getString("versionName"))
                    .putString("found_sha256", latest.getString("sha256"))
                    .putString("found_notes", latest.optString("notes")).apply();
            return code > installed(context).versionCode ? Result.AVAILABLE : Result.UP_TO_DATE;
        } catch (Exception e) {
            Log.w("Muadhin", "Update check failed", e);
            return Result.FAILED;
        }
    }

    /** Downloads the version found by check and hands it to Android. Call off the main thread. */
    static synchronized boolean install(Context context) {
        try {
            byte[] apk = download(RELEASES + "download/v" + availableVersion(context) + "/Muadhin.apk", MAX_APK_BYTES);
            if (!sha256(apk).equalsIgnoreCase(prefs(context).getString("found_sha256", ""))) {
                throw new IOException("The download is damaged");
            }
            install(context, apk);
            return true;
        } catch (Exception e) {
            Log.w("Muadhin", "Update failed", e);
            return false;
        }
    }

    /**
     * The hourly check. Tries once to install a new version without bothering anyone, while the phone
     * isn't in use. Play Protect can stop that with a question of its own, so if this app is still here
     * afterwards the user is told. Call off the main thread.
     */
    static void runInBackground(Context context) throws InterruptedException {
        if (check(context) != Result.AVAILABLE) return;
        int code = prefs(context).getInt("found_code", 0);
        boolean inUse = Screen.visible() || AlertService.isBusy()
                || context.getSystemService(PowerManager.class).isInteractive();
        if (!inUse && isAutomatic(context) && canInstall(context) && prefs(context).getInt("tried_code", 0) != code) {
            prefs(context).edit().putInt("tried_code", code).commit();
            if (install(context)) Thread.sleep(INSTALL_MS);
        }
        tell(context, code);
    }

    private static void install(Context context, byte[] apk) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        for (PackageInstaller.SessionInfo old : installer.getMySessions()) {
            try {
                installer.abandonSession(old.getSessionId());
            } catch (RuntimeException e) {
                // Already finished.
            }
        }
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        params.setSize(apk.length);
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite("Muadhin.apk", 0, apk.length)) {
                out.write(apk);
                session.fsync(out);
            }
            // Mutable: Android adds the result to this intent.
            PendingIntent result = PendingIntent.getBroadcast(context, 3,
                    new Intent(context, InstallReceiver.class),
                    PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
            session.commit(result.getIntentSender());
        }
    }

    /** Takes the countdown's place until the next one. During a reminder it waits for the next check. */
    private static void tell(Context context, int code) {
        long now = System.currentTimeMillis();
        long since = now - prefs(context).getLong("notified_at", 0);
        boolean told = prefs(context).getInt("notified_code", 0) == code && since >= 0 && since < NOTIFY_AGAIN_MS;
        if (told || Screen.visible() || AlertService.isBusy() || !LiveCountdown.hasPermission(context)) return;
        prefs(context).edit().putInt("notified_code", code).putLong("notified_at", now).apply();

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.deleteNotificationChannel(OLD_CHANNEL);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "App updates",
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("When a new version of Muadhin is ready");
        channel.setSound(null, null); // Like everything else in this app, safe in the masjid.
        manager.createNotificationChannel(channel);
        Notices.hideCountdown(context, now);
        Notices.makeRoomFor(context, Notices.UPDATE);
        manager.notify(Notices.UPDATE, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(context.getColor(R.color.violet))
                .setContentTitle("Update Muadhin")
                .setContentText("Version " + availableVersion(context) + " is ready. Tap to install it.")
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 4,
                        new Intent(context, UpdateActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .build());
    }

    /** After an update the notification about it has done its job. */
    static void clearOldNotice(Context context) {
        if (availableVersion(context) == null) {
            context.getSystemService(NotificationManager.class).cancel(Notices.UPDATE);
        }
    }

    private static byte[] download(String address, int limit) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        try {
            connection.setConnectTimeout(15_000);
            connection.setReadTimeout(30_000);
            connection.setUseCaches(false);
            int code = connection.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[16_384];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                    if (out.size() > limit) throw new IOException("The download is too large");
                }
                return out.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String sha256(byte[] data) throws Exception {
        StringBuilder hex = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) hex.append(String.format("%02x", b));
        return hex.toString();
    }
}
