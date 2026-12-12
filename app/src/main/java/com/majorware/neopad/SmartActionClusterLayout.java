package com.majorware.neopad;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Conteneur intelligent pour les boutons d'action (A, B, X, Y) :
 * 1. Zone de proximité magnétique (Voronoi) : si le doigt se pose près d'un bouton,
 *    le bouton le plus proche est automatiquement activé (zéro zone morte).
 * 2. Multi-touch complet + glissement fluide du pouce (thumb-roll) d'un bouton à l'autre.
 * 3. Lueur néon radiale large + anneau lumineux autour du bouton et du point d'appui
 *    du doigt, dépassant largement sous le pouce pour confirmer visuellement l'appui.
 */
public class SmartActionClusterLayout extends ConstraintLayout {

    public interface OnActionButtonListener {
        void onActionButtonChanged(int buttonMask, boolean pressed, View buttonView);
    }

    private static class ButtonSlot {
        final View view;
        final int mask;
        int glowColor;
        int activePointerCount = 0;
        float glowIntensity = 0f; // 0..1
        float lastTouchX = -1f;
        float lastTouchY = -1f;
        ValueAnimator fadeAnimator;

        ButtonSlot(View view, int mask, int glowColor) {
            this.view = view;
            this.mask = mask;
            this.glowColor = glowColor;
        }

        float getCenterX() {
            return view.getX() + view.getWidth() * 0.5f;
        }

        float getCenterY() {
            return view.getY() + view.getHeight() * 0.5f;
        }

        float getRadius() {
            return Math.min(view.getWidth(), view.getHeight()) * 0.5f;
        }
    }

    private final List<ButtonSlot> slots = new ArrayList<>();
    private final SparseArray<ButtonSlot> pointerToSlot = new SparseArray<>();

    private final Paint glowFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint touchHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private OnActionButtonListener listener;
    private float maxCaptureRadiusPx;
    private float slideHysteresisPx;

    public SmartActionClusterLayout(@NonNull Context context) {
        super(context);
        init(context);
    }

    public SmartActionClusterLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public SmartActionClusterLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setClipChildren(false);
        setClipToPadding(false);
        setWillNotDraw(false);

        maxCaptureRadiusPx = dpToPx(context, 82f);
        slideHysteresisPx = dpToPx(context, 10f);

        glowFillPaint.setStyle(Paint.Style.FILL);

        glowRingPaint.setStyle(Paint.Style.STROKE);
        glowRingPaint.setStrokeWidth(dpToPx(context, 3.0f));

