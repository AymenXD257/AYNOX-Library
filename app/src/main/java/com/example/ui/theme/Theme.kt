package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.data.local.AccentTheme
import com.example.data.local.AppFontChoice
import com.example.data.local.AppearanceMode
import kotlin.math.max
import kotlin.math.min

private data class ThemeSpec(
  val lightPrimary: Color,
  val lightSecondary: Color,
  val lightTertiary: Color,
  val lightBg: Color,
  val lightSurface: Color,
  val lightCard: Color,
  val lightOutline: Color,
  val darkPrimary: Color,
  val darkSecondary: Color,
  val darkTertiary: Color,
  val darkBg: Color,
  val darkSurface: Color,
  val darkCard: Color,
  val darkOutline: Color,
  val swatch: Color,
)

private val DarkInkLightSurface = Color(0xFF151821)
private val MutedDarkInkLightSurface = Color(0xFF4D5566)
private val CrispWhiteDarkBg = Color(0xFFF3F5FA)
private val MutedLightInkDarkBg = Color(0xFFA8B1C7)

fun contrastRatio(fg: Color, bg: Color): Float {
  val l1 = fg.luminance()
  val l2 = bg.luminance()
  val lighter = max(l1, l2)
  val darker = min(l1, l2)
  return (lighter + 0.05f) / (darker + 0.05f)
}

fun accessibleOnColor(background: Color): Color {
  val darkInk = Color(0xFF10131C)
  val lightInk = Color(0xFFFFFFFF)
  return if (contrastRatio(darkInk, background) >= contrastRatio(lightInk, background)) darkInk else lightInk
}

