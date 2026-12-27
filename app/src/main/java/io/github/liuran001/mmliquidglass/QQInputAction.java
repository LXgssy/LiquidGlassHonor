package io.github.liuran001.mmliquidglass;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageButton;

// Keep QQ's inline "A" action next to the glass send circle and mirror the input glass transform.
final class QQInputAction {
    private final ViewGroup row;
    private final QQSendButton send;
    private final int actionId;
    private final float dp;
    private View action;
    private float baseTx, baseTy, baseSx, baseSy;

    QQInputAction(ViewGroup row, QQSendButton send, int actionId) {
        this.row = row;
        this.send = send;
        this.actionId = actionId;
        this.dp = row.getResources().getDisplayMetrics().density;
    }

    void sync(View glass, View host) {
        if (glass == null || host == null || send == null) return;
        resolve();
        if (action == null || !action.isAttachedToWindow() || !action.isShown()
                || action.getVisibility() != View.VISIBLE
                || action.getWidth() == 0 || action.getHeight() == 0) return;
        float[] offset = offsetInRow();
        float targetCx = send.baseCenterX() - send.radiusPx()
                - 8f * dp - action.getWidth() * .5f;
        float targetCy = send.baseCenterY();
        float baseCx = offset[0] + action.getWidth() * .5f;
        float baseCy = offset[1] + action.getHeight() * .5f;
        float alignX = targetCx - baseCx;
        float alignY = targetCy - baseCy;
        int[] rowLoc = new int[2], hostLoc = new int[2];
        row.getLocationInWindow(rowLoc);
        host.getLocationInWindow(hostLoc);
        float targetWinX = rowLoc[0] + targetCx;
        float targetWinY = rowLoc[1] + targetCy;
        float sx = glass.getScaleX(), sy = glass.getScaleY();
        float tx = glass.getTranslationX(), ty = glass.getTranslationY();
        float glassCx = hostLoc[0] + glass.getLeft() + glass.getWidth() * .5f;
        float glassCy = hostLoc[1] + glass.getTop() + glass.getHeight() * .5f;
        float cx = glassCx + tx + (targetWinX - glassCx) * sx;
        float cy = glassCy + ty + (targetWinY - glassCy) * sy;
        action.setScaleX(sx);
        action.setScaleY(sy);
        action.setTranslationX(alignX + (cx - targetWinX));
        action.setTranslationY(alignY + (cy - targetWinY));
    }

    void restore() {
        if (action != null) {
            action.setTranslationX(baseTx);
            action.setTranslationY(baseTy);
            action.setScaleX(baseSx);
            action.setScaleY(baseSy);
        }
        action = null;
    }

    private void resolve() {
        if (action != null && action.getParent() != null && action.isAttachedToWindow()) return;
        action = null;
        if (actionId != 0) {
            View found = row.findViewById(actionId);
            if (found != null && found != sendView()) action = found;
        }
        if (action == null) action = findImageButton(row);
        if (action != null) {
            baseTx = action.getTranslationX();
            baseTy = action.getTranslationY();
            baseSx = action.getScaleX();
            baseSy = action.getScaleY();
        }
    }

    private View sendView() {
        return send == null ? null : send.view();
    }

    private View findImageButton(View v) {
        if (v instanceof ImageButton) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View found = findImageButton(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private float[] offsetInRow() {
        float x = 0f, y = 0f;
        View v = action;
        while (v != null && v != row) {
            x += v.getLeft();
            y += v.getTop();
            ViewParent parent = v.getParent();
            if (!(parent instanceof View)) break;
            View p = (View) parent;
            x -= p.getScrollX();
            y -= p.getScrollY();
            v = p;
        }
        return new float[]{x, y};
    }
}