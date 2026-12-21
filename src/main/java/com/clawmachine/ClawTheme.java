package com.clawmachine;

/**
 * Color schemes the owner can pick in the setup screen. All colors are ARGB. {@code body}/{@code edge}
 * are the cabinet, {@code trim1}/{@code trim2} the two stripe colors, {@code trimDark} the shaded trim,
 * {@code floorA}/{@code floorB} the checkered play floor, {@code back} the back wall and {@code accent}
 * the buttons and joystick knob. {@code decor} picks the art on the back wall.
 */
public record ClawTheme(String key, int body, int edge, int trim1, int trim2, int trimDark,
                        int floorA, int floorB, int back, int accent, Decor decor) {

    /** Back-wall art. */
    public enum Decor {
        /** Soft polka dots in the trim colors. */
        DOTS,
        /** Blocky clouds over a grass-and-dirt hill. */
        OVERWORLD,
        /** Glowing lava falls and floating embers. */
        NETHER,
        /** A starry void with floating purpur specks. */
        END,
        /** Glowing sculk veins and sensors. */
        DEEP_DARK,
        /** Rising bubbles over kelp. */
        OCEAN
    }

    public ClawTheme(String key, int body, int edge, int trim1, int trim2, int trimDark,
                     int floorA, int floorB, int back, int accent) {
        this(key, body, edge, trim1, trim2, trimDark, floorA, floorB, back, accent, Decor.DOTS);
    }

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
            // More pastel schemes. New entries go at the end so saved machines keep their pick.
            new ClawTheme("matcha", 0xFFF5F6EF, 0xFFE0E3D4, 0xFFAFC99A, 0xFFE8D9B5, 0xFF8FAE7A,
                    0xFFE5EDD9, 0xFFDAE5CB, 0xFFF0F3E6, 0xFFE9A8A0),
            new ClawTheme("coral", 0xFFFBF6F4, 0xFFEDE0DB, 0xFFF0A99A, 0xFF9CD3D0, 0xFFD88B7C,
                    0xFFF8E4DE, 0xFFF0D6CE, 0xFFE6F4F3, 0xFF94BCD9),
            new ClawTheme("latte", 0xFFF7F2EA, 0xFFE6DCCD, 0xFFC9A887, 0xFFE9D5BE, 0xFFA7866A,
                    0xFFEFE3D3, 0xFFE5D6C2, 0xFFF6EEE3, 0xFFF2BCCB),
            new ClawTheme("snow", 0xFFFAFAFA, 0xFFE6E8EA, 0xFFC9CED3, 0xFFE3E7EA, 0xFFA9B0B7,
                    0xFFF0F2F4, 0xFFE6E9EC, 0xFFF4F6F8, 0xFF94BCD9),
            // Minecraft-inspired themes.
            new ClawTheme("overworld", 0xFF8B6343, 0xFF6F4E34, 0xFF6DAA45, 0xFF89C25B, 0xFF4E7F31,
                    0xFF78B04A, 0xFF6A9E40, 0xFF92BDF5, 0xFFD94A3D, Decor.OVERWORLD),
            new ClawTheme("nether", 0xFF6E2A2A, 0xFF561F20, 0xFFF0892A, 0xFFE8C14C, 0xFF8E3A20,
                    0xFF7B3131, 0xFF692828, 0xFF2B1213, 0xFFF0892A, Decor.NETHER),
            new ClawTheme("end", 0xFFE4E2AE, 0xFFCFCC96, 0xFFA57CA5, 0xFFCCA9CC, 0xFF7E5A80,
                    0xFFDCD9A2, 0xFFD0CD94, 0xFF120E1C, 0xFF3FA88C, Decor.END),
            new ClawTheme("deep_dark", 0xFF3A3B42, 0xFF2D2E34, 0xFF29A8AC, 0xFF1C6670, 0xFF15474E,
                    0xFF2B2F36, 0xFF23272E, 0xFF0C171E, 0xFF52E0E0, Decor.DEEP_DARK),
            new ClawTheme("ocean", 0xFF5E9E92, 0xFF4B8378, 0xFF9AD3C6, 0xFF3F7F9C, 0xFF3D6F66,
                    0xFFE3D9A8, 0xFFD8CC96, 0xFF2D5F86, 0xFFF0C24A, Decor.OCEAN),
    };

    public static final int NORMAL_DEFAULT = 0, ADMIN_DEFAULT = 1;

    public static ClawTheme get(int index) {
        return ALL[Math.floorMod(index, ALL.length)];
    }

    public String translationKey() {
        return "theme.clawmachine." + key;
    }
}