private fun specFor(accent: AccentTheme): ThemeSpec =
  when (accent) {
    // 1. AYNOX Midnight — deep purple and black
    AccentTheme.AYNOX_VIOLET ->
      ThemeSpec(
        lightPrimary = Color(0xFF5D34F5),
        lightSecondary = Color(0xFF2563EB),
        lightTertiary = Color(0xFF9333EA),
        lightBg = Color(0xFFF6F6FC),
        lightSurface = Color(0xFFECEBFA),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFCFCBE6),
        darkPrimary = Color(0xFFA485FF),
        darkSecondary = Color(0xFF60A5FA),
        darkTertiary = Color(0xFFC084FC),
        darkBg = Color(0xFF090812),
        darkSurface = Color(0xFF121024),
        darkCard = Color(0xFF1B1733),
        darkOutline = Color(0xFF332D58),
        swatch = Color(0xFF7C4DFF),
      )

    // 2. AMOLED Black — pure black backgrounds
    AccentTheme.AMOLED_BLACK ->
      ThemeSpec(
        lightPrimary = Color(0xFF1E293B),
        lightSecondary = Color(0xFF0284C7),
        lightTertiary = Color(0xFF475569),
        lightBg = Color(0xFFFAFAFC),
        lightSurface = Color(0xFFF1F5F9),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFCBD5E1),
        darkPrimary = Color(0xFF38BDF8),
        darkSecondary = Color(0xFFA78BFA),
        darkTertiary = Color(0xFF34D399),
        darkBg = Color(0xFF000000),
        darkSurface = Color(0xFF070709),
        darkCard = Color(0xFF111216),
        darkOutline = Color(0xFF282B33),
        swatch = Color(0xFF000000),
      )

    // 3. Ocean Blue — navy, blue, and cyan
    AccentTheme.OCEAN_BLUE ->
      ThemeSpec(
        lightPrimary = Color(0xFF0369A1),
        lightSecondary = Color(0xFF0891B2),
        lightTertiary = Color(0xFF1D4ED8),
        lightBg = Color(0xFFF2F8FC),
        lightSurface = Color(0xFFE4F0F8),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFBFD7EA),
        darkPrimary = Color(0xFF38BDF8),
        darkSecondary = Color(0xFF22D3EE),
        darkTertiary = Color(0xFF60A5FA),
        darkBg = Color(0xFF071324),
        darkSurface = Color(0xFF0E1D34),
        darkCard = Color(0xFF152946),
        darkOutline = Color(0xFF27446E),
        swatch = Color(0xFF0EA5E9),
      )

    // 4. Emerald Green — elegant emerald tones
    AccentTheme.EMERALD ->
      ThemeSpec(
        lightPrimary = Color(0xFF0F5E45),
        lightSecondary = Color(0xFF15803D),
        lightTertiary = Color(0xFFB45309),
        lightBg = Color(0xFFF3FBF7),
        lightSurface = Color(0xFFE5F4EC),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFBBDCCB),
        darkPrimary = Color(0xFF34D399),
        darkSecondary = Color(0xFF6EE7B7),
        darkTertiary = Color(0xFFFBBF24),
        darkBg = Color(0xFF081410),
        darkSurface = Color(0xFF10211B),
        darkCard = Color(0xFF183027),
        darkOutline = Color(0xFF2A4D3F),
        swatch = Color(0xFF10B981),
      )

    // 5. Royal Violet — rich violet and indigo
    AccentTheme.ROYAL_VIOLET ->
      ThemeSpec(
        lightPrimary = Color(0xFF5B21B6),
        lightSecondary = Color(0xFF4338CA),
        lightTertiary = Color(0xFF7E22CE),
        lightBg = Color(0xFFF7F4FD),
        lightSurface = Color(0xFFEDE6FA),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFD0C1EE),
        darkPrimary = Color(0xFFC084FC),
        darkSecondary = Color(0xFF818CF8),
        darkTertiary = Color(0xFFF472B6),
        darkBg = Color(0xFF100A22),
        darkSurface = Color(0xFF191233),
        darkCard = Color(0xFF241B47),
        darkOutline = Color(0xFF3D306E),
        swatch = Color(0xFF7E22CE),
      )

    // 6. Sunset Glow — orange, coral, and pink
    AccentTheme.SUNSET_GLOW ->
      ThemeSpec(
        lightPrimary = Color(0xFFC2410C),
        lightSecondary = Color(0xFFE11D48),
        lightTertiary = Color(0xFFD97706),
        lightBg = Color(0xFFFFF7F3),
        lightSurface = Color(0xFFFEECE4),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFF2C8B6),
        darkPrimary = Color(0xFFFB923C),
        darkSecondary = Color(0xFFFB7185),
        darkTertiary = Color(0xFFFBBF24),
        darkBg = Color(0xFF1A0D0B),
        darkSurface = Color(0xFF261411),
        darkCard = Color(0xFF331C18),
        darkOutline = Color(0xFF57302A),
        swatch = Color(0xFFF97316),
      )

    // 7. Rose Pink — elegant rose and soft pink
    AccentTheme.CRIMSON_PINK ->
      ThemeSpec(
        lightPrimary = Color(0xFFBE185D),
        lightSecondary = Color(0xFFDB2777),
        lightTertiary = Color(0xFF9333EA),
        lightBg = Color(0xFFFFF5F8),
        lightSurface = Color(0xFFFCE8F0),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFEDC2D4),
        darkPrimary = Color(0xFFF472B6),
        darkSecondary = Color(0xFFFB7185),
        darkTertiary = Color(0xFFC084FC),
        darkBg = Color(0xFF190B14),
        darkSurface = Color(0xFF25111E),
        darkCard = Color(0xFF33182A),
        darkOutline = Color(0xFF562947),
        swatch = Color(0xFFEC4899),
      )

    // 8. Arctic Ice — cool blue and white
    AccentTheme.ARCTIC_ICE ->
      ThemeSpec(
        lightPrimary = Color(0xFF0284C7),
        lightSecondary = Color(0xFF0D9488),
        lightTertiary = Color(0xFF2563EB),
        lightBg = Color(0xFFF4FAFE),
        lightSurface = Color(0xFFE6F3FB),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFBDDCF0),
        darkPrimary = Color(0xFF7DD3FC),
        darkSecondary = Color(0xFF5EEAD4),
        darkTertiary = Color(0xFF93C5FD),
        darkBg = Color(0xFF0A1620),
        darkSurface = Color(0xFF12212E),
        darkCard = Color(0xFF1A2D3E),
        darkOutline = Color(0xFF2E4963),
        swatch = Color(0xFF38BDF8),
      )

    // 9. Forest Green — natural deep greens
    AccentTheme.FOREST_GREEN ->
      ThemeSpec(
        lightPrimary = Color(0xFF1B4332),
        lightSecondary = Color(0xFF2D6A4F),
        lightTertiary = Color(0xFF8C5A2B),
        lightBg = Color(0xFFF3F8F4),
        lightSurface = Color(0xFFE4EFE7),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFBED2C4),
        darkPrimary = Color(0xFF52B788),
        darkSecondary = Color(0xFF74C69D),
        darkTertiary = Color(0xFFD4A373),
        darkBg = Color(0xFF09140E),
        darkSurface = Color(0xFF112118),
        darkCard = Color(0xFF192E22),
        darkOutline = Color(0xFF2D4C3A),
        swatch = Color(0xFF2D6A4F),
      )

    // 10. Desert Sand — warm beige and brown
    AccentTheme.DESERT_SAND ->
      ThemeSpec(
        lightPrimary = Color(0xFF8D5524),
        lightSecondary = Color(0xFFB07234),
        lightTertiary = Color(0xFF6B4226),
        lightBg = Color(0xFFFDF8F0),
        lightSurface = Color(0xFFF4E8D6),
        lightCard = Color(0xFFFFFCF7),
        lightOutline = Color(0xFFDCC7AA),
        darkPrimary = Color(0xFFE6B87D),
        darkSecondary = Color(0xFFC9965B),
        darkTertiary = Color(0xFFA9744F),
        darkBg = Color(0xFF18120C),
        darkSurface = Color(0xFF241B12),
        darkCard = Color(0xFF31251A),
        darkOutline = Color(0xFF523E2B),
        swatch = Color(0xFFC68B59),
      )

    // 11. Lavender Dream — lavender and purple
    AccentTheme.LAVENDER_DREAM ->
      ThemeSpec(
        lightPrimary = Color(0xFF6D28D9),
        lightSecondary = Color(0xFF9333EA),
        lightTertiary = Color(0xFF4F46E5),
        lightBg = Color(0xFFF9F6FF),
        lightSurface = Color(0xFFF0E9FE),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFD7C8FA),
        darkPrimary = Color(0xFFC4B5FD),
        darkSecondary = Color(0xFFD8B4FE),
        darkTertiary = Color(0xFFA5B4FC),
        darkBg = Color(0xFF120E20),
        darkSurface = Color(0xFF1C1630),
        darkCard = Color(0xFF271F42),
        darkOutline = Color(0xFF43376B),
        swatch = Color(0xFFA78BFA),
      )

    // 12. Graphite — premium neutral slate gray
    AccentTheme.GRAPHITE ->
      ThemeSpec(
        lightPrimary = Color(0xFF2B3442),
        lightSecondary = Color(0xFF475569),
        lightTertiary = Color(0xFF0F766E),
        lightBg = Color(0xFFE7EBF0),
        lightSurface = Color(0xFFDCE1E8),
        lightCard = Color(0xFFF4F6F9),
        lightOutline = Color(0xFF96A0B0),
        darkPrimary = Color(0xFFE5E9F2),
        darkSecondary = Color(0xFFB7C4D8),
        darkTertiary = Color(0xFF7BE8D8),
        darkBg = Color(0xFF2E323B),
        darkSurface = Color(0xFF383D48),
        darkCard = Color(0xFF454B59),
        darkOutline = Color(0xFF7D8699),
        swatch = Color(0xFF6B7280),
      )

    // 13. Nordic Light — minimal bright appearance
    AccentTheme.NORDIC_LIGHT ->
      ThemeSpec(
        lightPrimary = Color(0xFF2E5A88),
        lightSecondary = Color(0xFF4A7C9B),
        lightTertiary = Color(0xFF3B7A57),
        lightBg = Color(0xFFF9FBFD),
        lightSurface = Color(0xFFEDF3F8),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFCBD8E4),
        darkPrimary = Color(0xFF88B4DC),
        darkSecondary = Color(0xFF74A8C7),
        darkTertiary = Color(0xFF6CC091),
        darkBg = Color(0xFF0F171F),
        darkSurface = Color(0xFF17232E),
        darkCard = Color(0xFF20303E),
        darkOutline = Color(0xFF344A5F),
        swatch = Color(0xFF5E81AC),
      )

    // 14. Crimson Red — deep red accents
    AccentTheme.CRIMSON_RED ->
      ThemeSpec(
        lightPrimary = Color(0xFFB91C1C),
        lightSecondary = Color(0xFF991B1B),
        lightTertiary = Color(0xFFD97706),
        lightBg = Color(0xFFFFF6F6),
        lightSurface = Color(0xFFFCE8E8),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFEDC2C2),
        darkPrimary = Color(0xFFF87171),
        darkSecondary = Color(0xFFFB7185),
        darkTertiary = Color(0xFFFBBF24),
        darkBg = Color(0xFF170A0B),
        darkSurface = Color(0xFF231012),
        darkCard = Color(0xFF30171A),
        darkOutline = Color(0xFF54282C),
        swatch = Color(0xFFDC2626),
      )

    // 15. Golden Luxury — dark gold and warm black
    AccentTheme.GOLDEN_LUXURY ->
      ThemeSpec(
        lightPrimary = Color(0xFF9A6B12),
        lightSecondary = Color(0xFF78520A),
        lightTertiary = Color(0xFF44403C),
        lightBg = Color(0xFFFCF9F2),
        lightSurface = Color(0xFFF4ECDA),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFDECBA3),
        darkPrimary = Color(0xFFE5B84B),
        darkSecondary = Color(0xFFF3CF7A),
        darkTertiary = Color(0xFFD6A349),
        darkBg = Color(0xFF0D0B07),
        darkSurface = Color(0xFF17130C),
        darkCard = Color(0xFF221D12),
        darkOutline = Color(0xFF473B21),
        swatch = Color(0xFFD4AF37),
      )

    // 16. Cyber Neon — futuristic neon colors
    AccentTheme.CYBER_NEON ->
      ThemeSpec(
        lightPrimary = Color(0xFF0077B6),
        lightSecondary = Color(0xFFC026D3),
        lightTertiary = Color(0xFF059669),
        lightBg = Color(0xFFF2FAFF),
        lightSurface = Color(0xFFE2F2FE),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFB2DCF7),
        darkPrimary = Color(0xFF00E5FF),
        darkSecondary = Color(0xFFFF2E93),
        darkTertiary = Color(0xFF39FF14),
        darkBg = Color(0xFF060813),
        darkSurface = Color(0xFF0E1226),
        darkCard = Color(0xFF161C38),
        darkOutline = Color(0xFF2B3569),
        swatch = Color(0xFF00E5FF),
      )

    // 17. Coffee House — warm coffee and cream
    AccentTheme.COFFEE_HOUSE ->
      ThemeSpec(
        lightPrimary = Color(0xFF5C3A21),
        lightSecondary = Color(0xFF8B5A2B),
        lightTertiary = Color(0xFF3F6212),
        lightBg = Color(0xFFFAF4EC),
        lightSurface = Color(0xFFF0E4D4),
        lightCard = Color(0xFFFFFCF8),
        lightOutline = Color(0xFFD8C3A8),
        darkPrimary = Color(0xFFD9A97E),
        darkSecondary = Color(0xFFC28E5C),
        darkTertiary = Color(0xFFA3B882),
        darkBg = Color(0xFF16100C),
        darkSurface = Color(0xFF211812),
        darkCard = Color(0xFF2D2119),
        darkOutline = Color(0xFF4B382B),
        swatch = Color(0xFF6F4E37),
      )

    // 18. Paper White — clean reading-inspired appearance
    AccentTheme.PAPER_WHITE ->
      ThemeSpec(
        lightPrimary = Color(0xFF2C3E50),
        lightSecondary = Color(0xFF8B5E3C),
        lightTertiary = Color(0xFF3A6B5C),
        lightBg = Color(0xFFFCFBF7),
        lightSurface = Color(0xFFF4F1E8),
        lightCard = Color(0xFFFFFFFF),
        lightOutline = Color(0xFFD9D3C5),
        darkPrimary = Color(0xFFD6CEBE),
        darkSecondary = Color(0xFFDFB88C),
        darkTertiary = Color(0xFF8AC4B0),
        darkBg = Color(0xFF141311),
        darkSurface = Color(0xFF1E1C19),
        darkCard = Color(0xFF292622),
        darkOutline = Color(0xFF454039),
        swatch = Color(0xFFEDE8DC),
      )

    // Legacy retained themes for full backwards compatibility
    AccentTheme.INDIGO ->
      ThemeSpec(
        lightPrimary = Color(0xFF2F459A),
        lightSecondary = BurnishedGold,
        lightTertiary = TerracottaAccent,
        lightBg = ParchmentBg,
        lightSurface = ParchmentSurface,
        lightCard = ParchmentCard,
        lightOutline = ParchmentOutline,
        darkPrimary = Color(0xFF9CB0FF),
        darkSecondary = LuminousGold,
        darkTertiary = TerracottaAccent,
        darkBg = NavyDeepBg,
        darkSurface = NavySurface,
        darkCard = NavyCard,
        darkOutline = NavyOutline,
        swatch = Color(0xFF536DFE),
      )

    AccentTheme.AMBER ->
      ThemeSpec(
        lightPrimary = Color(0xFFB34700),
        lightSecondary = BurnishedGold,
        lightTertiary = TerracottaAccent,
        lightBg = ParchmentBg,
        lightSurface = ParchmentSurface,
        lightCard = ParchmentCard,
        lightOutline = ParchmentOutline,
        darkPrimary = Color(0xFFFF9859),
        darkSecondary = LuminousGold,
        darkTertiary = TerracottaAccent,
        darkBg = Color(0xFF15100B),
        darkSurface = Color(0xFF211910),
        darkCard = Color(0xFF2C2217),
        darkOutline = Color(0xFF4A3A28),
        swatch = Color(0xFFF59E0B),
      )

    AccentTheme.TERRACOTTA ->
      ThemeSpec(
        lightPrimary = Color(0xFF9C3D31),
        lightSecondary = BurnishedGold,
        lightTertiary = EmeraldInk,
        lightBg = ParchmentBg,
        lightSurface = ParchmentSurface,
        lightCard = ParchmentCard,
        lightOutline = ParchmentOutline,
        darkPrimary = Color(0xFFF39C8E),
        darkSecondary = LuminousGold,
        darkTertiary = SageEmerald,
        darkBg = Color(0xFF160E0D),
        darkSurface = Color(0xFF221614),
        darkCard = Color(0xFF2E1E1B),
        darkOutline = Color(0xFF4E3430),
        swatch = Color(0xFFEC5A47),
      )
  }

