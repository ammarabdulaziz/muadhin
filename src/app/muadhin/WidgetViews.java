package app.muadhin;

import android.app.PendingIntent;
import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.RemoteViews;

/**
 * Draws one widget. There are ten layouts, and each has a form for small, wide and large widgets, put together
 * from the parts in res/layout/w_*.xml. The text grows and shrinks with the widget.
 */
final class WidgetViews {
    static final int BAR = 0;
    static final int SIDES = 1;
    static final int TOP = 2;
    static final int BIG = 3;
    static final int TABLE = 4;
    static final int CARD = 5;
    static final int TIMELINE = 6;
    static final int OPEN = 7;
    static final int LEFT = 8;
    static final int PAIR = 9;

    /** Name and description of each, in the order above. The number is saved, so only add at the end. */
    static final String[][] LAYOUTS = {
            {"Day bar", "A bar that fills up from Fajr to Isha"},
            {"Two sides", "The next prayer on one side, the list on the other"},
            {"Countdown on top", "The time left first, then the list"},
            {"Big countdown", "The time left in large text"},
            {"Timetable", "Adhaan and iqaamah times of every prayer"},
            {"Next prayer card", "The next prayer in a card, the others in tiles"},
            {"Timeline", "The day as a line, with a dot for each prayer"},
            {"Opening row", "A list in which the next prayer opens up"},
            {"What's left", "Prayers that have passed disappear"},
            {"Adhaan and iqaamah", "A countdown to each, side by side"},
    };

    private static final int SMALL = 0;
    private static final int WIDE = 1;
    private static final int LARGE = 2;
    private static final int COUNT = PrayerStore.PRAYERS.length;
    /** Bigger text settings on the phone make the widget's text at most this much bigger, so that it still fits. */
    private static final float MAX_FONT_SCALE = 1.1f;

    private final Context context;
    private final PrayerState state;
    private final long now;
    private final int form;
    private final float width;
    private final float height;
    /** How much bigger or smaller everything is than in the design. */
    private final float scale;
    /** The same for text, which also follows the text size set on the phone. */
    private final float textScale;
    private final int primary;
    private final int secondary;
    private final int tertiary;
    private final Paint paint = new Paint();
    private final RemoteViews page;

    // The words.
    private final String name;
    private final String line;
    private final String left;
    private final String until;
    private final String target;
    private final String adhaan;
    private final String iqaamah;
    private final String both;

    /** Width and height in dp. Without a state it says that it is loading. */
    static RemoteViews build(Context context, PrayerState state, long now, int layout, int background,
            PendingIntent onClick, float width, float height) {
        WidgetViews widget = new WidgetViews(context, state, now, width, height);
        widget.page.setInt(android.R.id.background, "setBackgroundResource", background);
        if (onClick != null) widget.page.setOnClickPendingIntent(android.R.id.background, onClick);
        widget.fill(layout);
        return widget.page;
    }

    private WidgetViews(Context context, PrayerState state, long now, float width, float height) {
        this.context = context;
        this.state = state;
        this.now = now;
        this.width = width;
        this.height = height;
        form = width < 230 ? SMALL : height < 255 ? WIDE : LARGE;
        scale = form == LARGE ? clamp(Math.min(width / 390, height / 340), .6f, 1)
                : form == WIDE ? clamp(Math.min(width / 310, height / 150), .7f, 1.3f)
                : clamp(Math.min(width / 150, height / 150), .7f, 1.3f);
        float fontScale = Math.min(MAX_FONT_SCALE, context.getResources().getConfiguration().fontScale);
        textScale = fontScale <= 1 ? scale * fontScale
                : Math.max(scale, Math.min(scale * fontScale, height / (form == LARGE ? 320 : 150)));
        primary = context.getColor(R.color.w_primary);
        secondary = context.getColor(R.color.w_secondary);
        tertiary = context.getColor(R.color.w_tertiary);
        page = part(R.layout.w_page);

        if (state == null) {
            name = line = left = until = target = adhaan = iqaamah = both = "";
            return;
        }
        boolean tomorrow = state.listDay.date.isAfter(PrayerState.today());
        name = Updater.NAMES[state.next];
        target = state.iqaamah ? "Iqaamah" : "Adhaan";
        until = in(state.nextTime);
        left = target + " in " + until;
        line = name + (state.iqaamah ? " iqaamah" : tomorrow ? " tomorrow" : "") + " at " + clock(state.nextTime);
        adhaan = clock(state.azaanTime);
        iqaamah = clock(iqaamahTime());
        both = (tomorrow ? "Tomorrow " : "") + adhaan + ", iqaamah " + iqaamah;
    }

