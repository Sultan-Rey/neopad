package com.majorware.neopad;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

public class JoystickView extends View {

    public interface OnJoystickMoveListener {
        void onMove(float xPercent, float yPercent);
    }

    public interface OnStickClickListener {
        void onStickClick(boolean pressed);
    }

    private static final float INNER_DEADZONE = 0.08f;
    private static final float OUTER_SATURATION = 0.82f;

    private Paint basePaint;
    private Paint ringPaint;
    private Paint tickPaint;
    private Paint capBasePaint;
    private Paint capStrokePaint;
    private Paint gripPaint;
    private Paint glowPaint;
    private Paint vectorLinePaint;
    private Paint labelPaint;
    private Paint clickPulsePaint;

    private int accentColor = Color.parseColor("#00E5FF");
    private int defaultStrokeColor = Color.parseColor("#38455C");

    private float centerX;
    private float centerY;
    private float baseRadius;
    private float joystickRadius;

    private float joystickX;
    private float joystickY;

    private boolean isTouched = false;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float glowAlpha = 0f;
    private ValueAnimator returnAnimator;
    private ValueAnimator clickAnimator;

    private OnJoystickMoveListener moveListener;
    private OnStickClickListener clickListener;
    private HapticAudioFeedback feedbackEngine;

    // Détection de clic stick (L3 / R3 via double-tape au centre uniquement)
    private static final long DOUBLE_TAP_TIMEOUT = 260; // ms
    private long lastCenterTapTime = 0;
    private String stickLabel = "";
    private float clickScale = 1.0f;
    private boolean isClickActive = false;
    private boolean isSprintActive = false;
    private String sprintBadge = "R1";
    private Paint sprintRingPaint;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Rect textBounds = new Rect();

    public JoystickView(Context context) {
        super(context);
        init();
    }

    public JoystickView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public JoystickView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        basePaint.setColor(Color.parseColor("#121721"));
        basePaint.setStyle(Paint.Style.FILL);

        ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ringPaint.setColor(Color.parseColor("#252E3E"));
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(2.5f);

        tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        tickPaint.setColor(Color.parseColor("#232B3B"));
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeWidth(1.5f);

        vectorLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        vectorLinePaint.setColor(Color.parseColor("#5500E5FF"));
        vectorLinePaint.setStyle(Paint.Style.STROKE);
        vectorLinePaint.setStrokeWidth(3.5f);

        glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        glowPaint.setStyle(Paint.Style.FILL);

        capBasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        capBasePaint.setColor(Color.parseColor("#1B2230"));
        capBasePaint.setStyle(Paint.Style.FILL);

        capStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        capStrokePaint.setColor(defaultStrokeColor);
        capStrokePaint.setStyle(Paint.Style.STROKE);
        capStrokePaint.setStrokeWidth(3f);

        gripPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        gripPaint.setColor(Color.parseColor("#5A6A88"));
        gripPaint.setStyle(Paint.Style.STROKE);
        gripPaint.setStrokeWidth(1.8f);

        labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        labelPaint.setColor(Color.parseColor("#7D8DA6"));
        labelPaint.setTextSize(26f);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setFakeBoldText(true);

        clickPulsePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        clickPulsePaint.setColor(Color.parseColor("#9900E5FF"));
        clickPulsePaint.setStyle(Paint.Style.STROKE);
        clickPulsePaint.setStrokeWidth(4.5f);

        sprintRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        sprintRingPaint.setColor(Color.parseColor("#FFAB00"));
        sprintRingPaint.setStyle(Paint.Style.STROKE);
        sprintRingPaint.setStrokeWidth(5f);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        centerX = w / 2f;
        centerY = h / 2f;
        baseRadius = Math.min(w, h) * 0.42f;
        joystickRadius = baseRadius * 0.46f;
        joystickX = centerX;
        joystickY = centerY;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (baseRadius <= 0) return;

        // 1. Fond du cercle de base
        canvas.drawCircle(centerX, centerY, baseRadius, basePaint);

