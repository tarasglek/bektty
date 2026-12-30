package com.bekti.bektty.terminal

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import com.bekti.bektty.R
import com.bekti.bektty.data.Settings

/** The font file the app ships for this font, or null for the system's. */
internal fun Settings.TerminalFont.resource(): Int? = when (this) {
    Settings.TerminalFont.JetBrainsMono -> R.font.jetbrains_mono
    Settings.TerminalFont.JetBrainsMonoMedium -> R.font.jetbrains_mono_medium
    Settings.TerminalFont.CascadiaCode -> R.font.caskaydia_cove
    Settings.TerminalFont.AtkinsonMono -> R.font.atkynson_mono_medium
    Settings.TerminalFont.PlexMono -> R.font.blex_mono_medium
    Settings.TerminalFont.FiraCode -> R.font.fira_code_medium
    Settings.TerminalFont.IosevkaTerm -> R.font.iosevka_term_semibold
    Settings.TerminalFont.System -> null
}

/**
 * The typeface for [font]. The app's fonts fall back to JetBrains Mono for icons, then to Noto Sans Symbols 2, then to the system's
 * monospace fonts. Android has no font with some symbols agents print, such as Claude Code's ⏵.
 */
fun terminalTypeface(context: Context, font: Settings.TerminalFont): Typeface {
    val main = font.resource() ?: return Typeface.MONOSPACE
    fun family(id: Int) = FontFamily.Builder(Font.Builder(context.resources, id).build()).build()
    val builder = Typeface.CustomFallbackBuilder(family(main))
    if (main != R.font.jetbrains_mono) builder.addCustomFallback(family(R.font.jetbrains_mono))
    return builder.addCustomFallback(family(R.font.noto_sans_symbols2)).setSystemFallback("monospace").build()
}