private fun lightSchemeForAccent(accent: AccentTheme): ColorScheme {
  val spec = specFor(accent)
  val primaryContainer = lerp(spec.lightPrimary, Color.White, 0.82f)
  val secondaryContainer = lerp(spec.lightSecondary, Color.White, 0.84f)
  val tertiaryContainer = lerp(spec.lightTertiary, Color.White, 0.84f)
  val onBg =
    if (accent == AccentTheme.DESERT_SAND || accent == AccentTheme.COFFEE_HOUSE || accent == AccentTheme.PAPER_WHITE) {
      Color(0xFF1E1914)
    } else {
      DarkInkLightSurface
    }
  val onMuted =
    if (accent == AccentTheme.DESERT_SAND || accent == AccentTheme.COFFEE_HOUSE || accent == AccentTheme.PAPER_WHITE) {
      Color(0xFF5D5146)
    } else {
      MutedDarkInkLightSurface
    }
  return lightColorScheme(
    primary = spec.lightPrimary,
    onPrimary = accessibleOnColor(spec.lightPrimary),
    primaryContainer = primaryContainer,
    onPrimaryContainer = accessibleOnColor(primaryContainer),
    secondary = spec.lightSecondary,
    onSecondary = accessibleOnColor(spec.lightSecondary),
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = accessibleOnColor(secondaryContainer),
    tertiary = spec.lightTertiary,
    onTertiary = accessibleOnColor(spec.lightTertiary),
    tertiaryContainer = tertiaryContainer,
    onTertiaryContainer = accessibleOnColor(tertiaryContainer),
    background = spec.lightBg,
    onBackground = onBg,
    surface = spec.lightSurface,
    onSurface = onBg,
    surfaceVariant = spec.lightCard,
    onSurfaceVariant = onMuted,
    surfaceDim = lerp(spec.lightSurface, Color.Black, 0.05f),
    surfaceBright = spec.lightCard,
    surfaceContainerLowest = spec.lightCard,
    surfaceContainerLow = spec.lightBg,
    surfaceContainer = spec.lightSurface,
    surfaceContainerHigh = lerp(spec.lightSurface, spec.lightBg, 0.38f),
    surfaceContainerHighest = spec.lightSurface,
    outline = spec.lightOutline,
    outlineVariant = lerp(spec.lightOutline, spec.lightSurface, 0.42f),
  )
}