    private void fill(int layout) {
        int side = dp((form == LARGE ? 14 : 10) * Math.min(scale, 1.1f));
        int end = dp((form == LARGE ? 16 : 13) * Math.min(scale, 1.1f));
        page.setViewPadding(android.R.id.background, side, end, side, end);
        page.removeAllViews(android.R.id.background);
        if (state == null) {
            add(form == SMALL ? place(Gravity.START) : header());
            add(space());
            add(hero(Gravity.START, new Text("Loading", 26, true), new Text("Waiting for internet", 14, false)));
            return;
        }
        switch (layout) {
            case SIDES: sides(); break;
            case TOP: top(); break;
            case BIG: big(); break;
            case TABLE: table(); break;
            case CARD: card(); break;
            case TIMELINE: timeline(); break;
            case OPEN: open(); break;
            case LEFT: left(); break;
            case PAIR: pair(); break;
            default: bar(); break;
        }
    }

    // ---- The layouts ----

    private void bar() {
        if (form == LARGE) {
            add(header());
            add(space());
            add(hero(Gravity.START, strong(name, 38), strong(left, 22), faint(both, 16)));
            add(space());
            add(strip(BAR, 14, 15.5f));
        } else if (form == WIDE) {
            add(topWithPlace(strong(name, 24), strong(left, 17), faint(height < 135 ? "" : both, 12)));
            add(space());
            add(strip(BAR, 11.5f, 12.5f));
        } else {
            add(place(Gravity.START));
            add(space());
            add(hero(Gravity.START, strong(name, 23), strong(left, 16), faint(clock(state.nextTime), 13)));
            add(gap(6));
            add(strip(BAR, 0, 0));
        }
    }

    private void sides() {
        Text label = faint(state.iqaamah ? "Iqaamah" : isTomorrow() ? "Adhaan tomorrow" : "Next adhaan",
                form == LARGE ? 14 : 11);
        String time = clock(state.nextTime);
        if (form == SMALL) {
            add(place(Gravity.START));
            add(space());
            add(hero(Gravity.START, label, strong(name, 23), plain(time, 14), strong(left, 16)));
            return;
        }
        RemoteViews split = part(R.layout.w_split);
        split.addView(R.id.left, place(Gravity.START));
        split.addView(R.id.left, space());
        split.addView(R.id.left, form == LARGE
                ? hero(Gravity.START, width / 2 - 30, label, strong(name, 34), plain(time, 18), strong(left, 19))
                : hero(Gravity.START, width / 2 - 30, label, strong(name, 24), plain(time, 14), strong(left, 16)));
        split.addView(R.id.right, list(form == LARGE ? 18 : 13.5f, true, false));
        add(split);
    }

    private void top() {
        if (form == LARGE) {
            add(header());
            add(gap(8));
            add(hero(Gravity.START, faint(line, 17), strong(left, 28)));
            add(list(18, true, false));
        } else if (form == WIDE) {
            add(topWithPlace(faint(line, 13), strong(left, 22)));
            add(space());
            add(strip(TOP, 11.5f, 12.5f));
        } else {
            add(place(Gravity.START));
            add(space());
            add(hero(Gravity.START, faint(line, 13), strong(target + " in", 17), strong(until, 23)));
        }
    }

