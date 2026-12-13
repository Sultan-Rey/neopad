package com.majorware.neopad;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.majorware.neopad.databinding.FragmentControllerBinding;

public class ControllerFragment extends Fragment implements HIDService.ConnectionListener, BleHidService.BleConnectionListener, MainActivity.HardwareKeyHandler {

    private static final String TAG = "ControllerFragment";

    // Masques 16 bits conformes au descripteur HID
    private static final int MASK_BTN_A = 1;          // Bit 0 (0x0001)
    private static final int MASK_BTN_B = 1 << 1;     // Bit 1 (0x0002)
    private static final int MASK_BTN_X = 1 << 2;     // Bit 2 (0x0004)
    private static final int MASK_BTN_Y = 1 << 3;     // Bit 3 (0x0008)
    private static final int MASK_BTN_L1 = 1 << 4;    // Bit 4 (0x0010)
    private static final int MASK_BTN_R1 = 1 << 5;    // Bit 5 (0x0020)
    private static final int MASK_BTN_L2 = 1 << 6;    // Bit 6 (0x0040)
    private static final int MASK_BTN_R2 = 1 << 7;    // Bit 7 (0x0080)
    private static final int MASK_BTN_SELECT = 1 << 8;// Bit 8 (0x0100)
    private static final int MASK_BTN_START = 1 << 9; // Bit 9 (0x0200)
    private static final int MASK_BTN_L3 = 1 << 10;   // Bit 10 (0x0400 - Stick Gauche Clic)
    private static final int MASK_BTN_R3 = 1 << 11;   // Bit 11 (0x0800 - Stick Droit Clic)
    private static final int MASK_DPAD_UP = 1 << 12;   // Bit 12 (0x1000 - Croix Haut)
    private static final int MASK_DPAD_DOWN = 1 << 13; // Bit 13 (0x2000 - Croix Bas)
    private static final int MASK_DPAD_LEFT = 1 << 14; // Bit 14 (0x4000 - Croix Gauche)
    private static final int MASK_DPAD_RIGHT = 1 << 15;// Bit 15 (0x8000 - Croix Droite)

    private FragmentControllerBinding binding;
    private HIDService hidService;
    private BleHidService bleHidService;
    private PadPreferences padPreferences;
    private GyroAimController gyroAimController;
    private HapticAudioFeedback feedbackEngine;

    // État courant multi-touch
    private int currentButtonsState = 0;
    private byte leftX = 0;
    private byte leftY = 0;
    private byte rightStickRawX = 0;
    private byte rightStickRawY = 0;
    private byte rightX = 0;
    private byte rightY = 0;
    private boolean isDpadMode = false;

    // Suivi des directions D-Pad émulées par le stick gauche (hystérésis pour menus PES)
    private boolean stickDpadUp = false;
    private boolean stickDpadDown = false;
    private boolean stickDpadLeft = false;
    private boolean stickDpadRight = false;

    // Auto-Sprint intuitif sur le stick gauche (poussée soutenue vers l'extérieur -> R1 / R2 / L3)
    private static final float AUTO_SPRINT_ENGAGE_THRESHOLD = 0.90f;
    private static final float AUTO_SPRINT_RELEASE_THRESHOLD = 0.72f;
    private static final long AUTO_SPRINT_HOLD_MS = 220L;
    private final Handler sprintHandler = new Handler(Looper.getMainLooper());
    private boolean autoSprintActive = false;
    private boolean autoSprintPending = false;
    private final Runnable activateAutoSprintRunnable = () -> {
        autoSprintPending = false;
        if (!isAdded() || binding == null || isDpadMode) return;
        if (padPreferences == null || !padPreferences.isAutoSprintEnabled()) return;
        if (!autoSprintActive) {
            autoSprintActive = true;
            String sprintBtn = padPreferences.getAutoSprintButton();
            binding.joystickLeft.setSprintActive(true, sprintBtn);
            updateAutoSprintButtonVisual(true);
            if (feedbackEngine != null) {
                feedbackEngine.onHeavyPress(binding.joystickLeft);
            }
            sendCurrentState(true);
        }
    };

