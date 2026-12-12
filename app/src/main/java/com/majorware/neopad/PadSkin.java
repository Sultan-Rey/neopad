package com.majorware.neopad;

public class PadSkin {

    public static final String ID_NEO_CYBER = "neo_cyber";
    public static final String ID_PLAYSTATION = "playstation_1994";
    public static final String ID_ATOMIC_PURPLE = "atomic_purple";
    public static final String ID_CARBON_GOLD = "carbon_gold";

    private final String id;
    private final String name;
    private final int nameResId;
    private final String subtitle;
    private final int subtitleResId;
    private final String badge;
    private final int badgeResId;
    private final String price;
    private final boolean isFree;

    // Palette globale
    private final int bgColor;
    private final int surfaceColor;
    private final int accentColor;
    private final int textColorPrimary;
    private final int textColorSecondary;

    // Boutons d'action (A, B, X, Y)
    private final String btnAText;
    private final int btnATextColor;
    private final int btnAStrokeColor;
    private final int btnABgColor;

    private final String btnBText;
    private final int btnBTextColor;
    private final int btnBStrokeColor;
    private final int btnBBgColor;

    private final String btnXText;
    private final int btnXTextColor;
    private final int btnXStrokeColor;
    private final int btnXBgColor;

    private final String btnYText;
    private final int btnYTextColor;
    private final int btnYStrokeColor;
    private final int btnYBgColor;

    // Gâchettes & menus
    private final int triggerBgColor;
    private final int triggerTextColor;
    private final int triggerStrokeColor;

    // Sticks analogiques
    private final int stickBaseColor;
    private final int stickCapColor;
    private final int stickStrokeColor;
    private final int stickAccentColor;

    // D-Pad
    private final int dpadBaseColor;
    private final int dpadBorderColor;
    private final int dpadActiveColor;