    private void big() {
        boolean brief = until.length() <= 6; // "28 min", and not "1 hr 24 min".
        Text to = faint(state.iqaamah ? "to iqaamah" : "to adhaan", form == LARGE ? 17 : 13);
        if (form == LARGE) {
            add(header());
            add(space());
            add(hero(Gravity.CENTER_HORIZONTAL, plain(line, 18), strong(until, brief ? 54 : 46), to));
            add(space());
            add(strip(BIG, 15, 17));
        } else if (form == WIDE) {
            add(header());
            add(space());
            add(hero(Gravity.CENTER_HORIZONTAL, plain(line, 13), strong(left, 24)));
            add(space());
            add(strip(BIG, 11, 12));
        } else {
            add(space());
            add(hero(Gravity.CENTER_HORIZONTAL, plain(line, 14), strong(until, 32), to));
            add(space());
        }
    }

    private void table() {
        if (form == SMALL) {
            add(hero(Gravity.START, strong(name, 23), strong(left, 16)));
            add(space());
            for (int i = 0; i < 2; i++) {
                boolean iq = i == 1;
                RemoteViews row = part(R.layout.w_row_head);
                row.setViewPadding(R.id.box, dp(6), dp(5 * scale), dp(6), 0);
                float room = (width - 34) / 2;
                text(row, R.id.name, plain(iq ? "Iqaamah" : "Adhaan", 14), iq == state.iqaamah ? primary : secondary, room);
                text(row, R.id.time, strong(iq ? iqaamah : adhaan, 14), iq == state.iqaamah ? primary : secondary, room);
                row.setViewVisibility(R.id.iqaamah_cell, View.GONE);
                add(row);
            }
            return;
        }
        add(header());
        add(gap(form == LARGE ? 8 : 4));
        RemoteViews top = part(R.layout.w_top);
        top.setBoolean(R.id.box, "setBaselineAligned", true);
        float room = width - 50;
        float nameSize = form == LARGE ? 28 : 22;
        top.addView(R.id.left, hero(Gravity.START, room * .4f, strong(name, nameSize)));
        top.addView(R.id.right, hero(Gravity.END, room * .6f, strong(left, form == LARGE ? 20 : 16)));
        add(top);
        if (form == LARGE) {
            add(gap(6));
            RemoteViews head = part(R.layout.w_row_head);
            text(head, R.id.name, plain(isTomorrow() ? "Tomorrow" : " ", 13), secondary, room / 3);
            text(head, R.id.time, plain("Adhaan", 13), secondary, room / 3);
            text(head, R.id.iqaamah, plain("Iqaamah", 13), secondary, room / 3);
            add(head);
            add(list(18, true, true));
        } else {
            add(space());
            add(strip(TABLE, 11.5f, 12));
        }
    }

    private void card() {
        if (form == LARGE) {
            add(header());
            RemoteViews card = part(R.layout.w_card);
            card.addView(R.id.left, hero(Gravity.START, width * .58f, strong(name, 32), strong(left, 20)));
            card.addView(R.id.right, hero(Gravity.END, width * .28f, plain("Adhaan", 14), strong(adhaan, 18),
                    plain("Iqaamah", 14), strong(iqaamah, 18)));
            add(card);
            tiles(false, 17);
        } else if (form == WIDE) {
            RemoteViews split = part(R.layout.w_split);
            RemoteViews fill = part(R.layout.w_fill);
            fill.addView(R.id.box, hero(Gravity.START, width / 2 - 44, strong(name, 24), strong(left, 16)));
            fill.addView(R.id.box, space());
            fill.addView(R.id.box, hero(Gravity.START, width / 2 - 44, plain("Adhaan " + adhaan, 13),
                    plain("Iqaamah " + iqaamah, 13)));
            split.addView(R.id.left, fill);
            RemoteViews rest = null;
            int count = 0;
            for (int i = 0; i < COUNT; i++) {
                if (i == state.next) continue;
                if (count++ % 2 == 0) rest = part(R.layout.w_pair_close);
                rest.addView(R.id.box, block(plain(Updater.NAMES[i], 12), strong(listTime(i), 13), null,
                        color(i), R.drawable.tile, (width - 28) / 4 - 27));
                if (count % 2 == 0) split.addView(R.id.right, rest);
            }
            add(split);
        } else {
            RemoteViews fill = part(R.layout.w_fill);
            fill.addView(R.id.box, hero(Gravity.START, width - 48, strong(name, 23), strong(left, 16)));
            fill.addView(R.id.box, space());
            fill.addView(R.id.box, hero(Gravity.START, width - 48, plain("Adhaan " + adhaan, 13),
                    plain("Iqaamah " + iqaamah, 13)));
            add(fill);
        }
    }

