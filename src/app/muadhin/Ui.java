package app.muadhin;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** The look shared with Awwab: black to indigo, violet and yellow, Sora for headings and Figtree for text. */
final class Ui {
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    // Text styles.
    static final int TIME = 0;
    static final int TITLE = 1;
    static final int HEAD = 2;
    static final int NUMBER = 3;
    static final int BODY = 4;
    static final int STRONG = 5;
    static final int SMALL = 6;
    private static final int[] SIZE = {84, 26, 18, 18, 16, 16, 14};
    private static final int[] LINE = {88, 33, 24, 24, 23, 23, 20};
    private static final int[] WEIGHT = {300, 600, 600, 400, 400, 600, 400};

    private Ui() {}

    static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }

    // ---- Text ----

    static <V extends TextView> V style(V view, int style, int color) {
        Context context = view.getContext();
        boolean sora = style <= NUMBER;
        // The big clock is already huge, so it does not grow with the phone's font size.
        int unit = style == TIME ? TypedValue.COMPLEX_UNIT_DIP : TypedValue.COMPLEX_UNIT_SP;
        view.setTextSize(unit, SIZE[style]);
        view.setTypeface(context.getResources().getFont(sora ? R.font.sora : R.font.figtree));
        view.setFontVariationSettings("'wght' " + WEIGHT[style]);
        view.setLetterSpacing(style == TIME ? -.05f : sora ? -.02f : 0);
        view.setIncludeFontPadding(false);
        float line = TypedValue.applyDimension(unit, LINE[style], context.getResources().getDisplayMetrics());
        view.setLineSpacing(line - view.getPaint().getFontMetricsInt(null), 1);
        view.setTextColor(context.getColor(color));
        return view;
    }

    static TextView text(Context context, int style, int color, String text) {
        TextView view = style(new TextView(context), style, color);
        view.setText(text);
        return view;
    }

    // ---- Layout ----

    static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    static LinearLayout row(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    static LinearLayout.LayoutParams size(int width, int height, float weight) {
        return new LinearLayout.LayoutParams(width, height, weight);
    }

    static LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(MATCH, WRAP);
    }

    static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(WRAP, WRAP);
    }

    static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams params, int start, int top, int end,
            int bottom, Context context) {
        params.setMarginStart(dp(context, start));
        params.setMarginEnd(dp(context, end));
        params.topMargin = dp(context, top);
        params.bottomMargin = dp(context, bottom);
        return params;
    }

    /** A scrolling page. Returns the column to fill. */
    static LinearLayout page(Activity activity) {
        LinearLayout column = column(activity);
        column.setPadding(dp(activity, 24), dp(activity, 12), dp(activity, 24), dp(activity, 32));
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(column);
        show(activity, scroll);
        return column;
    }

    /** Draws the sky behind the whole screen and keeps the content clear of the status and navigation bars. */
    @SuppressWarnings("deprecation")
    static void show(Activity activity, View content) {
        activity.getWindow().setBackgroundDrawable(new Sky());
        activity.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        content.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        activity.setContentView(content);
    }

    /** Black for the top half, then into indigo. */
    private static final class Sky extends Drawable {
        private final Paint paint = new Paint(Paint.DITHER_FLAG);

        @Override
        protected void onBoundsChange(Rect bounds) {
            paint.setShader(new LinearGradient(0, bounds.top, 0, bounds.bottom,
                    new int[] {0xFF030304, 0xFF030304, 0xFF282A81}, new float[] {0, .55f, 1}, Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(Canvas canvas) {
            canvas.drawRect(getBounds(), paint);
        }

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(ColorFilter filter) {}

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }

    // ---- Buttons ----

    private static Button button(Context context, String text, int color, GradientDrawable shape, int height,
            View.OnClickListener onClick) {
        Button button = style(new Button(context), STRONG, color);
        button.setText(text);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        button.setMinHeight(dp(context, height));
        button.setMinimumHeight(dp(context, height));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(context, 22), dp(context, 8), dp(context, 22), dp(context, 8));
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(shape.getCornerRadius());
        mask.setColor(Color.WHITE);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape, mask));
        button.setOnClickListener(onClick);
        return button;
    }

    static Button primary(Context context, String text, View.OnClickListener onClick) {
        GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {0xFF5451DB, 0xFF806CF1});
        shape.setCornerRadius(dp(context, 20));
        Button button = button(context, text, R.color.white, shape, 60, onClick);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        button.setLayoutParams(fill());
        return button;
    }

    static Button secondary(Context context, String text, int color, View.OnClickListener onClick) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(context, 16));
        shape.setStroke(dp(context, 1), context.getColor(color) & 0xFFFFFF | 0x4D000000);
        Button button = button(context, text, color, shape, 48, onClick);
        button.setLayoutParams(wrap());
        return button;
    }

    static Button secondaryWide(Context context, String text, View.OnClickListener onClick) {
        Button button = secondary(context, text, R.color.white, onClick);
        button.setLayoutParams(margins(fill(), 0, 8, 0, 8, context));
        return button;
    }

    // ---- Rows ----

    static TextView group(LinearLayout page, String name) {
        TextView view = text(page.getContext(), HEAD, R.color.lilac, name);
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
        page.addView(view, margins(fill(), 0, 28, 0, 6, page.getContext()));
        return view;
    }

    static TextView hint(LinearLayout page, String text) {
        TextView view = text(page.getContext(), SMALL, R.color.muted, text);
        page.addView(view, margins(fill(), 0, 4, 0, 4, page.getContext()));
        return view;
    }

    /** A name with a line of detail under it, and something at the end. */
    static TextView line(LinearLayout page, String name, String detail, View end) {
        Context context = page.getContext();
        LinearLayout row = row(context);
        row.setMinimumHeight(dp(context, 64));
        row.setPadding(0, dp(context, 8), 0, dp(context, 8));
        LinearLayout words = column(context);
        words.addView(text(context, STRONG, R.color.white, name));
        TextView small = text(context, SMALL, R.color.muted, detail);
        words.addView(small);
        row.addView(words, margins(size(0, WRAP, 1), 0, 0, 12, 0, context));
        if (end != null) row.addView(end);
        page.addView(row, fill());
        return small;
    }

    static Switch option(LinearLayout page, String name, String detail, boolean on,
            CompoundButton.OnCheckedChangeListener onChange) {
        Context context = page.getContext();
        Switch toggle = new Switch(context);
        toggle.setTrackDrawable(context.getDrawable(R.drawable.switch_track));
        toggle.setThumbDrawable(context.getDrawable(R.drawable.switch_thumb));
        toggle.setShowText(false);
        toggle.setSwitchMinWidth(dp(context, 52));
        toggle.setBackground(null);
        toggle.setMinHeight(dp(context, 48));
        toggle.setContentDescription(name);
        toggle.setChecked(on);
        toggle.setOnCheckedChangeListener(onChange);
        line(page, name, detail, toggle);
        // The whole row works, not only the switch.
        ((View) toggle.getParent()).setOnClickListener(v -> toggle.toggle());
        ((View) toggle.getParent()).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return toggle;
    }

    /** A number with minus and plus. Hold either to move quickly; onChange runs once it settles. */
    static LinearLayout amount(LinearLayout page, String name, int start, int min, int max, int step,
            IntFunction<String> show, IntConsumer onChange) {
        Context context = page.getContext();
        LinearLayout row = row(context);
        row.setPadding(0, dp(context, 4), 0, dp(context, 4));
        row.addView(text(context, BODY, R.color.muted, name), margins(size(0, WRAP, 1), 0, 0, 8, 0, context));
        stepper(row, name, start, min, max, step, show, onChange);
        page.addView(row, fill());
        return row;
    }

    static void stepper(LinearLayout row, String name, int start, int min, int max, int step,
            IntFunction<String> show, IntConsumer onChange) {
        Context context = row.getContext();
        TextView value = text(context, NUMBER, R.color.white, show.apply(start));
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        value.setGravity(Gravity.CENTER);
        value.setMinWidth(dp(context, 76));
        value.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        int[] now = {start};
        TextView[] ends = new TextView[2];
        IntConsumer move = by -> {
            now[0] = Math.max(min, Math.min(max, now[0] + by));
            value.setText(show.apply(now[0]));
            ends[0].setAlpha(now[0] == min ? .4f : 1);
            ends[1].setAlpha(now[0] == max ? .4f : 1);
        };
        Runnable settled = () -> onChange.accept(now[0]);
        ends[0] = nudge(context, "−", name + ", less", () -> move.accept(-step), settled);
        ends[1] = nudge(context, "+", name + ", more", () -> move.accept(step), settled);
        move.accept(0);
        row.addView(ends[0]);
        row.addView(value);
        row.addView(ends[1]);
    }

    /** A small round button with one sign on it. */
    private static TextView sign(Context context, String sign, String label, View.OnClickListener onClick) {
        TextView view = text(context, STRONG, R.color.muted, sign);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(label);
        view.setLayoutParams(size(dp(context, 40), dp(context, 48), 0));
        view.setOnClickListener(onClick);
        return view;
    }

    /** Takes a row's setting away. Pair it with addBack. */
    static void deletable(LinearLayout row, String name, View.OnClickListener onDelete) {
        row.addView(sign(row.getContext(), "✕", "Delete " + name, onDelete));
    }

    static void addBack(LinearLayout page, String name, View.OnClickListener onAdd) {
        TextView view = text(page.getContext(), STRONG, R.color.lilac, "+ Add " + name);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setMinHeight(dp(page.getContext(), 56));
        view.setOnClickListener(onAdd);
        page.addView(view, fill());
    }

    /** A group heading with a help icon that opens an example screenshot. */
    static void group(LinearLayout page, String name, int picture, String caption) {
        Context context = page.getContext();
        TextView heading = group(page, name);
        page.removeView(heading);
        LinearLayout row = row(context);
        row.addView(heading, wrap());
        row.addView(help(context, name, picture, caption));
        page.addView(row, margins(fill(), 0, 16, 0, 0, context));
    }

    private static View help(Context context, String name, int picture, String caption) {
        TextView icon = text(context, SMALL, R.color.muted, "?");
        icon.setGravity(Gravity.CENTER);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(dp(context, 1.5f), context.getColor(R.color.muted));
        icon.setBackground(ring);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout touch = new FrameLayout(context); // Bigger than the ring, so it is easy to hit.
        touch.addView(icon, new FrameLayout.LayoutParams(dp(context, 22), dp(context, 22), Gravity.CENTER));
        touch.setContentDescription("Example of " + name);
        touch.setLayoutParams(size(dp(context, 48), dp(context, 48), 0));
        touch.setOnClickListener(v -> showHelp(context, name, picture, caption));
        return touch;
    }

    private static void showHelp(Context context, String name, int picture, String caption) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout page = column(context);
        page.setPadding(dp(context, 20), dp(context, 20), dp(context, 20), dp(context, 12));
        page.addView(text(context, HEAD, R.color.white, name));
        page.addView(text(context, SMALL, R.color.muted, caption), margins(fill(), 0, 6, 0, 14, context));
        ImageView image = new ImageView(context);
        image.setImageResource(picture);
        image.setAdjustViewBounds(true);
        image.setMaxHeight(context.getResources().getDisplayMetrics().heightPixels * 11 / 20);
        image.setContentDescription("Example screenshot");
        page.addView(image, fill());
        page.addView(secondaryWide(context, "Close", v -> dialog.dismiss()), margins(fill(), 0, 14, 0, 8, context));
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundResource(R.drawable.card);
        scroll.addView(page);
        dialog.setContentView(scroll);
        dialog.getWindow().setBackgroundDrawable(null);
        dialog.show();
        dialog.getWindow().setLayout(context.getResources().getDisplayMetrics().widthPixels - dp(context, 32), WRAP);
    }

    @SuppressWarnings("ClickableViewAccessibility")
    private static TextView nudge(Context context, String sign, String label, Runnable move, Runnable settled) {
        TextView view = text(context, HEAD, R.color.white, sign);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(label);
        view.setBackgroundResource(R.drawable.nudge);
        view.setLayoutParams(size(dp(context, 48), dp(context, 48), 0));
        Handler handler = new Handler(Looper.getMainLooper());
        boolean[] held = {false};
        Runnable repeat = new Runnable() {
            @Override
            public void run() {
                move.run();
                handler.postDelayed(this, 90);
            }
        };
        view.setOnClickListener(v -> {
            move.run();
            settled.run();
        });
        view.setOnLongClickListener(v -> {
            held[0] = true;
            repeat.run();
            return true;
        });
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (held[0] && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                held[0] = false;
                handler.removeCallbacks(repeat);
                settled.run();
            }
            return false;
        });
        return view;
    }

    /** A card that asks for something, with a button. */
    static void note(LinearLayout page, String title, String text, String action, View.OnClickListener onClick) {
        Context context = page.getContext();
        LinearLayout card = row(context);
        card.setBackgroundResource(R.drawable.card);
        card.setPadding(dp(context, 18), dp(context, 18), dp(context, 18), dp(context, 18));
        LinearLayout words = column(context);
        words.addView(text(context, STRONG, R.color.white, title));
        words.addView(text(context, SMALL, R.color.muted, text));
        card.addView(words, margins(size(0, WRAP, 1), 0, 0, 12, 0, context));
        card.addView(secondary(context, action, R.color.lilac, onClick));
        page.addView(card, margins(fill(), 0, 12, 0, 0, context));
    }
}
