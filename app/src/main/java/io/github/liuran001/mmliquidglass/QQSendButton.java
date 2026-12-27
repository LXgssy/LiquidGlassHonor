package io.github.liuran001.mmliquidglass;

import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;

// Leave the QQ text, enabled/pressed colors, accessibility and click handler intact.
final class QQSendButton extends ViewOutlineProvider implements View.OnLayoutChangeListener {
    private final View button, row;
    private final ViewOutlineProvider original;
    private final boolean clipped;
    private final float base, baseY;
    private final float baseScaleX, baseScaleY;
    private float applied, appliedY;
    private View followGlass, followHost;

    QQSendButton(View button, View row) {
        this.button = button;
        this.row = row;
        original = button.getOutlineProvider();
        clipped = button.getClipToOutline();
        base = applied = button.getTranslationX();
        baseY = appliedY = button.getTranslationY();
        baseScaleX = button.getScaleX();
        baseScaleY = button.getScaleY();
        button.setOutlineProvider(this);
        button.setClipToOutline(true);
        button.addOnLayoutChangeListener(this);
        row.addOnLayoutChangeListener(this);
        align();
    }

    void follow(View glass, View host) {
        followGlass = glass;
        followHost = host;
        applyFollow();
    }

    float baseCenterX() {
        return button.getLeft() + applied + button.getWidth() * .5f;
    }

    float baseCenterY() {
        return button.getTop() + appliedY + button.getHeight() * .5f;
    }

    float radiusPx() {
        return Math.min(button.getWidth(), button.getHeight()) * .5f;
    }

    View view() {
        return button;
    }

    @Override public void getOutline(View view, Outline outline) {
        int w = view.getWidth(), h = view.getHeight(), d = Math.min(w, h);
        int x = (w - d) / 2, y = (h - d) / 2;
        outline.setOval(x, y, x + d, y + d);
    }

    @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                         int oldL, int oldT, int oldR, int oldB) {
        align();
    }

    private void align() {
        // Compact mode already positions the button in a separate frame.
        if (button.getParent() != row || button.getWidth() == 0 || row.getHeight() == 0) return;
        float center = QQChatLayout.sendCenter(row.getWidth(), row.getHeight(),
                row.getResources().getDisplayMetrics().density, row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL);
        // The invisible portion of the wide native button can extend past
        // the row. Align the actual circle, including odd-pixel diameters.
        int d = Math.min(button.getWidth(), button.getHeight());
        applied = center - button.getLeft() - (button.getWidth() - d) / 2 - d * .5f;
        appliedY = row.getHeight() * .5f - button.getTop()
                - (button.getHeight() - d) * .5f - d * .5f
                + row.getResources().getDisplayMetrics().density * 2f;
        button.setTranslationX(applied);
        button.setTranslationY(appliedY);
        applyFollow();
    }

    private void applyFollow() {
        View g = followGlass, h = followHost;
        if (g == null || h == null || g.getWidth() <= 0 || g.getHeight() <= 0 || button.getWidth() == 0) return;
        int[] rowLoc = new int[2], hostLoc = new int[2];
        row.getLocationInWindow(rowLoc);
        h.getLocationInWindow(hostLoc);
        float sx = g.getScaleX(), sy = g.getScaleY();
        float tx = g.getTranslationX(), ty = g.getTranslationY();
        float cx0 = rowLoc[0] + button.getLeft() + applied + button.getWidth() * .5f;
        float cy0 = rowLoc[1] + button.getTop() + appliedY + button.getHeight() * .5f;
        float gx0 = hostLoc[0] + g.getLeft() + g.getWidth() * .5f;
        float gy0 = hostLoc[1] + g.getTop() + g.getHeight() * .5f;
        float cx = gx0 + tx + (cx0 - gx0) * sx;
        float cy = gy0 + ty + (cy0 - gy0) * sy;
        button.setScaleX(sx);
        button.setScaleY(sy);
        button.setTranslationX(applied + (cx - cx0));
        button.setTranslationY(appliedY + (cy - cy0));
    }

    void restore() {
        button.removeOnLayoutChangeListener(this);
        row.removeOnLayoutChangeListener(this);
        button.setTranslationX(base);
        button.setTranslationY(baseY);
        button.setScaleX(baseScaleX);
        button.setScaleY(baseScaleY);
        followGlass = null;
        followHost = null;
        if (button.getOutlineProvider() == this) {
            button.setOutlineProvider(original);
            button.setClipToOutline(clipped);
        }
    }
}
