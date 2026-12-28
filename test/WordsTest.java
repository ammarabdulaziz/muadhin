package app.muadhin;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Plain Java checks, run by build.sh: the texts the user chose, word for word. */
public final class WordsTest {
    static final Words.Clock CLOCK = millis -> DateTimeFormatter.ofPattern("h:mm a", Locale.US)
            .withZone(PrayerStore.ZONE).format(Instant.ofEpochMilli(millis));

    static long at(String time) {
        return PrayerStateTest.at(PrayerStateTest.DATE, time);
    }

    static void expect(Words got, String main, String small, boolean smallFirst) {
        PrayerStateTest.check(got.main.equals(main) && got.small.equals(small) && got.smallFirst == smallFirst,
                "got \"" + got.main + "\" and \"" + got.small + "\", want \"" + main + "\" and \"" + small + "\"");
    }

    public static void main(String[] args) {
        long adhaan = at("14:32"), iqaamah = at("14:57");
        expect(Words.countdown(2, false, adhaan, adhaan, at("14:04"), CLOCK), "28 min to Asr", "Asr at 2:32 PM", true);
        expect(Words.countdown(2, false, adhaan, adhaan, at("14:04") + 59_999, CLOCK), "28 min to Asr", "Asr at 2:32 PM", true);
        expect(Words.countdown(2, false, adhaan, adhaan, at("13:32"), CLOCK), "1 hr to Asr", "Asr at 2:32 PM", true);
        expect(Words.countdown(2, false, adhaan, adhaan, adhaan - 1, CLOCK), "1 min to Asr", "Asr at 2:32 PM", true);
        expect(Words.countdown(2, true, adhaan, iqaamah, at("14:39"), CLOCK), "18 min to Iqaamah", "Asr iqaamah at 2:57 PM", true);
        expect(Words.of(new Reminder(at("14:02"), 2, Reminder.EARLY_FIRST, adhaan, iqaamah), CLOCK), "30 min to Asr", "Asr at 2:32 PM", true);
        expect(Words.of(new Reminder(adhaan, 2, Reminder.ADHAAN, adhaan, iqaamah), CLOCK), "Asr, 2:32 PM", "25 min to Iqaamah", false);
        expect(Words.of(new Reminder(at("14:47"), 2, Reminder.FIRST, adhaan, iqaamah), CLOCK), "10 min to Iqaamah", "Asr iqaamah at 2:57 PM", true);
        PrayerStateTest.check(Words.duration(65).equals("1 hr 5 min") && Words.snooze(5).equals("Snooze 5 min"), "durations");
        System.out.println("Words: all checks passed");
    }
}