    private void timeline() {
        String other = state.iqaamah ? "Adhaan was at " + adhaan : "Iqaamah at " + iqaamah;
        if (form == WIDE) {
            add(topWithPlace(strong(name, 24), strong(left, 17)));
            add(space());
            add(strip(TIMELINE, 11.5f, 12.5f));
            return;
        }
        RemoteViews side = part(form == LARGE ? R.layout.w_split : R.layout.w_side);
        for (int i = 0; i < COUNT; i++) {
            RemoteViews stage = part(R.layout.w_stage);
            dot(stage, i);
            boolean next = i == state.next;
            stage.setViewVisibility(R.id.words, form == LARGE ? View.VISIBLE : View.GONE);
            text(stage, R.id.name, plain(Updater.NAMES[i], next ? 18 : 15), color(i), width / 2 - 50);
            text(stage, R.id.time, strong(listTime(i), next ? 20 : 17), color(i), width / 2 - 50);
            side.addView(R.id.left, stage);
        }
        if (form == LARGE) {
            side.addView(R.id.right, place(Gravity.END));
            side.addView(R.id.right, space());
            side.addView(R.id.right, hero(Gravity.END, width / 2 - 34, strong(name, 36), strong(target + " in", 22),
                    strong(until, 22), faint(other, 15)));
        } else {
            side.addView(R.id.right, space());
            side.addView(R.id.right, hero(Gravity.END, width - 56, strong(name, 23), strong(target + " in", 16),
                    strong(until, 16), faint(clock(state.nextTime), 13)));
        }
        add(side);
    }

    private void open() {
        if (form == LARGE) add(header());
        RemoteViews list = part(R.layout.w_list);
        float size = form == LARGE ? 18 : 13;
        // A low widget has room for three: the next prayer and the ones around it.
        boolean few = form == SMALL || form == WIDE && height < 150 * Math.max(1, textScale);
        int first = Math.max(0, Math.min(COUNT - 3, state.next - 1));
        for (int i = 0; i < COUNT; i++) {
            if (few && (i < first || i > first + 2)) continue;
            if (i != state.next) {
                list.addView(R.id.box, row(i, size, false, false));
                continue;
            }
            RemoteViews open = part(R.layout.w_open);
            float room = width - 56;
            float big = form == LARGE ? 26 : form == WIDE ? 18 : 16;
            float small = form == LARGE ? 18 : form == WIDE ? 14.5f : 14;
            text(open, R.id.name, strong(name, big), primary, room * .48f);
            text(open, R.id.time, strong(adhaan, big), primary, room * .48f);
            text(open, R.id.left, strong(left, small), primary, form == SMALL ? room : room * .58f);
            text(open, R.id.iqaamah, plain(form == SMALL ? "" : "Iqaamah " + iqaamah, small * .8f), primary,
                    room * .4f);
            list.addView(R.id.box, open);
        }
        add(list);
    }

