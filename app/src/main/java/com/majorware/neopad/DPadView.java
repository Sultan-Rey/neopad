package com.majorware.neopad;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

public class DPadView extends View {

    public interface OnDPadListener {
        void onDPadChange(boolean up, boolean down, boolean left, boolean right);
    }

    private Paint basePaint;
    private Paint borderPaint;
    private Paint centerPaint;
    private Paint activeFillPaint;
    private Paint arrowPaint;
    private Paint arrowActivePaint;

    private float centerX;
    private float centerY;
    private float size;
    private float branchWidth;
    private float branchLength;
    private float deadzone;

    private boolean isUpPressed = false;
    private boolean isDownPressed = false;
    private boolean isLeftPressed = false;
    private boolean isRightPressed = false;

    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private OnDPadListener listener;
    private HapticAudioFeedback feedbackEngine;

    private final Path crossPath = new Path();
    private final Path upBranchPath = new Path();
    private final Path downBranchPath = new Path();
    private final Path leftBranchPath = new Path();
    private final Path rightBranchPath = new Path();

    public DPadView(Context context) {
        super(context);
        init();
    }

    public DPadView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public DPadView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        basePaint.setColor(Color.parseColor("#141923"));
        basePaint.setStyle(Paint.Style.FILL);

        borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setColor(Color.parseColor("#263042"));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(2.5f);

        centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        centerPaint.setColor(Color.parseColor("#1A212F"));
        centerPaint.setStyle(Paint.Style.FILL);

        activeFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        activeFillPaint.setColor(Color.parseColor("#3300E5FF"));
        activeFillPaint.setStyle(Paint.Style.FILL);

        arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        arrowPaint.setColor(Color.parseColor("#63738C"));
        arrowPaint.setStyle(Paint.Style.FILL);

        arrowActivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        arrowActivePaint.setColor(Color.parseColor("#00E5FF"));
        arrowActivePaint.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        centerX = w / 2f;
        centerY = h / 2f;
        size = Math.min(w, h) * 0.45f;
        branchWidth = size * 0.58f;
        branchLength = size;
        deadzone = size * 0.22f;

