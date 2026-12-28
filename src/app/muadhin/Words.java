package app.muadhin;

/** What the notifications and the full-screen reminder say. Plain Java, so build.sh can test it. */
final class Words {
    /** The bigger line. */
    final String main;
    final String small;
    /** Whether the small line comes above the bigger one in a notification. */
    final boolean smallFirst;

    private Words(String main, String small, boolean smallFirst) {
        this.main = main;
        this.small = small;
        this.smallFirst = smallFirst;
    }

    interface Clock {
        String time(long millis);
    }

    /** Whole minutes until then, counted like the clock on the phone: 2:04 to 2:32 is 28 all through 2:04. */
    static int minutes(long millis) {
        return (int) Math.max(0, (millis + 59_999) / 60_000);
    }

    /** For example "1 hr 5 min". */
    static String duration(int minutes) {
        if (minutes < 60) return minutes + " min";
        return minutes / 60 + " hr" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + " min");
    }

    /** The countdown. */
    static Words countdown(int prayer, boolean iqaamah, long adhaanTime, long until, long now, Clock clock) {
        String name = Updater.NAMES[prayer];
        String left = duration(Math.max(1, minutes(until - now)));
        return iqaamah ? new Words(left + " to Iqaamah", name + " iqaamah at " + clock.time(until), true)
                : new Words(left + " to " + name, name + " at " + clock.time(adhaanTime), true);
    }

    static Words of(Reminder r, Clock clock) {
        if (r.kind != Reminder.ADHAAN) {
            return countdown(r.prayer, !r.isEarly(), r.adhaan, r.until(), r.until() - r.minutesLeft() * 60_000L, clock);
        }
        return new Words(Updater.NAMES[r.prayer] + ", " + clock.time(r.adhaan),
                duration(r.minutesLeft()) + " to Iqaamah", false);
    }

    static String snooze(int minutes) {
        return "Snooze " + duration(minutes);
    }
}