    public PadSkin(Builder builder) {
        this.id = builder.id;
        this.name = builder.name;
        this.nameResId = builder.nameResId;
        this.subtitle = builder.subtitle;
        this.subtitleResId = builder.subtitleResId;
        this.badge = builder.badge;
        this.badgeResId = builder.badgeResId;
        this.price = builder.price;
        this.isFree = builder.isFree;

        this.bgColor = builder.bgColor;
        this.surfaceColor = builder.surfaceColor;
        this.accentColor = builder.accentColor;
        this.textColorPrimary = builder.textColorPrimary;
        this.textColorSecondary = builder.textColorSecondary;

        this.btnAText = builder.btnAText;
        this.btnATextColor = builder.btnATextColor;
        this.btnAStrokeColor = builder.btnAStrokeColor;
        this.btnABgColor = builder.btnABgColor;

        this.btnBText = builder.btnBText;
        this.btnBTextColor = builder.btnBTextColor;
        this.btnBStrokeColor = builder.btnBStrokeColor;
        this.btnBBgColor = builder.btnBBgColor;

        this.btnXText = builder.btnXText;
        this.btnXTextColor = builder.btnXTextColor;
        this.btnXStrokeColor = builder.btnXStrokeColor;
        this.btnXBgColor = builder.btnXBgColor;

        this.btnYText = builder.btnYText;
        this.btnYTextColor = builder.btnYTextColor;
        this.btnYStrokeColor = builder.btnYStrokeColor;
        this.btnYBgColor = builder.btnYBgColor;

        this.triggerBgColor = builder.triggerBgColor;
        this.triggerTextColor = builder.triggerTextColor;
        this.triggerStrokeColor = builder.triggerStrokeColor;

        this.stickBaseColor = builder.stickBaseColor;
        this.stickCapColor = builder.stickCapColor;
        this.stickStrokeColor = builder.stickStrokeColor;
        this.stickAccentColor = builder.stickAccentColor;

        this.dpadBaseColor = builder.dpadBaseColor;
        this.dpadBorderColor = builder.dpadBorderColor;
        this.dpadActiveColor = builder.dpadActiveColor;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getName(android.content.Context context) {
        if (context != null && nameResId != 0) {
            return context.getString(nameResId);
        }
        return name;
    }

    public String getSubtitle() { return subtitle; }
    public String getSubtitle(android.content.Context context) {
        if (context != null && subtitleResId != 0) {
            return context.getString(subtitleResId);
        }
        return subtitle;
    }

    public String getBadge() { return badge; }
    public String getBadge(android.content.Context context) {
        if (context != null && badgeResId != 0) {
            return context.getString(badgeResId);
        }
        return badge;
    }

    public String getPrice() { return price; }
    public String getPrice(android.content.Context context) {
        if (isFree && context != null) {
            return context.getString(R.string.price_free);
        }
        return price;
    }
    public boolean isFree() { return isFree; }

    public int getBgColor() { return bgColor; }
    public int getSurfaceColor() { return surfaceColor; }
    public int getAccentColor() { return accentColor; }
    public int getTextColorPrimary() { return textColorPrimary; }
    public int getTextColorSecondary() { return textColorSecondary; }

    public String getBtnAText() { return btnAText; }
    public int getBtnATextColor() { return btnATextColor; }
    public int getBtnAStrokeColor() { return btnAStrokeColor; }
    public int getBtnABgColor() { return btnABgColor; }

    public String getBtnBText() { return btnBText; }
    public int getBtnBTextColor() { return btnBTextColor; }
    public int getBtnBStrokeColor() { return btnBStrokeColor; }
    public int getBtnBBgColor() { return btnBBgColor; }

    public String getBtnXText() { return btnXText; }
    public int getBtnXTextColor() { return btnXTextColor; }
    public int getBtnXStrokeColor() { return btnXStrokeColor; }
    public int getBtnXBgColor() { return btnXBgColor; }

    public String getBtnYText() { return btnYText; }
    public int getBtnYTextColor() { return btnYTextColor; }
    public int getBtnYStrokeColor() { return btnYStrokeColor; }
    public int getBtnYBgColor() { return btnYBgColor; }

    public int getTriggerBgColor() { return triggerBgColor; }
    public int getTriggerTextColor() { return triggerTextColor; }
    public int getTriggerStrokeColor() { return triggerStrokeColor; }

    public int getStickBaseColor() { return stickBaseColor; }
    public int getStickCapColor() { return stickCapColor; }
    public int getStickStrokeColor() { return stickStrokeColor; }
    public int getStickAccentColor() { return stickAccentColor; }

    public int getDpadBaseColor() { return dpadBaseColor; }
    public int getDpadBorderColor() { return dpadBorderColor; }
    public int getDpadActiveColor() { return dpadActiveColor; }

    public static class Builder {
        private String id;
        private String name;
        private int nameResId;
        private String subtitle = "";
        private int subtitleResId;
        private String badge = "";
        private int badgeResId;
        private String price = "Gratuit";
        private boolean isFree = true;

        private int bgColor;
        private int surfaceColor;
        private int accentColor;
        private int textColorPrimary;
        private int textColorSecondary;

        private String btnAText = "A";
        private int btnATextColor;
        private int btnAStrokeColor;
        private int btnABgColor;

        private String btnBText = "B";
        private int btnBTextColor;
        private int btnBStrokeColor;
        private int btnBBgColor;

        private String btnXText = "X";
        private int btnXTextColor;
        private int btnXStrokeColor;
        private int btnXBgColor;

        private String btnYText = "Y";
        private int btnYTextColor;
        private int btnYStrokeColor;
        private int btnYBgColor;

        private int triggerBgColor;
        private int triggerTextColor;
        private int triggerStrokeColor;

        private int stickBaseColor;
        private int stickCapColor;
        private int stickStrokeColor;
        private int stickAccentColor;

        private int dpadBaseColor;
        private int dpadBorderColor;
        private int dpadActiveColor;

        public Builder(String id, String name) {
            this.id = id;
            this.name = name;
        }

        public Builder nameRes(int resId) { this.nameResId = resId; return this; }
        public Builder subtitle(String s) { this.subtitle = s; return this; }
        public Builder subtitleRes(int resId) { this.subtitleResId = resId; return this; }
        public Builder badge(String b) { this.badge = b; return this; }
        public Builder badgeRes(int resId) { this.badgeResId = resId; return this; }
        public Builder price(String p, boolean free) { this.price = p; this.isFree = free; return this; }

        public Builder themeColors(int bg, int surface, int accent, int textPrimary, int textSecondary) {
            this.bgColor = bg;
            this.surfaceColor = surface;
            this.accentColor = accent;
            this.textColorPrimary = textPrimary;
            this.textColorSecondary = textSecondary;
            return this;
        }

        public Builder buttonA(String text, int textColor, int strokeColor, int bgColor) {
            this.btnAText = text;
            this.btnATextColor = textColor;
            this.btnAStrokeColor = strokeColor;
            this.btnABgColor = bgColor;
            return this;
        }

        public Builder buttonB(String text, int textColor, int strokeColor, int bgColor) {
            this.btnBText = text;
            this.btnBTextColor = textColor;
            this.btnBStrokeColor = strokeColor;
            this.btnBBgColor = bgColor;
            return this;
        }

        public Builder buttonX(String text, int textColor, int strokeColor, int bgColor) {
            this.btnXText = text;
            this.btnXTextColor = textColor;
            this.btnXStrokeColor = strokeColor;
            this.btnXBgColor = bgColor;
            return this;
        }

        public Builder buttonY(String text, int textColor, int strokeColor, int bgColor) {
            this.btnYText = text;
            this.btnYTextColor = textColor;
            this.btnYStrokeColor = strokeColor;
            this.btnYBgColor = bgColor;
            return this;
        }

        public Builder triggers(int bg, int text, int stroke) {
            this.triggerBgColor = bg;
            this.triggerTextColor = text;
            this.triggerStrokeColor = stroke;
            return this;
        }

        public Builder stick(int base, int cap, int stroke, int accent) {
            this.stickBaseColor = base;
            this.stickCapColor = cap;
            this.stickStrokeColor = stroke;
            this.stickAccentColor = accent;
            return this;
        }

        public Builder dpad(int base, int border, int active) {
            this.dpadBaseColor = base;
            this.dpadBorderColor = border;
            this.dpadActiveColor = active;
            return this;
        }

        public PadSkin build() {
            return new PadSkin(this);
        }
    }
}
