package app.muadhin;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Downloads prayer times from Aladhan and keeps them on the phone. */
final class PrayerStore {
    static final ZoneId ZONE = ZoneId.of("Asia/Qatar");
    static final int FAJR = 0;
    static final int SUNRISE = 1;
    static final int DHUHR = 2;
    static final int ASR = 3;
    static final int MAGHRIB = 4;
    static final int ISHA = 5;
    static final String[] KEYS = {"Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"};
    /** The five prayers, as indexes into KEYS (Sunrise is left out). */
    static final int[] PRAYERS = {FAJR, DHUHR, ASR, MAGHRIB, ISHA};

    /** Minutes from adhaan to iqaamah until the user changes them, in the order of PRAYERS. */
    static final int[] IQAAMAH_MINUTES = {25, 20, 25, 10, 20};

    private static final String PREFS = "prayer_cache";
    private static final String QUERY =
            "?latitude=25.2854&longitude=51.5310&method=10&school=0&timezonestring=Asia%2FQatar";
    private static final DateTimeFormatter API_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    static final class Day {
        final LocalDate date;
        final String hijri;
        final long[] times = new long[KEYS.length];
        int[] iqaamahMinutes = IQAAMAH_MINUTES;

        Day(LocalDate date, String hijri) {
            this.date = date;
            this.hijri = hijri;
        }

        /** The same times a day later, to use until the real ones are downloaded. */
        Day nextDay() {
            Day next = new Day(date.plusDays(1), hijri);
            for (int i = 0; i < times.length; i++) next.times[i] = times[i] + 86_400_000L;
            next.iqaamahMinutes = iqaamahMinutes;
            return next;
        }
    }

    private PrayerStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(LocalDate date) {
        return "day_" + date.format(API_DATE);
    }

    static Day load(Context context, LocalDate date) {
        String json = prefs(context).getString(key(date), null);
        if (json == null) return null;
        try {
            Day day = parse(new JSONObject(json), date);
            day.iqaamahMinutes = iqaamahMinutes(context);
            return day;
        } catch (Exception e) {
            return null;
        }
    }

    static int[] iqaamahMinutes(Context context) {
        int[] minutes = IQAAMAH_MINUTES.clone();
        for (int i = 0; i < minutes.length; i++) {
            minutes[i] = Reminders.settings(context).getInt(iqaamahKey(i), minutes[i]);
        }
        return minutes;
    }

    static String iqaamahKey(int prayer) {
        return "iqaamah_" + prayer;
    }

    private static void fetch(Context context, LocalDate date) throws IOException, JSONException {
        URL url = new URL("https://api.aladhan.com/v1/timings/" + date.format(API_DATE) + QUERY);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        try {
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(10_000);
            connection.setRequestProperty("Accept", "application/json");
            int code = connection.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            JSONObject data = new JSONObject(readAll(connection.getInputStream())).getJSONObject("data");
            parse(data, date); // Fails here if anything is missing, before it is saved.
            prefs(context).edit().putString(key(date), data.toString()).apply();
        } finally {
            connection.disconnect();
        }
    }

    /**
     * Gets today's and tomorrow's times, only the missing ones unless `all`, then redraws everything.
     * Call off the main thread. Returns false if any could not be downloaded.
     */
    static boolean download(Context context, boolean all) {
        LocalDate today = LocalDate.now(ZONE);
        boolean ok = true;
        for (int i = 0; i < 2; i++) {
            LocalDate date = today.plusDays(i);
            if (!all && load(context, date) != null) continue;
            try {
                fetch(context, date);
            } catch (Exception e) {
                ok = false;
            }
        }
        prune(context);
        Updater.updateAll(context, false);
        return ok;
    }

    /** Forgets days before yesterday. */
    private static void prune(Context context) {
        SharedPreferences prefs = prefs(context);
        LocalDate oldest = LocalDate.now(ZONE).minusDays(1);
        List<String> stale = new ArrayList<>();
        for (String key : prefs.getAll().keySet()) {
            if (!key.startsWith("day_")) continue;
            try {
                if (LocalDate.parse(key.substring(4), API_DATE).isBefore(oldest)) stale.add(key);
            } catch (Exception e) {
                stale.add(key);
            }
        }
        if (stale.isEmpty()) return;
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : stale) editor.remove(key);
        editor.apply();
    }

    private static Day parse(JSONObject data, LocalDate date) throws JSONException {
        JSONObject timings = data.getJSONObject("timings");
        String hijri = "";
        JSONObject dates = data.optJSONObject("date");
        JSONObject h = dates == null ? null : dates.optJSONObject("hijri");
        if (h != null) {
            JSONObject month = h.optJSONObject("month");
            hijri = (h.optString("day", "").replaceFirst("^0", "") + " "
                    + (month == null ? "" : month.optString("en", "")) + " "
                    + h.optString("year", "")).trim();
        }
        Day day = new Day(date, hijri);
        for (int i = 0; i < KEYS.length; i++) {
            LocalTime time = LocalTime.parse(timings.getString(KEYS[i]).trim().substring(0, 5));
            day.times[i] = date.atTime(time).atZone(ZONE).toInstant().toEpochMilli();
        }
        return day;
    }

    private static String readAll(InputStream in) throws IOException {
        try (InputStream input = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = input.read(buffer)) > 0) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        }
    }
}
