package com.majorware.neopad;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.core.app.ActivityCompat;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HIDService {

    private static final String TAG = "HIDService";
    private static volatile HIDService instance;

    public enum HidStatus {
        INITIALIZING,
        READY,
        CONNECTED,
        UNSUPPORTED_ANDROID_VERSION,
        UNSUPPORTED_PROFILE,
        REGISTRATION_FAILED,
        PERMISSION_MISSING,
        BLUETOOTH_OFF
    }

    public enum HidError {
        UNSUPPORTED_DEVICE,
        REGISTRATION_FAILED,
        PERMISSION_MISSING,
        BLUETOOTH_OFF,
        BOND_FAILED,
        CONNECT_REJECTED,
        CONNECT_TIMEOUT
    }

    public interface ConnectionListener {
        void onConnectionStateChanged(BluetoothDevice device, boolean connected);
        void onAppStatusChanged(boolean registered);
        default void onHidStatusChanged(HidStatus status) {}
        default void onConnectionError(BluetoothDevice device, HidError error) {}
    }

    private static final long PROXY_TIMEOUT_MS = 4000L;
    private static final long REGISTER_TIMEOUT_MS = 4000L;
    private static final long CONNECT_TIMEOUT_MS = 6500L;

    private final Context context;
    private final BluetoothAdapter adapter;
    private final BluetoothManager btManager;
    private final PadPreferences padPreferences;
    private final ExecutorService hidExecutor = Executors.newSingleThreadExecutor();
    private BluetoothHidDevice hidDevice;
    private BluetoothDevice hostDevice;
    private BluetoothDevice pendingConnectDevice;
    private BluetoothDevice connectingDevice;
    private volatile boolean isRegistered = false;
    private volatile boolean isConnected = false;
    private volatile boolean isProxyRequested = false;
    private volatile HidStatus hidStatus = HidStatus.INITIALIZING;
    private volatile byte[] lastReport = new byte[]{0, 0, 8, 0, 0, 0, 0};

    private final List<ConnectionListener> listeners = new CopyOnWriteArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Runnable proxyTimeoutRunnable = this::onProxyTimeout;
    private final Runnable registerTimeoutRunnable = this::onRegisterTimeout;
    private final Runnable connectTimeoutRunnable = this::onConnectTimeout;

    private void onProxyTimeout() {
        if (hidDevice == null && adapter != null && adapter.isEnabled()) {
            Log.e(TAG, "Timeout proxy HID_DEVICE : ce périphérique ne supporte pas le profil Bluetooth HID Device (ex. Fire OS)");
            isProxyRequested = false;
            updateHidStatus(HidStatus.UNSUPPORTED_PROFILE);
            BluetoothDevice pending = pendingConnectDevice;
            pendingConnectDevice = null;
            connectingDevice = null;
            if (pending != null) {
                notifyConnectionError(pending, HidError.UNSUPPORTED_DEVICE);
            }
        }
    }

    private void onRegisterTimeout() {
        if (!isRegistered && hidDevice != null && adapter != null && adapter.isEnabled()) {
            Log.e(TAG, "Timeout registerApp() : le système n'a pas confirmé l'enregistrement HID");
            updateHidStatus(HidStatus.REGISTRATION_FAILED);
            BluetoothDevice pending = pendingConnectDevice;
            pendingConnectDevice = null;
            connectingDevice = null;
            if (pending != null) {
                notifyConnectionError(pending, HidError.REGISTRATION_FAILED);
            }
        }
    }

    private void onConnectTimeout() {
        BluetoothDevice target = connectingDevice != null ? connectingDevice : pendingConnectDevice;
        if (!isConnected && target != null) {
            Log.w(TAG, "Timeout connexion HID vers " + target.getAddress());
            connectingDevice = null;
            pendingConnectDevice = null;
            notifyConnectionError(target, HidError.CONNECT_TIMEOUT);
        }
    }

    /**
     * Descripteur HID Gamepad standard conforme Linux / Android / Windows / macOS :
     * - 15 Boutons (alignés sur BTN_GAMEPAD 0x130..0x13E : A, B, [C], X, Y, [Z], L1, R1, L2, R2, Select, Start, [Mode], L3, R3)
     *   + 1 bit de padding = 2 octets
     * - 1 Hat Switch (D-Pad 8 directions 0..7 + Null State = 8 centré) + 4 bits de padding = 1 octet
     * - 4 Axes analogiques (4 octets : X, Y, Z, Rz de -127 à 127)
     * Total = 7 octets exactement.
     */
    private static final byte[] REPORT_DESCRIPTOR = new byte[]{
            (byte) 0x05, (byte) 0x01,         // Usage Page (Generic Desktop Ctrls)
            (byte) 0x09, (byte) 0x05,         // Usage (Gamepad)
            (byte) 0xA1, (byte) 0x01,         // Collection (Application)
            (byte) 0xA1, (byte) 0x00,         //   Collection (Physical)

            // 15 Boutons numériques (15 bits) + 1 bit padding = 2 octets
            (byte) 0x05, (byte) 0x09,         //     Usage Page (Button)
            (byte) 0x19, (byte) 0x01,         //     Usage Minimum (Button 1)
            (byte) 0x29, (byte) 0x0F,         //     Usage Maximum (Button 15)
            (byte) 0x15, (byte) 0x00,         //     Logical Minimum (0)
            (byte) 0x25, (byte) 0x01,         //     Logical Maximum (1)
            (byte) 0x75, (byte) 0x01,         //     Report Size (1 bit)
            (byte) 0x95, (byte) 0x0F,         //     Report Count (15)
            (byte) 0x81, (byte) 0x02,         //     Input (Data,Var,Abs)
            // 1 bit de padding pour aligner sur 16 bits
            (byte) 0x75, (byte) 0x01,         //     Report Size (1 bit)
            (byte) 0x95, (byte) 0x01,         //     Report Count (1)
            (byte) 0x81, (byte) 0x03,         //     Input (Const,Var,Abs)

            // Croix directionnelle D-Pad en Hat Switch standard (4 bits) + 4 bits padding = 1 octet
            (byte) 0x05, (byte) 0x01,         //     Usage Page (Generic Desktop Ctrls)
            (byte) 0x09, (byte) 0x39,         //     Usage (Hat switch)
            (byte) 0x15, (byte) 0x00,         //     Logical Minimum (0)
            (byte) 0x25, (byte) 0x07,         //     Logical Maximum (7)
            (byte) 0x35, (byte) 0x00,         //     Physical Minimum (0)
            (byte) 0x46, (byte) 0x3B, (byte) 0x01, // Physical Maximum (315)
            (byte) 0x65, (byte) 0x14,         //     Unit (Degrees)
            (byte) 0x75, (byte) 0x04,         //     Report Size (4 bits)
            (byte) 0x95, (byte) 0x01,         //     Report Count (1)
            (byte) 0x81, (byte) 0x42,         //     Input (Data,Var,Abs,Null State)
            // 4 bits de padding pour aligner sur 8 bits
            (byte) 0x75, (byte) 0x04,         //     Report Size (4 bits)
            (byte) 0x95, (byte) 0x01,         //     Report Count (1)
            (byte) 0x81, (byte) 0x03,         //     Input (Const,Var,Abs)

            // 4 Axes analogiques (4 octets = 32 bits)
            // Réinitialisation des items globaux Physical Min/Max et Unit après le Hat Switch
            (byte) 0x35, (byte) 0x00,         //     Physical Minimum (0)
            (byte) 0x45, (byte) 0x00,         //     Physical Maximum (0)
            (byte) 0x65, (byte) 0x00,         //     Unit (None)
            (byte) 0x05, (byte) 0x01,         //     Usage Page (Generic Desktop Ctrls)
            (byte) 0x09, (byte) 0x30,         //     Usage (X - Stick Gauche Horizontal)
            (byte) 0x09, (byte) 0x31,         //     Usage (Y - Stick Gauche Vertical)
            (byte) 0x09, (byte) 0x32,         //     Usage (Z - Stick Droit Horizontal)
            (byte) 0x09, (byte) 0x35,         //     Usage (Rz - Stick Droit Vertical)
            (byte) 0x15, (byte) 0x81,         //     Logical Minimum (-127)
            (byte) 0x25, (byte) 0x7F,         //     Logical Maximum (127)
            (byte) 0x75, (byte) 0x08,         //     Report Size (8 bits)
            (byte) 0x95, (byte) 0x04,         //     Report Count (4)
            (byte) 0x81, (byte) 0x02,         //     Input (Data,Var,Abs)

            (byte) 0xC0,                      //   End Collection (Physical)
            (byte) 0xC0                       // End Collection (Application)
    };

    public static boolean hasBluetoothConnectPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public static boolean hasBluetoothScanPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
        }
        return ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Accesseur Singleton persistant sur le cycle de vie de l'application
     */
    public static HIDService getInstance(Context ctx) throws BluetoothUnavailableException {
        if (instance == null) {
            synchronized (HIDService.class) {
                if (instance == null) {
                    instance = new HIDService(ctx.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private HIDService(Context context) throws BluetoothUnavailableException {
        this.context = context;
        this.adapter = BluetoothAdapter.getDefaultAdapter();
        this.padPreferences = new PadPreferences(context);

        if (adapter == null || !adapter.isEnabled()) {
            throw new BluetoothUnavailableException("L'adaptateur Bluetooth est inactif ou indisponible");
        }

        this.btManager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        if (this.btManager == null) {
            throw new BluetoothUnavailableException("BluetoothManager indisponible");
        }

        registerSystemReceivers();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            Log.w(TAG, "Android < 9 (API " + Build.VERSION.SDK_INT + ") : BluetoothHidDevice non supporté");
            updateHidStatus(HidStatus.UNSUPPORTED_ANDROID_VERSION);
        } else {
            initializeProxy();
        }
    }

    private void registerSystemReceivers() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        context.registerReceiver(systemBluetoothReceiver, filter);
    }

    private final BroadcastReceiver systemBluetoothReceiver = new BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        @Override
        public void onReceive(Context ctx, Intent intent) {
            String action = intent.getAction();
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                if (state == BluetoothAdapter.STATE_ON) {
                    Log.i(TAG, "Bluetooth activé -> réenregistrement du profil HID");
                    ensureRegistered();
                } else if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                    mainHandler.removeCallbacks(proxyTimeoutRunnable);
                    mainHandler.removeCallbacks(registerTimeoutRunnable);
                    mainHandler.removeCallbacks(connectTimeoutRunnable);
                    isRegistered = false;
                    isConnected = false;
                    isProxyRequested = false;
                    hidDevice = null;
                    pendingConnectDevice = null;
                    connectingDevice = null;
                    updateHidStatus(HidStatus.BLUETOOTH_OFF);
                    notifyConnectionChanged(null, false);
                    notifyAppStatusChanged(false);
                }
            } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
                BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                int bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR);
                if (device == null) return;

                if (bondState == BluetoothDevice.BOND_BONDED) {
                    Log.i(TAG, "Appairage terminé (BOND_BONDED) avec " + device.getAddress());
                    boolean isTarget = (pendingConnectDevice != null && pendingConnectDevice.equals(device));
                    if (isTarget || (!isConnected && isLikelyHidHost(device))) {
                        pendingConnectDevice = device;
                        padPreferences.setLastBtHostAddress(device.getAddress());
                        ensureRegistered();
                        // Laisser ~600 ms à l'hôte (PC/BlueZ/Windows) pour finir la découverte SDP avant connect()
                        scheduleHidConnectWithRetry(device);
                    }
                } else if (bondState == BluetoothDevice.BOND_NONE) {
                    boolean wasPending = (pendingConnectDevice != null && pendingConnectDevice.equals(device));
                    if (wasPending) {
                        pendingConnectDevice = null;
                        connectingDevice = null;
                        mainHandler.removeCallbacks(connectTimeoutRunnable);
                        notifyConnectionError(device, HidError.BOND_FAILED);
                    }
                    if (hostDevice != null && hostDevice.equals(device)) {
                        isConnected = false;
                        hostDevice = null;
                        notifyConnectionChanged(null, false);
                    }
                }
            }
        }
    };

    private boolean isLikelyHidHost(BluetoothDevice device) {
        if (!hasBluetoothConnectPermission(context)) return true;
        BluetoothClass btClass = device.getBluetoothClass();
        if (btClass == null) return true;
        int major = btClass.getMajorDeviceClass();
        // Évite de tenter une connexion HID automatique vers des écouteurs/enceintes/montres
        return major != BluetoothClass.Device.Major.AUDIO_VIDEO
                && major != BluetoothClass.Device.Major.WEARABLE
                && major != BluetoothClass.Device.Major.HEALTH;
    }

    private void scheduleHidConnectWithRetry(BluetoothDevice device) {
        mainHandler.postDelayed(() -> {
            if (!isConnected && adapter != null && adapter.isEnabled()) {
                connectBondedDeviceNow(device);
            }
        }, 650L);

        mainHandler.postDelayed(() -> {
            if (!isConnected && adapter != null && adapter.isEnabled()
                    && pendingConnectDevice != null && pendingConnectDevice.equals(device)) {
                Log.i(TAG, "Nouvelle tentative automatique de connexion HID vers " + device.getAddress());
                connectBondedDeviceNow(device);
            }
        }, 2200L);
    }

    /**
     * Garantit que le proxy HID est ouvert et que l'application SDP Gamepad est enregistrée.
     * Indispensable si la permission BLUETOOTH_CONNECT ou le Bluetooth ont été activés après le démarrage.
     */
    public void ensureRegistered() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            updateHidStatus(HidStatus.UNSUPPORTED_ANDROID_VERSION);
            return;
        }
        if (adapter == null || !adapter.isEnabled()) {
            updateHidStatus(HidStatus.BLUETOOTH_OFF);
            return;
        }
        if (!hasBluetoothConnectPermission(context)) {
            updateHidStatus(HidStatus.PERMISSION_MISSING);
            return;
        }
        if (hidStatus == HidStatus.UNSUPPORTED_PROFILE) {
            return;
        }

        if (hidDevice == null) {
            if (!isProxyRequested) {
                initializeProxy();
            }
            return;
        }
        if (!isRegistered) {
            registerHidApp();
        }
    }

    private void initializeProxy() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            updateHidStatus(HidStatus.UNSUPPORTED_ANDROID_VERSION);
            return;
        }
        if (btManager == null || btManager.getAdapter() == null || !btManager.getAdapter().isEnabled()) {
            updateHidStatus(HidStatus.BLUETOOTH_OFF);
            return;
        }
        isProxyRequested = true;
        updateHidStatus(HidStatus.INITIALIZING);

        BluetoothProfile.ServiceListener listener = new BluetoothProfile.ServiceListener() {
            @Override
            public void onServiceConnected(int profile, BluetoothProfile proxy) {
                if (profile == BluetoothProfile.HID_DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    mainHandler.removeCallbacks(proxyTimeoutRunnable);
                    hidDevice = (BluetoothHidDevice) proxy;
                    isProxyRequested = false;
                    registerHidApp();
                }
            }

            @Override
            public void onServiceDisconnected(int profile) {
                if (profile == BluetoothProfile.HID_DEVICE) {
                    Log.w(TAG, "Service HIDProfile déconnecté");
                    mainHandler.removeCallbacks(proxyTimeoutRunnable);
                    mainHandler.removeCallbacks(registerTimeoutRunnable);
                    mainHandler.removeCallbacks(connectTimeoutRunnable);
                    hidDevice = null;
                    isProxyRequested = false;
                    isRegistered = false;
                    isConnected = false;
                    connectingDevice = null;
                    updateHidStatus(adapter != null && adapter.isEnabled() ? HidStatus.INITIALIZING : HidStatus.BLUETOOTH_OFF);
                    notifyConnectionChanged(null, false);
                }
            }
        };

        boolean proxyRequested = false;
        try {
            proxyRequested = btManager.getAdapter().getProfileProxy(context, listener, BluetoothProfile.HID_DEVICE);
        } catch (Exception e) {
            Log.e(TAG, "Exception lors de getProfileProxy(HID_DEVICE): " + e.getMessage());
        }

        if (!proxyRequested) {
            Log.e(TAG, "getProfileProxy(HID_DEVICE) a retourné false : profil Bluetooth HID Device non supporté");
            isProxyRequested = false;
            updateHidStatus(HidStatus.UNSUPPORTED_PROFILE);
        } else {
            mainHandler.removeCallbacks(proxyTimeoutRunnable);
            mainHandler.postDelayed(proxyTimeoutRunnable, PROXY_TIMEOUT_MS);
        }
    }

    @SuppressLint("NewApi")
    private void registerHidApp() {
        if (hidDevice == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;

        BluetoothHidDeviceAppSdpSettings sdpSettings = new BluetoothHidDeviceAppSdpSettings(
                "NeoPad Gamepad",
                "Manette sans fil Bluetooth",
                "NeoPad Project",
                BluetoothHidDevice.SUBCLASS2_GAMEPAD,
                REPORT_DESCRIPTOR
        );

        if (!hasBluetoothConnectPermission(context)) {
            Log.w(TAG, "Permission BLUETOOTH_CONNECT manquante lors de registerApp");
            updateHidStatus(HidStatus.PERMISSION_MISSING);
            return;
        }

        boolean ok = false;
        try {
            ok = hidDevice.registerApp(sdpSettings, null, null, hidExecutor, callback);
        } catch (Exception e) {
            Log.e(TAG, "Exception lors de registerApp(): " + e.getMessage());
        }
        Log.i(TAG, "registerApp() appelé -> " + ok);

        if (!ok) {
            isRegistered = false;
            updateHidStatus(HidStatus.REGISTRATION_FAILED);
            BluetoothDevice pending = pendingConnectDevice;
            pendingConnectDevice = null;
            connectingDevice = null;
            if (pending != null) {
                notifyConnectionError(pending, HidError.REGISTRATION_FAILED);
            }
        } else {
            mainHandler.removeCallbacks(registerTimeoutRunnable);
            mainHandler.postDelayed(registerTimeoutRunnable, REGISTER_TIMEOUT_MS);
        }
    }

    @SuppressLint("NewApi")
    private final BluetoothHidDevice.Callback callback = new BluetoothHidDevice.Callback() {
        @Override
        public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
            Log.i(TAG, "App status changed: registered=" + registered + ", plugged=" + (pluggedDevice != null ? pluggedDevice.getAddress() : "none"));
            mainHandler.removeCallbacks(registerTimeoutRunnable);
            isRegistered = registered;
            if (pluggedDevice != null) {
                hostDevice = pluggedDevice;
                isConnected = true;
                pendingConnectDevice = null;
                connectingDevice = null;
                mainHandler.removeCallbacks(connectTimeoutRunnable);
                padPreferences.setLastBtHostAddress(pluggedDevice.getAddress());
                updateHidStatus(HidStatus.CONNECTED);
                notifyConnectionChanged(pluggedDevice, true);
            } else if (registered) {
                updateHidStatus(HidStatus.READY);
                checkConnectedDevices();
                if (!isConnected && pendingConnectDevice != null) {
                    BluetoothDevice target = pendingConnectDevice;
                    mainHandler.postDelayed(() -> connectBondedDeviceNow(target), 250L);
                } else if (!isConnected) {
                    tryAutoConnectBondedDevice();
                }
            } else if (adapter != null && adapter.isEnabled()) {
                updateHidStatus(HidStatus.REGISTRATION_FAILED);
                BluetoothDevice pending = pendingConnectDevice;
                pendingConnectDevice = null;
                connectingDevice = null;
                mainHandler.removeCallbacks(connectTimeoutRunnable);
                if (pending != null) {
                    notifyConnectionError(pending, HidError.REGISTRATION_FAILED);
                }
            }
            notifyAppStatusChanged(registered);
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            Log.i(TAG, "Connection state changed: state=" + state + " for device=" + (device != null ? device.getAddress() : "null"));
            if (state == BluetoothProfile.STATE_CONNECTED && device != null) {
                mainHandler.removeCallbacks(connectTimeoutRunnable);
                hostDevice = device;
                isConnected = true;
                pendingConnectDevice = null;
                connectingDevice = null;
                padPreferences.setLastBtHostAddress(device.getAddress());
                updateHidStatus(HidStatus.CONNECTED);
                notifyConnectionChanged(device, true);
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                boolean wasConnectingToThis = (!isConnected && connectingDevice != null && device != null && connectingDevice.equals(device));
                if (wasConnectingToThis) {
                    mainHandler.removeCallbacks(connectTimeoutRunnable);
                    connectingDevice = null;
                    pendingConnectDevice = null;
                    notifyConnectionError(device, HidError.CONNECT_REJECTED);
                }
                if (hostDevice == null || (device != null && hostDevice.equals(device))) {
                    isConnected = false;
                    if (isRegistered) {
                        updateHidStatus(HidStatus.READY);
                    }
                    notifyConnectionChanged(device, false);
                }
            }
        }

        @Override
        public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {
            // Indispensable pour Linux BlueZ / Windows : répondre immédiatement sinon l'hôte coupe la connexion HID
            if (hidDevice != null && device != null && hasBluetoothConnectPermission(context)) {
                hidDevice.replyReport(device, type, id, lastReport);
            }
        }

        @Override
        public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
            if (hidDevice != null && device != null && hasBluetoothConnectPermission(context)) {
                hidDevice.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
            }
        }

        @Override
        public void onSetProtocol(BluetoothDevice device, byte protocol) {
            Log.d(TAG, "onSetProtocol: protocol=" + protocol);
        }
    };

    @SuppressLint("NewApi")
    public void checkConnectedDevices() {
        ensureRegistered();
        if (hidDevice == null || !isRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        if (!hasBluetoothConnectPermission(context)) return;

        try {
            List<BluetoothDevice> connectedDevices = hidDevice.getConnectedDevices();
            if (connectedDevices != null && !connectedDevices.isEmpty()) {
                BluetoothDevice device = connectedDevices.get(0);
                if (device != null) {
                    hostDevice = device;
                    isConnected = true;
                    pendingConnectDevice = null;
                    padPreferences.setLastBtHostAddress(device.getAddress());
                    Log.i(TAG, "checkConnectedDevices: Hôte connecté trouvé -> " + device.getAddress());
                    notifyConnectionChanged(device, true);
                    return;
                }
            }
            if (isConnected) {
                isConnected = false;
                notifyConnectionChanged(hostDevice, false);
            }
        } catch (Exception e) {
            Log.d(TAG, "Erreur checkConnectedDevices: " + e.getMessage());
        }
    }

    @SuppressLint("NewApi")
    public boolean tryAutoConnectBondedDevice() {
        ensureRegistered();
        if (hidDevice == null || !isRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false;
        if (!hasBluetoothConnectPermission(context)) return false;

        try {
            BluetoothAdapter btAdapter = BluetoothAdapter.getDefaultAdapter();
            if (btAdapter == null || !btAdapter.isEnabled()) return false;

            Set<BluetoothDevice> bondedDevices = btAdapter.getBondedDevices();
            if (bondedDevices == null || bondedDevices.isEmpty()) return false;

            // 1. Priorité absolue au dernier hôte connu (PC / console)
            String lastHostAddr = padPreferences.getLastBtHostAddress();
            if (lastHostAddr != null) {
                for (BluetoothDevice device : bondedDevices) {
                    if (device != null && lastHostAddr.equalsIgnoreCase(device.getAddress())) {
                        Log.i(TAG, "Auto-connexion vers le dernier hôte connu: " + device.getAddress());
                        return connectBondedDeviceNow(device);
                    }
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "Erreur tryAutoConnectBondedDevice: " + e.getMessage());
        }
        return false;
    }

    /**
     * Initie activement l'appairage (si nécessaire) puis la connexion Bluetooth HID vers un appareil hôte.
     */
    @SuppressLint("NewApi")
    public boolean connect(BluetoothDevice device) {
        if (device == null) {
            Log.w(TAG, "Impossible de connecter: appareil nul");
            return false;
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            Log.w(TAG, "Impossible de connecter: Android < 9 (API " + Build.VERSION.SDK_INT + ")");
            updateHidStatus(HidStatus.UNSUPPORTED_ANDROID_VERSION);
            notifyConnectionError(device, HidError.UNSUPPORTED_DEVICE);
            return false;
        }

        if (adapter == null || !adapter.isEnabled()) {
            Log.w(TAG, "Impossible de connecter: Bluetooth inactif");
            updateHidStatus(HidStatus.BLUETOOTH_OFF);
            notifyConnectionError(device, HidError.BLUETOOTH_OFF);
            return false;
        }

        if (!hasBluetoothConnectPermission(context)) {
            Log.w(TAG, "Permission BLUETOOTH_CONNECT requise pour connect()");
            updateHidStatus(HidStatus.PERMISSION_MISSING);
            notifyConnectionError(device, HidError.PERMISSION_MISSING);
            return false;
        }

        if (isHidUnsupported()) {
            Log.w(TAG, "Impossible de connecter: profil Bluetooth HID Device non supporté (" + hidStatus + ")");
            notifyConnectionError(device, HidError.UNSUPPORTED_DEVICE);
            return false;
        }

        if (adapter.isDiscovering() && hasBluetoothScanPermission(context)) {
            adapter.cancelDiscovery();
        }

        padPreferences.setLastBtHostAddress(device.getAddress());
        pendingConnectDevice = device;
        ensureRegistered();

        if (isHidUnsupported()) {
            pendingConnectDevice = null;
            notifyConnectionError(device, HidError.UNSUPPORTED_DEVICE);
            return false;
        }

        if (hidStatus == HidStatus.REGISTRATION_FAILED) {
            pendingConnectDevice = null;
            notifyConnectionError(device, HidError.REGISTRATION_FAILED);
            return false;
        }

        int bondState = device.getBondState();
        if (bondState == BluetoothDevice.BOND_NONE) {
            Log.i(TAG, "Appairage requis -> lancement de createBond() vers " + device.getAddress());
            boolean bondStarted = device.createBond();
            if (!bondStarted) {
                pendingConnectDevice = null;
                notifyConnectionError(device, HidError.BOND_FAILED);
            }
            return bondStarted;
        }

        if (bondState == BluetoothDevice.BOND_BONDING) {
            Log.i(TAG, "Appairage déjà en cours avec " + device.getAddress() + ", connexion HID en attente");
            return true;
        }

        // Déjà appairé (BOND_BONDED)
        if (hidDevice == null || !isRegistered) {
            Log.i(TAG, "Profil HID en cours d'enregistrement -> connexion différée vers " + device.getAddress());
            connectingDevice = device;
            mainHandler.removeCallbacks(connectTimeoutRunnable);
            mainHandler.postDelayed(connectTimeoutRunnable, CONNECT_TIMEOUT_MS);
            return true;
        }

        return connectBondedDeviceNow(device);
    }

    @SuppressLint("NewApi")
    private boolean connectBondedDeviceNow(BluetoothDevice device) {
        if (hidDevice == null || !isRegistered || device == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false;
        }
        if (!hasBluetoothConnectPermission(context)) {
            return false;
        }
        if (device.getBondState() != BluetoothDevice.BOND_BONDED) {
            return false;
        }
        if (adapter != null && adapter.isDiscovering() && hasBluetoothScanPermission(context)) {
            adapter.cancelDiscovery();
        }

        this.hostDevice = device;
        this.connectingDevice = device;
        Log.i(TAG, "Tentative de connexion HID vers " + device.getName() + " (" + device.getAddress() + ")...");
        boolean started = false;
        try {
            started = hidDevice.connect(device);
        } catch (Exception e) {
            Log.e(TAG, "Exception hidDevice.connect(): " + e.getMessage());
        }

        if (!started) {
            Log.w(TAG, "hidDevice.connect() a retourné false pour " + device.getAddress());
            connectingDevice = null;
            pendingConnectDevice = null;
            mainHandler.removeCallbacks(connectTimeoutRunnable);
            notifyConnectionError(device, HidError.CONNECT_REJECTED);
            return false;
        }

        mainHandler.removeCallbacks(connectTimeoutRunnable);
        mainHandler.postDelayed(connectTimeoutRunnable, CONNECT_TIMEOUT_MS);
        return true;
    }

    /**
     * Déconnecte l'appareil hôte actif
     */
    @SuppressLint("NewApi")
    public void disconnect() {
        if (hidDevice != null && hostDevice != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (hasBluetoothConnectPermission(context)) {
                hidDevice.disconnect(hostDevice);
            }
        }
    }

    /**
     * Traduit le masque interne NeoPad (16 bits) en masque HID standard (BTN_GAMEPAD 0x130..0x13E).
     * Évite le décalage causé par BTN_C (bit 2), BTN_Z (bit 5) et BTN_MODE (bit 12).
     */
    static int toHidButtonsMask(int internalMask) {
        int hid = 0;
        if ((internalMask & (1 << 0)) != 0)  hid |= (1 << 0);  // A -> BTN_SOUTH (0x130)
        if ((internalMask & (1 << 1)) != 0)  hid |= (1 << 1);  // B -> BTN_EAST  (0x131)
        // bit 2 réservé à BTN_C (0x132)
        if ((internalMask & (1 << 2)) != 0)  hid |= (1 << 3);  // X -> BTN_NORTH (0x133)
        if ((internalMask & (1 << 3)) != 0)  hid |= (1 << 4);  // Y -> BTN_WEST  (0x134)
        // bit 5 réservé à BTN_Z (0x135)
        if ((internalMask & (1 << 4)) != 0)  hid |= (1 << 6);  // L1 -> BTN_TL   (0x136)
        if ((internalMask & (1 << 5)) != 0)  hid |= (1 << 7);  // R1 -> BTN_TR   (0x137)
        if ((internalMask & (1 << 6)) != 0)  hid |= (1 << 8);  // L2 -> BTN_TL2  (0x138)
        if ((internalMask & (1 << 7)) != 0)  hid |= (1 << 9);  // R2 -> BTN_TR2  (0x139)
        if ((internalMask & (1 << 8)) != 0)  hid |= (1 << 10); // SELECT -> BTN_SELECT (0x13A)
        if ((internalMask & (1 << 9)) != 0)  hid |= (1 << 11); // START  -> BTN_START  (0x13B)
        // bit 12 réservé à BTN_MODE (0x13C) — jamais déclenché par le D-Pad ou le joystick !
        if ((internalMask & (1 << 10)) != 0) hid |= (1 << 13); // L3 -> BTN_THUMBL (0x13D)
        if ((internalMask & (1 << 11)) != 0) hid |= (1 << 14); // R3 -> BTN_THUMBR (0x13E)
        return hid;
    }

    /**
     * Traduit les bits D-Pad (12..15) du masque interne en valeur Hat Switch HID standard (0..7, 8 = centré).
     */
    static byte toHidHatSwitch(int internalMask) {
        boolean up = (internalMask & (1 << 12)) != 0;
        boolean down = (internalMask & (1 << 13)) != 0;
        boolean left = (internalMask & (1 << 14)) != 0;
        boolean right = (internalMask & (1 << 15)) != 0;

        if (up && !down) {
            if (right && !left) return 1; // Nord-Est
            if (left && !right) return 7; // Nord-Ouest
            return 0;                     // Nord
        } else if (down && !up) {
            if (right && !left) return 3; // Sud-Est
            if (left && !right) return 5; // Sud-Ouest
            return 4;                     // Sud
        } else {
            if (right && !left) return 2; // Est
            if (left && !right) return 6; // Ouest
            return 8;                     // Centré (Null State)
        }
    }

    /**
     * Envoie le rapport de jeu au format attendu par le descripteur HID (7 octets).
     * Lève une exception HIDException si le HID n'est pas initialisé ou connecté.
     */
    public boolean sendReport(int buttonsMask, byte lx, byte ly, byte rx, byte ry) throws HIDException {
        if (hidDevice == null || hostDevice == null || !isConnected) {
            throw new HIDException("HID non initialisé");
        }

        if (!hasBluetoothConnectPermission(context)) {
            return false;
        }

        try {
            int hidButtons = toHidButtonsMask(buttonsMask);
            byte btnLow = (byte) (hidButtons & 0xFF);
            byte btnHigh = (byte) ((hidButtons >> 8) & 0xFF);
            byte hat = toHidHatSwitch(buttonsMask);
            byte[] report = new byte[]{btnLow, btnHigh, hat, lx, ly, rx, ry};
            lastReport = report;

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return hidDevice.sendReport(hostDevice, 0, report);
            }
        } catch (Exception e) {
            Log.d(TAG, "Erreur lors de l'envoi de la trame: " + e.getMessage());
            throw new HIDException("HID non initialisé", e);
        }
        return false;
    }

    public boolean isConnected() {
        return isConnected && hostDevice != null;
    }

    public boolean isRegistered() {
        return isRegistered;
    }

    public HidStatus getHidStatus() {
        return hidStatus;
    }

    public boolean isHidUnsupported() {
        return hidStatus == HidStatus.UNSUPPORTED_ANDROID_VERSION
                || hidStatus == HidStatus.UNSUPPORTED_PROFILE;
    }

    public BluetoothDevice getHostDevice() {
        return hostDevice;
    }

    public String getHostDeviceName() {
        if (hostDevice == null) return null;
        if (hasBluetoothConnectPermission(context)) {
            return hostDevice.getName();
        }
        return hostDevice.getAddress();
    }

    public void addConnectionListener(ConnectionListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
            listener.onHidStatusChanged(hidStatus);
            listener.onAppStatusChanged(isRegistered);
            listener.onConnectionStateChanged(hostDevice, isConnected);
        }
    }

    public void removeConnectionListener(ConnectionListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void updateHidStatus(HidStatus newStatus) {
        if (this.hidStatus != newStatus) {
            this.hidStatus = newStatus;
            notifyHidStatusChanged(newStatus);
        }
    }

    private void notifyConnectionChanged(BluetoothDevice device, boolean connected) {
        mainHandler.post(() -> {
            for (ConnectionListener l : listeners) {
                l.onConnectionStateChanged(device, connected);
            }
        });
    }

    private void notifyAppStatusChanged(boolean registered) {
        mainHandler.post(() -> {
            for (ConnectionListener l : listeners) {
                l.onAppStatusChanged(registered);
            }
        });
    }

    private void notifyHidStatusChanged(HidStatus status) {
        mainHandler.post(() -> {
            for (ConnectionListener l : listeners) {
                l.onHidStatusChanged(status);
            }
        });
    }

    private void notifyConnectionError(BluetoothDevice device, HidError error) {
        mainHandler.post(() -> {
            for (ConnectionListener l : listeners) {
                l.onConnectionError(device, error);
            }
        });
    }

    public static class BluetoothUnavailableException extends Exception {
        public BluetoothUnavailableException(String message) {
            super(message);
        }
    }

    public static class HIDException extends Exception {
        public HIDException(String message) {
            super(message);
        }

        public HIDException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
