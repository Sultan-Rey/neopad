package com.majorware.neopad;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Superposition interactive permettant à l'utilisateur de déplacer librement
 * chaque groupe de contrôles par glisser-déposer sans interférer avec le jeu.
 */
public class LayoutEditorOverlayView extends View {

    public interface OnPositionChangedListener {
        void onPositionSaved(String controlId, float dxRatio, float dyRatio);
    }

    private static class DraggableControl {
        final String id;
        final String label;
        final View view;
        final View companionView;

        DraggableControl(String id, String label, View view, View companionView) {
            this.id = id;
            this.label = label;
            this.view = view;
            this.companionView = companionView;
        }
    }

    private final List<DraggableControl> controls = new ArrayList<>();
    private final Paint dimPaint = new Paint();
    private final Paint boxFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boxStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activeStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tempRect = new RectF();

    private DraggableControl activeControl = null;
    private float lastTouchX = 0f;
    private float lastTouchY = 0f;
    private OnPositionChangedListener positionChangedListener;

    public LayoutEditorOverlayView(Context context) {
        super(context);
        init();
    }

    public LayoutEditorOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public LayoutEditorOverlayView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        dimPaint.setColor(Color.argb(90, 8, 12, 20));
        dimPaint.setStyle(Paint.Style.FILL);

        boxFillPaint.setColor(Color.argb(38, 0, 229, 255));
        boxFillPaint.setStyle(Paint.Style.FILL);

        boxStrokePaint.setColor(Color.parseColor("#00E5FF"));
        boxStrokePaint.setStyle(Paint.Style.STROKE);
        boxStrokePaint.setStrokeWidth(3.5f);
        boxStrokePaint.setPathEffect(new DashPathEffect(new float[]{14f, 10f}, 0f));

        activeStrokePaint.setColor(Color.parseColor("#FFAB00"));
        activeStrokePaint.setStyle(Paint.Style.STROKE);
        activeStrokePaint.setStrokeWidth(5f);

        labelPaint.setColor(Color.WHITE);
        labelPaint.setTextSize(26f);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setFakeBoldText(true);
    }

    public void clearControls() {
        controls.clear();
        activeControl = null;
        invalidate();
    }

    public void registerControl(String id, String label, View view, View companionView) {
        if (view != null) {
            controls.add(new DraggableControl(id, label, view, companionView));
            invalidate();
        }
    }

    public void setOnPositionChangedListener(OnPositionChangedListener listener) {
        this.positionChangedListener = listener;
    }

    private RectF getVisualRect(View target) {
        float left = target.getX();
        float top = target.getY();
        tempRect.set(left, top, left + target.getWidth(), top + target.getHeight());
        return tempRect;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRect(0, 0, getWidth(), getHeight(), dimPaint);

        for (DraggableControl ctrl : controls) {
            if (ctrl.view.getVisibility() != VISIBLE) continue;
            RectF rect = getVisualRect(ctrl.view);
            boolean isActive = (ctrl == activeControl);
            canvas.drawRoundRect(rect, 22f, 22f, boxFillPaint);
            canvas.drawRoundRect(rect, 22f, 22f, isActive ? activeStrokePaint : boxStrokePaint);
            canvas.drawText(ctrl.label, rect.centerX(), rect.centerY() + 9f, labelPaint);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                activeControl = findControlAt(x, y);
                if (activeControl != null) {
                    lastTouchX = x;
                    lastTouchY = y;
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (activeControl != null) {
                    float dx = x - lastTouchX;
                    float dy = y - lastTouchY;
                    lastTouchX = x;
                    lastTouchY = y;
                    moveControl(activeControl, dx, dy);
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (activeControl != null && positionChangedListener != null && getWidth() > 0 && getHeight() > 0) {
                    float dxRatio = activeControl.view.getTranslationX() / (float) getWidth();
                    float dyRatio = activeControl.view.getTranslationY() / (float) getHeight();
                    positionChangedListener.onPositionSaved(activeControl.id, dxRatio, dyRatio);
                }
                activeControl = null;
                invalidate();
                return true;
        }
        return true;
    }

    private DraggableControl findControlAt(float x, float y) {
        // Parcours inversé pour privilégier les éléments au premier plan
        for (int i = controls.size() - 1; i >= 0; i--) {
            DraggableControl ctrl = controls.get(i);
            if (ctrl.view.getVisibility() != VISIBLE) continue;
            RectF rect = getVisualRect(ctrl.view);
            if (rect.contains(x, y)) {
                return ctrl;
            }
        }
        return null;
    }

    private void moveControl(DraggableControl ctrl, float dx, float dy) {
        View target = ctrl.view;
        float newTransX = target.getTranslationX() + dx;
        float newTransY = target.getTranslationY() + dy;

        // Borner à l'intérieur de l'écran pour ne jamais perdre un bouton hors cadre
        float minTransX = -target.getLeft();
        float maxTransX = Math.max(minTransX, getWidth() - target.getRight());
        float minTransY = -target.getTop();
        float maxTransY = Math.max(minTransY, getHeight() - target.getBottom());

        newTransX = Math.max(minTransX, Math.min(maxTransX, newTransX));
        newTransY = Math.max(minTransY, Math.min(maxTransY, newTransY));

        target.setTranslationX(newTransX);
        target.setTranslationY(newTransY);

        if (ctrl.companionView != null) {
            ctrl.companionView.setTranslationX(newTransX);
            ctrl.companionView.setTranslationY(newTransY);
        }
    }
}
