package app.muadhin;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/** Lets its one child be swiped off the screen in any direction. */
final class SwipeAway extends FrameLayout {
    private final Runnable onGone;
    private final int slop;
    private VelocityTracker velocity;
    private float downX;
    private float downY;
    private boolean leaving;

    SwipeAway(Context context, Runnable onGone) {
        super(context);
        this.onGone = onGone;
        setClipToPadding(false);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) begin(event);
        // Below this the finger may still be pressing the Stop button.
        return distance(event) > slop;
    }

    private void begin(MotionEvent event) {
        downX = event.getRawX();
        downY = event.getRawY();
        if (velocity != null) velocity.recycle();
        velocity = VelocityTracker.obtain();
        velocity.addMovement(event);
    }

    private float distance(MotionEvent event) {
        return (float) Math.hypot(event.getRawX() - downX, event.getRawY() - downY);
    }

    @Override
    @SuppressWarnings("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent event) {
        if (leaving || velocity == null) return true;
        View child = getChildAt(0);
        float x = event.getRawX() - downX;
        float y = event.getRawY() - downY;
        velocity.addMovement(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                child.setTranslationX(x);
                child.setTranslationY(y);
                child.setAlpha(Math.max(.2f, 1 - distance(event) / Ui.dp(getContext(), 400)));
                break;
            case MotionEvent.ACTION_UP:
            // Android cuts a swipe off if the screen is still opening. If it went far enough, it counts.
            case MotionEvent.ACTION_CANCEL:
                velocity.computeCurrentVelocity(1000);
                double speed = Math.hypot(velocity.getXVelocity(), velocity.getYVelocity());
                float moved = distance(event);
                if (moved > Ui.dp(getContext(), 110) || moved > Ui.dp(getContext(), 32) && speed > Ui.dp(getContext(), 700)) {
                    leaving = true;
                    float scale = getHeight() / Math.max(moved, 1);
                    child.animate().translationX(x * scale).translationY(y * scale).alpha(0).setDuration(160);
                    // Not tied to the animation, which phones can switch off or slow down.
                    postDelayed(onGone, 160);
                    break;
                }
                child.animate().translationX(0).translationY(0).alpha(1).setDuration(180);
                break;
            default:
        }
        return true;
    }
}
