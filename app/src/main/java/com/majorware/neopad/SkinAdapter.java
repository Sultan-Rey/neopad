package com.majorware.neopad;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.majorware.neopad.databinding.ItemSkinCardBinding;

import java.util.List;

public class SkinAdapter extends RecyclerView.Adapter<SkinAdapter.SkinViewHolder> {

    public interface SkinActionListener {
        void onActivateSkin(PadSkin skin);
        void onBuySkin(PadSkin skin);
        void onWatchVideo(PadSkin skin);
    }

    private final List<PadSkin> skins;
    private final PadPreferences prefs;
    private final SkinActionListener listener;

    public SkinAdapter(List<PadSkin> skins, PadPreferences prefs, SkinActionListener listener) {
        this.skins = skins;
        this.prefs = prefs;
        this.listener = listener;
    }

    @NonNull
    @Override
    public SkinViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemSkinCardBinding binding = ItemSkinCardBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false
        );
        return new SkinViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull SkinViewHolder holder, int position) {
        holder.bind(skins.get(position));
    }

    @Override
    public int getItemCount() {
        return skins.size();
    }

    class SkinViewHolder extends RecyclerView.ViewHolder {
        private final ItemSkinCardBinding binding;

        SkinViewHolder(ItemSkinCardBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(PadSkin skin) {
            Context context = itemView.getContext();
            String activeSkinId = prefs.getActiveSkinId();
            boolean isActive = skin.getId().equals(activeSkinId);
            boolean isUnlocked = prefs.isSkinUnlocked(skin.getId());

            // 1. Textes
            binding.tvSkinName.setText(skin.getName(context));
            binding.tvSkinSubtitle.setText(skin.getSubtitle(context));
            binding.tvSkinBadge.setText(skin.getBadge(context));
            binding.tvSkinBadge.setTextColor(skin.getAccentColor());
            binding.tvSkinPrice.setText(skin.getPrice(context));

            // 2. Aperçu Visuel
            binding.layoutPreviewContainer.setBackgroundTintList(ColorStateList.valueOf(skin.getSurfaceColor()));
            binding.previewStickOuter.setBackgroundTintList(ColorStateList.valueOf(skin.getStickBaseColor()));
            binding.previewStickInner.setBackgroundTintList(ColorStateList.valueOf(skin.getStickCapColor()));

            // Boutons d'action dans la preview
            binding.previewBtnA.setText(skin.getBtnAText());
            binding.previewBtnA.setTextColor(skin.getBtnATextColor());
            binding.previewBtnA.setBackgroundTintList(ColorStateList.valueOf(skin.getBtnABgColor()));

            binding.previewBtnB.setText(skin.getBtnBText());
            binding.previewBtnB.setTextColor(skin.getBtnBTextColor());
            binding.previewBtnB.setBackgroundTintList(ColorStateList.valueOf(skin.getBtnBBgColor()));

            binding.previewBtnX.setText(skin.getBtnXText());
            binding.previewBtnX.setTextColor(skin.getBtnXTextColor());
            binding.previewBtnX.setBackgroundTintList(ColorStateList.valueOf(skin.getBtnXBgColor()));

            binding.previewBtnY.setText(skin.getBtnYText());
            binding.previewBtnY.setTextColor(skin.getBtnYTextColor());
            binding.previewBtnY.setBackgroundTintList(ColorStateList.valueOf(skin.getBtnYBgColor()));

            // 3. Gestion Déblocage Temporaire (Vidéo)
            long remainingMinutes = prefs.getSkinExpiryRemainingMinutes(skin.getId());
            if (!skin.isFree() && remainingMinutes > 0) {
                binding.tvTempExpiry.setVisibility(View.VISIBLE);
                long hours = remainingMinutes / 60;
                long mins = remainingMinutes % 60;
                binding.tvTempExpiry.setText(context.getString(R.string.store_temp_expiry, hours, mins));
            } else {
                binding.tvTempExpiry.setVisibility(View.GONE);
            }

            // 4. États des boutons d'action
            if (isActive) {
                binding.btnActivateSkin.setVisibility(View.VISIBLE);
                binding.btnActivateSkin.setText(context.getString(R.string.store_btn_active));
                binding.btnActivateSkin.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#10B981"))); // Vert émeraude
                binding.btnActivateSkin.setTextColor(Color.WHITE);
                binding.btnActivateSkin.setEnabled(false);
                binding.layoutLockedActions.setVisibility(View.GONE);
            } else if (isUnlocked) {
                binding.btnActivateSkin.setVisibility(View.VISIBLE);
                binding.btnActivateSkin.setText(context.getString(R.string.store_btn_activate));
                binding.btnActivateSkin.setBackgroundTintList(ColorStateList.valueOf(skin.getAccentColor()));
                binding.btnActivateSkin.setTextColor(Color.parseColor("#0B0E14"));
                binding.btnActivateSkin.setEnabled(true);
                binding.btnActivateSkin.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    if (listener != null) listener.onActivateSkin(skin);
                });
                binding.layoutLockedActions.setVisibility(View.GONE);
            } else {
                // Thème verrouillé
                binding.btnActivateSkin.setVisibility(View.GONE);
                binding.layoutLockedActions.setVisibility(View.VISIBLE);

                binding.btnBuySkin.setText(context.getString(R.string.store_btn_buy, skin.getPrice()));
                binding.btnBuySkin.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    if (listener != null) listener.onBuySkin(skin);
                });

                binding.btnRewardedVideo.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    if (listener != null) listener.onWatchVideo(skin);
                });
            }
        }
    }
}