        touchHaloPaint.setStyle(Paint.Style.FILL);
    }

    public void clearButtons() {
        releaseAllPointers();
        slots.clear();
    }

    public void registerButton(View buttonView, int buttonMask, int glowColor) {
        if (buttonView == null) return;
        for (ButtonSlot slot : slots) {
            if (slot.view == buttonView) {
                slot.glowColor = glowColor;
                return;
            }
        }
        slots.add(new ButtonSlot(buttonView, buttonMask, glowColor));
    }

    public void updateButtonGlowColor(View buttonView, int glowColor) {
        for (ButtonSlot slot : slots) {
            if (slot.view == buttonView) {
                slot.glowColor = glowColor;
                invalidate();
                return;
            }
        }
    }

    public void setOnActionButtonListener(OnActionButtonListener listener) {
        this.listener = listener;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        // Intercepter tous les événements tactiles dans le cluster ABXY pour gérer
        // la proximité intelligente, le multi-touch et la lueur autour du doigt
        return !slots.isEmpty();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (slots.isEmpty()) {
            return super.onTouchEvent(event);
        }

        int action = event.getActionMasked();
        int actionIndex = event.getActionIndex();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int pointerId = event.getPointerId(actionIndex);
                float x = event.getX(actionIndex);
                float y = event.getY(actionIndex);
                ButtonSlot nearest = findNearestSlot(x, y, maxCaptureRadiusPx);
                if (nearest != null) {
                    assignPointerToSlot(pointerId, nearest, x, y);
                    return true;
                }
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                int count = event.getPointerCount();
                for (int i = 0; i < count; i++) {
                    int pointerId = event.getPointerId(i);
                    float x = event.getX(i);
                    float y = event.getY(i);
                    ButtonSlot currentSlot = pointerToSlot.get(pointerId);

                    if (currentSlot != null) {
                        currentSlot.lastTouchX = x;
                        currentSlot.lastTouchY = y;

                        // Glissement intelligent du pouce (thumb-roll) vers un bouton voisin
                        ButtonSlot candidate = findNearestSlot(x, y, maxCaptureRadiusPx);
                        if (candidate != null && candidate != currentSlot) {
                            float distCurrent = distanceToSlot(x, y, currentSlot);
                            float distCandidate = distanceToSlot(x, y, candidate);
                            if (distCandidate + slideHysteresisPx < distCurrent) {
                                releasePointer(pointerId);
                                assignPointerToSlot(pointerId, candidate, x, y);
                            }
                        }
                    } else {
                        // Si le doigt entre dans la zone magnétique en glissant
                        ButtonSlot nearest = findNearestSlot(x, y, maxCaptureRadiusPx * 0.85f);
                        if (nearest != null) {
                            assignPointerToSlot(pointerId, nearest, x, y);
                        }
                    }
                }
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int pointerId = event.getPointerId(actionIndex);
                releasePointer(pointerId);
                return true;
            }

            case MotionEvent.ACTION_CANCEL: {
                releaseAllPointers();
                return true;
            }
        }
        return true;
    }

    private ButtonSlot findNearestSlot(float x, float y, float maxRadius) {
        ButtonSlot best = null;
        float bestDist = maxRadius;

        for (ButtonSlot slot : slots) {
            if (slot.view.getVisibility() != View.VISIBLE || slot.view.getWidth() == 0) continue;
            float dist = distanceToSlot(x, y, slot);
            if (dist <= bestDist) {
                bestDist = dist;
                best = slot;
            }
        }
        return best;
    }

    private float distanceToSlot(float x, float y, ButtonSlot slot) {
        return (float) Math.hypot(x - slot.getCenterX(), y - slot.getCenterY());
    }

    private void assignPointerToSlot(int pointerId, ButtonSlot slot, float touchX, float touchY) {
        pointerToSlot.put(pointerId, slot);
        slot.lastTouchX = touchX;
        slot.lastTouchY = touchY;

        boolean wasInactive = (slot.activePointerCount == 0);
        slot.activePointerCount++;

        if (slot.fadeAnimator != null && slot.fadeAnimator.isRunning()) {
            slot.fadeAnimator.cancel();
        }
        slot.glowIntensity = 1.0f;

        if (wasInactive) {
            slot.view.setPressed(true);
            slot.view.animate().scaleX(1.08f).scaleY(1.08f).setDuration(60).start();
            if (listener != null) {
                listener.onActionButtonChanged(slot.mask, true, slot.view);
            }
        }
        invalidate();
    }

    private void releasePointer(int pointerId) {
        ButtonSlot slot = pointerToSlot.get(pointerId);
        if (slot == null) return;
        pointerToSlot.remove(pointerId);

        slot.activePointerCount = Math.max(0, slot.activePointerCount - 1);
        if (slot.activePointerCount == 0) {
            slot.view.setPressed(false);
            slot.view.animate().scaleX(1.0f).scaleY(1.0f).setDuration(90).start();
            startGlowFadeOut(slot);
            if (listener != null) {
                listener.onActionButtonChanged(slot.mask, false, slot.view);
            }
        }
        invalidate();
    }

    public void releaseAllPointers() {
        pointerToSlot.clear();
        for (ButtonSlot slot : slots) {
            if (slot.activePointerCount > 0) {
                slot.activePointerCount = 0;
                slot.view.setPressed(false);
                slot.view.setScaleX(1.0f);
                slot.view.setScaleY(1.0f);
                startGlowFadeOut(slot);
                if (listener != null) {
                    listener.onActionButtonChanged(slot.mask, false, slot.view);
                }
            }
        }
        invalidate();
    }

    private void startGlowFadeOut(ButtonSlot slot) {
        if (slot.fadeAnimator != null && slot.fadeAnimator.isRunning()) {
            slot.fadeAnimator.cancel();
        }
        slot.fadeAnimator = ValueAnimator.ofFloat(slot.glowIntensity, 0f);
        slot.fadeAnimator.setDuration(190);
        slot.fadeAnimator.setInterpolator(new DecelerateInterpolator());
        slot.fadeAnimator.addUpdateListener(anim -> {
            slot.glowIntensity = (float) anim.getAnimatedValue();
            invalidate();
        });
        slot.fadeAnimator.start();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        // 1. Halo néon large DERRIÈRE les boutons (déborde largement sous le pouce)
        for (ButtonSlot slot : slots) {
            if (slot.glowIntensity <= 0.01f || slot.view.getWidth() == 0) continue;

            float cx = slot.getCenterX();
            float cy = slot.getCenterY();
            float btnRadius = slot.getRadius();
            float auraRadius = btnRadius * (2.35f + 0.25f * slot.glowIntensity);

            int r = Color.red(slot.glowColor);
            int g = Color.green(slot.glowColor);
            int b = Color.blue(slot.glowColor);

            int coreAlpha = (int) (185 * slot.glowIntensity);
            int midAlpha = (int) (105 * slot.glowIntensity);

            // Halo principal centré sur le bouton
            RadialGradient btnGradient = new RadialGradient(
                    cx, cy, auraRadius,
                    new int[]{
                            Color.argb(coreAlpha, r, g, b),
                            Color.argb(midAlpha, r, g, b),
                            Color.argb(0, r, g, b)
                    },
                    new float[]{0.25f, 0.62f, 1.0f},
                    Shader.TileMode.CLAMP
            );
            glowFillPaint.setShader(btnGradient);
            canvas.drawCircle(cx, cy, auraRadius, glowFillPaint);

            // Halo secondaire centré sur le point d'appui exact du doigt
            if (slot.lastTouchX >= 0 && slot.lastTouchY >= 0) {
                float touchAuraRadius = btnRadius * (2.15f + 0.20f * slot.glowIntensity);
                RadialGradient touchGradient = new RadialGradient(
                        slot.lastTouchX, slot.lastTouchY, touchAuraRadius,
                        new int[]{
                                Color.argb((int) (150 * slot.glowIntensity), r, g, b),
                                Color.argb((int) (75 * slot.glowIntensity), r, g, b),
                                Color.argb(0, r, g, b)
                        },
                        new float[]{0.2f, 0.6f, 1.0f},
                        Shader.TileMode.CLAMP
                );
                touchHaloPaint.setShader(touchGradient);
                canvas.drawCircle(slot.lastTouchX, slot.lastTouchY, touchAuraRadius, touchHaloPaint);
            }
        }

        // 2. Dessin des boutons A, B, X, Y
        super.dispatchDraw(canvas);

        // 3. Anneau lumineux externe au-dessus (visible autour du bout du doigt)
        for (ButtonSlot slot : slots) {
            if (slot.glowIntensity <= 0.01f || slot.view.getWidth() == 0) continue;

            float cx = slot.getCenterX();
            float cy = slot.getCenterY();
            float btnRadius = slot.getRadius();

            int r = Color.red(slot.glowColor);
            int g = Color.green(slot.glowColor);
            int b = Color.blue(slot.glowColor);

            // Anneau lumineux élargi autour du bouton
            float ringRadius = btnRadius * (1.42f + 0.22f * (1f - slot.glowIntensity));
            glowRingPaint.setColor(Color.argb((int) (210 * slot.glowIntensity), r, g, b));
            canvas.drawCircle(cx, cy, ringRadius, glowRingPaint);

            // Second anneau très fin autour du point de contact du doigt si décalé
            if (slot.lastTouchX >= 0 && slot.lastTouchY >= 0) {
                float offset = (float) Math.hypot(slot.lastTouchX - cx, slot.lastTouchY - cy);
                if (offset > btnRadius * 0.25f) {
                    glowRingPaint.setColor(Color.argb((int) (140 * slot.glowIntensity), r, g, b));
                    canvas.drawCircle(slot.lastTouchX, slot.lastTouchY, btnRadius * 1.35f, glowRingPaint);
                }
            }
        }
    }

    private float dpToPx(Context context, float dp) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp,
                context.getResources().getDisplayMetrics()
        );
    }
}