        computePaths();
    }

    private void computePaths() {
        float halfW = branchWidth / 2f;

        // Tracé Branche HAUT
        upBranchPath.reset();
        upBranchPath.moveTo(centerX - halfW, centerY - halfW);
        upBranchPath.lineTo(centerX - halfW, centerY - branchLength);
        upBranchPath.lineTo(centerX + halfW, centerY - branchLength);
        upBranchPath.lineTo(centerX + halfW, centerY - halfW);
        upBranchPath.close();

        // Tracé Branche BAS
        downBranchPath.reset();
        downBranchPath.moveTo(centerX - halfW, centerY + halfW);
        downBranchPath.lineTo(centerX - halfW, centerY + branchLength);
        downBranchPath.lineTo(centerX + halfW, centerY + branchLength);
        downBranchPath.lineTo(centerX + halfW, centerY + halfW);
        downBranchPath.close();

        // Tracé Branche GAUCHE
        leftBranchPath.reset();
        leftBranchPath.moveTo(centerX - halfW, centerY - halfW);
        leftBranchPath.lineTo(centerX - branchLength, centerY - halfW);
        leftBranchPath.lineTo(centerX - branchLength, centerY + halfW);
        leftBranchPath.lineTo(centerX - halfW, centerY + halfW);
        leftBranchPath.close();

        // Tracé Branche DROITE
        rightBranchPath.reset();
        rightBranchPath.moveTo(centerX + halfW, centerY - halfW);
        rightBranchPath.lineTo(centerX + branchLength, centerY - halfW);
        rightBranchPath.lineTo(centerX + branchLength, centerY + halfW);
        rightBranchPath.lineTo(centerX + halfW, centerY + halfW);
        rightBranchPath.close();

        // Tracé Global de la Croix
        crossPath.reset();
        crossPath.addRect(centerX - halfW, centerY - branchLength, centerX + halfW, centerY + branchLength, Path.Direction.CW);
        crossPath.addRect(centerX - branchLength, centerY - halfW, centerX + branchLength, centerY + halfW, Path.Direction.CW);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (size <= 0) return;

        // 1. Fond global de la croix
        canvas.drawPath(crossPath, basePaint);

        // 2. Surbrillance des branches actives
        if (isUpPressed) {
            canvas.drawPath(upBranchPath, activeFillPaint);
        }
        if (isDownPressed) {
            canvas.drawPath(downBranchPath, activeFillPaint);
        }
        if (isLeftPressed) {
            canvas.drawPath(leftBranchPath, activeFillPaint);
        }
        if (isRightPressed) {
            canvas.drawPath(rightBranchPath, activeFillPaint);
        }

        // 3. Contour précis de la croix
        canvas.drawPath(crossPath, borderPaint);

        // 4. Centre concave
        float centerRadius = branchWidth * 0.45f;
        canvas.drawCircle(centerX, centerY, centerRadius, centerPaint);
        canvas.drawCircle(centerX, centerY, centerRadius, borderPaint);

        // 5. Flèches de direction triangulaires
        drawArrow(canvas, centerX, centerY - branchLength * 0.62f, 0, isUpPressed);      // HAUT
        drawArrow(canvas, centerX, centerY + branchLength * 0.62f, 180, isDownPressed);  // BAS
        drawArrow(canvas, centerX - branchLength * 0.62f, centerY, 270, isLeftPressed);  // GAUCHE
        drawArrow(canvas, centerX + branchLength * 0.62f, centerY, 90, isRightPressed);   // DROITE
    }

    private void drawArrow(Canvas canvas, float x, float y, float angleDegrees, boolean active) {
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(angleDegrees);

        float arrowSize = branchWidth * 0.28f;
        Path arrow = new Path();
        arrow.moveTo(0, -arrowSize);
        arrow.lineTo(arrowSize, arrowSize * 0.7f);
        arrow.lineTo(-arrowSize, arrowSize * 0.7f);
        arrow.close();

        canvas.drawPath(arrow, active ? arrowActivePaint : arrowPaint);
        canvas.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int actionIndex = event.getActionIndex();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                    activePointerId = event.getPointerId(actionIndex);
                    processTouch(event.getX(actionIndex), event.getY(actionIndex));
                    return true;
                }
                break;

            case MotionEvent.ACTION_MOVE:
                if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                    int idx = event.findPointerIndex(activePointerId);
                    if (idx != -1) {
                        processTouch(event.getX(idx), event.getY(idx));
                        return true;
                    }
                }
                break;

            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(actionIndex) == activePointerId) {
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                    clearTouch();
                    return true;
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                clearTouch();
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void processTouch(float touchX, float touchY) {
        float dx = touchX - centerX;
        float dy = touchY - centerY;
        float dist = (float) Math.hypot(dx, dy);

        if (dist < deadzone || dist > branchLength * 1.35f) {
            clearTouch();
            return;
        }

        // Angle en degrés [0, 360[
        double angleRad = Math.atan2(dy, dx);
        double angleDeg = Math.toDegrees(angleRad);
        if (angleDeg < 0) angleDeg += 360;

        // Détection 8 directions (4 axes + 4 diagonales)
        boolean newUp = (angleDeg >= 202.5 && angleDeg <= 337.5);
        boolean newDown = (angleDeg >= 22.5 && angleDeg <= 157.5);
        boolean newLeft = (angleDeg >= 112.5 && angleDeg <= 247.5);
        boolean newRight = (angleDeg >= 292.5 || angleDeg <= 67.5);

        // Feedback haptique + sonore lors d'un changement de direction
        if (newUp != isUpPressed || newDown != isDownPressed || newLeft != isLeftPressed || newRight != isRightPressed) {
            if (feedbackEngine != null) {
                feedbackEngine.onDirectionTick(this);
            } else {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
            }
        }

        isUpPressed = newUp;
        isDownPressed = newDown;
        isLeftPressed = newLeft;
        isRightPressed = newRight;

        invalidate();

        if (listener != null) {
            listener.onDPadChange(isUpPressed, isDownPressed, isLeftPressed, isRightPressed);
        }
    }

    private void clearTouch() {
        if (isUpPressed || isDownPressed || isLeftPressed || isRightPressed) {
            isUpPressed = false;
            isDownPressed = false;
            isLeftPressed = false;
            isRightPressed = false;
            invalidate();

            if (listener != null) {
                listener.onDPadChange(false, false, false, false);
            }
        }
    }

    public void setOnDPadListener(OnDPadListener listener) {
        this.listener = listener;
    }

    public void setFeedbackEngine(HapticAudioFeedback feedbackEngine) {
        this.feedbackEngine = feedbackEngine;
    }

    public void setSkinColors(int baseColor, int borderColor, int activeColor) {
        if (basePaint != null) basePaint.setColor(baseColor);
        if (centerPaint != null) centerPaint.setColor(baseColor);
        if (borderPaint != null) borderPaint.setColor(borderColor);
        if (arrowActivePaint != null) arrowActivePaint.setColor(activeColor);
        if (activeFillPaint != null) {
            // Appliquer une transparence à 35% pour le remplissage actif
            int alphaColor = Color.argb(89, Color.red(activeColor), Color.green(activeColor), Color.blue(activeColor));
            activeFillPaint.setColor(alphaColor);
        }
        invalidate();
    }
}
