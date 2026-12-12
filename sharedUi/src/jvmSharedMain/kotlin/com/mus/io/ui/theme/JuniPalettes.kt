package com.nejuni.juni.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * One complete colour set for the app's glass surfaces.
 *
 * The slots mirror what [PureLiquidTokens] has always exposed (backgrounds,
 * foregrounds and the semantic accents), so a preset is just a different answer
 * to the same questions. [dot] is the swatch drawn next to the preset's name in
 * the theme picker.
 */
@Immutable
data class JuniPalette(
    val dark: Boolean,
    val bg0: Color,
    val bg1: Color,
    val bg2: Color,
    val fg: Color,
    val fg4: Color,
    val accent: Color,
    val green: Color,
    val red: Color,
    val aqua: Color,
    val purple: Color,
    val orange: Color,
    val indigo: Color,
    val dot: Color = accent,
)

private fun c(hex: Long) = Color(0xFF000000 or hex)

/**
 * Every theme the picker offers. [PURE_LIQUID] and [PURE_LIQUID_LIGHT] have no
 * [palette]: they are the app's original look and keep being drawn by
 * [PureLiquidTokens]' built-in values, so nothing changes for anyone who
 * stays on them.
 *
 * The rest follow the colour schemes collected in eza-themes (Gruvbox,
 * Catppuccin, Dracula, One Dark, Rosé Pine, Solarized, Tokyo Night, Kanagawa,
 * Frosty, Black, White), each translated into the app's background / foreground
 * / accent slots.
 */
