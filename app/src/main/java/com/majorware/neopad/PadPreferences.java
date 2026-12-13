package com.majorware.neopad;

import android.content.Context;
import android.content.SharedPreferences;

public class PadPreferences {

    private static final String PREF_NAME = "neopad_preferences";

    private static final String KEY_VOLUME_TRIGGERS = "pref_volume_triggers";
    private static final String KEY_VOLUME_INVERT = "pref_volume_invert";
    private static final String KEY_HAPTICS = "pref_haptics";
    private static final String KEY_SOUND_FEEDBACK = "pref_sound_feedback";
    private static final String KEY_STICK_DPAD_SYNC = "pref_stick_dpad_sync";
    private static final String KEY_GYRO_ENABLED = "pref_gyro_enabled";
    private static final String KEY_GYRO_TRIGGER_ONLY = "pref_gyro_trigger_only";
    private static final String KEY_GYRO_SENSITIVITY = "pref_gyro_sensitivity";
    private static final String KEY_GYRO_INVERT_Y = "pref_gyro_invert_y";
    private static final String KEY_ACTIVE_SKIN = "pref_active_skin";
    private static final String PREF_PREFIX_UNLOCKED_SKIN = "pref_skin_unlocked_";
    private static final String PREF_PREFIX_EXPIRY_SKIN = "pref_skin_expiry_";

    public static final String MODE_BLUETOOTH = "bluetooth";
    public static final String MODE_BLE = "ble";
    public static final String MODE_WIFI = "wifi";
    private static final String KEY_CONNECTION_MODE = "pref_connection_mode";
    private static final String KEY_WIFI_HOST = "pref_wifi_host";
    private static final String KEY_WIFI_PORT = "pref_wifi_port";
    private static final String KEY_LAST_BT_HOST_ADDRESS = "pref_last_bt_host_address";
    private static final String KEY_AUTO_SPRINT_ENABLED = "pref_auto_sprint_enabled";
    private static final String KEY_AUTO_SPRINT_BUTTON = "pref_auto_sprint_button";
    private static final String PREF_PREFIX_LAYOUT_DX = "pref_layout_dx_";
    private static final String PREF_PREFIX_LAYOUT_DY = "pref_layout_dy_";

    public static final String SPRINT_BTN_R1 = "R1";
    public static final String SPRINT_BTN_R2 = "R2";
    public static final String SPRINT_BTN_L3 = "L3";

    public static final String[] MOVABLE_CONTROL_IDS = new String[]{
            "left_stick", "right_stick", "abxy", "left_triggers", "right_triggers", "menu_buttons"
    };

    private final SharedPreferences prefs;

