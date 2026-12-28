package app.muadhin;

import java.time.LocalDate;
import java.time.LocalTime;

/** Plain Java checks, run by build.sh. Times are Doha, 26 December 2026. */
public final class PrayerStateTest {
    static final LocalDate DATE = LocalDate.of(2026, 12, 26);
    static final String[] T = {"04:55", "06:17", "11:34", "14:32", "16:52", "18:22"};

    static PrayerStore.Day day(LocalDate date) {
        PrayerStore.Day d = new PrayerStore.Day(date, "17 Rajab 1448");
        for (int i = 0; i < 6; i++) d.times[i] = at(date, T[i]);
        return d;
    }
    static long at(LocalDate d, String t) {
        return d.atTime(LocalTime.parse(t)).atZone(PrayerStore.ZONE).toInstant().toEpochMilli();
    }
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static void expect(String time, boolean tomorrow, String name, boolean iqaamah, String target) {
        long now = at(DATE, time);
        PrayerState s = PrayerState.compute(day(DATE), tomorrow ? day(DATE.plusDays(1)) : null, now);
        String got = new String[] {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"}[s.next] + " " + s.iqaamah + " "
                + java.time.Instant.ofEpochMilli(s.nextTime).atZone(PrayerStore.ZONE).toLocalDateTime();
        LocalDate day = name.equals("Fajr") && LocalTime.parse(time).getHour() > 12 ? DATE.plusDays(1) : DATE;
        String want = name + " " + iqaamah + " " + day.atTime(LocalTime.parse(target));
        check(got.equals(want), time + ": got " + got + ", want " + want);
    }

    public static void main(String[] args) {
        // Just before, at, during and at the end of every azaan-to-iqaamah window.
        String[][] w = {{"Fajr", "04:55", "05:20", "Dhuhr", "11:34"}, {"Dhuhr", "11:34", "11:54", "Asr", "14:32"},
                {"Asr", "14:32", "14:57", "Maghrib", "16:52"}, {"Maghrib", "16:52", "17:02", "Isha", "18:22"},
                {"Isha", "18:22", "18:42", "Fajr", "04:55"}};
        for (boolean tomorrow : new boolean[] {true, false}) {
            for (String[] p : w) {
                LocalTime azaan = LocalTime.parse(p[1]), iqaamah = LocalTime.parse(p[2]);
                expect(azaan.minusSeconds(1).toString(), tomorrow, p[0], false, p[1]);
                expect(p[1], tomorrow, p[0], true, p[2]);
                expect(iqaamah.minusSeconds(1).toString(), tomorrow, p[0], true, p[2]);
                expect(p[2], tomorrow, p[3], false, p[4]);
            }
        }
        // Every second of the day: target is ahead, and nothing changes before the scheduled redraw.
        PrayerStore.Day a = day(DATE), b = day(DATE.plusDays(1));
        long start = at(DATE, "00:00"), boundary = start;
        PrayerState held = null;
        int redraws = 0;
        for (long now = start; now < start + 86_400_000L; now += 1000) {
            PrayerState s = PrayerState.compute(a, b, now);
            check(s.nextTime > now && s.nextBoundary > now, "target or redraw not ahead at " + now);
            check(s.nextBoundary <= s.nextTime, "redraw later than target at " + now);
            if (now >= boundary) { held = s; boundary = s.nextBoundary; redraws++; }
            check(s.next == held.next && s.iqaamah == held.iqaamah && s.nextTime == held.nextTime
                    && s.palette == held.palette && java.util.Arrays.equals(s.past, held.past)
                    && s.listDay == held.listDay, "display went stale at " + now);
        }
        check(redraws == 12, "expected 12 redraws (midnight, 6 times, 5 iqaamah), got " + redraws);
        // A cleared countdown is hidden by key: one key per azaan or iqaamah, with or without tomorrow's times saved.
        java.util.List<String> keys = new java.util.ArrayList<>();
        for (long now = start; now < start + 86_400_000L; now += 1000) {
            String key = PrayerState.compute(a, b, now).countdownKey();
            check(key.equals(PrayerState.compute(a, null, now).countdownKey()), "key depends on tomorrow at " + now);
            if (keys.isEmpty() || !keys.get(keys.size() - 1).equals(key)) keys.add(key);
        }
        check(keys.equals(java.util.Arrays.asList("2026-12-26/0/azaan", "2026-12-26/0/iqaamah",
                "2026-12-26/1/azaan", "2026-12-26/1/iqaamah", "2026-12-26/2/azaan", "2026-12-26/2/iqaamah",
                "2026-12-26/3/azaan", "2026-12-26/3/iqaamah", "2026-12-26/4/azaan", "2026-12-26/4/iqaamah",
                "2026-12-27/0/azaan")), "keys were " + keys);
        check(PrayerState.compute(b, null, start + 86_400_000L).countdownKey().equals("2026-12-27/0/azaan"),
                "Fajr key changes at midnight");
        check(PrayerState.compute(null, b, start) == null, "no data for today");
        System.out.println("PrayerState: all checks passed, " + redraws + " redraws a day");
    }
}