    // Anti-saturation Bluetooth HID (déduplication + cadence ~70Hz sur l'analogique)
    private static final long MIN_ANALOG_INTERVAL_MS = 14L;
    private int lastSentButtons = -1;
    private byte lastSentLeftX = 0;
    private byte lastSentLeftY = 0;
    private byte lastSentRightX = 0;
    private byte lastSentRightY = 0;
    private long lastReportSentTimeMs = 0L;

    public ControllerFragment() {
        // Requis
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentControllerBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        padPreferences = new PadPreferences(requireContext());
        gyroAimController = new GyroAimController(requireContext(), padPreferences);
        feedbackEngine = new HapticAudioFeedback(requireContext(), padPreferences);

        // Application du Skin / Thème actif
        PadSkin activeSkin = SkinManager.getInstance().getActiveSkin(padPreferences);
        SkinManager.getInstance().applySkinToController(requireContext(), binding, activeSkin);

        // 1. Obtention de l'instance Singleton du service HID, BLE HID ou Mode Wi-Fi
        if (padPreferences.isWifiMode()) {
            if (binding != null) {
                binding.tvControllerStatus.setText(getString(R.string.controller_status_wifi, padPreferences.getWifiHost()));
                binding.statusIndicatorDot.setBackgroundTintList(
                        ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_green, null))
                );
            }
        } else if (padPreferences.isBleMode()) {
            bleHidService = BleHidService.getInstance(requireContext());
            bleHidService.addListener(this);
            bleHidService.start();
            updateBleConnectionUI(bleHidService.getStatus(), bleHidService.getActiveHost());
        } else {
            try {
                hidService = HIDService.getInstance(requireContext());
                hidService.addConnectionListener(this);
                updateConnectionUI(hidService.getHostDevice(), hidService.isConnected());
            } catch (HIDService.BluetoothUnavailableException e) {
                Log.w(TAG, "Bluetooth non disponible", e);
                if (binding != null) {
                    binding.tvControllerStatus.setText(R.string.controller_status_bt_off);
                    binding.statusIndicatorDot.setBackgroundTintList(
                            ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_red, null))
                    );
                }
            }
        }

        // 2. Bouton Retour avec Interstitiel naturel AdMob en fin de partie
        binding.btnBack.setOnClickListener(v -> {
            feedbackEngine.onButtonPress(v);
            Runnable navigateBack = () -> {
                if (!isAdded()) return;
                FragmentManager fragmentManager = getParentFragmentManager();
                if (fragmentManager.getBackStackEntryCount() > 0) {
                    fragmentManager.popBackStack();
                } else {
                    fragmentManager.beginTransaction()
                            .replace(R.id.main, new MenuFragment())
                            .commit();
                }
            };
            AdManager.getInstance().showInterstitialIfReady(getActivity(), padPreferences, navigateBack);
        });

        // Bouton Boutique de Skins
        binding.btnChangeSkin.setOnClickListener(v -> {
            feedbackEngine.onButtonPress(v);
            getParentFragmentManager().beginTransaction()
                    .replace(R.id.main, new SkinStoreFragment())
                    .addToBackStack(null)
                    .commit();
        });

        // Bouton Mode Édition de Disposition (Repositionnement des contrôles)
        setupLayoutEditor();

        // 3. Commutateur Mode Gauche (Stick vs D-Pad)
        binding.btnToggleLeftMode.setOnClickListener(v -> {
            feedbackEngine.onHeavyPress(v);
            deactivateAutoSprint();
            isDpadMode = !isDpadMode;
            synchronized (this) {
                leftX = 0;
                leftY = 0;
                stickDpadUp = false;
                stickDpadDown = false;
                stickDpadLeft = false;
                stickDpadRight = false;
                currentButtonsState &= ~(MASK_DPAD_UP | MASK_DPAD_DOWN | MASK_DPAD_LEFT | MASK_DPAD_RIGHT);
            }
            if (isDpadMode) {
                binding.joystickLeft.setVisibility(View.GONE);
                binding.dpadLeft.setVisibility(View.VISIBLE);
                binding.btnToggleLeftMode.setText(R.string.controller_mode_dpad);
            } else {
                binding.dpadLeft.setVisibility(View.GONE);
                binding.joystickLeft.setVisibility(View.VISIBLE);
                binding.btnToggleLeftMode.setText(R.string.controller_mode_stick);
            }
            sendCurrentState(true);
        });

        // 4. Configuration Croix Directionnelle D-Pad
        binding.dpadLeft.setFeedbackEngine(feedbackEngine);
        binding.dpadLeft.setOnDPadListener((up, down, left, right) -> {
            synchronized (this) {
                if (up) currentButtonsState |= MASK_DPAD_UP;
                else currentButtonsState &= ~MASK_DPAD_UP;

                if (down) currentButtonsState |= MASK_DPAD_DOWN;
                else currentButtonsState &= ~MASK_DPAD_DOWN;

                if (left) currentButtonsState |= MASK_DPAD_LEFT;
                else currentButtonsState &= ~MASK_DPAD_LEFT;

                if (right) currentButtonsState |= MASK_DPAD_RIGHT;
                else currentButtonsState &= ~MASK_DPAD_RIGHT;

                // Émulation universelle : mappe aussi sur les axes pour compatibilité jeux 100%
                leftX = (byte) (right ? 127 : (left ? -127 : 0));
                leftY = (byte) (down ? 127 : (up ? -127 : 0));
            }
            sendCurrentState(true);
        });

        // 5. Boutons d'action ABXY intelligents (proximité magnétique + lueur autour du doigt)
        binding.abxyContainer.clearButtons();
        binding.abxyContainer.registerButton(binding.buttonA, MASK_BTN_A, activeSkin.getBtnAStrokeColor());
        binding.abxyContainer.registerButton(binding.buttonB, MASK_BTN_B, activeSkin.getBtnBStrokeColor());
        binding.abxyContainer.registerButton(binding.buttonX, MASK_BTN_X, activeSkin.getBtnXStrokeColor());
        binding.abxyContainer.registerButton(binding.buttonY, MASK_BTN_Y, activeSkin.getBtnYStrokeColor());
        binding.abxyContainer.setOnActionButtonListener((buttonMask, pressed, buttonView) -> {
            if (pressed) {
                feedbackEngine.onButtonPress(buttonView);
            }
            synchronized (this) {
                if (pressed) {
                    currentButtonsState |= buttonMask;
                } else {
                    currentButtonsState &= ~buttonMask;
                }
            }
            sendCurrentState(true);
        });

        // 6. Gâchettes L1/L2 et R1/R2
        setupButton(binding.buttonL1, MASK_BTN_L1);
        setupButton(binding.buttonL2, MASK_BTN_L2);
        setupButton(binding.buttonR1, MASK_BTN_R1);
        setupButton(binding.buttonR2, MASK_BTN_R2);

        // 7. Commandes Select et Start
        setupButton(binding.buttonSelect, MASK_BTN_SELECT);
        setupButton(binding.buttonStart, MASK_BTN_START);

        // 8. Joysticks analogiques avec support de clic L3 et R3 + navigation PES
        binding.joystickLeft.setFeedbackEngine(feedbackEngine);
        binding.joystickLeft.setStickLabel("L3");
        binding.joystickLeft.setOnJoystickMoveListener((xPercent, yPercent) -> {
            if (!isDpadMode) {
                boolean dpadChanged = false;
                boolean returnedToCenter = (xPercent == 0f && yPercent == 0f);

                synchronized (this) {
                    leftX = (byte) Math.round(xPercent * 127);
                    leftY = (byte) Math.round(yPercent * 127);

                    if (padPreferences.isStickDpadSyncEnabled()) {
                        // Hystérésis : active à >= 50%, relâche à <= 32% (navigation fluide menus PES)
                        boolean newLeft = stickDpadLeft ? (xPercent <= -0.32f) : (xPercent <= -0.50f);
                        boolean newRight = stickDpadRight ? (xPercent >= 0.32f) : (xPercent >= 0.50f);
                        boolean newUp = stickDpadUp ? (yPercent <= -0.32f) : (yPercent <= -0.50f);
                        boolean newDown = stickDpadDown ? (yPercent >= 0.32f) : (yPercent >= 0.50f);

                        if (newLeft != stickDpadLeft || newRight != stickDpadRight
                                || newUp != stickDpadUp || newDown != stickDpadDown) {
                            boolean newlyActivated = (newLeft && !stickDpadLeft) || (newRight && !stickDpadRight)
                                    || (newUp && !stickDpadUp) || (newDown && !stickDpadDown);
                            stickDpadLeft = newLeft;
                            stickDpadRight = newRight;
                            stickDpadUp = newUp;
                            stickDpadDown = newDown;
                            dpadChanged = true;

                            if (newUp) currentButtonsState |= MASK_DPAD_UP;
                            else currentButtonsState &= ~MASK_DPAD_UP;

                            if (newDown) currentButtonsState |= MASK_DPAD_DOWN;
                            else currentButtonsState &= ~MASK_DPAD_DOWN;

                            if (newLeft) currentButtonsState |= MASK_DPAD_LEFT;
                            else currentButtonsState &= ~MASK_DPAD_LEFT;

                            if (newRight) currentButtonsState |= MASK_DPAD_RIGHT;
                            else currentButtonsState &= ~MASK_DPAD_RIGHT;

                            if (newlyActivated && feedbackEngine != null) {
                                feedbackEngine.onDirectionTick(binding.joystickLeft);
                            }
                        }
                    }
                }
                sendCurrentState(dpadChanged || returnedToCenter);
                updateAutoSprintForStick(xPercent, yPercent);
            }
        });
        binding.joystickLeft.setOnStickClickListener(pressed -> {
            synchronized (this) {
                if (pressed) {
                    currentButtonsState |= MASK_BTN_L3;
                } else {
                    currentButtonsState &= ~MASK_BTN_L3;
                }
            }
            sendCurrentState(true);
        });

        binding.joystickRight.setFeedbackEngine(feedbackEngine);
        binding.joystickRight.setStickLabel("R3");
        binding.joystickRight.setOnJoystickMoveListener((xPercent, yPercent) -> {
            boolean returnedToCenter = (xPercent == 0f && yPercent == 0f);
            synchronized (this) {
                rightStickRawX = (byte) Math.round(xPercent * 127);
                rightStickRawY = (byte) Math.round(yPercent * 127);
                rightX = rightStickRawX;
                rightY = rightStickRawY;
            }
            sendCurrentState(returnedToCenter);
        });
        binding.joystickRight.setOnStickClickListener(pressed -> {
            synchronized (this) {
                if (pressed) {
                    currentButtonsState |= MASK_BTN_R3;
                } else {
                    currentButtonsState &= ~MASK_BTN_R3;
                }
            }
            sendCurrentState(true);
        });
    }

    /**
     * Démarrage du gyroscope avec filtrage et visée assistée
     */
    private void startGyroscopeIfEnabled() {
        if (gyroAimController != null && padPreferences.isGyroEnabled()) {
            gyroAimController.start((deltaYaw, deltaPitch) -> {
                // Si l'option "Sur L2 uniquement" est active, vérifier si L2 est maintenu
                if (padPreferences.isGyroTriggerOnly()) {
                    boolean isL2Pressed = (currentButtonsState & MASK_BTN_L2) != 0;
                    if (!isL2Pressed) return;
                }

                // Addition de la visée gyroscopique au stick droit
                int targetX = rightStickRawX + Math.round(deltaYaw);
                int targetY = rightStickRawY + Math.round(deltaPitch);

                rightX = (byte) Math.max(-127, Math.min(127, targetX));
                rightY = (byte) Math.max(-127, Math.min(127, targetY));

                sendCurrentState(false);
            });
        }
    }

    /**
     * Interception des boutons de volume physiques du téléphone
     */
    @Override
    public boolean onHardwareKeyEvent(KeyEvent event) {
        if (!padPreferences.isVolumeTriggersEnabled()) {
            return false;
        }

        int keyCode = event.getKeyCode();
        if (keyCode != KeyEvent.KEYCODE_VOLUME_DOWN && keyCode != KeyEvent.KEYCODE_VOLUME_UP) {
            return false;
        }

        boolean inverted = padPreferences.isVolumeInverted();
        int targetMask;
        View targetButton;

        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            targetMask = inverted ? MASK_BTN_R1 : MASK_BTN_L1;
            targetButton = inverted ? binding.buttonR1 : binding.buttonL1;
        } else {
            targetMask = inverted ? MASK_BTN_L1 : MASK_BTN_R1;
            targetButton = inverted ? binding.buttonL1 : binding.buttonR1;
        }

        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) {
                if (targetButton != null) targetButton.setPressed(true);
                if (feedbackEngine != null) {
                    feedbackEngine.onButtonPress(targetButton != null ? targetButton : getView());
                }
                synchronized (this) {
                    currentButtonsState |= targetMask;
                }
                sendCurrentState(true);
            }
            return true;
        } else if (event.getAction() == KeyEvent.ACTION_UP) {
            if (targetButton != null) targetButton.setPressed(false);
            synchronized (this) {
                currentButtonsState &= ~targetMask;
            }
            sendCurrentState(true);
            return true;
        }
        return false;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupButton(View button, int buttonMask) {
        final boolean isMenuButton = (buttonMask == MASK_BTN_SELECT || buttonMask == MASK_BTN_START);
        final long[] downTimeHolder = new long[]{0L};

        button.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (v.getParent() != null) {
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    downTimeHolder[0] = android.os.SystemClock.elapsedRealtime();
                    v.setPressed(true);
                    if (feedbackEngine != null) {
                        feedbackEngine.onButtonPress(v);
                    }
                    synchronized (this) {
                        currentButtonsState |= buttonMask;
                    }
                    sendCurrentState(true);
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_CANCEL:
                    long elapsed = android.os.SystemClock.elapsedRealtime() - downTimeHolder[0];
                    long minHoldMs = isMenuButton ? 60L : 0L;
                    long remainingDelay = Math.max(0L, minHoldMs - elapsed);

                    Runnable releaseAction = () -> {
                        v.setPressed(false);
                        synchronized (ControllerFragment.this) {
                            currentButtonsState &= ~buttonMask;
                        }
                        sendCurrentState(true);
                    };

                    if (remainingDelay > 0L) {
                        v.postDelayed(releaseAction, remainingDelay);
                    } else {
                        releaseAction.run();
                    }
                    return true;
            }
            return false;
        });
    }

    private int getAutoSprintMask() {
        if (padPreferences == null) return MASK_BTN_R1;
        String btn = padPreferences.getAutoSprintButton();
        if (PadPreferences.SPRINT_BTN_R2.equals(btn)) return MASK_BTN_R2;
        if (PadPreferences.SPRINT_BTN_L3.equals(btn)) return MASK_BTN_L3;
        return MASK_BTN_R1;
    }

    private void updateAutoSprintButtonVisual(boolean pressed) {
        if (binding == null || padPreferences == null) return;
        String btn = padPreferences.getAutoSprintButton();
        if (PadPreferences.SPRINT_BTN_R2.equals(btn)) {
            binding.buttonR2.setPressed(pressed || (currentButtonsState & MASK_BTN_R2) != 0);
        } else if (PadPreferences.SPRINT_BTN_R1.equals(btn)) {
            binding.buttonR1.setPressed(pressed || (currentButtonsState & MASK_BTN_R1) != 0);
        }
    }

    private void updateAutoSprintForStick(float xPercent, float yPercent) {
        if (padPreferences == null || !padPreferences.isAutoSprintEnabled()) {
            deactivateAutoSprint();
            return;
        }
        float mag = (float) Math.hypot(xPercent, yPercent);
        if (mag >= AUTO_SPRINT_ENGAGE_THRESHOLD) {
            if (!autoSprintActive && !autoSprintPending) {
                autoSprintPending = true;
                sprintHandler.postDelayed(activateAutoSprintRunnable, AUTO_SPRINT_HOLD_MS);
            }
        } else if (mag < AUTO_SPRINT_RELEASE_THRESHOLD) {
            deactivateAutoSprint();
        }
    }

    private void deactivateAutoSprint() {
        sprintHandler.removeCallbacks(activateAutoSprintRunnable);
        autoSprintPending = false;
        if (autoSprintActive) {
            autoSprintActive = false;
            if (binding != null) {
                binding.joystickLeft.setSprintActive(false, null);
                updateAutoSprintButtonVisual(false);
            }
            sendCurrentState(true);
        }
    }

    private void setupLayoutEditor() {
        binding.layoutEditOverlay.clearControls();
        binding.layoutEditOverlay.registerControl("left_stick", "STICK G", binding.leftControlsContainer, binding.btnToggleLeftMode);
        binding.layoutEditOverlay.registerControl("right_stick", "STICK D", binding.joystickRight, null);
        binding.layoutEditOverlay.registerControl("abxy", "A B X Y", binding.abxyContainer, null);
        binding.layoutEditOverlay.registerControl("left_triggers", "L2 / L1", binding.leftTriggersGroup, null);
        binding.layoutEditOverlay.registerControl("right_triggers", "R1 / R2", binding.rightTriggersGroup, null);
        binding.layoutEditOverlay.registerControl("menu_buttons", "SELECT / START", binding.menuButtonsContainer, null);

        binding.layoutEditOverlay.setOnPositionChangedListener((controlId, dxRatio, dyRatio) -> {
            if (padPreferences != null) {
                padPreferences.saveControlOffset(controlId, dxRatio, dyRatio);
            }
        });

        binding.btnEditLayout.setOnClickListener(v -> {
            feedbackEngine.onButtonPress(v);
            setLayoutEditMode(true);
        });

        binding.btnDoneLayout.setOnClickListener(v -> {
            feedbackEngine.onButtonPress(v);
            setLayoutEditMode(false);
        });

        binding.btnResetLayout.setOnClickListener(v -> {
            feedbackEngine.onHeavyPress(v);
            if (padPreferences != null) {
                padPreferences.resetCustomLayout();
            }
            applySavedLayoutOffsets();
            binding.layoutEditOverlay.invalidate();
        });

        binding.controllerContainer.post(this::applySavedLayoutOffsets);
    }

    private void setLayoutEditMode(boolean enabled) {
        if (binding == null) return;
        if (enabled) {
            deactivateAutoSprint();
            binding.abxyContainer.releaseAllPointers();
            synchronized (this) {
                currentButtonsState = 0;
                leftX = 0;
                leftY = 0;
                rightX = 0;
                rightY = 0;
                stickDpadUp = false;
                stickDpadDown = false;
                stickDpadLeft = false;
                stickDpadRight = false;
            }
            sendCurrentState(true);
        }
        binding.layoutEditOverlay.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.layoutEditBanner.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.statusBadge.setVisibility(enabled ? View.INVISIBLE : View.VISIBLE);
    }

    private void applySavedLayoutOffsets() {
        if (binding == null || padPreferences == null) return;
        int w = binding.controllerContainer.getWidth();
        int h = binding.controllerContainer.getHeight();
        if (w <= 0 || h <= 0) return;

        applyOffset(binding.leftControlsContainer, binding.btnToggleLeftMode, "left_stick", w, h);
        applyOffset(binding.joystickRight, null, "right_stick", w, h);
        applyOffset(binding.abxyContainer, null, "abxy", w, h);
        applyOffset(binding.leftTriggersGroup, null, "left_triggers", w, h);
        applyOffset(binding.rightTriggersGroup, null, "right_triggers", w, h);
        applyOffset(binding.menuButtonsContainer, null, "menu_buttons", w, h);
    }

    private void applyOffset(View target, @Nullable View companion, String id, int containerW, int containerH) {
        float tx = padPreferences.getControlOffsetX(id) * containerW;
        float ty = padPreferences.getControlOffsetY(id) * containerH;
        target.setTranslationX(tx);
        target.setTranslationY(ty);
        if (companion != null) {
            companion.setTranslationX(tx);
            companion.setTranslationY(ty);
        }
    }

    private synchronized void sendCurrentState(boolean force) {
        if (!isAdded()) return;

        int effectiveButtons = currentButtonsState | (autoSprintActive ? getAutoSprintMask() : 0);

        boolean stateChanged = (effectiveButtons != lastSentButtons)
                || (leftX != lastSentLeftX)
                || (leftY != lastSentLeftY)
                || (rightX != lastSentRightX)
                || (rightY != lastSentRightY);

        if (!stateChanged) return;

        long now = android.os.SystemClock.elapsedRealtime();
        boolean buttonsChanged = (effectiveButtons != lastSentButtons);
        if (!force && !buttonsChanged && (now - lastReportSentTimeMs) < MIN_ANALOG_INTERVAL_MS) {
            return;
        }

        lastSentButtons = effectiveButtons;
        lastSentLeftX = leftX;
        lastSentLeftY = leftY;
        lastSentRightX = rightX;
        lastSentRightY = rightY;
        lastReportSentTimeMs = now;

        if (padPreferences != null && padPreferences.isWifiMode()) {
            WifiGamepadService.getInstance(requireContext()).sendReport(
                    effectiveButtons,
                    leftX,
                    leftY,
                    rightX,
                    rightY
            );
            return;
        }

        if (padPreferences != null && padPreferences.isBleMode()) {
            if (bleHidService != null) {
                bleHidService.sendReport(
                        effectiveButtons,
                        leftX,
                        leftY,
                        rightX,
                        rightY
                );
            }
            return;
        }

        if (hidService == null || !hidService.isConnected()) return;
        try {
            hidService.sendReport(
                    effectiveButtons,
                    leftX,
                    leftY,
                    rightX,
                    rightY
            );
        } catch (HIDService.HIDException e) {
            Log.w(TAG, "HID non initialisé: " + e.getMessage());
        }
    }

    private void updateConnectionUI(BluetoothDevice device, boolean connected) {
        if (binding == null || !isAdded()) return;

        if (padPreferences != null && padPreferences.isWifiMode()) {
            binding.tvControllerStatus.setText(getString(R.string.controller_status_wifi, padPreferences.getWifiHost()));
            binding.statusIndicatorDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_green, null))
            );
            return;
        }

        if (connected && device != null) {
            String name = "HOST";
            if (HIDService.hasBluetoothConnectPermission(requireContext())) {
                if (device.getName() != null) name = device.getName().toUpperCase();
            }
            binding.tvControllerStatus.setText(getString(R.string.controller_status_connected, name));
            binding.statusIndicatorDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_cyan, null))
            );
        } else if (hidService != null && (hidService.isHidUnsupported()
                || hidService.getHidStatus() == HIDService.HidStatus.REGISTRATION_FAILED)) {
            binding.tvControllerStatus.setText(R.string.controller_status_hid_unsupported);
            binding.statusIndicatorDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_red, null))
            );
        } else {
            binding.tvControllerStatus.setText(R.string.controller_status_waiting);
            binding.statusIndicatorDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_yellow, null))
            );
        }
    }

    private void updateBleConnectionUI(BleHidService.BleStatus status, BluetoothDevice device) {
        if (binding == null || !isAdded()) return;
        if (status == BleHidService.BleStatus.CONNECTED && device != null) {
            String name = "HOST";
            if (HIDService.hasBluetoothConnectPermission(requireContext()) && device.getName() != null) {
                name = device.getName().toUpperCase();
            }
            binding.tvControllerStatus.setText(getString(R.string.controller_status_ble_connected, name));
            binding.statusIndicatorDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_green, null))
            );
        } else if (status == BleHidService.BleStatus.ADVERTISING || status == BleHidService.BleStatus.STARTING) {
            binding.tvControllerStatus.setText(R.string.controller_status_ble_advertising);
            binding.statusIndicatorDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_cyan, null))
            );
        } else if (status == BleHidService.BleStatus.UNSUPPORTED || status == BleHidService.BleStatus.ERROR) {
            binding.tvControllerStatus.setText(R.string.controller_status_ble_unsupported);
            binding.statusIndicatorDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_red, null))
            );
        } else {
            binding.tvControllerStatus.setText(R.string.controller_status_bt_off);
            binding.statusIndicatorDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_red, null))
            );
        }
    }

    @Override
    public void onBleStatusChanged(BleHidService.BleStatus status, BluetoothDevice device) {
        if (padPreferences != null && padPreferences.isBleMode()) {
            updateBleConnectionUI(status, device);
        }
    }

    @Override
    public void onConnectionStateChanged(BluetoothDevice device, boolean connected) {
        updateConnectionUI(device, connected);
    }

    @Override
    public void onAppStatusChanged(boolean registered) {
        if (hidService != null) {
            updateConnectionUI(hidService.getHostDevice(), hidService.isConnected());
        }
    }

    @Override
    public void onHidStatusChanged(HIDService.HidStatus status) {
        if (hidService != null) {
            updateConnectionUI(hidService.getHostDevice(), hidService.isConnected());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        enableImmersiveMode();
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).setHardwareKeyHandler(this);
        }
        if (padPreferences != null && padPreferences.isBleMode()) {
            if (bleHidService == null) {
                bleHidService = BleHidService.getInstance(requireContext());
                bleHidService.addListener(this);
            }
            bleHidService.start();
            updateBleConnectionUI(bleHidService.getStatus(), bleHidService.getActiveHost());
        } else if (padPreferences != null && !padPreferences.isWifiMode()) {
            if (hidService == null) {
                try {
                    hidService = HIDService.getInstance(requireContext());
                    hidService.addConnectionListener(this);
                } catch (HIDService.BluetoothUnavailableException ignored) {
                }
            }
            if (hidService != null) {
                hidService.ensureRegistered();
                hidService.checkConnectedDevices();
                if (!hidService.isConnected()) {
                    hidService.tryAutoConnectBondedDevice();
                }
                updateConnectionUI(hidService.getHostDevice(), hidService.isConnected());
            }
        }
        startGyroscopeIfEnabled();
    }

    @Override
    public void onPause() {
        super.onPause();
        disableImmersiveMode();
        deactivateAutoSprint();
        if (binding != null) {
            binding.abxyContainer.releaseAllPointers();
        }
        synchronized (this) {
            currentButtonsState = 0;
            leftX = 0;
            leftY = 0;
            rightX = 0;
            rightY = 0;
            stickDpadUp = false;
            stickDpadDown = false;
            stickDpadLeft = false;
            stickDpadRight = false;
        }
        sendCurrentState(true);
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).setHardwareKeyHandler(null);
        }
        if (gyroAimController != null) {
            gyroAimController.stop();
        }
    }

    private void enableImmersiveMode() {
        if (getActivity() == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = getActivity().getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            @SuppressWarnings("deprecation")
            View decorView = getActivity().getWindow().getDecorView();
            decorView.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            );
        }
    }

    private void disableImmersiveMode() {
        if (getActivity() == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = getActivity().getWindow().getInsetsController();
            if (controller != null) {
                controller.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
            }
        } else {
            @SuppressWarnings("deprecation")
            View decorView = getActivity().getWindow().getDecorView();
            decorView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        sprintHandler.removeCallbacksAndMessages(null);
        if (hidService != null) {
            hidService.removeConnectionListener(this);
        }
        if (bleHidService != null) {
            bleHidService.removeListener(this);
        }
        if (gyroAimController != null) {
            gyroAimController.stop();
        }
        if (feedbackEngine != null) {
            feedbackEngine.release();
            feedbackEngine = null;
        }
        binding = null;
    }
}