    private void left() {
        boolean last = state.next == COUNT - 1;
        if (form == LARGE) {
            add(header());
            add(space());
            add(hero(Gravity.START, plain(line, 18), strong(left, 32)));
            if (last) {
                add(gap(4));
                add(hero(Gravity.START, faint(state.iqaamah ? "The last prayer today" : "Iqaamah at " + iqaamah, 17)));
            }
            add(space());
            if (!last) {
                add(hero(Gravity.START, faint(isTomorrow() ? "Later tomorrow" : "Later today", 15)));
                tiles(true, 17);
            }
        } else if (form == WIDE) {
            add(topWithPlace(plain(line, 13), strong(left, 22)));
            if (last) {
                add(space());
                add(hero(Gravity.START, faint(state.iqaamah ? "The last prayer today" : "Iqaamah at " + iqaamah, 14)));
                return;
            }
            RemoteViews pair = part(R.layout.w_pair);
            float each = (width - 20) / (COUNT - 1 - state.next) - 8;
            int inside = each < 90 ? 6 : 12;
            for (int i = state.next + 1; i < COUNT; i++) {
                RemoteViews block = block(plain(Updater.NAMES[i], 12), strong(listTime(i), 13), null, primary,
                        R.drawable.tile, each - 2 * inside - 1);
                block.setViewPadding(R.id.box, dp(inside), dp(3), dp(inside), dp(4));
                pair.addView(R.id.box, block);
            }
            add(pair);
        } else {
            add(hero(Gravity.START, plain(line, 13), strong(target + " in", 17), strong(until, 23)));
            add(space());
            if (!last) {
                int then = state.next + 1;
                add(hero(Gravity.START, faint("Then " + Updater.NAMES[then], 12), plain(listTime(then), 13)));
            }
        }
    }

    private void pair() {
        if (form == LARGE) add(header());
        String since = Words.duration(Math.max(1, (int) ((now - state.azaanTime) / 60_000))) + " ago";
        Text first = strong(state.iqaamah ? since : "in " + until, form == LARGE ? 24 : form == WIDE ? 18 : 16);
        Text second = strong("in " + in(iqaamahTime()), form == LARGE ? 24 : form == WIDE ? 18 : 16);
        float small = form == LARGE ? 15 : 12;
        // A small widget says the name once, above the tiles, and the time next to the title. A tiny one has no room.
        boolean heading = form == SMALL && height >= 130;
        String which = heading ? "" : name + " ";
        RemoteViews one = null;
        RemoteViews two = null;
        for (int i = 0; i < 2; i++) {
            boolean iq = i == 1;
            String title = iq ? which + (which.isEmpty() ? "Iqaamah" : "iqaamah")
                    : which + (which.isEmpty() ? "Adhaan" : "adhaan");
            String time = iq ? iqaamah : adhaan;
            RemoteViews block = block(plain(heading ? title + " " + time : title, small), iq ? second : first,
                    form == SMALL ? null : plain(time, small), primary,
                    iq == state.iqaamah ? R.drawable.pill : R.drawable.tile,
                    form == SMALL ? width - 50 : width / 2 - 44);
            if (iq) two = block;
            else one = block;
        }
        if (form == SMALL) {
            if (heading) add(hero(Gravity.START, strong(name, 18)));
            for (RemoteViews block : new RemoteViews[] {one, two}) {
                RemoteViews row = part(R.layout.w_pair_close);
                row.addView(R.id.box, block);
                add(row);
            }
            return;
        }
        RemoteViews row = part(form == LARGE ? R.layout.w_pair : R.layout.w_pair_close);
        row.addView(R.id.box, one);
        row.addView(R.id.box, two);
        add(row);
        if (form == LARGE) {
            RemoteViews list = part(R.layout.w_list_tall);
            for (int i = 0; i < COUNT; i++) list.addView(R.id.box, row(i, 17, false, false));
            add(list);
        } else {
            add(gap(4));
            add(strip(PAIR, 11.5f, 12.5f));
        }
    }

    // ---- Parts ----

    /** Text with its size in the design. */
    private static final class Text {
        final String text;
        final float size;
        final boolean strong;
        boolean faint;

        Text(String text, float size, boolean strong) {
            this.text = text;
            this.size = size;
            this.strong = strong;
        }
    }

    private static Text strong(String text, float size) {
        return new Text(text, size, true);
    }

    private static Text plain(String text, float size) {
        return new Text(text, size, false);
    }

    private static Text faint(String text, float size) {
        Text t = new Text(text, size, false);
        t.faint = true;
        return t;
    }

    private RemoteViews part(int layout) {
        return new RemoteViews(context.getPackageName(), layout);
    }

    private void add(RemoteViews part) {
        page.addView(android.R.id.background, part);
    }

    private RemoteViews space() {
        return part(R.layout.w_space);
    }

    /** A fixed distance. */
    private RemoteViews gap(float size) {
        RemoteViews gap = part(R.layout.w_gap);
        gap.setViewPadding(R.id.box, 0, dp(size * scale), 0, 0);
        return gap;
    }

