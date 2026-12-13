package com.majorware.neopad;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.majorware.neopad.databinding.FragmentConfigurationBinding;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ConfigurationFragment extends Fragment implements HIDService.ConnectionListener, BleHidService.BleConnectionListener {

    private static final String TAG = "ConfigurationFragment";

    private FragmentConfigurationBinding binding;
    private BluetoothAdapter bluetoothAdapter;
    private BluetoothDeviceAdapter deviceAdapter;
    private HIDService hidService;
    private BleHidService bleHidService;
    private PadPreferences padPreferences;

    private final List<BluetoothDevice> discoveredDevices = new ArrayList<>();
    private final Set<String> discoveredAddresses = new HashSet<>();
    private boolean isReceiverRegistered = false;

    private final ActivityResultLauncher<Intent> enableBtLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                ensureHidServiceReady();
                updateBluetoothStatus();
                refreshDevices();
            });

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), permissions -> {
                boolean allGranted = true;
                for (Boolean granted : permissions.values()) {
                    if (!granted) {
                        allGranted = false;
                        break;
                    }
                }
                if (allGranted) {
                    if (padPreferences != null && padPreferences.isBleMode()) {
                        ensureBleServiceReady();
                    } else {
                        ensureHidServiceReady();
                        startBluetoothDiscovery();
                    }
                } else {
                    Toast.makeText(requireContext(), R.string.toast_permission_required, Toast.LENGTH_SHORT).show();
                }
            });

    private final BroadcastReceiver discoveryReceiver = new BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (device != null && device.getAddress() != null) {
                    if (!discoveredAddresses.contains(device.getAddress())) {
                        discoveredAddresses.add(device.getAddress());
                        discoveredDevices.add(device);
                        deviceAdapter.updateDevices(discoveredDevices);
                        updateDeviceCountUI();
                    }
                }
            } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
                refreshDevices();
                updateBluetoothStatus();
            } else if (BluetoothAdapter.ACTION_DISCOVERY_STARTED.equals(action)) {
                if (binding != null) {
                    binding.pbScanning.setVisibility(View.VISIBLE);
                    binding.btnScan.setText(R.string.config_bt_btn_stop_scan);
                }
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                if (binding != null) {
                    binding.pbScanning.setVisibility(View.GONE);
                    binding.btnScan.setText(R.string.config_bt_btn_scan);
                }
            }
        }
    };

    private void ensureHidServiceReady() {
        if (hidService == null) {
            try {
                hidService = HIDService.getInstance(requireContext());
                hidService.addConnectionListener(this);
            } catch (HIDService.BluetoothUnavailableException e) {
                Log.w(TAG, "Bluetooth non disponible", e);
                return;
            }
        }
        hidService.ensureRegistered();
        hidService.checkConnectedDevices();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentConfigurationBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        padPreferences = new PadPreferences(requireContext());

        // 1. Initialisation sécurisée des services HID / BLE HID
        try {
            hidService = HIDService.getInstance(requireContext());
            hidService.addConnectionListener(this);
        } catch (HIDService.BluetoothUnavailableException e) {
            Log.w(TAG, "Bluetooth non disponible au démarrage de la configuration", e);
        }
        bleHidService = BleHidService.getInstance(requireContext());
        bleHidService.addListener(this);

        // 2. Bouton Retour
        binding.btnBack.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            FragmentManager fragmentManager = getParentFragmentManager();
            if (fragmentManager.getBackStackEntryCount() > 0) {
                fragmentManager.popBackStack();
            } else {
                fragmentManager.beginTransaction()
                        .replace(R.id.main, new MenuFragment())
                        .commit();
            }
        });

        // 3. Configuration RecyclerView
        deviceAdapter = new BluetoothDeviceAdapter(device -> {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            connectToHostDevice(device);
        });

        binding.rvDevices.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvDevices.setAdapter(deviceAdapter);

        // 4. Bouton Activer Bluetooth
        binding.btnEnableBluetooth.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            requestEnableBluetooth();
        });

        // 5. Bouton Rendre Visible pour l'Appairage (PC / Mac / Console)
        binding.btnMakeDiscoverable.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            makeDeviceDiscoverable();
        });

        // 6. Switch Bluetooth
        binding.switchBluetooth.setOnClickListener(v -> {
            boolean isChecked = binding.switchBluetooth.isChecked();
            if (isChecked) {
                requestEnableBluetooth();
            } else {
                if (bluetoothAdapter != null && bluetoothAdapter.isEnabled()) {
                    if (HIDService.hasBluetoothConnectPermission(requireContext())) {
                        bluetoothAdapter.disable();
                    }
                }
                updateBluetoothStatus();
            }
        });

        // 7. Bouton Scan / Découverte
        binding.btnScan.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (bluetoothAdapter != null && bluetoothAdapter.isDiscovering()) {
                cancelDiscovery();
            } else {
                if (checkAndRequestPermissions()) {
                    startBluetoothDiscovery();
                }
            }
        });

        // 8. Liaison des Préférences
        setupPreferencesUI();
        setupConnectionModeUI();

        // 9. Enregistrement des filtres Bluetooth Discovery
        registerDiscoveryReceiver();

        updateBluetoothStatus();
        refreshDevices();
    }

    private void makeDeviceDiscoverable() {
        if (bluetoothAdapter == null) {
            Toast.makeText(requireContext(), R.string.toast_bt_unsupported, Toast.LENGTH_SHORT).show();
            return;
        }

        if (!HIDService.hasBluetoothConnectPermission(requireContext())) {
            checkAndRequestPermissions();
            return;
        }

        if (!bluetoothAdapter.isEnabled()) {
            requestEnableBluetooth();
            return;
        }

        // Rend le smartphone visible pendant 300 secondes pour que le PC le détecte
        Intent discoverableIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
        discoverableIntent.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300);
        startActivity(discoverableIntent);
        Toast.makeText(requireContext(), R.string.toast_bt_pairing_tip, Toast.LENGTH_LONG).show();
    }

    private void registerDiscoveryReceiver() {
        if (!isReceiverRegistered && getContext() != null) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(BluetoothDevice.ACTION_FOUND);
            filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
            filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);
            filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
            requireContext().registerReceiver(discoveryReceiver, filter);
            isReceiverRegistered = true;
        }
    }

    private void unregisterDiscoveryReceiver() {
        if (isReceiverRegistered && getContext() != null) {
            try {
                requireContext().unregisterReceiver(discoveryReceiver);
            } catch (Exception ignored) {
            }
            isReceiverRegistered = false;
        }
    }

    @SuppressLint("MissingPermission")
    private void startBluetoothDiscovery() {
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            requestEnableBluetooth();
            return;
        }

        refreshDevices();

        if (bluetoothAdapter.isDiscovering()) {
            bluetoothAdapter.cancelDiscovery();
        }

        boolean started = bluetoothAdapter.startDiscovery();
        if (started) {
            Toast.makeText(requireContext(), R.string.toast_bt_scanning, Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(requireContext(), R.string.toast_bt_scan_failed, Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressLint("MissingPermission")
    private void cancelDiscovery() {
        if (bluetoothAdapter != null && bluetoothAdapter.isDiscovering()) {
            bluetoothAdapter.cancelDiscovery();
        }
    }

    private void setupPreferencesUI() {
        // Gâchettes Volume
        binding.switchVolumeTriggers.setChecked(padPreferences.isVolumeTriggersEnabled());
        binding.switchVolumeTriggers.setOnCheckedChangeListener((btn, isChecked) -> {
            padPreferences.setVolumeTriggersEnabled(isChecked);
        });

        // Haptique
        binding.switchHaptics.setChecked(padPreferences.isHapticsEnabled());
        binding.switchHaptics.setOnCheckedChangeListener((btn, isChecked) -> {
            padPreferences.setHapticsEnabled(isChecked);
        });

        // Clic sonore tactile
        binding.switchSoundFeedback.setChecked(padPreferences.isSoundFeedbackEnabled());
        binding.switchSoundFeedback.setOnCheckedChangeListener((btn, isChecked) -> {
            padPreferences.setSoundFeedbackEnabled(isChecked);
        });

        // Navigation Stick compatible menus (Sync D-Pad)
        binding.switchStickDpadSync.setChecked(padPreferences.isStickDpadSyncEnabled());
        binding.switchStickDpadSync.setOnCheckedChangeListener((btn, isChecked) -> {
            padPreferences.setStickDpadSyncEnabled(isChecked);
        });

        // Auto-Sprint sur Stick Gauche (PES / FIFA / FPS)
        boolean autoSprintEnabled = padPreferences.isAutoSprintEnabled();
        binding.switchAutoSprint.setChecked(autoSprintEnabled);
        binding.layoutAutoSprintButton.setVisibility(autoSprintEnabled ? View.VISIBLE : View.GONE);
        binding.switchAutoSprint.setOnCheckedChangeListener((btn, isChecked) -> {
            padPreferences.setAutoSprintEnabled(isChecked);
            binding.layoutAutoSprintButton.setVisibility(isChecked ? View.VISIBLE : View.GONE);
        });

        String sprintBtn = padPreferences.getAutoSprintButton();
        if (PadPreferences.SPRINT_BTN_R2.equals(sprintBtn)) {
            binding.rbSprintR2.setChecked(true);
        } else if (PadPreferences.SPRINT_BTN_L3.equals(sprintBtn)) {
            binding.rbSprintL3.setChecked(true);
        } else {
            binding.rbSprintR1.setChecked(true);
        }
        binding.rgAutoSprintButton.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rb_sprint_r2) {
                padPreferences.setAutoSprintButton(PadPreferences.SPRINT_BTN_R2);
            } else if (checkedId == R.id.rb_sprint_l3) {
                padPreferences.setAutoSprintButton(PadPreferences.SPRINT_BTN_L3);
            } else {
                padPreferences.setAutoSprintButton(PadPreferences.SPRINT_BTN_R1);
            }
        });

        // Gyroscope
        binding.switchGyro.setChecked(padPreferences.isGyroEnabled());
        updateGyroVisibility(padPreferences.isGyroEnabled());
        binding.switchGyro.setOnCheckedChangeListener((btn, isChecked) -> {
            padPreferences.setGyroEnabled(isChecked);
            updateGyroVisibility(isChecked);
        });

        // Gyro L2 Trigger Only
        binding.switchGyroTrigger.setChecked(padPreferences.isGyroTriggerOnly());
        binding.switchGyroTrigger.setOnCheckedChangeListener((btn, isChecked) -> {
            padPreferences.setGyroTriggerOnly(isChecked);
        });

        // Sensibilité Gyro
        int sens = padPreferences.getGyroSensitivity();
        binding.seekbarGyroSensitivity.setProgress(sens);
        binding.tvGyroSensitivityVal.setText(sens + " / 10");
        binding.seekbarGyroSensitivity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int validProgress = Math.max(1, progress);
                binding.tvGyroSensitivityVal.setText(validProgress + " / 10");
                if (fromUser) {
                    padPreferences.setGyroSensitivity(validProgress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
    }

    private void updateGyroVisibility(boolean enabled) {
        binding.layoutGyroTrigger.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.layoutGyroSensitivity.setVisibility(enabled ? View.VISIBLE : View.GONE);
    }

    private void ensureBleServiceReady() {
        if (bleHidService == null) {
            bleHidService = BleHidService.getInstance(requireContext());
            bleHidService.addListener(this);
        }
        if (!BleHidService.hasBlePermissions(requireContext())) {
            checkAndRequestPermissions();
            return;
        }
        bleHidService.start();
        updateBleStatusUI(bleHidService.getStatus(), bleHidService.getActiveHost());
    }

    private void updateBleStatusUI(BleHidService.BleStatus status, BluetoothDevice device) {
        if (binding == null || !isAdded()) return;
        switch (status) {
            case CONNECTED: {
                String name = "HOST";
                if (device != null && HIDService.hasBluetoothConnectPermission(requireContext()) && device.getName() != null) {
                    name = device.getName();
                }
                binding.tvBleStatus.setText(getString(R.string.config_ble_status_connected, name));
                binding.tvBleStatus.setTextColor(getResources().getColor(R.color.pad_accent_green, null));
                break;
            }
            case ADVERTISING:
            case STARTING:
                binding.tvBleStatus.setText(R.string.config_ble_status_advertising);
                binding.tvBleStatus.setTextColor(getResources().getColor(R.color.pad_accent_cyan, null));
                break;
            case UNSUPPORTED:
            case ERROR:
                binding.tvBleStatus.setText(R.string.config_ble_status_unsupported);
                binding.tvBleStatus.setTextColor(getResources().getColor(R.color.pad_accent_red, null));
                break;
            case BLUETOOTH_OFF:
                binding.tvBleStatus.setText(R.string.config_ble_status_off);
                binding.tvBleStatus.setTextColor(getResources().getColor(R.color.pad_accent_yellow, null));
                break;
            default:
                binding.tvBleStatus.setText(R.string.config_ble_status_stopped);
                binding.tvBleStatus.setTextColor(getResources().getColor(R.color.pad_text_muted, null));
                break;
        }
    }

    @Override
    public void onBleStatusChanged(BleHidService.BleStatus status, BluetoothDevice device) {
        if (binding == null || !isAdded()) return;
        updateBleStatusUI(status, device);
        updateBluetoothStatus();
    }

    private void setupConnectionModeUI() {
        boolean isWifi = padPreferences.isWifiMode();
        boolean isBle = padPreferences.isBleMode();
        binding.rbModeWifi.setChecked(isWifi);
        binding.rbModeBle.setChecked(isBle);
        binding.rbModeBluetooth.setChecked(!isWifi && !isBle);
        binding.layoutWifiConfig.setVisibility(isWifi ? View.VISIBLE : View.GONE);
        binding.layoutBleConfig.setVisibility(isBle ? View.VISIBLE : View.GONE);

        if (isBle) {
            ensureBleServiceReady();
        }

        binding.rgConnectionMode.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rb_mode_wifi) {
                padPreferences.setConnectionMode(PadPreferences.MODE_WIFI);
                binding.layoutWifiConfig.setVisibility(View.VISIBLE);
                binding.layoutBleConfig.setVisibility(View.GONE);
                if (bleHidService != null) bleHidService.stop();
            } else if (checkedId == R.id.rb_mode_ble) {
                padPreferences.setConnectionMode(PadPreferences.MODE_BLE);
                binding.layoutWifiConfig.setVisibility(View.GONE);
                binding.layoutBleConfig.setVisibility(View.VISIBLE);
                ensureBleServiceReady();
            } else {
                padPreferences.setConnectionMode(PadPreferences.MODE_BLUETOOTH);
                binding.layoutWifiConfig.setVisibility(View.GONE);
                binding.layoutBleConfig.setVisibility(View.GONE);
                if (bleHidService != null) bleHidService.stop();
                ensureHidServiceReady();
            }
            updateBluetoothStatus();
        });

        binding.btnRestartBle.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (bleHidService != null) {
                bleHidService.stop();
            }
            ensureBleServiceReady();
        });

        binding.etWifiHost.setText(padPreferences.getWifiHost());
        binding.etWifiHost.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s != null && s.length() > 0) {
                    padPreferences.setWifiHost(s.toString().trim());
                }
            }
            @Override
            public void afterTextChanged(android.text.Editable s) {}
        });

        binding.btnAutoDiscoverPc.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            binding.tvWifiPingResult.setText(R.string.config_wifi_discovering);
            binding.tvWifiPingResult.setTextColor(getResources().getColor(R.color.pad_accent_cyan, null));

            WifiGamepadService.getInstance(requireContext()).discoverServer(new WifiGamepadService.DiscoveryCallback() {
                @Override
                public void onServerFound(String ip, String hostname) {
                    if (binding == null) return;
                    padPreferences.setWifiHost(ip);
                    binding.etWifiHost.setText(ip);
                    binding.tvWifiPingResult.setText(getString(R.string.config_wifi_found, hostname, ip));
                    binding.tvWifiPingResult.setTextColor(getResources().getColor(R.color.pad_accent_green, null));
                    Toast.makeText(requireContext(), getString(R.string.toast_wifi_pc_detected, hostname), Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onNotFound() {
                    if (binding == null) return;
                    binding.tvWifiPingResult.setText(R.string.config_wifi_not_found);
                    binding.tvWifiPingResult.setTextColor(getResources().getColor(R.color.pad_accent_yellow, null));
                }
            });
        });

        binding.btnTestWifi.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            String host = binding.etWifiHost.getText().toString().trim();
            if (host.isEmpty()) host = "192.168.1.18";
            binding.tvWifiPingResult.setText(getString(R.string.config_wifi_testing, host, 8888));
            binding.tvWifiPingResult.setTextColor(getResources().getColor(R.color.pad_accent_cyan, null));

            WifiGamepadService.getInstance(requireContext()).testConnection(host, 8888, new WifiGamepadService.PingCallback() {
                @Override
                public void onSuccess(long latencyMs) {
                    if (binding == null) return;
                    binding.tvWifiPingResult.setText(getString(R.string.config_wifi_ping_success, latencyMs));
                    binding.tvWifiPingResult.setTextColor(getResources().getColor(R.color.pad_accent_green, null));
                }

                @Override
                public void onFailure(String error) {
                    if (binding == null) return;
                    binding.tvWifiPingResult.setText(getString(R.string.config_wifi_ping_fail, error));
                    binding.tvWifiPingResult.setTextColor(getResources().getColor(R.color.pad_accent_yellow, null));
                }
            });
        });
    }

    private void connectToHostDevice(BluetoothDevice device) {
        if (device == null) return;

        cancelDiscovery();

        String name = device.getAddress();
        if (HIDService.hasBluetoothConnectPermission(requireContext())) {
            if (device.getName() != null) name = device.getName();
        }

        if (hidService == null) {
            try {
                hidService = HIDService.getInstance(requireContext());
                hidService.addConnectionListener(this);
            } catch (HIDService.BluetoothUnavailableException e) {
                Toast.makeText(requireContext(), R.string.toast_bt_enable_first, Toast.LENGTH_SHORT).show();
                return;
            }
        }

        boolean initiated = hidService.connect(device);
        if (initiated) {
            Toast.makeText(requireContext(), getString(R.string.toast_bt_connecting, name), Toast.LENGTH_SHORT).show();
        }
    }

    private void requestEnableBluetooth() {
        if (bluetoothAdapter == null) {
            Toast.makeText(requireContext(), R.string.toast_bt_unsupported, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!HIDService.hasBluetoothConnectPermission(requireContext())) {
            checkAndRequestPermissions();
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            Intent enableBtIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
            enableBtLauncher.launch(enableBtIntent);
        }
    }

    private void updateBluetoothStatus() {
        if (binding == null) return;

        boolean isWifiMode = (padPreferences != null && padPreferences.isWifiMode());
        boolean isBleMode = (padPreferences != null && padPreferences.isBleMode());
        if (isWifiMode) {
            binding.tvHeaderBtState.setText(R.string.config_state_wifi);
            binding.dotBtIndicator.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_green, null))
            );
        } else if (isBleMode && bleHidService != null) {
            updateBleStatusUI(bleHidService.getStatus(), bleHidService.getActiveHost());
            if (bleHidService.isConnected()) {
                binding.tvHeaderBtState.setText(R.string.config_state_connected);
                binding.dotBtIndicator.setBackgroundTintList(
                        ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_green, null))
                );
            } else {
                binding.tvHeaderBtState.setText(R.string.config_state_ble);
                binding.dotBtIndicator.setBackgroundTintList(
                        ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_cyan, null))
                );
            }
        }
        isWifiMode = isWifiMode || isBleMode;

        if (bluetoothAdapter == null) {
            binding.tvBluetoothStatus.setText(R.string.config_state_unsupported);
            binding.switchBluetooth.setEnabled(false);
            binding.switchBluetooth.setChecked(false);
            binding.btnEnableBluetooth.setVisibility(View.GONE);
            if (!isWifiMode) {
                binding.tvHeaderBtState.setText(R.string.config_state_unavailable);
                binding.dotBtIndicator.setBackgroundTintList(
                        ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_red, null))
                );
            }
            return;
        }

        boolean isEnabled = bluetoothAdapter.isEnabled();
        binding.switchBluetooth.setChecked(isEnabled);

        if (isEnabled) {
            binding.btnEnableBluetooth.setVisibility(View.GONE);
            HIDService.HidStatus status = hidService != null ? hidService.getHidStatus() : HIDService.HidStatus.INITIALIZING;
            boolean isConnected = hidService != null && hidService.isConnected();

            if (isConnected) {
                binding.tvBluetoothStatus.setText(R.string.config_bt_status_connected);
                if (deviceAdapter != null && hidService.getHostDevice() != null) {
                    deviceAdapter.setConnectedAddress(hidService.getHostDevice().getAddress());
                }
                if (!isWifiMode) {
                    binding.tvHeaderBtState.setText(R.string.config_state_connected);
                    binding.dotBtIndicator.setBackgroundTintList(
                            ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_green, null))
                    );
                }
            } else if (status == HIDService.HidStatus.UNSUPPORTED_ANDROID_VERSION
                    || status == HIDService.HidStatus.UNSUPPORTED_PROFILE) {
                binding.tvBluetoothStatus.setText(R.string.config_bt_status_hid_unsupported);
                if (deviceAdapter != null) {
                    deviceAdapter.setConnectedAddress(null);
                }
                if (!isWifiMode) {
                    binding.tvHeaderBtState.setText(R.string.config_state_hid_unsupported);
                    binding.dotBtIndicator.setBackgroundTintList(
                            ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_red, null))
                    );
                }
            } else if (status == HIDService.HidStatus.REGISTRATION_FAILED) {
                binding.tvBluetoothStatus.setText(R.string.config_bt_status_hid_reg_failed);
                if (deviceAdapter != null) {
                    deviceAdapter.setConnectedAddress(null);
                }
                if (!isWifiMode) {
                    binding.tvHeaderBtState.setText(R.string.config_state_hid_unsupported);
                    binding.dotBtIndicator.setBackgroundTintList(
                            ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_red, null))
                    );
                }
            } else if (status == HIDService.HidStatus.PERMISSION_MISSING) {
                binding.tvBluetoothStatus.setText(R.string.config_bt_status_permission_needed);
                if (deviceAdapter != null) {
                    deviceAdapter.setConnectedAddress(null);
                }
                if (!isWifiMode) {
                    binding.tvHeaderBtState.setText(R.string.config_state_unavailable);
                    binding.dotBtIndicator.setBackgroundTintList(
                            ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_yellow, null))
                    );
                }
            } else if (status == HIDService.HidStatus.READY) {
                binding.tvBluetoothStatus.setText(R.string.config_bt_status_ready);
                if (deviceAdapter != null) {
                    deviceAdapter.setConnectedAddress(null);
                }
                if (!isWifiMode) {
                    binding.tvHeaderBtState.setText(R.string.config_state_operational);
                    binding.dotBtIndicator.setBackgroundTintList(
                            ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_cyan, null))
                    );
                }
            } else {
                binding.tvBluetoothStatus.setText(R.string.config_bt_status_initializing);
                if (deviceAdapter != null) {
                    deviceAdapter.setConnectedAddress(null);
                }
                if (!isWifiMode) {
                    binding.tvHeaderBtState.setText(R.string.config_state_initializing);
                    binding.dotBtIndicator.setBackgroundTintList(
                            ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_yellow, null))
                    );
                }
            }
        } else {
            binding.btnEnableBluetooth.setVisibility(View.VISIBLE);
            binding.tvBluetoothStatus.setText(R.string.config_bt_status_off);
            if (!isWifiMode) {
                binding.tvHeaderBtState.setText(R.string.config_state_inactive);
                binding.dotBtIndicator.setBackgroundTintList(
                        ColorStateList.valueOf(getResources().getColor(R.color.pad_text_muted, null))
                );
            }
        }
    }

    private boolean checkAndRequestPermissions() {
        List<String> neededPermissions = new ArrayList<>();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                neededPermissions.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_SCAN)
                    != PackageManager.PERMISSION_GRANTED) {
                neededPermissions.add(Manifest.permission.BLUETOOTH_SCAN);
            }
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_ADVERTISE)
                    != PackageManager.PERMISSION_GRANTED) {
                neededPermissions.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            }
        } else {
            // Android 9, 10, 11 requièrent la localisation pour la découverte Bluetooth
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED) {
                neededPermissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
            }
        }

        if (!neededPermissions.isEmpty()) {
            permissionLauncher.launch(neededPermissions.toArray(new String[0]));
            return false;
        }
        return true;
    }

    @SuppressLint("MissingPermission")
    private void refreshDevices() {
        if (binding == null || bluetoothAdapter == null) return;

        discoveredDevices.clear();
        discoveredAddresses.clear();

        if (!bluetoothAdapter.isEnabled()) {
            deviceAdapter.updateDevices(discoveredDevices);
            updateDeviceCountUI();
            return;
        }

        if (!HIDService.hasBluetoothConnectPermission(requireContext())) {
            checkAndRequestPermissions();
            return;
        }

        // 1. Charger les appareils déjà appairés
        Set<BluetoothDevice> pairedDevices = bluetoothAdapter.getBondedDevices();
        if (pairedDevices != null) {
            for (BluetoothDevice device : pairedDevices) {
                if (device != null && device.getAddress() != null) {
                    discoveredAddresses.add(device.getAddress());
                    discoveredDevices.add(device);
                }
            }
        }

        deviceAdapter.updateDevices(discoveredDevices);
        updateDeviceCountUI();
    }

    private void updateDeviceCountUI() {
        if (binding == null) return;
        int count = discoveredDevices.size();
        binding.tvDeviceCount.setText(getString(R.string.config_device_count, count));

        if (discoveredDevices.isEmpty()) {
            binding.layoutEmptyDevices.setVisibility(View.VISIBLE);
            binding.rvDevices.setVisibility(View.GONE);
        } else {
            binding.layoutEmptyDevices.setVisibility(View.GONE);
            binding.rvDevices.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onConnectionStateChanged(BluetoothDevice device, boolean connected) {
        if (binding == null || !isAdded()) return;
        updateBluetoothStatus();
        if (connected && device != null) {
            String name = device.getAddress();
            if (HIDService.hasBluetoothConnectPermission(requireContext())) {
                if (device.getName() != null) name = device.getName();
            }
            Toast.makeText(requireContext(), getString(R.string.toast_bt_connected, name), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onAppStatusChanged(boolean registered) {
        if (binding == null || !isAdded()) return;
        updateBluetoothStatus();
    }

    @Override
    public void onHidStatusChanged(HIDService.HidStatus status) {
        if (binding == null || !isAdded()) return;
        updateBluetoothStatus();
    }

    @Override
    public void onConnectionError(BluetoothDevice device, HIDService.HidError error) {
        if (binding == null || !isAdded()) return;
        updateBluetoothStatus();

        String name = getString(R.string.bt_device_default_name);
        if (device != null) {
            name = device.getAddress();
            if (HIDService.hasBluetoothConnectPermission(requireContext()) && device.getName() != null) {
                name = device.getName();
            }
        }

        switch (error) {
            case UNSUPPORTED_DEVICE:
                Toast.makeText(requireContext(), R.string.toast_bt_hid_unsupported, Toast.LENGTH_LONG).show();
                break;
            case REGISTRATION_FAILED:
                Toast.makeText(requireContext(), R.string.toast_bt_hid_reg_failed, Toast.LENGTH_LONG).show();
                break;
            case PERMISSION_MISSING:
                Toast.makeText(requireContext(), R.string.toast_permission_required, Toast.LENGTH_LONG).show();
                checkAndRequestPermissions();
                break;
            case BLUETOOTH_OFF:
                Toast.makeText(requireContext(), R.string.toast_bt_enable_first, Toast.LENGTH_SHORT).show();
                break;
            case BOND_FAILED:
                Toast.makeText(requireContext(), getString(R.string.toast_bt_bond_failed, name), Toast.LENGTH_LONG).show();
                break;
            case CONNECT_REJECTED:
                Toast.makeText(requireContext(), getString(R.string.toast_bt_connect_rejected, name), Toast.LENGTH_LONG).show();
                break;
            case CONNECT_TIMEOUT:
                Toast.makeText(requireContext(), getString(R.string.toast_bt_connect_timeout, name), Toast.LENGTH_LONG).show();
                break;
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        registerDiscoveryReceiver();
        ensureHidServiceReady();
        updateBluetoothStatus();
        refreshDevices();
    }

    @Override
    public void onPause() {
        super.onPause();
        cancelDiscovery();
        unregisterDiscoveryReceiver();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        cancelDiscovery();
        unregisterDiscoveryReceiver();
        if (hidService != null) {
            hidService.removeConnectionListener(this);
        }
        if (bleHidService != null) {
            bleHidService.removeListener(this);
        }
        binding = null;
    }
}
