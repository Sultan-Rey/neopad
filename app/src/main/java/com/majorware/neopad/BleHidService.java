package com.majorware.neopad;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.Log;

import androidx.core.app.ActivityCompat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Serveur Bluetooth Low Energy HID over GATT Profile (HOGP).
 * Permet à NeoPad d'être détecté comme manette BLE standard sur Windows 10/11,
 * macOS, Linux (BlueZ), Android TV, Android 7+ (y compris appareils sans BluetoothHidDevice)
 * et iPadOS/iOS (manette BLE générique).
 */
public class BleHidService {

    private static final String TAG = "BleHidService";
    private static volatile BleHidService instance;

    public enum BleStatus {
        STOPPED,
        STARTING,
        ADVERTISING,
        CONNECTED,
        UNSUPPORTED,
        PERMISSION_MISSING,
        BLUETOOTH_OFF,
        ERROR
    }

    public interface BleConnectionListener {
        void onBleStatusChanged(BleStatus status, BluetoothDevice device);
    }

    // Standard Bluetooth SIG UUIDs (HOGP + Device Info + Battery)
    private static final UUID UUID_SERVICE_DEVICE_INFO = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_CHAR_MANUFACTURER   = UUID.fromString("00002a29-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_CHAR_MODEL_NUMBER   = UUID.fromString("00002a24-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_CHAR_PNP_ID         = UUID.fromString("00002a50-0000-1000-8000-00805f9b34fb");

    private static final UUID UUID_SERVICE_BATTERY     = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_CHAR_BATTERY_LEVEL  = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");

    private static final UUID UUID_SERVICE_HID         = UUID.fromString("00001812-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_CHAR_HID_INFO       = UUID.fromString("00002a4a-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_CHAR_REPORT_MAP     = UUID.fromString("00002a4b-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_CHAR_HID_CTRL_POINT = UUID.fromString("00002a4c-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_CHAR_REPORT         = UUID.fromString("00002a4d-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_CHAR_PROTOCOL_MODE  = UUID.fromString("00002a4e-0000-1000-8000-00805f9b34fb");

    private static final UUID UUID_DESC_CCCD           = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_DESC_REPORT_REF     = UUID.fromString("00002908-0000-1000-8000-00805f9b34fb");

    private static final byte REPORT_ID_GAMEPAD = 0x01;

    // HID Information: bcdHID=1.11, bCountryCode=0, Flags=NormallyConnectable (0x02)
    private static final byte[] HID_INFO_VALUE = new byte[]{0x11, 0x01, 0x00, 0x02};

    // PnP ID: USB-IF (0x02), VID 0x1209 (open-source pid.codes), PID 0x4E50 ('NP'), ver 1.0.0
    private static final byte[] PNP_ID_VALUE = new byte[]{0x02, 0x09, 0x12, 0x50, 0x4E, 0x00, 0x01};

    // Report Reference Descriptor: Report ID = 1, Report Type = Input (1)
    private static final byte[] REPORT_REF_INPUT = new byte[]{REPORT_ID_GAMEPAD, 0x01};

    private static final byte[] BATTERY_LEVEL_VALUE = new byte[]{100};

    /**
     * Descripteur HID Gamepad HOGP moderne (Report ID 1, 9 octets de payload) :
     * - 15 boutons (2 octets avec 1 bit padding)
     * - Hat Switch 8 directions + Null State = 8 (1 octet avec 4 bits padding)
     * - 4 axes analogiques signés (-127..127) : X, Y (stick gauche), Rx, Ry (stick droit)
     * - 2 gâchettes analogiques non signées (0..255) : Brake (L2, 0xC5), Accelerator (R2, 0xC4)
     */
    static final byte[] BLE_REPORT_DESCRIPTOR = new byte[]{
            (byte) 0x05, (byte) 0x01,         // Usage Page (Generic Desktop Ctrls)
            (byte) 0x09, (byte) 0x05,         // Usage (Gamepad)
            (byte) 0xA1, (byte) 0x01,         // Collection (Application)
            (byte) 0x85, REPORT_ID_GAMEPAD,   //   Report ID (1)
            (byte) 0xA1, (byte) 0x00,         //   Collection (Physical)

            // 15 Boutons numériques + 1 bit padding = 2 octets
            (byte) 0x05, (byte) 0x09,         //     Usage Page (Button)
            (byte) 0x19, (byte) 0x01,         //     Usage Minimum (Button 1)
            (byte) 0x29, (byte) 0x0F,         //     Usage Maximum (Button 15)
            (byte) 0x15, (byte) 0x00,         //     Logical Minimum (0)
            (byte) 0x25, (byte) 0x01,         //     Logical Maximum (1)
            (byte) 0x75, (byte) 0x01,         //     Report Size (1)
            (byte) 0x95, (byte) 0x0F,         //     Report Count (15)
            (byte) 0x81, (byte) 0x02,         //     Input (Data,Var,Abs)
            (byte) 0x75, (byte) 0x01,         //     Report Size (1)
            (byte) 0x95, (byte) 0x01,         //     Report Count (1)
            (byte) 0x81, (byte) 0x03,         //     Input (Const,Var,Abs)

            // Hat Switch (D-Pad) 4 bits + 4 bits padding = 1 octet
            (byte) 0x05, (byte) 0x01,         //     Usage Page (Generic Desktop Ctrls)
            (byte) 0x09, (byte) 0x39,         //     Usage (Hat switch)
            (byte) 0x15, (byte) 0x00,         //     Logical Minimum (0)
            (byte) 0x25, (byte) 0x07,         //     Logical Maximum (7)
            (byte) 0x35, (byte) 0x00,         //     Physical Minimum (0)
            (byte) 0x46, (byte) 0x3B, (byte) 0x01, // Physical Maximum (315)
            (byte) 0x65, (byte) 0x14,         //     Unit (Degrees)
            (byte) 0x75, (byte) 0x04,         //     Report Size (4)
            (byte) 0x95, (byte) 0x01,         //     Report Count (1)
            (byte) 0x81, (byte) 0x42,         //     Input (Data,Var,Abs,Null State)
            (byte) 0x75, (byte) 0x04,         //     Report Size (4)
            (byte) 0x95, (byte) 0x01,         //     Report Count (1)
            (byte) 0x81, (byte) 0x03,         //     Input (Const,Var,Abs)

            // 4 Axes analogiques (X, Y, Rx, Ry : -127..127) = 4 octets
            (byte) 0x35, (byte) 0x00,         //     Physical Minimum (0)
            (byte) 0x45, (byte) 0x00,         //     Physical Maximum (0)
            (byte) 0x65, (byte) 0x00,         //     Unit (None)
            (byte) 0x05, (byte) 0x01,         //     Usage Page (Generic Desktop Ctrls)
            (byte) 0x09, (byte) 0x30,         //     Usage (X)
            (byte) 0x09, (byte) 0x31,         //     Usage (Y)
            (byte) 0x09, (byte) 0x33,         //     Usage (Rx)
            (byte) 0x09, (byte) 0x34,         //     Usage (Ry)
            (byte) 0x15, (byte) 0x81,         //     Logical Minimum (-127)
            (byte) 0x25, (byte) 0x7F,         //     Logical Maximum (127)
            (byte) 0x75, (byte) 0x08,         //     Report Size (8)
            (byte) 0x95, (byte) 0x04,         //     Report Count (4)
            (byte) 0x81, (byte) 0x02,         //     Input (Data,Var,Abs)

            // 2 Gâchettes analogiques (Brake = L2, Accelerator = R2 : 0..255) = 2 octets
            (byte) 0x05, (byte) 0x02,         //     Usage Page (Simulation Controls)
            (byte) 0x09, (byte) 0xC5,         //     Usage (Brake - L2)
            (byte) 0x09, (byte) 0xC4,         //     Usage (Accelerator - R2)
            (byte) 0x15, (byte) 0x00,         //     Logical Minimum (0)
            (byte) 0x26, (byte) 0xFF, (byte) 0x00, // Logical Maximum (255)
            (byte) 0x75, (byte) 0x08,         //     Report Size (8)
            (byte) 0x95, (byte) 0x02,         //     Report Count (2)
            (byte) 0x81, (byte) 0x02,         //     Input (Data,Var,Abs)

            (byte) 0xC0,                      //   End Collection (Physical)
            (byte) 0xC0                       // End Collection (Application)
    };

    private final Context context;
    private final BluetoothManager bluetoothManager;
    private final BluetoothAdapter bluetoothAdapter;
    private final ExecutorService bleExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final List<BleConnectionListener> listeners = new CopyOnWriteArrayList<>();
    private final Set<BluetoothDevice> connectedDevices = new CopyOnWriteArraySet<>();
    private final Set<BluetoothDevice> subscribedDevices = new CopyOnWriteArraySet<>();
    private final Queue<BluetoothGattService> pendingServices = new ArrayDeque<>();

    private BluetoothGattServer gattServer;
    private BluetoothLeAdvertiser advertiser;
    private BluetoothGattCharacteristic inputReportCharacteristic;
    private volatile byte protocolMode = 0x01; // Report Protocol Mode
    private volatile byte[] lastReport = new byte[]{0, 0, 8, 0, 0, 0, 0, 0, 0};
    private volatile BleStatus status = BleStatus.STOPPED;
    private volatile BluetoothDevice activeHost = null;
    private volatile boolean isAdvertising = false;

    public static BleHidService getInstance(Context ctx) {
        if (instance == null) {
            synchronized (BleHidService.class) {
                if (instance == null) {
                    instance = new BleHidService(ctx.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private BleHidService(Context context) {
        this.context = context;
        this.bluetoothManager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        this.bluetoothAdapter = bluetoothManager != null ? bluetoothManager.getAdapter() : BluetoothAdapter.getDefaultAdapter();
    }

    public static boolean hasBlePermissions(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                    && ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    /**
     * Construit le rapport BLE HID (9 octets) à partir de l'état logique NeoPad.
     */
    static byte[] buildBleReport(int buttonsMask, byte lx, byte ly, byte rx, byte ry) {
        int hidButtons = HIDService.toHidButtonsMask(buttonsMask);
        byte hatSwitch = HIDService.toHidHatSwitch(buttonsMask);
        byte l2Trigger = (byte) ((buttonsMask & (1 << 6)) != 0 ? 0xFF : 0x00);
        byte r2Trigger = (byte) ((buttonsMask & (1 << 7)) != 0 ? 0xFF : 0x00);

        return new byte[]{
                (byte) (hidButtons & 0xFF),
                (byte) ((hidButtons >> 8) & 0xFF),
                hatSwitch,
                lx,
                ly,
                rx,
                ry,
                l2Trigger,
                r2Trigger
        };
    }

    public void addListener(BleConnectionListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
            mainHandler.post(() -> listener.onBleStatusChanged(status, activeHost));
        }
    }

    public void removeListener(BleConnectionListener listener) {
        listeners.remove(listener);
    }

    public BleStatus getStatus() {
        return status;
    }

    public BluetoothDevice getActiveHost() {
        return activeHost;
    }

    public boolean isConnected() {
        return status == BleStatus.CONNECTED && activeHost != null;
    }

    public boolean isRunning() {
        return status == BleStatus.STARTING || status == BleStatus.ADVERTISING || status == BleStatus.CONNECTED;
    }

    @SuppressLint("MissingPermission")
    public synchronized void start() {
        if (bluetoothAdapter == null || bluetoothManager == null) {
            updateStatus(BleStatus.UNSUPPORTED, null);
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            updateStatus(BleStatus.BLUETOOTH_OFF, null);
            return;
        }
        if (!hasBlePermissions(context)) {
            updateStatus(BleStatus.PERMISSION_MISSING, null);
            return;
        }
        if (!context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
                || !bluetoothAdapter.isMultipleAdvertisementSupported()) {
            updateStatus(BleStatus.UNSUPPORTED, null);
            return;
        }
        if (gattServer != null && isRunning()) {
            return;
        }

        updateStatus(BleStatus.STARTING, null);
        advertiser = bluetoothAdapter.getBluetoothLeAdvertiser();
        if (advertiser == null) {
            updateStatus(BleStatus.UNSUPPORTED, null);
            return;
        }

        gattServer = bluetoothManager.openGattServer(context, gattServerCallback);
        if (gattServer == null) {
            Log.e(TAG, "Impossible d'ouvrir BluetoothGattServer");
            updateStatus(BleStatus.ERROR, null);
            return;
        }

        pendingServices.clear();
        pendingServices.add(buildDeviceInfoService());
        pendingServices.add(buildBatteryService());
        pendingServices.add(buildHidService());
        addNextService();
    }

    @SuppressLint("MissingPermission")
    public synchronized void stop() {
        stopAdvertising();
        connectedDevices.clear();
        subscribedDevices.clear();
        pendingServices.clear();
        activeHost = null;
        if (gattServer != null) {
            try {
                gattServer.clearServices();
                gattServer.close();
            } catch (Exception e) {
                Log.w(TAG, "Erreur fermeture GATT server: " + e.getMessage());
            }
            gattServer = null;
        }
        updateStatus(BleStatus.STOPPED, null);
    }

    @SuppressLint("MissingPermission")
    public void sendReport(int buttonsMask, byte lx, byte ly, byte rx, byte ry) {
        final byte[] report = buildBleReport(buttonsMask, lx, ly, rx, ry);
        lastReport = report;

        final BluetoothGattServer server = gattServer;
        final BluetoothGattCharacteristic reportChar = inputReportCharacteristic;
        if (server == null || reportChar == null || subscribedDevices.isEmpty()) {
            return;
        }
        if (!hasBlePermissions(context)) {
            return;
        }

        bleExecutor.execute(() -> {
            for (BluetoothDevice device : subscribedDevices) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        server.notifyCharacteristicChanged(device, reportChar, false, report);
                    } else {
                        reportChar.setValue(report);
                        server.notifyCharacteristicChanged(device, reportChar, false);
                    }
                } catch (Exception e) {
                    Log.v(TAG, "Erreur notification BLE vers " + device.getAddress() + ": " + e.getMessage());
                }
            }
        });
    }

    @SuppressLint("MissingPermission")
    private void addNextService() {
        if (gattServer == null) return;
        BluetoothGattService next = pendingServices.poll();
        if (next != null) {
            boolean ok = gattServer.addService(next);
            if (!ok) {
                Log.e(TAG, "Échec addService: " + next.getUuid());
                updateStatus(BleStatus.ERROR, null);
            }
        } else {
            startAdvertising();
        }
    }

    @SuppressLint("MissingPermission")
    private void startAdvertising() {
        if (advertiser == null || isAdvertising) return;

        AdvertiseSettings settings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(true)
                .setTimeout(0)
                .build();

        // Paquet principal minimal (< 31 octets) avec UUID HID 0x1812
        AdvertiseData advertiseData = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(new ParcelUuid(UUID_SERVICE_HID))
                .build();

        // Scan response avec le nom de l'appareil
        AdvertiseData scanResponse = new AdvertiseData.Builder()
                .setIncludeDeviceName(true)
                .build();

        try {
            advertiser.startAdvertising(settings, advertiseData, scanResponse, advertiseCallback);
        } catch (Exception e) {
            Log.e(TAG, "Erreur démarrage advertising BLE: " + e.getMessage());
            updateStatus(BleStatus.ERROR, null);
        }
    }

    @SuppressLint("MissingPermission")
    private void stopAdvertising() {
        if (advertiser != null && isAdvertising) {
            try {
                advertiser.stopAdvertising(advertiseCallback);
            } catch (Exception ignored) {
            }
        }
        isAdvertising = false;
    }

    private BluetoothGattService buildDeviceInfoService() {
        BluetoothGattService service = new BluetoothGattService(
                UUID_SERVICE_DEVICE_INFO, BluetoothGattService.SERVICE_TYPE_PRIMARY);

        BluetoothGattCharacteristic manufacturer = new BluetoothGattCharacteristic(
                UUID_CHAR_MANUFACTURER,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ);
        manufacturer.setValue("NeoPad".getBytes(StandardCharsets.UTF_8));

        BluetoothGattCharacteristic model = new BluetoothGattCharacteristic(
                UUID_CHAR_MODEL_NUMBER,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ);
        model.setValue("NeoPad BLE Gamepad".getBytes(StandardCharsets.UTF_8));

        BluetoothGattCharacteristic pnpId = new BluetoothGattCharacteristic(
                UUID_CHAR_PNP_ID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ);
        pnpId.setValue(PNP_ID_VALUE);

        service.addCharacteristic(manufacturer);
        service.addCharacteristic(model);
        service.addCharacteristic(pnpId);
        return service;
    }

    private BluetoothGattService buildBatteryService() {
        BluetoothGattService service = new BluetoothGattService(
                UUID_SERVICE_BATTERY, BluetoothGattService.SERVICE_TYPE_PRIMARY);

        BluetoothGattCharacteristic batteryLevel = new BluetoothGattCharacteristic(
                UUID_CHAR_BATTERY_LEVEL,
                BluetoothGattCharacteristic.PROPERTY_READ | BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ);
        batteryLevel.setValue(BATTERY_LEVEL_VALUE);

        BluetoothGattDescriptor cccd = new BluetoothGattDescriptor(
                UUID_DESC_CCCD,
                BluetoothGattDescriptor.PERMISSION_READ | BluetoothGattDescriptor.PERMISSION_WRITE);
        batteryLevel.addDescriptor(cccd);

        service.addCharacteristic(batteryLevel);
        return service;
    }

    private BluetoothGattService buildHidService() {
        BluetoothGattService service = new BluetoothGattService(
                UUID_SERVICE_HID, BluetoothGattService.SERVICE_TYPE_PRIMARY);

        BluetoothGattCharacteristic hidInfo = new BluetoothGattCharacteristic(
                UUID_CHAR_HID_INFO,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ);
        hidInfo.setValue(HID_INFO_VALUE);

        BluetoothGattCharacteristic reportMap = new BluetoothGattCharacteristic(
                UUID_CHAR_REPORT_MAP,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ);
        reportMap.setValue(BLE_REPORT_DESCRIPTOR);

        BluetoothGattCharacteristic controlPoint = new BluetoothGattCharacteristic(
                UUID_CHAR_HID_CTRL_POINT,
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE);

        BluetoothGattCharacteristic protoMode = new BluetoothGattCharacteristic(
                UUID_CHAR_PROTOCOL_MODE,
                BluetoothGattCharacteristic.PROPERTY_READ | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_READ | BluetoothGattCharacteristic.PERMISSION_WRITE);
        protoMode.setValue(new byte[]{protocolMode});

        BluetoothGattCharacteristic report = new BluetoothGattCharacteristic(
                UUID_CHAR_REPORT,
                BluetoothGattCharacteristic.PROPERTY_READ | BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ);
        report.setValue(lastReport);

        BluetoothGattDescriptor cccd = new BluetoothGattDescriptor(
                UUID_DESC_CCCD,
                BluetoothGattDescriptor.PERMISSION_READ | BluetoothGattDescriptor.PERMISSION_WRITE);
        BluetoothGattDescriptor reportRef = new BluetoothGattDescriptor(
                UUID_DESC_REPORT_REF,
                BluetoothGattDescriptor.PERMISSION_READ);
        reportRef.setValue(REPORT_REF_INPUT);

        report.addDescriptor(cccd);
        report.addDescriptor(reportRef);
        inputReportCharacteristic = report;

        service.addCharacteristic(hidInfo);
        service.addCharacteristic(reportMap);
        service.addCharacteristic(controlPoint);
        service.addCharacteristic(protoMode);
        service.addCharacteristic(report);
        return service;
    }

    private final AdvertiseCallback advertiseCallback = new AdvertiseCallback() {
        @Override
        public void onStartSuccess(AdvertiseSettings settingsInEffect) {
            isAdvertising = true;
            Log.i(TAG, "Advertising BLE HID (HOGP) actif !");
            if (activeHost == null) {
                updateStatus(BleStatus.ADVERTISING, null);
            }
        }

        @Override
        public void onStartFailure(int errorCode) {
            isAdvertising = false;
            Log.e(TAG, "Échec advertising BLE HID, code=" + errorCode);
            updateStatus(BleStatus.ERROR, null);
        }
    };

    private final BluetoothGattServerCallback gattServerCallback = new BluetoothGattServerCallback() {
        @Override
        public void onServiceAdded(int statusCode, BluetoothGattService service) {
            if (statusCode == BluetoothGatt.GATT_SUCCESS) {
                Log.d(TAG, "Service GATT ajouté: " + service.getUuid());
                addNextService();
            } else {
                Log.e(TAG, "Échec ajout service GATT " + service.getUuid() + " status=" + statusCode);
                updateStatus(BleStatus.ERROR, null);
            }
        }

        @SuppressLint("MissingPermission")
        @Override
        public void onConnectionStateChange(BluetoothDevice device, int statusCode, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connectedDevices.add(device);
                activeHost = device;
                Log.i(TAG, "Hôte BLE connecté: " + device.getAddress());
                updateStatus(BleStatus.CONNECTED, device);
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                connectedDevices.remove(device);
                subscribedDevices.remove(device);
                Log.i(TAG, "Hôte BLE déconnecté: " + device.getAddress());
                if (connectedDevices.isEmpty()) {
                    activeHost = null;
                    updateStatus(isAdvertising ? BleStatus.ADVERTISING : BleStatus.STOPPED, null);
                } else {
                    activeHost = connectedDevices.iterator().next();
                    updateStatus(BleStatus.CONNECTED, activeHost);
                }
            }
        }

        @SuppressLint("MissingPermission")
        @Override
        public void onCharacteristicReadRequest(BluetoothDevice device, int requestId, int offset,
                                                BluetoothGattCharacteristic characteristic) {
            if (gattServer == null) return;
            byte[] value = getCharacteristicValue(characteristic.getUuid());
            if (value == null) {
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null);
                return;
            }
            if (offset > value.length) {
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null);
                return;
            }
            byte[] slice = Arrays.copyOfRange(value, offset, value.length);
            gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice);
        }

        @SuppressLint("MissingPermission")
        @Override
        public void onCharacteristicWriteRequest(BluetoothDevice device, int requestId,
                                                 BluetoothGattCharacteristic characteristic,
                                                 boolean preparedWrite, boolean responseNeeded,
                                                 int offset, byte[] value) {
            if (UUID_CHAR_PROTOCOL_MODE.equals(characteristic.getUuid()) && value != null && value.length > 0) {
                protocolMode = value[0];
            }
            if (responseNeeded && gattServer != null) {
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value);
            }
        }

        @SuppressLint("MissingPermission")
        @Override
        public void onDescriptorReadRequest(BluetoothDevice device, int requestId, int offset,
                                            BluetoothGattDescriptor descriptor) {
            if (gattServer == null) return;
            byte[] value;
            if (UUID_DESC_REPORT_REF.equals(descriptor.getUuid())) {
                value = REPORT_REF_INPUT;
            } else if (UUID_DESC_CCCD.equals(descriptor.getUuid())) {
                boolean enabled = subscribedDevices.contains(device);
                value = enabled ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        : BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE;
            } else {
                value = new byte[0];
            }
            byte[] slice = offset <= value.length ? Arrays.copyOfRange(value, offset, value.length) : new byte[0];
            gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice);
        }

        @SuppressLint("MissingPermission")
        @Override
        public void onDescriptorWriteRequest(BluetoothDevice device, int requestId,
                                             BluetoothGattDescriptor descriptor,
                                             boolean preparedWrite, boolean responseNeeded,
                                             int offset, byte[] value) {
            if (UUID_DESC_CCCD.equals(descriptor.getUuid())
                    && descriptor.getCharacteristic() != null
                    && UUID_CHAR_REPORT.equals(descriptor.getCharacteristic().getUuid())) {
                if (Arrays.equals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE, value)) {
                    subscribedDevices.add(device);
                    activeHost = device;
                    Log.i(TAG, "Hôte BLE abonné aux rapports HID: " + device.getAddress());
                    updateStatus(BleStatus.CONNECTED, device);
                } else {
                    subscribedDevices.remove(device);
                }
            }
            if (responseNeeded && gattServer != null) {
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value);
            }
        }
    };

    private byte[] getCharacteristicValue(UUID uuid) {
        if (UUID_CHAR_REPORT_MAP.equals(uuid)) return BLE_REPORT_DESCRIPTOR;
        if (UUID_CHAR_HID_INFO.equals(uuid)) return HID_INFO_VALUE;
        if (UUID_CHAR_REPORT.equals(uuid)) return lastReport;
        if (UUID_CHAR_PROTOCOL_MODE.equals(uuid)) return new byte[]{protocolMode};
        if (UUID_CHAR_BATTERY_LEVEL.equals(uuid)) return BATTERY_LEVEL_VALUE;
        if (UUID_CHAR_MANUFACTURER.equals(uuid)) return "NeoPad".getBytes(StandardCharsets.UTF_8);
        if (UUID_CHAR_MODEL_NUMBER.equals(uuid)) return "NeoPad BLE Gamepad".getBytes(StandardCharsets.UTF_8);
        if (UUID_CHAR_PNP_ID.equals(uuid)) return PNP_ID_VALUE;
        return null;
    }

    private void updateStatus(BleStatus newStatus, BluetoothDevice device) {
        this.status = newStatus;
        this.activeHost = device;
        mainHandler.post(() -> {
            for (BleConnectionListener listener : listeners) {
                listener.onBleStatusChanged(newStatus, device);
            }
        });
    }
}