    private RemoteViews header() {
        RemoteViews header = part(R.layout.w_header);
        float size = form == LARGE ? 16 : 12.5f;
        text(header, R.id.city, strong(context.getString(R.string.location_name), size), primary, width * .4f);
        text(header, R.id.hijri, plain(hijri(), size * .88f), secondary, width * .5f);
        return header;
    }

    private RemoteViews place(int gravity) {
        return place(gravity, form == SMALL ? width - 44 : width * .42f);
    }

    private RemoteViews place(int gravity, float room) {
        RemoteViews place = part(R.layout.w_place);
        place.setInt(R.id.box, "setGravity", gravity);
        float size = form == LARGE ? 16 : 13;
        text(place, R.id.city, strong(context.getString(R.string.location_name), size), primary, room);
        text(place, R.id.hijri, plain(hijri(), size * .86f), secondary, room);
        return place;
    }

    private String hijri() {
        return state == null ? "" : state.hijri;
    }

    private RemoteViews hero(int gravity, Text... lines) {
        return hero(gravity, width - 44, lines);
    }

    private RemoteViews hero(int gravity, float room, Text... lines) {
        RemoteViews hero = part(R.layout.w_hero);
        hero.setInt(R.id.box, "setGravity", gravity);
        int[] ids = {R.id.line_0, R.id.line_1, R.id.line_2, R.id.line_3};
        for (int i = 0; i < ids.length; i++) {
            if (i < lines.length) text(hero, ids[i], lines[i], lines[i].faint ? secondary : primary, room);
            else hero.setViewVisibility(ids[i], View.GONE);
        }
        return hero;
    }

    /** The next prayer with the city and Hijri date across from it. */
    private RemoteViews topWithPlace(Text... lines) {
        RemoteViews top = part(R.layout.w_top);
        float across = Math.min(width * .38f, wide(plain(hijri(), 0)) * 13 * .86f * textScale);
        top.addView(R.id.left, hero(Gravity.START, width - across - 52, lines));
        top.addView(R.id.right, place(Gravity.END, width * .38f));
        return top;
    }

    private RemoteViews list(float size, boolean pill, boolean withIqaamah) {
        RemoteViews list = part(R.layout.w_list);
        for (int i = 0; i < COUNT; i++) list.addView(R.id.box, row(i, size, pill, withIqaamah));
        return list;
    }

    private RemoteViews row(int i, float size, boolean pill, boolean withIqaamah) {
        boolean next = i == state.next;
        RemoteViews row = part(R.layout.w_row);
        if (next && pill) row.setInt(R.id.box, "setBackgroundResource", R.drawable.pill);
        float room = (form == SMALL ? width - 40 : width - 50) / (withIqaamah ? 3 : 2);
        if (form != SMALL && !withIqaamah) room = width / 4 - 19;
        text(row, R.id.name, new Text(Updater.NAMES[i], size, next), color(i), room);
        text(row, R.id.time, new Text(listTime(i), size, next), color(i), room);
        row.setViewVisibility(R.id.iqaamah_cell, withIqaamah ? View.VISIBLE : View.GONE);
        text(row, R.id.iqaamah, new Text(withIqaamah ? clock(PrayerState.iqaamahTime(state.listDay, i)) : "",
                size, next), color(i), room);
        return row;
    }

    /** The five prayers next to each other, with whatever this layout puts around them. */
    private RemoteViews strip(int layout, float nameSize, float timeSize) {
        RemoteViews strip = part(R.layout.w_strip);
        float room = (width - 28) / COUNT - 3;
        for (int i = 0; i < COUNT; i++) {
            boolean next = i == state.next;
            RemoteViews column = part(R.layout.w_column);
            if (layout == BAR) {
                column.setViewVisibility(R.id.bar, View.VISIBLE);
                column.setInt(R.id.bar, "setBackgroundResource", next ? R.drawable.bar_next
                        : state.past[i] ? R.drawable.bar_past : R.drawable.bar_later);
            } else if (layout == TIMELINE) {
                column.setViewVisibility(R.id.track, View.VISIBLE);
                dot(column, i);
            } else if (next) {
                column.setInt(R.id.box, "setBackgroundResource", R.drawable.pill);
            }
            text(column, R.id.name, plain(nameSize == 0 ? "" : Updater.NAMES[i], nameSize), color(i), room);
            text(column, R.id.time, strong(timeSize == 0 ? "" : listTime(i), timeSize), color(i), room);
            text(column, R.id.iqaamah, plain(layout == TABLE
                    ? clock(PrayerState.iqaamahTime(state.listDay, i)) : "", timeSize), color(i), room);
            strip.addView(R.id.box, column);
        }
        return strip;
    }