private fun darkSchemeForAccent(accent: AccentTheme): ColorScheme {
  val spec = specFor(accent)
  val primaryContainer = lerp(spec.darkPrimary, spec.darkBg, 0.68f)
  val secondaryContainer = lerp(spec.darkSecondary, spec.darkBg, 0.70f)
  val tertiaryContainer = lerp(spec.darkTertiary, spec.darkBg, 0.70f)
  val onBg =
    when (accent) {
      AccentTheme.DESERT_SAND, AccentTheme.COFFEE_HOUSE, AccentTheme.GOLDEN_LUXURY, AccentTheme.PAPER_WHITE ->
        Color(0xFFF6EFE6)
      AccentTheme.GRAPHITE ->
        Color(0xFFF5F7FA)
      else -> CrispWhiteDarkBg
    }
  val onMuted =
    when (accent) {
      AccentTheme.DESERT_SAND, AccentTheme.COFFEE_HOUSE, AccentTheme.GOLDEN_LUXURY, AccentTheme.PAPER_WHITE ->
        Color(0xFFC2B4A2)
      AccentTheme.GRAPHITE ->
        Color(0xFFD2D8E4)
      else -> MutedLightInkDarkBg
    }
  return darkColorScheme(
    primary = spec.darkPrimary,
    onPrimary = accessibleOnColor(spec.darkPrimary),
    primaryContainer = primaryContainer,
    onPrimaryContainer = accessibleOnColor(primaryContainer),
    secondary = spec.darkSecondary,
    onSecondary = accessibleOnColor(spec.darkSecondary),
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = accessibleOnColor(secondaryContainer),
    tertiary = spec.darkTertiary,
    onTertiary = accessibleOnColor(spec.darkTertiary),
    tertiaryContainer = tertiaryContainer,
    onTertiaryContainer = accessibleOnColor(tertiaryContainer),
    background = spec.darkBg,
    onBackground = onBg,
    surface = spec.darkSurface,
    onSurface = onBg,
    surfaceVariant = spec.darkCard,
    onSurfaceVariant = onMuted,
    surfaceDim = lerp(spec.darkBg, Color.Black, 0.12f),
    surfaceBright = spec.darkCard,
    surfaceContainerLowest = spec.darkBg,
    surfaceContainerLow = lerp(spec.darkBg, spec.darkSurface, 0.60f),
    surfaceContainer = spec.darkSurface,
    surfaceContainerHigh = lerp(spec.darkSurface, spec.darkCard, 0.55f),
    surfaceContainerHighest = spec.darkCard,
    outline = spec.darkOutline,
    outlineVariant = lerp(spec.darkOutline, spec.darkSurface, 0.45f),
  )
}

