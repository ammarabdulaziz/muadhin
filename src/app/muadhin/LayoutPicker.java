package app.muadhin;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;

/** The widget's layouts next to each other. Every card shows the real widget, drawn with today's times. */
@SuppressLint("ViewConstructor")
final class LayoutPicker extends HorizontalScrollView {
    private static final int COUNT = WidgetViews.LAYOUTS.length;
    private static final int GAP = 12;
    /** Every card shows a 4 by 2 widget, in dp, whatever size the user's own widget has. */
    private static final int WIDTH = 430;
    private static final int HEIGHT = 231;

    private final Preview[] previews = new Preview[COUNT];
    private final RadioButton[] choices = new RadioButton[COUNT];
    private final int step;
    private boolean flung;
    private int drawn;

    /** The side is how far the page's text is from the edge of the screen. The cards go past it. */
    LayoutPicker(Context context, int side) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        setClipToPadding(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setPadding(Ui.dp(context, side), 0, Ui.dp(context, side), 0);
        // The next card peeks in, which shows that there are more.
        int card = context.getResources().getDisplayMetrics().widthPixels - Ui.dp(context, 2 * side + 28);
        step = card + Ui.dp(context, GAP);
        LinearLayout row = new LinearLayout(context);
        for (int i = 0; i < COUNT; i++) {
            row.addView(card(i), Ui.margins(Ui.size(card, Ui.WRAP, 0), 0, 0, i < COUNT - 1 ? GAP : 0, 0, context));
        }
        addView(row);
        post(() -> scrollTo(Updater.layout(context) * step, 0));
    }

    private View card(int layout) {
        Context context = getContext();
        LinearLayout card = Ui.column(context);
        RadioButton choice = choices[layout] = new RadioButton(context);
        choice.setButtonDrawable(null);
        choice.setBackgroundResource(R.drawable.check);
        choice.setContentDescription(WidgetViews.LAYOUTS[layout][0] + ", " + (layout + 1) + " of " + COUNT);
        choice.setLayoutParams(Ui.size(Ui.dp(context, 48), Ui.dp(context, 48), 0));
        choice.setChecked(layout == Updater.layout(context));
        OnClickListener pick = v -> pick(layout);
        choice.setOnClickListener(pick);
        // A wallpaper in the colours of the app, so that the glass styles show what they do.
        GradientDrawable wallpaper = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF9A86F0, 0xFF5B4BC4, 0xFF2A2468});
        wallpaper.setCornerRadius(Ui.dp(context, 20));
        previews[layout] = new Preview(context);
        previews[layout].setBackground(wallpaper);
        previews[layout].setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        card.addView(previews[layout], Ui.fill());
        Ui.line(card, WidgetViews.LAYOUTS[layout][0], WidgetViews.LAYOUTS[layout][1], choice);
        card.setOnClickListener(pick);
        card.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return card;
    }

    private void pick(int layout) {
        for (int i = 0; i < COUNT; i++) choices[i].setChecked(i == layout);
        smoothScrollTo(layout * step, 0);
        Updater.setLayout(getContext(), layout);
        Updater.updateAll(getContext().getApplicationContext());
    }

    /** Draws the widgets again, the chosen one first and the rest one by one so that the page opens at once. */
    void refresh() {
        Context context = getContext();
        long now = System.currentTimeMillis();
        PrayerState state = PrayerState.now(context, now);
        int first = Updater.layout(context);
        int run = ++drawn;
        for (int n = 0; n < COUNT; n++) {
            int layout = (first + n) % COUNT;
            Runnable draw = () -> {
                if (run != drawn) return;
                Preview preview = previews[layout];
                preview.removeAllViews();
                preview.addView(WidgetViews.build(context, state, now, layout, Updater.background(context, state),
                        null, WIDTH, HEIGHT).apply(context.getApplicationContext(), preview));
            };
            if (n == 0) draw.run();
            else postDelayed(draw, n * 20L);
        }
    }

    // ---- Always comes to rest on a card ----

    @Override
    public void fling(int velocity) {
        flung = true;
        int card = velocity > 0 ? getScrollX() / step + 1 : getScrollX() / step;
        smoothScrollTo(card * step, 0);
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent event) {
        flung = false;
        boolean handled = super.onTouchEvent(event);
        int action = event.getActionMasked();
        if (!flung && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
            smoothScrollTo(Math.round((float) getScrollX() / step) * step, 0);
        }
        return handled;
    }

    /** Lays the widget out at its own size, then shrinks it if the card is narrower. Taps go to the card. */
    private static final class Preview extends FrameLayout {
        private final int margin;
        private final int width;
        private final int height;

        Preview(Context context) {
            super(context);
            margin = Ui.dp(context, 12);
            width = Ui.dp(context, WIDTH);
            height = Ui.dp(context, HEIGHT);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int room = MeasureSpec.getSize(widthSpec);
            float scale = Math.min(1, (room - 2f * margin) / width);
            for (int i = 0; i < getChildCount(); i++) {
                View widget = getChildAt(i);
                widget.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
                widget.setPivotX(0);
                widget.setPivotY(0);
                widget.setScaleX(scale);
                widget.setScaleY(scale);
            }
            setMeasuredDimension(room, Math.round(height * scale) + 2 * margin);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            for (int i = 0; i < getChildCount(); i++) {
                View widget = getChildAt(i);
                int start = Math.round((right - left - width * widget.getScaleX()) / 2);
                widget.layout(start, margin, start + width, margin + height);
            }
        }
    }
}
