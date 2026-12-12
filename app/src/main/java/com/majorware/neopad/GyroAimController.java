package com.majorware.neopad;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

public class GyroAimController implements SensorEventListener {

    public interface OnGyroAimListener {
        void onGyroDelta(float deltaX, float deltaY);
    }

    private final SensorManager sensorManager;
    private final Sensor gyroscope;
    private final PadPreferences preferences;
    private OnGyroAimListener listener;

    private boolean isRunning = false;
    private static final float DEADZONE = 0.04f; // rad/s pour éviter la dérive à l'arrêt

    public GyroAimController(Context context, PadPreferences preferences) {
        this.sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        this.preferences = preferences;
        if (sensorManager != null) {
            this.gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        } else {
            this.gyroscope = null;
        }
    }

    public boolean isSupported() {
        return gyroscope != null;
    }

    public void start(OnGyroAimListener listener) {
        if (!isSupported() || isRunning) return;
        this.listener = listener;
        sensorManager.registerListener(this, gyroscope, SensorManager.SENSOR_DELAY_GAME);
        isRunning = true;
    }

    public void stop() {
        if (!isRunning) return;
        sensorManager.unregisterListener(this);
        isRunning = false;
        this.listener = null;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_GYROSCOPE || listener == null) return;

        // Vitesse angulaire (rad/s)
        // En mode paysage fixe d'Android :
        // event.values[0] = axe X
        // event.values[1] = axe Y
        // event.values[2] = axe Z (lacet / rotation horizontale)
        float rawX = event.values[0];
        float rawY = event.values[1];
        float rawZ = event.values[2];

        // Application du deadzone anti-dérive
        if (Math.abs(rawX) < DEADZONE) rawX = 0;
        if (Math.abs(rawY) < DEADZONE) rawY = 0;
        if (Math.abs(rawZ) < DEADZONE) rawZ = 0;

        if (rawX == 0 && rawY == 0 && rawZ == 0) {
            return;
        }

        // En mode Paysage standard (écran tourné à 90°) :
        // - Tourner le téléphone vers la gauche / droite correspond principalement à rawZ (ou rawY)
        // - Incliner vers le haut / bas correspond à rawX
        float sensitivityFactor = preferences.getGyroSensitivity() * 4.5f;

        float deltaYaw = -rawZ * sensitivityFactor;
        float deltaPitch = rawX * sensitivityFactor;

        if (preferences.isGyroInvertY()) {
            deltaPitch = -deltaPitch;
        }

        listener.onGyroDelta(deltaYaw, deltaPitch);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