fun isValidHexColor(hex: String?): Boolean {
  if (hex.isNullOrBlank()) return false
  val cleaned = hex.trim().removePrefix("#")
  if (cleaned.length != 6 && cleaned.length != 8) return false
  return cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
}

fun applyCustomAccentOverride(
  base: ColorScheme,
  customAccentHex: String?,
  isDark: Boolean,
): ColorScheme {
  if (!isValidHexColor(customAccentHex)) return base
  val rawAccent = parseHexColorOrDefault(customAccentHex!!, base.primary)
  // Ensure custom primary stays visible on surface & crisp onPrimary text contrast >= 4.5:1
  var safePrimary =
    if (isDark && contrastRatio(rawAccent, base.background) < 3.0f) {
      lerp(rawAccent, Color.White, 0.45f)
    } else if (!isDark && contrastRatio(rawAccent, base.background) < 3.0f) {
      lerp(rawAccent, Color.Black, 0.42f)
    } else {
      rawAccent
    }
  var attempts = 0
  while (contrastRatio(accessibleOnColor(safePrimary), safePrimary) < 4.5f && attempts < 6) {
    safePrimary =
      if (isDark) lerp(safePrimary, Color.White, 0.18f)
      else lerp(safePrimary, Color.Black, 0.18f)
    attempts++
  }
  val container =
    if (isDark) lerp(safePrimary, base.background, 0.68f)
    else lerp(safePrimary, Color.White, 0.82f)
  return base.copy(
    primary = safePrimary,
    onPrimary = accessibleOnColor(safePrimary),
    primaryContainer = container,
    onPrimaryContainer = accessibleOnColor(container),
  )
}