enum class ThemePreset(
    val label: String,
    val dark: Boolean,
    val dot: Color,
    val palette: JuniPalette? = null,
) {
    PURE_LIQUID("Pure Liquid", true, c(0x30D158)),
    PURE_LIQUID_LIGHT("Pure Liquid Light", false, c(0x34C759)),

    GRUVBOX_DARK(
        "Gruvbox dark", true, c(0xFABD2F),
        JuniPalette(
            dark = true, bg0 = c(0x282828), bg1 = c(0x3C3836), bg2 = c(0x504945),
            fg = c(0xEBDBB2), fg4 = c(0xA89984), accent = c(0xFABD2F),
            green = c(0xB8BB26), red = c(0xFB4934), aqua = c(0x8EC07C),
            purple = c(0xD3869B), orange = c(0xFE8019), indigo = c(0x83A598),
        ),
    ),
    GRUVBOX_LIGHT(
        "Gruvbox light", false, c(0xB57614),
        JuniPalette(
            dark = false, bg0 = c(0xFBF1C7), bg1 = c(0xF2E5BC), bg2 = c(0xEBDBB2),
            fg = c(0x3C3836), fg4 = c(0x7C6F64), accent = c(0xB57614),
            green = c(0x79740E), red = c(0x9D0006), aqua = c(0x427B58),
            purple = c(0x8F3F71), orange = c(0xAF3A03), indigo = c(0x076678),
        ),
    ),

    CATPPUCCIN_MOCHA(
        "Catppuccin mocha", true, c(0xCBA6F7),
        JuniPalette(
            dark = true, bg0 = c(0x1E1E2E), bg1 = c(0x313244), bg2 = c(0x45475A),
            fg = c(0xCDD6F4), fg4 = c(0xA6ADC8), accent = c(0xCBA6F7),
            green = c(0xA6E3A1), red = c(0xF38BA8), aqua = c(0x94E2D5),
            purple = c(0xCBA6F7), orange = c(0xFAB387), indigo = c(0xB4BEFE),
        ),
    ),
    CATPPUCCIN_MACCHIATO(
        "Catppuccin macchiato", true, c(0xC6A0F6),
        JuniPalette(
            dark = true, bg0 = c(0x24273A), bg1 = c(0x363A4F), bg2 = c(0x494D64),
            fg = c(0xCAD3F5), fg4 = c(0xA5ADCB), accent = c(0xC6A0F6),
            green = c(0xA6DA95), red = c(0xED8796), aqua = c(0x8BD5CA),
            purple = c(0xC6A0F6), orange = c(0xF5A97F), indigo = c(0xB7BDF8),
        ),
    ),
    CATPPUCCIN_FRAPPE(
        "Catppuccin frappe", true, c(0xCA9EE6),
        JuniPalette(
            dark = true, bg0 = c(0x303446), bg1 = c(0x414559), bg2 = c(0x51576D),
            fg = c(0xC6D0F5), fg4 = c(0xA5ADCE), accent = c(0xCA9EE6),
            green = c(0xA6D189), red = c(0xE78284), aqua = c(0x81C8BE),
            purple = c(0xCA9EE6), orange = c(0xEF9F76), indigo = c(0xBABBF1),
        ),
    ),
    CATPPUCCIN_LATTE(
        "Catppuccin latte", false, c(0x8839EF),
        JuniPalette(
            dark = false, bg0 = c(0xEFF1F5), bg1 = c(0xFFFFFF), bg2 = c(0xCCD0DA),
            fg = c(0x4C4F69), fg4 = c(0x6C6F85), accent = c(0x8839EF),
            green = c(0x40A02B), red = c(0xD20F39), aqua = c(0x179299),
            purple = c(0x8839EF), orange = c(0xFE640B), indigo = c(0x7287FD),
        ),
    ),

    DRACULA(
        "Dracula", true, c(0xBD93F9),
        JuniPalette(
            dark = true, bg0 = c(0x282A36), bg1 = c(0x343746), bg2 = c(0x44475A),
            fg = c(0xF8F8F2), fg4 = c(0x8C94BE), accent = c(0xBD93F9),
            green = c(0x50FA7B), red = c(0xFF5555), aqua = c(0x8BE9FD),
            purple = c(0xFF79C6), orange = c(0xFFB86C), indigo = c(0xBD93F9),
        ),
    ),
    ONE_DARK(
        "One dark", true, c(0x61AFEF),
        JuniPalette(
            dark = true, bg0 = c(0x282C34), bg1 = c(0x2F343F), bg2 = c(0x3E4451),
            fg = c(0xABB2BF), fg4 = c(0x7F848E), accent = c(0x61AFEF),
            green = c(0x98C379), red = c(0xE06C75), aqua = c(0x56B6C2),
            purple = c(0xC678DD), orange = c(0xD19A66), indigo = c(0x61AFEF),
        ),
    ),

    ROSE_PINE(
        "Rose pine", true, c(0xC4A7E7),
        JuniPalette(
            dark = true, bg0 = c(0x191724), bg1 = c(0x1F1D2E), bg2 = c(0x26233A),
            fg = c(0xE0DEF4), fg4 = c(0x908CAA), accent = c(0xC4A7E7),
            green = c(0x9CCFD8), red = c(0xEB6F92), aqua = c(0x9CCFD8),
            purple = c(0xC4A7E7), orange = c(0xF6C177), indigo = c(0x31748F),
        ),
    ),
    ROSE_PINE_MOON(
        "Rose pine moon", true, c(0xC4A7E7),
        JuniPalette(
            dark = true, bg0 = c(0x232136), bg1 = c(0x2A273F), bg2 = c(0x393552),
            fg = c(0xE0DEF4), fg4 = c(0x908CAA), accent = c(0xC4A7E7),
            green = c(0x9CCFD8), red = c(0xEB6F92), aqua = c(0x9CCFD8),
            purple = c(0xC4A7E7), orange = c(0xF6C177), indigo = c(0x3E8FB0),
        ),
    ),
    ROSE_PINE_DAWN(
        "Rose pine dawn", false, c(0x907AA9),
        JuniPalette(
            dark = false, bg0 = c(0xFAF4ED), bg1 = c(0xFFFAF3), bg2 = c(0xF2E9E1),
            fg = c(0x575279), fg4 = c(0x797593), accent = c(0x907AA9),
            green = c(0x56949F), red = c(0xB4637A), aqua = c(0x56949F),
            purple = c(0x907AA9), orange = c(0xEA9D34), indigo = c(0x286983),
        ),
    ),

    SOLARIZED_DARK(
        "Solarized dark", true, c(0x268BD2),
        JuniPalette(
            dark = true, bg0 = c(0x002B36), bg1 = c(0x073642), bg2 = c(0x0F4755),
            fg = c(0x93A1A1), fg4 = c(0x657B83), accent = c(0x268BD2),
            green = c(0x859900), red = c(0xDC322F), aqua = c(0x2AA198),
            purple = c(0xD33682), orange = c(0xCB4B16), indigo = c(0x6C71C4),
        ),
    ),
    TOKYO_NIGHT(
        "Tokyo night", true, c(0x7AA2F7),
        JuniPalette(
            dark = true, bg0 = c(0x1A1B26), bg1 = c(0x24283B), bg2 = c(0x2F344D),
            fg = c(0xC0CAF5), fg4 = c(0x787C99), accent = c(0x7AA2F7),
            green = c(0x9ECE6A), red = c(0xF7768E), aqua = c(0x7DCFFF),
            purple = c(0xBB9AF7), orange = c(0xFF9E64), indigo = c(0x7AA2F7),
        ),
    ),

    KANAGAWA_WAVE(
        "Kanagawa wave", true, c(0x7E9CD8),
        JuniPalette(
            dark = true, bg0 = c(0x1F1F28), bg1 = c(0x2A2A37), bg2 = c(0x363646),
            fg = c(0xDCD7BA), fg4 = c(0x727169), accent = c(0x7E9CD8),
            green = c(0x98BB6C), red = c(0xE46876), aqua = c(0x7AA89F),
            purple = c(0x957FB8), orange = c(0xFFA066), indigo = c(0x7FB4CA),
        ),
    ),
    KANAGAWA_DRAGON(
        "Kanagawa dragon", true, c(0x8BA4B0),
        JuniPalette(
            dark = true, bg0 = c(0x181616), bg1 = c(0x282727), bg2 = c(0x393836),
            fg = c(0xC5C9C5), fg4 = c(0x737C73), accent = c(0x8BA4B0),
            green = c(0x8A9A7B), red = c(0xC4746E), aqua = c(0x8EA4A2),
            purple = c(0xA292A3), orange = c(0xB6927B), indigo = c(0x658594),
        ),
    ),
    KANAGAWA_LOTUS(
        "Kanagawa lotus", false, c(0x4D699B),
        JuniPalette(
            dark = false, bg0 = c(0xF2ECBC), bg1 = c(0xF9F5D2), bg2 = c(0xE5DDB0),
            fg = c(0x545464), fg4 = c(0x716E61), accent = c(0x4D699B),
            green = c(0x6F894E), red = c(0xC84053), aqua = c(0x597B75),
            purple = c(0x624C83), orange = c(0xCC6D00), indigo = c(0x5D57A3),
        ),
    ),

    FROSTY(
        "Frosty", true, c(0x80DEEA),
        JuniPalette(
            dark = true, bg0 = c(0x0A141A), bg1 = c(0x12222B), bg2 = c(0x1C3340),
            fg = c(0xE0F7FA), fg4 = c(0x90A4AE), accent = c(0x80DEEA),
            green = c(0x80DEEA), red = c(0xFF8A80), aqua = c(0xB3E5FC),
            purple = c(0xB3E5FC), orange = c(0xFFFFFF), indigo = c(0xB3E5FC),
        ),
    ),
    BLACK(
        "Black", true, c(0xFFFFFF),
        JuniPalette(
            dark = true, bg0 = c(0x000000), bg1 = c(0x0C0C0C), bg2 = c(0x1A1A1A),
            fg = c(0xFFFFFF), fg4 = c(0x8A8A8A), accent = c(0xFFFFFF),
            green = c(0xE6E6E6), red = c(0xFF6B6B), aqua = c(0xD0D0D0),
            purple = c(0xBDBDBD), orange = c(0xA8A8A8), indigo = c(0xF2F2F2),
        ),
    ),
    WHITE(
        "White", false, c(0x0A60FF),
        JuniPalette(
            dark = false, bg0 = c(0xFFFFFF), bg1 = c(0xF5F5F7), bg2 = c(0xE8E8ED),
            fg = c(0x000000), fg4 = c(0x6E6E73), accent = c(0x0A60FF),
            green = c(0x34C759), red = c(0xFF3B30), aqua = c(0x32ADE6),
            purple = c(0xAF52DE), orange = c(0xFF9500), indigo = c(0x5856D6),
        ),
    );

    companion object {
        fun fromName(name: String?): ThemePreset =
            entries.firstOrNull { it.name == name } ?: PURE_LIQUID
    }
}

/**
 * The palette currently painting the app, or null for the two Pure Liquid
 * presets. Set once per composition by the activity, ahead of everything that
 * reads it; the glass config provided right after it changes with the preset,
 * which recomposes the whole tree under it.
 */
object JuniThemeState {
    @Volatile
    var palette: JuniPalette? = null

    /**
     * The player's floor. The player is drawn in white-on-dark whatever the
     * theme, so a dark preset uses its own background and a light one its
     * dark ink colour (White gives black) — the lyrics stay white on all.
     */
    val playerBase: Color
        get() = palette?.let { if (it.dark) it.bg0 else it.fg } ?: Color.Black

    /** The charcoal slab behind the player's drawers, popups and the ⋯ menu. */
    val playerFrost: Color
        get() = palette?.let { if (it.dark) it.bg1 else lerp(it.fg, Color.White, 0.10f) }
            ?: Color(0xFF1C1C1E)
}
