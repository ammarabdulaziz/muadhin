package app.muadhin;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Plain Java checks, run by build.sh. Same day in Doha as PrayerStateTest. */
public final class ReminderTest {
    static final LocalDate DATE = PrayerStateTest.DATE;

    static String list(PrayerStore.Day day, Reminder.Plan plan) {
        StringBuilder out = new StringBuilder();
        for (Reminder r : Reminder.of(day, plan)) {
            out.append(Instant.ofEpochMilli(r.at).atZone(PrayerStore.ZONE).toLocalTime()).append(' ')
                    .append(Words.of(r, WordsTest.CLOCK).main).append('\n');
        }
        return out.toString();
    }

    static void expect(String what, String got, String... want) {
        PrayerStateTest.check(got.equals(want.length == 0 ? "" : String.join("\n", want) + "\n"), what + " gave\n" + got);
    }

    static void only(Reminder.Plan plan, int prayer) {
        for (int i = 0; i < plan.on.length; i++) java.util.Arrays.fill(plan.on[i], i == prayer);
    }

    static long at(String time) {
        return PrayerStateTest.at(DATE, time);
    }

    public static void main(String[] args) {
        PrayerStore.Day today = PrayerStateTest.day(DATE), tomorrow = PrayerStateTest.day(DATE.plusDays(1));
        Reminder.Plan plan = new Reminder.Plan();
        only(plan, 2);
        expect("the defaults", list(today, plan), "14:17 15 min to Asr", "14:32 Asr, 2:32 PM", "14:47 10 min to Iqaamah",
                "14:52 5 min to Iqaamah");
        plan = new Reminder.Plan();
        plan.before[Reminder.EARLY_FIRST] = 30;
        plan.before[Reminder.EARLY_SECOND] = 15;
        plan.kept[Reminder.EARLY_SECOND] = true;
        String[] asr = {"14:02 30 min to Asr", "14:17 15 min to Asr", "14:32 Asr, 2:32 PM",
                "14:47 10 min to Iqaamah", "14:52 5 min to Iqaamah"};
        String[] maghrib = {"16:22 30 min to Maghrib", "16:37 15 min to Maghrib", "16:52 Maghrib, 4:52 PM",
                "16:57 5 min to Iqaamah"};
        expect("everything on", list(today, plan),
                "04:25 30 min to Fajr", "04:40 15 min to Fajr", "04:55 Fajr, 4:55 AM", "05:10 10 min to Iqaamah", "05:15 5 min to Iqaamah",
                "11:04 30 min to Dhuhr", "11:19 15 min to Dhuhr", "11:34 Dhuhr, 11:34 AM", "11:44 10 min to Iqaamah", "11:49 5 min to Iqaamah",
                asr[0], asr[1], asr[2], asr[3], asr[4], maghrib[0], maghrib[1], maghrib[2], maghrib[3],
                "17:52 30 min to Isha", "18:07 15 min to Isha", "18:22 Isha, 6:22 PM", "18:32 10 min to Iqaamah", "18:37 5 min to Iqaamah");

        // Every alarm in turn, as the phone sets them, also across midnight and without tomorrow's times.
        List<Reminder> all = Reminder.of(today, plan);
        for (PrayerStore.Day next : new PrayerStore.Day[] {tomorrow, null}) {
            long moment = at("00:00");
            for (Reminder want : all) {
                Reminder got = Reminder.after(moment, plan, today, next);
                PrayerStateTest.check(got.at == want.at && got.kind == want.kind, "wrong reminder after " + moment);
                // Stop and Snooze must be about the same thing as the countdown at that moment.
                PrayerStateTest.check(got.target().equals(PrayerState.compute(today, next, got.at).countdownKey()), "target at " + got.at);
                moment = got.at;
            }
            PrayerStateTest.check(Reminder.after(moment, plan, today, next).at
                    == PrayerStateTest.at(DATE.plusDays(1), "04:25"), "next is not tomorrow's Fajr");
        }
        PrayerStateTest.check(Reminder.after(0, plan, null, null) == null, "no times saved");

        only(plan, 2);
        String before = PrayerState.key(at("14:32"), 2, false), after = PrayerState.key(at("14:32"), 2, true);
        plan.stopped = before;
        expect("stopped before adhaan", list(today, plan), asr[2], asr[3], asr[4]);
        plan.stopped = after;
        expect("stopped before iqaamah", list(today, plan), asr[0], asr[1], asr[2]);
        plan.stopped = null;
        plan.snoozed = before;
        plan.snoozedUntil = at("14:20");
        expect("snoozed past a step", list(today, plan), "14:20 12 min to Asr", asr[2], asr[3], asr[4]);
        plan.snoozedUntil = at("14:17");
        expect("snoozed to the next step", list(today, plan), asr[1], asr[2], asr[3], asr[4]);
        plan.snoozed = after;
        plan.snoozedUntil = at("14:55");
        expect("snoozed past the last", list(today, plan), asr[0], asr[1], asr[2], "14:55 2 min to Iqaamah");
        plan.snoozedUntil = at("14:57");
        expect("never at iqaamah itself", list(today, plan), asr[0], asr[1], asr[2]);
        plan.stopped = after;
        plan.snoozedUntil = at("14:50");
        expect("Stop wins over Snooze", list(today, plan), asr[0], asr[1], asr[2]);
        plan.stopped = plan.snoozed = null;

        PrayerStateTest.check(Reminder.nextFor(before, at("13:32"), plan, today, tomorrow) == at("14:02"), "first snooze");
        PrayerStateTest.check(Reminder.nextFor(before, at("14:17"), plan, today, tomorrow) == 0, "none left before adhaan");
        PrayerStateTest.check(Reminder.nextFor(after, at("14:32"), plan, today, tomorrow) == at("14:47"), "from adhaan");
        PrayerStateTest.check(Reminder.nextFor(after, at("14:52"), plan, today, tomorrow) == 0, "none left before iqaamah");

        plan.kept[Reminder.EARLY_FIRST] = plan.kept[Reminder.SECOND] = false;
        expect("two deleted", list(today, plan), asr[1], asr[2], asr[3]);
        only(plan, 3);
        plan.kept[Reminder.EARLY_FIRST] = true;
        expect("short gap with only the first kept", list(today, plan), maghrib[0], maghrib[1], maghrib[2]);
        plan.kept[Reminder.SECOND] = true;
        plan.before[Reminder.FIRST] = 21;
        plan.before[Reminder.SECOND] = 1;
        plan.before[Reminder.EARLY_FIRST] = 60;
        expect("other minutes", list(today, plan), "15:52 1 hr to Maghrib", maghrib[1], maghrib[2], "17:01 1 min to Iqaamah");
        only(plan, 4);
        today.iqaamahMinutes = new int[] {25, 20, 25, 45, 20};
        expect("not during the prayer before", list(today, plan), "18:07 15 min to Isha", "18:22 Isha, 6:22 PM", "18:41 1 min to Iqaamah");
        plan.enabled = false;
        expect("switched off", list(today, plan));

        for (long seconds = 5; seconds <= 120; seconds += 5) {
            long total = 0;
            long[] wave = AlertService.waveform(seconds * 1000);
            for (long step : wave) total += step;
            PrayerStateTest.check(total == seconds * 1000 && wave[0] == 0 && wave[1] == 500, "vibration for " + seconds);
        }
        System.out.println("Reminder: all checks passed");
    }
}
