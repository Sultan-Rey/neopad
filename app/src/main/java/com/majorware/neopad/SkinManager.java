package com.majorware.neopad;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;

import com.majorware.neopad.databinding.FragmentControllerBinding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SkinManager {

    private static volatile SkinManager instance;
    private final Map<String, PadSkin> skinRegistry = new LinkedHashMap<>();

    public static SkinManager getInstance() {
        if (instance == null) {
            synchronized (SkinManager.class) {
                if (instance == null) {
                    instance = new SkinManager();
                }
            }
        }
        return instance;
    }

    private SkinManager() {
        registerDefaultSkins();
    }

    private void registerDefaultSkins() {
        // 1. NEO CYBER (Inclus par défaut)
        PadSkin neoCyber = new PadSkin.Builder(PadSkin.ID_NEO_CYBER, "Neo Cyber")
                .nameRes(R.string.skin_neo_cyber_name)
                .subtitle("Design cyberpunk néon haute précision")
                .subtitleRes(R.string.skin_neo_cyber_desc)
                .badge("INCLUS")
                .badgeRes(R.string.skin_neo_cyber_badge)
                .price("Gratuit", true)
                .themeColors(
                        Color.parseColor("#0B0E14"), // Fond
                        Color.parseColor("#131822"), // Surface
                        Color.parseColor("#00E5FF"), // Accent Cyan
                        Color.parseColor("#F0F4FC"), // Texte primaire
                        Color.parseColor("#7888A4")  // Texte secondaire
                )
                .buttonA("A", Color.parseColor("#00E676"), Color.parseColor("#00E676"), Color.parseColor("#10281F"))
                .buttonB("B", Color.parseColor("#FF5252"), Color.parseColor("#FF5252"), Color.parseColor("#2D1418"))
                .buttonX("X", Color.parseColor("#448AFF"), Color.parseColor("#448AFF"), Color.parseColor("#121D33"))
                .buttonY("Y", Color.parseColor("#FFD600"), Color.parseColor("#FFD600"), Color.parseColor("#2E2A12"))
                .triggers(Color.parseColor("#131822"), Color.parseColor("#F0F4FC"), Color.parseColor("#252E3E"))
                .stick(Color.parseColor("#121721"), Color.parseColor("#1B2230"), Color.parseColor("#3B4860"), Color.parseColor("#00E5FF"))
                .dpad(Color.parseColor("#141923"), Color.parseColor("#263042"), Color.parseColor("#00E5FF"))
                .build();
        skinRegistry.put(neoCyber.getId(), neoCyber);

        // 2. PLAYSTATION 1994 (Rétro Nostalgie)
        PadSkin playstation = new PadSkin.Builder(PadSkin.ID_PLAYSTATION, "PlayStation 1994")
                .nameRes(R.string.skin_playstation_name)
                .subtitle("Boîtier gris mythique et symboles cultes")
                .subtitleRes(R.string.skin_playstation_desc)
                .badge("RÉTRO CULTE")
                .badgeRes(R.string.skin_playstation_badge)
                .price("0,99 €", false)
                .themeColors(
                        Color.parseColor("#2A2C30"), // Fond gris console
                        Color.parseColor("#383A40"), // Surface
                        Color.parseColor("#60A5FA"), // Accent
                        Color.parseColor("#F3F4F6"), // Texte
                        Color.parseColor("#9CA3AF")
                )
                .buttonA("✕", Color.parseColor("#60A5FA"), Color.parseColor("#3B82F6"), Color.parseColor("#1E293B")) // Croix bleue
                .buttonB("●", Color.parseColor("#F87171"), Color.parseColor("#EF4444"), Color.parseColor("#361B1E")) // Rond rouge
                .buttonX("■", Color.parseColor("#F472B6"), Color.parseColor("#EC4899"), Color.parseColor("#38192A")) // Carré rose
                .buttonY("▲", Color.parseColor("#4ADE80"), Color.parseColor("#22C55E"), Color.parseColor("#163321")) // Triangle vert
                .triggers(Color.parseColor("#383A40"), Color.parseColor("#E5E7EB"), Color.parseColor("#6B7280"))
                .stick(Color.parseColor("#1F2024"), Color.parseColor("#2B2D33"), Color.parseColor("#4B5563"), Color.parseColor("#60A5FA"))
                .dpad(Color.parseColor("#1F2024"), Color.parseColor("#4B5563"), Color.parseColor("#60A5FA"))
                .build();
        skinRegistry.put(playstation.getId(), playstation);

        // 3. ATOMIC PURPLE (Vintage Game Boy / N64)
        PadSkin atomicPurple = new PadSkin.Builder(PadSkin.ID_ATOMIC_PURPLE, "Atomic Purple")
                .nameRes(R.string.skin_atomic_purple_name)
                .subtitle("La coque translucide violette des années 90")
                .subtitleRes(R.string.skin_atomic_purple_desc)
                .badge("VINTAGE")
                .badgeRes(R.string.skin_atomic_purple_badge)
                .price("0,99 €", false)
                .themeColors(
                        Color.parseColor("#190C2B"), // Fond violet profond
                        Color.parseColor("#291544"), // Surface
                        Color.parseColor("#C084FC"), // Accent violet néon
                        Color.parseColor("#FAF5FF"), // Texte
                        Color.parseColor("#A855F7")
                )
                .buttonA("A", Color.parseColor("#F43F5E"), Color.parseColor("#E11D48"), Color.parseColor("#3B1020")) // Rouge bordeaux vintage
                .buttonB("B", Color.parseColor("#F43F5E"), Color.parseColor("#E11D48"), Color.parseColor("#3B1020"))
                .buttonX("X", Color.parseColor("#A855F7"), Color.parseColor("#9333EA"), Color.parseColor("#2A1447"))
                .buttonY("Y", Color.parseColor("#A855F7"), Color.parseColor("#9333EA"), Color.parseColor("#2A1447"))
                .triggers(Color.parseColor("#291544"), Color.parseColor("#FAF5FF"), Color.parseColor("#6B21A8"))
                .stick(Color.parseColor("#220F38"), Color.parseColor("#321850"), Color.parseColor("#7E22CE"), Color.parseColor("#C084FC"))
                .dpad(Color.parseColor("#170928"), Color.parseColor("#6B21A8"), Color.parseColor("#C084FC"))
                .build();
        skinRegistry.put(atomicPurple.getId(), atomicPurple);

        // 4. CARBON GOLD (Prestige VIP)
        PadSkin carbonGold = new PadSkin.Builder(PadSkin.ID_CARBON_GOLD, "Carbon Gold")
                .nameRes(R.string.skin_carbon_gold_name)
                .subtitle("Fibre de carbone noire & liserés or brossé")
                .subtitleRes(R.string.skin_carbon_gold_desc)
                .badge("PRESTIGE VIP")
                .badgeRes(R.string.skin_carbon_gold_badge)
                .price("1,49 €", false)
                .themeColors(
                        Color.parseColor("#0C0C0D"), // Fond noir carbone
                        Color.parseColor("#18181B"), // Surface
                        Color.parseColor("#F59E0B"), // Accent Or
                        Color.parseColor("#FEF3C7"), // Texte doré
                        Color.parseColor("#A1A1AA")
                )
                .buttonA("A", Color.parseColor("#FBBF24"), Color.parseColor("#D97706"), Color.parseColor("#261B07"))
                .buttonB("B", Color.parseColor("#FBBF24"), Color.parseColor("#D97706"), Color.parseColor("#261B07"))
                .buttonX("X", Color.parseColor("#FBBF24"), Color.parseColor("#D97706"), Color.parseColor("#261B07"))
                .buttonY("Y", Color.parseColor("#FBBF24"), Color.parseColor("#D97706"), Color.parseColor("#261B07"))
                .triggers(Color.parseColor("#18181B"), Color.parseColor("#FEF3C7"), Color.parseColor("#78350F"))
                .stick(Color.parseColor("#141416"), Color.parseColor("#222226"), Color.parseColor("#92400E"), Color.parseColor("#F59E0B"))
                .dpad(Color.parseColor("#141416"), Color.parseColor("#78350F"), Color.parseColor("#F59E0B"))
                .build();
        skinRegistry.put(carbonGold.getId(), carbonGold);
    }

    public List<PadSkin> getAllSkins() {
        return new ArrayList<>(skinRegistry.values());
    }

    public PadSkin getSkinById(String id) {
        PadSkin skin = skinRegistry.get(id);
        return skin != null ? skin : skinRegistry.get(PadSkin.ID_NEO_CYBER);
    }

    public PadSkin getActiveSkin(PadPreferences prefs) {
        String activeId = prefs.getActiveSkinId();
        return getSkinById(activeId);
    }

    /**
     * Applique dynamiquement le thème visuel au contrôleur
     */
    public void applySkinToController(Context context, FragmentControllerBinding binding, PadSkin skin) {
        if (binding == null || skin == null || context == null) return;

        // 1. Fond du conteneur
        binding.controllerContainer.setBackgroundColor(skin.getBgColor());

        // 2. Boutons d'action (A, B, X, Y) + Couleurs de lueur néon autour du doigt
        applyActionButton(context, binding.buttonA, skin.getBtnAText(), skin.getBtnATextColor(), skin.getBtnABgColor(), skin.getBtnAStrokeColor());
        applyActionButton(context, binding.buttonB, skin.getBtnBText(), skin.getBtnBTextColor(), skin.getBtnBBgColor(), skin.getBtnBStrokeColor());
        applyActionButton(context, binding.buttonX, skin.getBtnXText(), skin.getBtnXTextColor(), skin.getBtnXBgColor(), skin.getBtnXStrokeColor());
        applyActionButton(context, binding.buttonY, skin.getBtnYText(), skin.getBtnYTextColor(), skin.getBtnYBgColor(), skin.getBtnYStrokeColor());

        binding.abxyContainer.updateButtonGlowColor(binding.buttonA, skin.getBtnAStrokeColor());
        binding.abxyContainer.updateButtonGlowColor(binding.buttonB, skin.getBtnBStrokeColor());
        binding.abxyContainer.updateButtonGlowColor(binding.buttonX, skin.getBtnXStrokeColor());
        binding.abxyContainer.updateButtonGlowColor(binding.buttonY, skin.getBtnYStrokeColor());

        // 3. Gâchettes L1, L2, R1, R2
        applyTriggerButton(context, binding.buttonL1, skin.getTriggerTextColor(), skin.getTriggerBgColor(), skin.getTriggerStrokeColor());
        applyTriggerButton(context, binding.buttonL2, skin.getTriggerTextColor(), skin.getTriggerBgColor(), skin.getTriggerStrokeColor());
        applyTriggerButton(context, binding.buttonR1, skin.getTriggerTextColor(), skin.getTriggerBgColor(), skin.getTriggerStrokeColor());
        applyTriggerButton(context, binding.buttonR2, skin.getTriggerTextColor(), skin.getTriggerBgColor(), skin.getTriggerStrokeColor());

        // 4. Commandes centrales (Select, Start, Back, Toggle Mode)
        applyPillButton(context, binding.buttonSelect, skin.getTextColorSecondary(), skin.getSurfaceColor(), skin.getTriggerStrokeColor());
        applyPillButton(context, binding.buttonStart, skin.getTextColorSecondary(), skin.getSurfaceColor(), skin.getTriggerStrokeColor());
        applyPillButton(context, binding.btnToggleLeftMode, skin.getAccentColor(), skin.getSurfaceColor(), skin.getAccentColor());

        // 5. Pastille de statut
        binding.statusIndicatorDot.setBackgroundTintList(ColorStateList.valueOf(skin.getAccentColor()));
        binding.tvControllerStatus.setTextColor(skin.getTextColorSecondary());

        // 6. Sticks analogiques et DPad
        binding.joystickLeft.setSkinColors(skin.getStickBaseColor(), skin.getStickCapColor(), skin.getStickStrokeColor(), skin.getAccentColor());
        binding.joystickRight.setSkinColors(skin.getStickBaseColor(), skin.getStickCapColor(), skin.getStickStrokeColor(), skin.getAccentColor());
        binding.dpadLeft.setSkinColors(skin.getDpadBaseColor(), skin.getDpadBorderColor(), skin.getDpadActiveColor());
    }

    private void applyActionButton(Context context, Button button, String text, int textColor, int bgColor, int strokeColor) {
        button.setText(text);
        button.setTextColor(textColor);

        int strokeWidth = dpToPx(context, 2.5f);
        GradientDrawable normal = new GradientDrawable();
        normal.setShape(GradientDrawable.OVAL);
        normal.setColor(bgColor);
        normal.setStroke(strokeWidth, strokeColor);

        GradientDrawable pressed = new GradientDrawable();
        pressed.setShape(GradientDrawable.OVAL);
        pressed.setColor(strokeColor);
        pressed.setStroke(strokeWidth, strokeColor);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{}, normal);

        button.setBackground(states);
    }

    private void applyTriggerButton(Context context, Button button, int textColor, int bgColor, int strokeColor) {
        button.setTextColor(textColor);
        int strokeWidth = dpToPx(context, 2f);
        int cornerRadius = dpToPx(context, 10f);

        GradientDrawable normal = new GradientDrawable();
        normal.setShape(GradientDrawable.RECTANGLE);
        normal.setCornerRadius(cornerRadius);
        normal.setColor(bgColor);
        normal.setStroke(strokeWidth, strokeColor);

        GradientDrawable pressed = new GradientDrawable();
        pressed.setShape(GradientDrawable.RECTANGLE);
        pressed.setCornerRadius(cornerRadius);
        pressed.setColor(strokeColor);
        pressed.setStroke(strokeWidth, strokeColor);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{}, normal);

        button.setBackground(states);
    }

    private void applyPillButton(Context context, Button button, int textColor, int bgColor, int strokeColor) {
        button.setTextColor(textColor);
        int strokeWidth = dpToPx(context, 1.5f);
        int cornerRadius = dpToPx(context, 16f);

        GradientDrawable normal = new GradientDrawable();
        normal.setShape(GradientDrawable.RECTANGLE);
        normal.setCornerRadius(cornerRadius);
        normal.setColor(bgColor);
        normal.setStroke(strokeWidth, strokeColor);

        GradientDrawable pressed = new GradientDrawable();
        pressed.setShape(GradientDrawable.RECTANGLE);
        pressed.setCornerRadius(cornerRadius);
        pressed.setColor(strokeColor);
        pressed.setStroke(strokeWidth, strokeColor);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{}, normal);

        button.setBackground(states);
    }

    private int dpToPx(Context context, float dp) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp,
                context.getResources().getDisplayMetrics()
        );
    }
}
