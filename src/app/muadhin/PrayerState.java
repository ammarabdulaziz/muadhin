package app.muadhin;

import android.content.Context;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;

/** What the widgets, app and lock screen should show at a given moment. */
final class PrayerState {
    static final int NIGHT = 0;
    static final int DAWN = 1;
    static final int DAY = 2;
    static final int AFTERNOON = 3;
    static final int DUSK = 4;

    /** True between an adhaan and its iqaamah; false while counting down to the next adhaan. */
    boolean iqaamah;
    /** Index into PRAYERS of the prayer being counted down to (adhaan or iqaamah). */
    int next = -1;
    /** The moment being counted down to. */
    long nextTime;
    /** That prayer's adhaan. Equals nextTime unless iqaamah is true. */
    long azaanTime;
    /** When the display next needs redrawing. */
    long nextBoundary;
    PrayerStore.Day listDay;
    String hijri;
    int palette;
    final boolean[] past = new boolean[PrayerStore.PRAYERS.length];

    static LocalDate today() {
        return LocalDate.now(PrayerStore.ZONE);
    }

    /** From the saved times. Null if today's are missing. */
    static PrayerState now(Context context, long now) {
        LocalDate date = today();
        return compute(PrayerStore.load(context, date), PrayerStore.load(context, date.plusDays(1)), now);
    }

    static long iqaamahTime(PrayerStore.Day day, int prayer) {
        return day.times[PrayerStore.PRAYERS[prayer]] + day.iqaamahMinutes[prayer] * 60_000L;
    }

    /** Names this one countdown: a prayer on a date, with its adhaan and iqaamah counted separately. */
    String countdownKey() {
        return key(azaanTime, next, iqaamah);
    }

    static String key(long adhaan, int prayer, boolean iqaamah) {
        return Instant.ofEpochMilli(adhaan).atZone(PrayerStore.ZONE).toLocalDate() + "/" + prayer
                + (iqaamah ? "/iqaamah" : "/azaan");
    }

    static PrayerState compute(PrayerStore.Day today, PrayerStore.Day tomorrow, long now) {
        if (today == null) return null;
        PrayerState s = new PrayerState();
        s.hijri = today.hijri;
        s.listDay = today;

        for (int i = 0; i < PrayerStore.PRAYERS.length; i++) {
            long adhaan = today.times[PrayerStore.PRAYERS[i]];
            s.past[i] = adhaan <= now;
            if (adhaan <= now && now < iqaamahTime(today, i)) {
                s.iqaamah = true;
                s.next = i;
                s.azaanTime = adhaan;
                s.nextTime = iqaamahTime(today, i);
            } else if (adhaan > now && s.next < 0) {
                s.next = i;
                s.azaanTime = s.nextTime = adhaan;
            }
        }

        if (s.next < 0) { // After Isha's iqaamah: count down to tomorrow's Fajr.
            s.next = 0;
            if (tomorrow != null) {
                s.listDay = tomorrow;
                s.nextTime = tomorrow.times[PrayerStore.FAJR];
                java.util.Arrays.fill(s.past, false);
            } else {
                s.nextTime = today.times[PrayerStore.FAJR] + 86_400_000L;
                java.util.Arrays.fill(s.past, false);
            }
            s.azaanTime = s.nextTime;
        }

        long[] t = today.times;
        if (now < t[PrayerStore.FAJR]) s.palette = NIGHT;
        else if (now < t[PrayerStore.SUNRISE]) s.palette = DAWN;
        else if (now < t[PrayerStore.ASR]) s.palette = DAY;
        else if (now < t[PrayerStore.MAGHRIB]) s.palette = AFTERNOON;
        else if (now < t[PrayerStore.ISHA]) s.palette = DUSK;
        else s.palette = NIGHT;

        ZonedDateTime midnight = Instant.ofEpochMilli(now).atZone(PrayerStore.ZONE)
                .toLocalDate().plusDays(1).atStartOfDay(PrayerStore.ZONE);
        long boundary = midnight.toInstant().toEpochMilli();
        for (long time : t) boundary = earliestAfter(now, time, boundary);
        for (int i = 0; i < PrayerStore.PRAYERS.length; i++) {
            boundary = earliestAfter(now, iqaamahTime(today, i), boundary);
        }
        if (tomorrow != null) boundary = earliestAfter(now, tomorrow.times[PrayerStore.FAJR], boundary);
        s.nextBoundary = boundary;
        return s;
    }

    private static long earliestAfter(long now, long candidate, long current) {
        return candidate > now && candidate < current ? candidate : current;
    }
}
