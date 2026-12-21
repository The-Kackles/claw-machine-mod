package com.clawmachine;

/**
 * Color schemes the owner can pick in the setup screen. All colors are ARGB. {@code body}/{@code edge}
 * are the cabinet, {@code trim1}/{@code trim2} the two stripe colors, {@code trimDark} the shaded trim,
 * {@code floorA}/{@code floorB} the checkered play floor, {@code back} the back wall and {@code accent}
 * the buttons and joystick knob.
 */
public record ClawTheme(String key, int body, int edge, int trim1, int trim2, int trimDark,
                        int floorA, int floorB, int back, int accent) {

    public static final ClawTheme[] ALL = {
            new ClawTheme("mint", 0xFFF6F6F2, 0xFFE2E5E1, 0xFF9CCFB8, 0xFF94BCD9, 0xFF7DB89F,
                    0xFFD9EEE5, 0xFFCDE7DC, 0xFFE3F0F7, 0xFFF2BCCB),
            new ClawTheme("sakura", 0xFFF8F5F5, 0xFFE8E0E2, 0xFFF2BCCB, 0xFFC6B8E0, 0xFFDDA0B2,
                    0xFFF4E4EA, 0xFFEBD8E0, 0xFFEEE8F6, 0xFFF3E7A8),
            new ClawTheme("sky", 0xFFF5F7F9, 0xFFDFE5EA, 0xFF94BCD9, 0xFFB9DDE8, 0xFF7AA5C4,
                    0xFFDDEBF5, 0xFFD0E3F0, 0xFFE8F2F8, 0xFFF2BCCB),
            new ClawTheme("lavender", 0xFFF7F6F9, 0xFFE4E1EA, 0xFFC6B8E0, 0xFFF3E7A8, 0xFFA99BC9,
                    0xFFECE6F5, 0xFFE1D9EF, 0xFFF3EEF8, 0xFFF2BCCB),
            new ClawTheme("peach", 0xFFFAF7F3, 0xFFEAE3DC, 0xFFF4C9A8, 0xFFF3E7A8, 0xFFE0AC88,
                    0xFFF8EADF, 0xFFF1DECF, 0xFFFBF1E8, 0xFF9CCFB8),
            new ClawTheme("lemon", 0xFFFAF9F2, 0xFFE9E6D6, 0xFFF0E2A0, 0xFF9CCFB8, 0xFFD6C67E,
                    0xFFF7F1D6, 0xFFEFE7C4, 0xFFFAF6E4, 0xFF94BCD9),
            new ClawTheme("night", 0xFF35425A, 0xFF2A354B, 0xFFF2BCCB, 0xFF94BCD9, 0xFFC98FA2,
                    0xFF3E4B66, 0xFF36425B, 0xFF2C3750, 0xFFF3E7A8),
    };

    public static final int NORMAL_DEFAULT = 0, ADMIN_DEFAULT = 1;

    public static ClawTheme get(int index) {
        return ALL[Math.floorMod(index, ALL.length)];
    }

    public String translationKey() {
        return "theme.clawmachine." + key;
    }
}
