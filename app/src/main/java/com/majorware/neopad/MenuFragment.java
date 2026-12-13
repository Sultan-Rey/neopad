package com.majorware.neopad;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.majorware.neopad.databinding.FragmentMenuBinding;

public class MenuFragment extends Fragment implements HIDService.ConnectionListener {

    private FragmentMenuBinding binding;
    private BluetoothAdapter bluetoothAdapter;
    private HIDService hidService;

    public MenuFragment() {
        // Constructeur public requis
    }

    public static MenuFragment newInstance() {
        return new MenuFragment();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentMenuBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();

        try {
            hidService = HIDService.getInstance(requireContext());
            hidService.addConnectionListener(this);
        } catch (HIDService.BluetoothUnavailableException ignored) {
        }

        // 1. Clic sur Carte "Lancer la Manette"
        binding.cardLaunch.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            navigateToFragment(new ControllerFragment());
        });

        // 2. Clic sur Carte "Configuration & Appareils"
        binding.cardConfigure.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            navigateToFragment(new ConfigurationFragment());
        });

        // 3. Clic sur Carte "Boutique de Thèmes & Skins"
        binding.cardSkins.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            navigateToFragment(new SkinStoreFragment());
        });

        // 4. Clic sur le badge de statut -> Redirection vers Configuration
        binding.menuStatusBadge.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            navigateToFragment(new ConfigurationFragment());
        });

        // 5. Chargement de la bannière AdMob (Hors-jeu)
        PadPreferences prefs = new PadPreferences(requireContext());
        AdManager.getInstance().attachBanner(getActivity(), binding.adBannerContainer, prefs);

        updateBluetoothBadge();
        updateActiveSkinBadge();
    }

    @Override
    public void onResume() {
        super.onResume();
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
        }
        updateBluetoothBadge();
        updateActiveSkinBadge();
    }

    private void updateActiveSkinBadge() {
        if (binding == null || !isAdded()) return;
        PadPreferences prefs = new PadPreferences(requireContext());
        PadSkin skin = SkinManager.getInstance().getActiveSkin(prefs);
        binding.tvActiveSkinName.setText(getString(R.string.card_skins_desc, skin.getName(requireContext()), skin.getBadge(requireContext())));
    }

    private void updateBluetoothBadge() {
        if (binding == null || !isAdded()) return;

        PadPreferences prefs = new PadPreferences(requireContext());
        if (prefs.isWifiMode()) {
            binding.menuStatusText.setText(getString(R.string.menu_status_wifi_ready, prefs.getWifiHost()));
            binding.menuStatusDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_green, null))
            );
            binding.tvFooterStatus.setText(getString(R.string.menu_footer_wifi_active, prefs.getWifiHost()));
            return;
        }

        if (prefs.isBleMode()) {
            BleHidService bleService = BleHidService.getInstance(requireContext());
            if (bleService.isConnected()) {
                BluetoothDevice host = bleService.getActiveHost();
                String name = "HOST";
                if (host != null && HIDService.hasBluetoothConnectPermission(requireContext()) && host.getName() != null) {
                    name = host.getName();
                }
                binding.menuStatusText.setText(getString(R.string.menu_status_bt_connected, name));
                binding.menuStatusDot.setBackgroundTintList(
                        ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_green, null))
                );
                binding.tvFooterStatus.setText(getString(R.string.menu_footer_connected, name));
            } else {
                binding.menuStatusText.setText(getString(R.string.menu_status_ble_ready));
                binding.menuStatusDot.setBackgroundTintList(
                        ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_cyan, null))
                );
                binding.tvFooterStatus.setText(getString(R.string.menu_footer_ble_active));
            }
            return;
        }

        boolean isBtEnabled = bluetoothAdapter != null && bluetoothAdapter.isEnabled();
        if (!isBtEnabled) {
            binding.menuStatusText.setText(getString(R.string.menu_status_bt_off));
            binding.menuStatusDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_red, null))
            );
            binding.tvFooterStatus.setText(getString(R.string.menu_footer_enable_bt));
            return;
        }

        boolean isConnected = hidService != null && hidService.isConnected();
        HIDService.HidStatus status = hidService != null ? hidService.getHidStatus() : HIDService.HidStatus.INITIALIZING;

        if (isConnected) {
            BluetoothDevice host = hidService.getHostDevice();
            String name = "HOST";
            if (host != null && HIDService.hasBluetoothConnectPermission(requireContext())) {
                if (host.getName() != null) name = host.getName();
            }
            binding.menuStatusText.setText(getString(R.string.menu_status_bt_connected, name));
            binding.menuStatusDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_green, null))
            );
            binding.tvFooterStatus.setText(getString(R.string.menu_footer_connected, name));
        } else if (status == HIDService.HidStatus.UNSUPPORTED_ANDROID_VERSION
                || status == HIDService.HidStatus.UNSUPPORTED_PROFILE
                || status == HIDService.HidStatus.REGISTRATION_FAILED) {
            binding.menuStatusText.setText(getString(R.string.menu_status_bt_hid_unsupported));
            binding.menuStatusDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_red, null))
            );
            binding.tvFooterStatus.setText(getString(R.string.menu_footer_hid_unsupported));
        } else if (status == HIDService.HidStatus.READY) {
            binding.menuStatusText.setText(getString(R.string.menu_status_bt_ready));
            binding.menuStatusDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_cyan, null))
            );
            binding.tvFooterStatus.setText(getString(R.string.menu_footer_waiting_host));
        } else {
            binding.menuStatusText.setText(getString(R.string.menu_status_bt_initializing));
            binding.menuStatusDot.setBackgroundTintList(
                    ColorStateList.valueOf(getResources().getColor(R.color.pad_accent_yellow, null))
            );
            binding.tvFooterStatus.setText(getString(R.string.menu_footer_waiting_host));
        }
    }

    @Override
    public void onConnectionStateChanged(BluetoothDevice device, boolean connected) {
        updateBluetoothBadge();
    }

    @Override
    public void onAppStatusChanged(boolean registered) {
        updateBluetoothBadge();
    }

    @Override
    public void onHidStatusChanged(HIDService.HidStatus status) {
        updateBluetoothBadge();
    }

    private void navigateToFragment(Fragment fragment) {
        FragmentManager fragmentManager = getParentFragmentManager();
        FragmentTransaction fragmentTransaction = fragmentManager.beginTransaction();
        fragmentTransaction.setCustomAnimations(
                android.R.anim.fade_in,
                android.R.anim.fade_out,
                android.R.anim.fade_in,
                android.R.anim.fade_out
        );
        fragmentTransaction.replace(R.id.main, fragment);
        fragmentTransaction.addToBackStack(null);
        fragmentTransaction.commit();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (hidService != null) {
            hidService.removeConnectionListener(this);
        }
        binding = null;
    }
}