        // 2. Cercles concentriques de précision
        canvas.drawCircle(centerX, centerY, baseRadius * 0.65f, tickPaint);
        if (isSprintActive) {
            canvas.drawCircle(centerX, centerY, baseRadius * 1.04f, sprintRingPaint);
        }
        ringPaint.setColor(isSprintActive
                ? Color.parseColor("#FFAB00")
                : (isTouched ? Color.argb(140, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)) : defaultStrokeColor));
        canvas.drawCircle(centerX, centerY, baseRadius, ringPaint);

        // Repères aux 4 points cardinaux
        float tickLen = baseRadius * 0.12f;
        canvas.drawLine(centerX - baseRadius, centerY, centerX - baseRadius + tickLen, centerY, tickPaint);
        canvas.drawLine(centerX + baseRadius - tickLen, centerY, centerX + baseRadius, centerY, tickPaint);
        canvas.drawLine(centerX, centerY - baseRadius, centerX, centerY - baseRadius + tickLen, tickPaint);
        canvas.drawLine(centerX, centerY + baseRadius - tickLen, centerX, centerY + baseRadius, tickPaint);

        // 3. Vecteur directionnel si actif
        if (isTouched && (Math.abs(joystickX - centerX) > 2 || Math.abs(joystickY - centerY) > 2)) {
            canvas.drawLine(centerX, centerY, joystickX, joystickY, vectorLinePaint);
        }

        // 4. Halo néon radial large autour du capuchon (visible autour du pouce)
        if (isTouched) {
            float auraRadius = joystickRadius * 2.15f;
            int r = Color.red(accentColor);
            int g = Color.green(accentColor);
            int b = Color.blue(accentColor);
            RadialGradient gradient = new RadialGradient(
                    joystickX, joystickY, auraRadius,
                    new int[]{
                            Color.argb((int) (145 * glowAlpha), r, g, b),
                            Color.argb((int) (60 * glowAlpha), r, g, b),
                            Color.argb(0, r, g, b)
                    },
                    new float[]{0.25f, 0.65f, 1.0f},
                    Shader.TileMode.CLAMP
            );
            glowPaint.setShader(gradient);
            canvas.drawCircle(joystickX, joystickY, auraRadius, glowPaint);
        }

        // 5. Capuchon du joystick
        float currentRadius = joystickRadius * clickScale;
        canvas.drawCircle(joystickX, joystickY, currentRadius, capBasePaint);

        if (isSprintActive) {
            capStrokePaint.setColor(Color.parseColor("#FFAB00"));
            canvas.drawCircle(joystickX, joystickY, currentRadius * 1.18f, sprintRingPaint);
        } else if (isClickActive) {
            capStrokePaint.setColor(accentColor);
            clickPulsePaint.setColor(Color.argb(180, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)));
            canvas.drawCircle(joystickX, joystickY, currentRadius * 1.22f, clickPulsePaint);
        } else if (isTouched) {
            capStrokePaint.setColor(accentColor);
        } else {
            capStrokePaint.setColor(defaultStrokeColor);
        }
        canvas.drawCircle(joystickX, joystickY, currentRadius, capStrokePaint);

        // 6. Label L3 / R3 ou badge Sprint actif au centre
        String displayLabel = isSprintActive ? (sprintBadge + " ⚡") : stickLabel;
        if (displayLabel != null && !displayLabel.isEmpty()) {
            labelPaint.setColor(isSprintActive
                    ? Color.parseColor("#FFAB00")
                    : ((isClickActive || isTouched) ? accentColor : Color.parseColor("#7D8DA6")));
            labelPaint.getTextBounds(displayLabel, 0, displayLabel.length(), textBounds);
            float yPos = joystickY - textBounds.exactCenterY();
            canvas.drawText(displayLabel, joystickX, yPos, labelPaint);
        } else {
            canvas.drawCircle(joystickX, joystickY, currentRadius * 0.42f, gripPaint);
            canvas.drawCircle(joystickX, joystickY, 2.5f, gripPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int actionIndex = event.getActionIndex();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                    activePointerId = event.getPointerId(actionIndex);
                    float x = event.getX(actionIndex);
                    float y = event.getY(actionIndex);

                    if (returnAnimator != null && returnAnimator.isRunning()) {
                        returnAnimator.cancel();
                    }
                    isTouched = true;
                    glowAlpha = 1.0f;

                    // Détection du double-tape L3/R3 uniquement au centre du stick
                    // (évite les faux L3 lors d'impulsions rapides dans les menus PES)
                    float distFromCenter = (float) Math.hypot(x - centerX, y - centerY);
                    if (distFromCenter <= baseRadius * 0.48f) {
                        long now = System.currentTimeMillis();
                        if (now - lastCenterTapTime <= DOUBLE_TAP_TIMEOUT) {
                            triggerStickClick();
                            lastCenterTapTime = 0;
                        } else {
                            lastCenterTapTime = now;
                            triggerTouchFeedback();
                        }
                    } else {
                        lastCenterTapTime = 0;
                        triggerTouchFeedback();
                    }

                    updatePosition(x, y);
                    return true;
                }
                break;
            }

            case MotionEvent.ACTION_MOVE: {
                if (isTouched && activePointerId != MotionEvent.INVALID_POINTER_ID) {
                    int pointerIndex = event.findPointerIndex(activePointerId);
                    if (pointerIndex != -1) {
                        updatePosition(event.getX(pointerIndex), event.getY(pointerIndex));
                        return true;
                    }
                }
                break;
            }

            case MotionEvent.ACTION_POINTER_UP: {
                int pointerId = event.getPointerId(actionIndex);
                if (pointerId == activePointerId) {
                    releaseStick();
                    return true;
                }
                break;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (isTouched) {
                    releaseStick();
                    return true;
                }
                break;
            }
        }

        return super.onTouchEvent(event);
    }

    private void releaseStick() {
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        isTouched = false;
        glowAlpha = 0f;
        animateReturnToCenter();
        if (moveListener != null) {
            moveListener.onMove(0f, 0f);
        }
    }

    private void triggerTouchFeedback() {
        if (feedbackEngine != null) {
            feedbackEngine.onDirectionTick(this);
        } else {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }

    /**
     * Déclenche l'animation de compression tactile et notifie le listener de clic L3/R3
     */
    private void triggerStickClick() {
        if (feedbackEngine != null) {
            feedbackEngine.onHeavyPress(this);
        } else {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
        isClickActive = true;

        if (clickAnimator != null && clickAnimator.isRunning()) {
            clickAnimator.cancel();
        }

        clickAnimator = ValueAnimator.ofFloat(1.0f, 0.82f, 1.0f);
        clickAnimator.setDuration(220);
        clickAnimator.setInterpolator(new DecelerateInterpolator());
        clickAnimator.addUpdateListener(anim -> {
            clickScale = (float) anim.getAnimatedValue();
            invalidate();
        });
        clickAnimator.start();

        if (clickListener != null) {
            clickListener.onStickClick(true);
            mainHandler.postDelayed(() -> {
                isClickActive = false;
                invalidate();
                if (clickListener != null) {
                    clickListener.onStickClick(false);
                }
            }, 180);
        }
    }

    private void updatePosition(float touchX, float touchY) {
        float deltaX = touchX - centerX;
        float deltaY = touchY - centerY;
        float distance = (float) Math.hypot(deltaX, deltaY);
        float maxTravel = baseRadius - (joystickRadius * 0.35f);

        if (maxTravel <= 0) return;

        if (distance > maxTravel) {
            float ratio = maxTravel / distance;
            joystickX = centerX + deltaX * ratio;
            joystickY = centerY + deltaY * ratio;
        } else {
            joystickX = touchX;
            joystickY = touchY;
        }

        invalidate();

        if (moveListener != null) {
            float rawMag = Math.min(1.0f, distance / maxTravel);
            if (rawMag < INNER_DEADZONE) {
                moveListener.onMove(0f, 0f);
                return;
            }

            // Remapping propre [INNER_DEADZONE .. OUTER_SATURATION] -> [0 .. 1]
            // Permet d'atteindre 100% (-127/+127) confortablement sans écraser le bord
            float scaledMag = (rawMag - INNER_DEADZONE) / (OUTER_SATURATION - INNER_DEADZONE);
            scaledMag = Math.max(0f, Math.min(1.0f, scaledMag));

            float dirX = deltaX / distance;
            float dirY = deltaY / distance;

            float normX = Math.max(-1.0f, Math.min(1.0f, dirX * scaledMag));
            float normY = Math.max(-1.0f, Math.min(1.0f, dirY * scaledMag));
            moveListener.onMove(normX, normY);
        }
    }

    private void animateReturnToCenter() {
        final float startX = joystickX;
        final float startY = joystickY;

        returnAnimator = ValueAnimator.ofFloat(1.0f, 0.0f);
        returnAnimator.setDuration(150);
        returnAnimator.setInterpolator(new OvershootInterpolator(1.1f));
        returnAnimator.addUpdateListener(animation -> {
            float fraction = (float) animation.getAnimatedValue();
            joystickX = centerX + (startX - centerX) * fraction;
            joystickY = centerY + (startY - centerY) * fraction;
            invalidate();
        });
        returnAnimator.start();
    }

    public void setStickLabel(String label) {
        this.stickLabel = label;
        invalidate();
    }

    public void setSprintActive(boolean active, String badge) {
        boolean changed = (this.isSprintActive != active)
                || (badge != null && !badge.equals(this.sprintBadge));
        this.isSprintActive = active;
        if (badge != null && !badge.isEmpty()) {
            this.sprintBadge = badge;
        }
        if (changed) {
            invalidate();
        }
    }

    public void setFeedbackEngine(HapticAudioFeedback feedbackEngine) {
        this.feedbackEngine = feedbackEngine;
    }

    public void setSkinColors(int baseColor, int capColor, int strokeColor, int accentColor) {
        this.defaultStrokeColor = strokeColor;
        this.accentColor = accentColor;
        if (basePaint != null) basePaint.setColor(baseColor);
        if (capBasePaint != null) capBasePaint.setColor(capColor);
        if (capStrokePaint != null) capStrokePaint.setColor(strokeColor);
        if (ringPaint != null) ringPaint.setColor(strokeColor);
        if (vectorLinePaint != null) {
            vectorLinePaint.setColor(Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)));
        }
        invalidate();
    }

    public void setOnJoystickMoveListener(OnJoystickMoveListener listener) {
        this.moveListener = listener;
    }

    public void setOnStickClickListener(OnStickClickListener listener) {
        this.clickListener = listener;
    }
}
