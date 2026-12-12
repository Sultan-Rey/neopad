package com.majorware.neopad;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.View;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Moteur unifié de retour haptique réel (Vibrator / VibratorManager)
 * et de clic sonore tactile ultra-faible latence (< 2ms) synthétisé en mémoire.
 * Fonctionne même si les paramètres système "Retour tactile" ou "Sons tactiles" sont désactivés.
 */
public class HapticAudioFeedback {

    private static final String TAG = "HapticAudioFeedback";

    private static final int SAMPLE_RATE = 22050;
    private static final int CLICK_DURATION_MS = 14;
    private static final int TICK_DURATION_MS = 9;

    private final Vibrator vibrator;
    private final PadPreferences prefs;
    private final ExecutorService audioExecutor = Executors.newSingleThreadExecutor();
    private AudioTrack clickTrack;
    private AudioTrack tickTrack;
    private volatile boolean released = false;

    public HapticAudioFeedback(Context context, PadPreferences prefs) {
        this.prefs = prefs;
        Context appContext = context.getApplicationContext();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm = (VibratorManager) appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            this.vibrator = (vm != null) ? vm.getDefaultVibrator() : null;
        } else {
            @SuppressWarnings("deprecation")
            Vibrator v = (Vibrator) appContext.getSystemService(Context.VIBRATOR_SERVICE);
            this.vibrator = v;
        }

        // Initialisation asynchrone des pistes audio réutilisables (zéro allocation à l'appui)
        audioExecutor.execute(() -> {
            if (released) return;
            short[] buttonClickPcm = synthesizeClick(CLICK_DURATION_MS, 1350.0, 260.0, 0.42);
            short[] lightTickPcm = synthesizeClick(TICK_DURATION_MS, 1750.0, 340.0, 0.28);
            clickTrack = createStaticTrack(buttonClickPcm);
            tickTrack = createStaticTrack(lightTickPcm);
        });
    }

    private AudioTrack createStaticTrack(short[] pcm) {
        try {
            int bufferBytes = pcm.length * 2;
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            AudioFormat format = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build();

            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            track.write(pcm, 0, pcm.length);
            return track;
        } catch (Exception e) {
            Log.w(TAG, "Impossible de créer la piste audio tactile: " + e.getMessage());
            return null;
        }
    }

    /**
     * Synthétise un clic tactile court et agréable (attaque rapide + décroissance exponentielle)
     */
    private short[] synthesizeClick(int durationMs, double highFreq, double bodyFreq, double gain) {
        int numSamples = (SAMPLE_RATE * durationMs) / 1000;
        short[] samples = new short[numSamples];
        for (int i = 0; i < numSamples; i++) {
            double t = (double) i / SAMPLE_RATE;
            double progress = (double) i / numSamples;
            double env = Math.exp(-progress * 7.0) * (1.0 - progress);
            double wave = 0.65 * Math.sin(2.0 * Math.PI * highFreq * t)
                    + 0.35 * Math.sin(2.0 * Math.PI * bodyFreq * t);
            double value = wave * env * gain;
            samples[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, value * Short.MAX_VALUE));
        }
        return samples;
    }

    /**
     * Retour franc pour l'appui d'un bouton (A, B, X, Y, L1/R1/L2/R2, Start, Select)
     */
    public void onButtonPress(View fallbackView) {
        if (prefs.isHapticsEnabled()) {
            vibratePulse(20, 225, fallbackView, HapticFeedbackConstants.VIRTUAL_KEY);
        }
        if (prefs.isSoundFeedbackEnabled()) {
            replayTrackAsync(true);
        }
    }

    /**
     * Retour plus marqué pour le clic stick (L3 / R3) ou changement de mode
     */
    public void onHeavyPress(View fallbackView) {
        if (prefs.isHapticsEnabled()) {
            vibratePulse(34, 255, fallbackView, HapticFeedbackConstants.LONG_PRESS);
        }
        if (prefs.isSoundFeedbackEnabled()) {
            replayTrackAsync(true);
        }
    }

    /**
     * Retour léger et précis pour un changement de direction (D-Pad / Stick)
     */
    public void onDirectionTick(View fallbackView) {
        if (prefs.isHapticsEnabled()) {
            vibratePulse(12, 170, fallbackView, HapticFeedbackConstants.CLOCK_TICK);
        }
        if (prefs.isSoundFeedbackEnabled()) {
            replayTrackAsync(false);
        }
    }

    private void vibratePulse(long durationMs, int amplitude, View fallbackView, int fallbackConstant) {
        boolean vibrated = false;
        if (vibrator != null && vibrator.hasVibrator()) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    int safeAmplitude = vibrator.hasAmplitudeControl()
                            ? Math.max(1, Math.min(255, amplitude))
                            : VibrationEffect.DEFAULT_AMPLITUDE;
                    VibrationEffect effect = VibrationEffect.createOneShot(durationMs, safeAmplitude);
                    vibrator.vibrate(effect);
                } else {
                    @SuppressWarnings("deprecation")
                    long d = durationMs;
                    vibrator.vibrate(d);
                }
                vibrated = true;
            } catch (Exception e) {
                Log.w(TAG, "Erreur vibration matérielle: " + e.getMessage());
            }
        }

        if (!vibrated && fallbackView != null) {
            try {
                fallbackView.performHapticFeedback(
                        fallbackConstant,
                        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                );
            } catch (Exception ignored) {
            }
        }
    }

    private void replayTrackAsync(final boolean heavyClick) {
        if (released) return;
        audioExecutor.execute(() -> {
            if (released) return;
            AudioTrack track = heavyClick ? clickTrack : tickTrack;
            if (track == null || track.getState() != AudioTrack.STATE_INITIALIZED) return;
            try {
                if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause();
                    track.flush();
                } else {
                    track.stop();
                }
                track.reloadStaticData();
                track.play();
            } catch (Exception e) {
                Log.v(TAG, "Erreur lecture clic audio: " + e.getMessage());
            }
        });
    }

    public void release() {
        released = true;
        audioExecutor.execute(() -> {
            releaseTrack(clickTrack);
            releaseTrack(tickTrack);
            clickTrack = null;
            tickTrack = null;
        });
        audioExecutor.shutdown();
    }

    private void releaseTrack(AudioTrack track) {
        if (track != null) {
            try {
                track.stop();
            } catch (Exception ignored) {
            }
            try {
                track.release();
            } catch (Exception ignored) {
            }
        }
    }
}