    public PadPreferences(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public boolean isVolumeTriggersEnabled() {
        return prefs.getBoolean(KEY_VOLUME_TRIGGERS, true);
    }

    public void setVolumeTriggersEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_VOLUME_TRIGGERS, enabled).apply();
    }

    public boolean isVolumeInverted() {
        return prefs.getBoolean(KEY_VOLUME_INVERT, false);
    }

    public void setVolumeInverted(boolean inverted) {
        prefs.edit().putBoolean(KEY_VOLUME_INVERT, inverted).apply();
    }

    public boolean isHapticsEnabled() {
        return prefs.getBoolean(KEY_HAPTICS, true);
    }

    public void setHapticsEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_HAPTICS, enabled).apply();
    }

    public boolean isSoundFeedbackEnabled() {
        return prefs.getBoolean(KEY_SOUND_FEEDBACK, true);
    }

    public void setSoundFeedbackEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SOUND_FEEDBACK, enabled).apply();
    }

    public boolean isStickDpadSyncEnabled() {
        return prefs.getBoolean(KEY_STICK_DPAD_SYNC, true);
    }

    public void setStickDpadSyncEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_STICK_DPAD_SYNC, enabled).apply();
    }

    public boolean isGyroEnabled() {
        return prefs.getBoolean(KEY_GYRO_ENABLED, true);
    }

    public void setGyroEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_GYRO_ENABLED, enabled).apply();
    }

    public boolean isGyroTriggerOnly() {
        return prefs.getBoolean(KEY_GYRO_TRIGGER_ONLY, true);
    }

    public void setGyroTriggerOnly(boolean triggerOnly) {
        prefs.edit().putBoolean(KEY_GYRO_TRIGGER_ONLY, triggerOnly).apply();
    }

    public int getGyroSensitivity() {
        return prefs.getInt(KEY_GYRO_SENSITIVITY, 5); // 1 à 10
    }

    public void setGyroSensitivity(int sensitivity) {
        prefs.edit().putInt(KEY_GYRO_SENSITIVITY, Math.max(1, Math.min(10, sensitivity))).apply();
    }

    public boolean isGyroInvertY() {
        return prefs.getBoolean(KEY_GYRO_INVERT_Y, false);
    }

    public void setGyroInvertY(boolean invertY) {
        prefs.edit().putBoolean(KEY_GYRO_INVERT_Y, invertY).apply();
    }

    public String getActiveSkinId() {
        return prefs.getString(KEY_ACTIVE_SKIN, PadSkin.ID_NEO_CYBER);
    }

    public void setActiveSkinId(String skinId) {
        prefs.edit().putString(KEY_ACTIVE_SKIN, skinId).apply();
    }

    public boolean isSkinUnlocked(String skinId) {
        if (skinId == null || skinId.equals(PadSkin.ID_NEO_CYBER)) {
            return true; // Le skin par défaut est toujours débloqué
        }
        // Déblocage permanent (achat)
        if (prefs.getBoolean(PREF_PREFIX_UNLOCKED_SKIN + skinId, false)) {
            return true;
        }
        // Déblocage temporaire (vidéo récompensée)
        long expiry = prefs.getLong(PREF_PREFIX_EXPIRY_SKIN + skinId, 0);
        return System.currentTimeMillis() < expiry;
    }

    public void unlockSkinPermanent(String skinId) {
        prefs.edit().putBoolean(PREF_PREFIX_UNLOCKED_SKIN + skinId, true).apply();
    }

    public void unlockSkinTemporary(String skinId, long durationMillis) {
        long expiry = System.currentTimeMillis() + durationMillis;
        prefs.edit().putLong(PREF_PREFIX_EXPIRY_SKIN + skinId, expiry).apply();
    }

    public long getSkinExpiryRemainingMinutes(String skinId) {
        long expiry = prefs.getLong(PREF_PREFIX_EXPIRY_SKIN + skinId, 0);
        long diff = expiry - System.currentTimeMillis();
        return diff > 0 ? (diff / (1000 * 60)) : 0;
    }

    public String getConnectionMode() {
        return prefs.getString(KEY_CONNECTION_MODE, MODE_BLUETOOTH);
    }

    public void setConnectionMode(String mode) {
        prefs.edit().putString(KEY_CONNECTION_MODE, mode).apply();
    }

    public boolean isWifiMode() {
        return MODE_WIFI.equals(getConnectionMode());
    }

    public boolean isBleMode() {
        return MODE_BLE.equals(getConnectionMode());
    }

    public String getWifiHost() {
        return prefs.getString(KEY_WIFI_HOST, "192.168.1.18");
    }

    public void setWifiHost(String host) {
        prefs.edit().putString(KEY_WIFI_HOST, host != null ? host.trim() : "192.168.1.18").apply();
    }

    public int getWifiPort() {
        return prefs.getInt(KEY_WIFI_PORT, 8888);
    }

    public void setWifiPort(int port) {
        prefs.edit().putInt(KEY_WIFI_PORT, port > 0 ? port : 8888).apply();
    }

    public String getLastBtHostAddress() {
        return prefs.getString(KEY_LAST_BT_HOST_ADDRESS, null);
    }

    public void setLastBtHostAddress(String address) {
        prefs.edit().putString(KEY_LAST_BT_HOST_ADDRESS, address).apply();
    }

    public boolean isAutoSprintEnabled() {
        return prefs.getBoolean(KEY_AUTO_SPRINT_ENABLED, true);
    }

    public void setAutoSprintEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_SPRINT_ENABLED, enabled).apply();
    }

    public String getAutoSprintButton() {
        return prefs.getString(KEY_AUTO_SPRINT_BUTTON, SPRINT_BTN_R1);
    }

    public void setAutoSprintButton(String button) {
        if (SPRINT_BTN_R1.equals(button) || SPRINT_BTN_R2.equals(button) || SPRINT_BTN_L3.equals(button)) {
            prefs.edit().putString(KEY_AUTO_SPRINT_BUTTON, button).apply();
        }
    }

    public void saveControlOffset(String controlId, float dxRatio, float dyRatio) {
        prefs.edit()
                .putFloat(PREF_PREFIX_LAYOUT_DX + controlId, dxRatio)
                .putFloat(PREF_PREFIX_LAYOUT_DY + controlId, dyRatio)
                .apply();
    }

    public float getControlOffsetX(String controlId) {
        return prefs.getFloat(PREF_PREFIX_LAYOUT_DX + controlId, 0f);
    }

    public float getControlOffsetY(String controlId) {
        return prefs.getFloat(PREF_PREFIX_LAYOUT_DY + controlId, 0f);
    }

    public void resetCustomLayout() {
        SharedPreferences.Editor editor = prefs.edit();
        for (String id : MOVABLE_CONTROL_IDS) {
            editor.remove(PREF_PREFIX_LAYOUT_DX + id);
            editor.remove(PREF_PREFIX_LAYOUT_DY + id);
        }
        editor.apply();
    }
}