    /** The other prayers, two in a row. */
    private void tiles(boolean onlyLater, float size) {
        RemoteViews pair = null;
        int count = 0;
        for (int i = 0; i < COUNT; i++) {
            if (i == state.next || onlyLater && i < state.next) continue;
            if (count++ % 2 == 0) {
                if (pair != null) add(pair);
                pair = part(R.layout.w_pair);
            }
            RemoteViews tile = part(R.layout.w_tile);
            text(tile, R.id.name, plain(Updater.NAMES[i], size), color(i), width / 4 - 26);
            text(tile, R.id.time, strong(listTime(i), size), color(i), width / 4 - 20);
            pair.addView(R.id.box, tile);
        }
        if (pair != null) add(pair);
    }

    private RemoteViews block(Text title, Text main, Text end, int color, int background, float room) {
        RemoteViews block = part(R.layout.w_block);
        block.setInt(R.id.box, "setBackgroundResource", background);
        text(block, R.id.name, title, color, room);
        text(block, R.id.time, main, color, room);
        text(block, R.id.iqaamah, end == null ? plain("", 0) : end, color, room);
        return block;
    }

    private void dot(RemoteViews views, int i) {
        views.setImageViewResource(R.id.dot, i == state.next ? R.drawable.dot_next
                : state.past[i] ? R.drawable.dot_past : R.drawable.dot_later);
        views.setViewVisibility(R.id.above, i == 0 ? View.INVISIBLE : View.VISIBLE);
        views.setViewVisibility(R.id.below, i == COUNT - 1 ? View.INVISIBLE : View.VISIBLE);
    }

    // ---- Words and sizes ----

    private int color(int prayer) {
        return state.past[prayer] && prayer != state.next ? tertiary : primary;
    }

    private boolean isTomorrow() {
        return state.listDay.date.isAfter(PrayerState.today());
    }

    private long iqaamahTime() {
        return state.azaanTime + state.listDay.iqaamahMinutes[state.next] * 60_000L;
    }

    private String in(long until) {
        return Words.duration(Math.max(1, Words.minutes(until - now)));
    }

    private String clock(long millis) {
        return Updater.formatTime(context, millis);
    }

    private String listTime(int i) {
        return clock(state.listDay.times[PrayerStore.PRAYERS[i]]);
    }

    /** Writes the text as big as in the design, or smaller if it would not fit in the room (dp). Hides it if empty. */
    private void text(RemoteViews views, int id, Text text, int color, float room) {
        if (text.text.isEmpty()) {
            views.setViewVisibility(id, View.GONE);
            return;
        }
        views.setViewVisibility(id, View.VISIBLE);
        CharSequence words = text.text;
        if (text.strong) {
            SpannableString span = new SpannableString(text.text);
            span.setSpan(new TypefaceSpan("sans-serif-medium"), 0, span.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
            words = span;
        }
        views.setTextViewText(id, words);
        views.setTextColor(id, color);

        views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP,
                Math.min(text.size * textScale, room / wide(text)));
    }

    /** How wide the text is at size 1, and a little more, as phones measure and draw their own fonts differently. */
    private float wide(Text text) {
        paint.setTypeface(Typeface.create(text.strong ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        paint.setFontFeatureSettings("tnum");
        paint.setTextSize(100);
        return paint.measureText(text.text) / 100 * 1.04f;
    }

    private int dp(float value) {
        return Ui.dp(context, value);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