data class ThemePreviewPalette(
  val background: Color,
  val surface: Color,
  val surfaceVariant: Color,
  val primary: Color,
  val secondary: Color,
  val onBackground: Color,
  val onPrimary: Color,
  val isDark: Boolean,
)

fun resolveColorScheme(
  accentTheme: AccentTheme,
  darkTheme: Boolean,
  customAccentColorHex: String? = null,
): ColorScheme {
  val base = if (darkTheme) darkSchemeForAccent(accentTheme) else lightSchemeForAccent(accentTheme)
  return applyCustomAccentOverride(base, customAccentColorHex, darkTheme)
}

fun themePreviewPaletteFor(
  accent: AccentTheme,
  appearanceMode: AppearanceMode,
  isSystemDark: Boolean,
  customAccentHex: String? = null,
): ThemePreviewPalette {
  val isDark =
    when (appearanceMode) {
      AppearanceMode.SYSTEM -> isSystemDark
      AppearanceMode.LIGHT -> false
      AppearanceMode.DARK -> true
    }
  val scheme = resolveColorScheme(accent, isDark, customAccentHex)
  return ThemePreviewPalette(
    background = scheme.background,
    surface = scheme.surface,
    surfaceVariant = scheme.surfaceVariant,
    primary = scheme.primary,
    secondary = scheme.secondary,
    onBackground = scheme.onBackground,
    onPrimary = scheme.onPrimary,
    isDark = isDark,
  )
}

