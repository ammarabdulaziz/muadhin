package app.muadhin;

import java.util.ArrayList;
import java.util.List;

/** One full-screen reminder: when it comes, and for which prayer. Plain Java, so build.sh can test it. */
final class Reminder {
    static final int ADHAAN = 0;
    /** The two before iqaamah. */
    static final int FIRST = 1;
    static final int SECOND = 2;
    /** The two before adhaan. */
    static final int EARLY_FIRST = 3;
    static final int EARLY_SECOND = 4;
    static final int KINDS = 5;
    /** With this many minutes or fewer from adhaan to iqaamah, only the last reminder before iqaamah comes. */
    static final int SHORT_GAP = 15;

    /** What the user chose in Settings, and what they pressed on the last reminder. */
    static final class Plan {
        boolean enabled = true;
        /** By prayer (same order as PrayerStore.PRAYERS), then kind. */
        final boolean[][] on = new boolean[PrayerStore.PRAYERS.length][KINDS];
        /** Minutes before iqaamah or adhaan, by kind. Unused for ADHAAN. */
        final int[] before = {0, 10, 5, 15, 5};
        /** False for one that is deleted in Settings, by kind. The countdown and one snooze are enough before adhaan. */
        final boolean[] kept = {true, true, true, true, false};
        /** The adhaan or iqaamah whose reminders were stopped. See Reminder.target. */
        String stopped;
        /** The adhaan or iqaamah whose reminders wait until snoozedUntil. */
        String snoozed;
        long snoozedUntil;

        Plan() {
            for (boolean[] prayer : on) java.util.Arrays.fill(prayer, true);
        }
    }

    final long at;
    /** Index into PrayerStore.PRAYERS. */
    final int prayer;
    final int kind;
    final long adhaan;
    final long iqaamah;

    Reminder(long at, int prayer, int kind, long adhaan, long iqaamah) {
        this.at = at;
        this.prayer = prayer;
        this.kind = kind;
        this.adhaan = adhaan;
        this.iqaamah = iqaamah;
    }

    boolean isEarly() {
        return kind == EARLY_FIRST || kind == EARLY_SECOND;
    }

    /** The moment it counts down to: the adhaan before it, the iqaamah from then on. */
    long until() {
        return isEarly() ? adhaan : iqaamah;
    }

    int minutesLeft() {
        return Math.round((until() - at) / 60_000f);
    }

    /** Names what Stop and Snooze are about, the same as PrayerState.countdownKey at that moment. */
    String target() {
        return PrayerState.key(adhaan, prayer, !isEarly());
    }

    /**
     * A day's reminders in order. Two at the same moment become one, and one that would come before the
     * adhaan it follows, or during the prayer before, is left out.
     */
    static List<Reminder> of(PrayerStore.Day day, Plan plan) {
        List<Reminder> all = new ArrayList<>();
        if (day == null || !plan.enabled) return all;
        long previous = 0;
        for (int prayer = 0; prayer < PrayerStore.PRAYERS.length; prayer++) {
            long adhaan = day.times[PrayerStore.PRAYERS[prayer]];
            long iqaamah = PrayerState.iqaamahTime(day, prayer);
            boolean isShort = iqaamah - adhaan <= SHORT_GAP * 60_000L;
            boolean[] use = plan.on[prayer].clone();
            for (int kind = 0; kind < KINDS; kind++) use[kind] &= plan.kept[kind];
            if (isShort && use[FIRST] && use[SECOND]) {
                use[plan.before[FIRST] > plan.before[SECOND] ? FIRST : SECOND] = false;
            }
            for (int kind = 0; kind < KINDS; kind++) {
                boolean early = kind == EARLY_FIRST || kind == EARLY_SECOND;
                long at = (early || kind == ADHAAN ? adhaan : iqaamah) - plan.before[kind] * 60_000L;
                Reminder r = new Reminder(at, prayer, kind, adhaan, iqaamah);
                if (!use[kind] || at < (early ? previous : adhaan)) continue;
                if (kind != ADHAAN && r.target().equals(plan.stopped)) continue;
                if (kind != ADHAAN && r.target().equals(plan.snoozed) && at < plan.snoozedUntil) continue;
                add(all, r);
            }
            for (int kind : new int[] {EARLY_SECOND, SECOND}) { // The one Snooze asked for.
                Reminder r = new Reminder(plan.snoozedUntil, prayer, kind, adhaan, iqaamah);
                if (r.target().equals(plan.snoozed) && !r.target().equals(plan.stopped) && r.at < r.until()) add(all, r);
            }
            previous = iqaamah;
        }
        all.sort((a, b) -> Long.compare(a.at, b.at));
        return all;
    }

    private static void add(List<Reminder> all, Reminder r) {
        for (Reminder other : all) if (other.at == r.at) return;
        all.add(r);
    }

    /** The first reminder later than the given moment, or null. */
    static Reminder after(long moment, Plan plan, PrayerStore.Day today, PrayerStore.Day tomorrow) {
        for (Reminder r : of(today, plan)) if (r.at > moment) return r;
        // Without tomorrow's times yet, today's are at most a minute or two off.
        PrayerStore.Day next = tomorrow == null && today != null ? today.nextDay() : tomorrow;
        for (Reminder r : of(next, plan)) if (r.at > moment) return r;
        return null;
    }

    /** When reminders for this adhaan or iqaamah come next if snoozed at the given moment, or 0 if they don't. */
    static long nextFor(String target, long moment, Plan plan, PrayerStore.Day today, PrayerStore.Day tomorrow) {
        Reminder r = after(moment, plan, today, tomorrow);
        return r != null && r.kind != ADHAAN && r.target().equals(target) ? r.at : 0;
    }
}
