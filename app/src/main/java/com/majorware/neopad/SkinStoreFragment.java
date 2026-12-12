package com.majorware.neopad;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.majorware.neopad.databinding.FragmentSkinStoreBinding;

import java.util.List;

public class SkinStoreFragment extends Fragment implements SkinAdapter.SkinActionListener {

    private FragmentSkinStoreBinding binding;
    private PadPreferences padPreferences;
    private SkinAdapter skinAdapter;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public SkinStoreFragment() {
        // Requis
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentSkinStoreBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        padPreferences = new PadPreferences(requireContext());

        // 1. Bouton Retour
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

        // 2. Bouton Pass VIP Tout-Inclus
        binding.btnVipPass.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            showVipPassDialog();
        });

        // 3. Configuration RecyclerView horizontal
        List<PadSkin> allSkins = SkinManager.getInstance().getAllSkins();
        skinAdapter = new SkinAdapter(allSkins, padPreferences, this);

        binding.rvSkins.setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        );
        binding.rvSkins.setAdapter(skinAdapter);
    }

    @SuppressLint("NotifyDataSetChanged")
    @Override
    public void onActivateSkin(PadSkin skin) {
        padPreferences.setActiveSkinId(skin.getId());
        skinAdapter.notifyDataSetChanged();
        Toast.makeText(requireContext(), getString(R.string.toast_skin_applied, skin.getName(requireContext())), Toast.LENGTH_SHORT).show();
    }

    @SuppressLint("NotifyDataSetChanged")
    @Override
    public void onBuySkin(PadSkin skin) {
        if (getActivity() == null) return;
        String sku = BillingManager.mapSkinIdToSku(skin.getId());

        BillingManager.getInstance(requireContext()).launchPurchase(getActivity(), sku, new BillingManager.PurchaseCallback() {
            @Override
            public void onSuccess(String productId) {
                padPreferences.setActiveSkinId(skin.getId());
                skinAdapter.notifyDataSetChanged();
                Toast.makeText(requireContext(), getString(R.string.toast_skin_bought, skin.getName(requireContext())), Toast.LENGTH_LONG).show();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @SuppressLint("NotifyDataSetChanged")
    @Override
    public void onWatchVideo(PadSkin skin) {
        if (getActivity() == null) return;

        Toast.makeText(requireContext(), R.string.toast_ad_opening, Toast.LENGTH_SHORT).show();

        AdManager.getInstance().showRewardedAd(requireActivity(), new AdManager.RewardCallback() {
            @Override
            public void onRewardEarned() {
                // Déblocage pour 24 heures (24 * 3600 * 1000 ms)
                long twentyFourHours = 24L * 60L * 60L * 1000L;
                padPreferences.unlockSkinTemporary(skin.getId(), twentyFourHours);
                padPreferences.setActiveSkinId(skin.getId());
                skinAdapter.notifyDataSetChanged();

                new AlertDialog.Builder(requireContext(), R.style.Theme_NeoPad)
                        .setTitle(R.string.reward_dialog_title)
                        .setMessage(getString(R.string.reward_dialog_message, skin.getName(requireContext())))
                        .setPositiveButton(R.string.reward_dialog_btn, null)
                        .show();
            }

            @Override
            public void onAdFailedToLoadOrShow(String reason) {
                Toast.makeText(requireContext(), reason, Toast.LENGTH_LONG).show();
            }
        });
    }

    @SuppressLint("NotifyDataSetChanged")
    private void showVipPassDialog() {
        if (getActivity() == null) return;
        new AlertDialog.Builder(requireContext(), R.style.Theme_NeoPad)
                .setTitle(R.string.vip_dialog_title)
                .setMessage(R.string.vip_dialog_message)
                .setPositiveButton(R.string.vip_dialog_btn, (dialog, which) -> {
                    BillingManager.getInstance(requireContext()).launchPurchase(
                            getActivity(),
                            BillingManager.SKU_PASS_VIP,
                            new BillingManager.PurchaseCallback() {
                                @Override
                                public void onSuccess(String productId) {
                                    skinAdapter.notifyDataSetChanged();
                                    Toast.makeText(requireContext(), R.string.vip_welcome, Toast.LENGTH_LONG).show();
                                }

                                @Override
                                public void onError(String message) {
                                    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
                                }
                            }
                    );
                })
                .setNegativeButton(R.string.dialog_later, null)
                .show();
    }
}