fun accentPreviewSwatchColor(accent: AccentTheme): Color = specFor(accent).swatch

fun parseHexColorOrDefault(hex: String, fallback: Color): Color {
  val cleaned = hex.trim().removePrefix("#")
  return runCatching {
    val value = cleaned.toLong(16)
    when (cleaned.length) {
      6 -> Color((0xFF000000L or value).toInt())
      8 -> Color(value.toInt())
      else -> fallback
    }
  }.getOrDefault(fallback)
}

fun resolveReaderBackground(settings: com.example.data.local.ReaderSettings): Color =
  when (settings.themeMode) {
    com.example.data.local.ReaderThemeMode.PAPER -> Color(0xFFFCF9F2)
    com.example.data.local.ReaderThemeMode.SEPIA -> Color(0xFFF3E7CE)
    com.example.data.local.ReaderThemeMode.MIDNIGHT -> Color(0xFF101514)
    com.example.data.local.ReaderThemeMode.EMERALD -> Color(0xFF0E211B)
    com.example.data.local.ReaderThemeMode.CUSTOM -> parseHexColorOrDefault(settings.customBgColorHex, Color(0xFF161B2E))
  }

fun resolveReaderForeground(settings: com.example.data.local.ReaderSettings): Color =
  when (settings.themeMode) {
    com.example.data.local.ReaderThemeMode.PAPER -> Color(0xFF1B1E1C)
    com.example.data.local.ReaderThemeMode.SEPIA -> Color(0xFF3A2D1B)
    com.example.data.local.ReaderThemeMode.MIDNIGHT -> Color(0xFFE5EAE7)
    com.example.data.local.ReaderThemeMode.EMERALD -> Color(0xFFE3F2EB)
    com.example.data.local.ReaderThemeMode.CUSTOM -> parseHexColorOrDefault(settings.customTextColorHex, Color(0xFFF3F5FC))
  }

val AynoxShapes =
  Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
  )

@Composable
fun AynoxLibraryTheme(
  appearanceMode: AppearanceMode = AppearanceMode.DARK,
  accentTheme: AccentTheme = AccentTheme.AYNOX_VIOLET,
  appFontChoice: AppFontChoice = AppFontChoice.PLUS_JAKARTA,
  customAccentColorHex: String? = null,
  content: @Composable () -> Unit,
) {
  val darkTheme =
    when (appearanceMode) {
      AppearanceMode.SYSTEM -> isSystemInDarkTheme()
      AppearanceMode.LIGHT -> false
      AppearanceMode.DARK -> true
    }
  val colorScheme = resolveColorScheme(accentTheme, darkTheme, customAccentColorHex)

  MaterialTheme(
    colorScheme = colorScheme,
    typography = typographyForChoice(appFontChoice),
    shapes = AynoxShapes,
    content = content,
  )
}
