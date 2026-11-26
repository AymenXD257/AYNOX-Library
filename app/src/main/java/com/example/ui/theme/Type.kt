package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val PlayfairDisplayFamily = FontFamily(Font(R.font.playfair_display, FontWeight.Normal))

val PlusJakartaSansFamily = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Normal))

val CairoArabicFamily = FontFamily(Font(R.font.cairo, FontWeight.Normal))

val AmiriArabicFamily = FontFamily(Font(R.font.amiri, FontWeight.Normal))

val NotoNaskhArabicFamily = FontFamily(Font(R.font.noto_naskh_arabic, FontWeight.Normal))

fun fontFamilyForChoice(choice: com.example.data.local.AppFontChoice): FontFamily =
  when (choice) {
    com.example.data.local.AppFontChoice.PLUS_JAKARTA -> PlusJakartaSansFamily
    com.example.data.local.AppFontChoice.AMIRI -> AmiriArabicFamily
    com.example.data.local.AppFontChoice.CAIRO -> CairoArabicFamily
    com.example.data.local.AppFontChoice.NOTO_NASKH -> NotoNaskhArabicFamily
    com.example.data.local.AppFontChoice.PLAYFAIR -> PlayfairDisplayFamily
    com.example.data.local.AppFontChoice.SYSTEM -> FontFamily.SansSerif
  }

fun resolveReaderFontFamily(
  choice: com.example.data.local.ReaderFontChoice,
  isEffectiveRtl: Boolean,
): FontFamily =
  when (choice) {
    com.example.data.local.ReaderFontChoice.ARABIC_AMIRI -> AmiriArabicFamily
    com.example.data.local.ReaderFontChoice.ARABIC_CAIRO -> CairoArabicFamily
    com.example.data.local.ReaderFontChoice.ARABIC_NOTO_NASKH -> NotoNaskhArabicFamily
    com.example.data.local.ReaderFontChoice.SERIF -> if (isEffectiveRtl) AmiriArabicFamily else PlayfairDisplayFamily
    com.example.data.local.ReaderFontChoice.SANS -> if (isEffectiveRtl) CairoArabicFamily else PlusJakartaSansFamily
  }

fun typographyForChoice(choice: com.example.data.local.AppFontChoice): Typography {
  val bodyFamily = fontFamilyForChoice(choice)
  val displayFamily =
    when (choice) {
      com.example.data.local.AppFontChoice.AMIRI -> AmiriArabicFamily
      com.example.data.local.AppFontChoice.CAIRO -> CairoArabicFamily
      com.example.data.local.AppFontChoice.NOTO_NASKH -> NotoNaskhArabicFamily
      com.example.data.local.AppFontChoice.SYSTEM -> FontFamily.SansSerif
      else -> PlayfairDisplayFamily
    }
  return Typography(
    displaySmall =
      TextStyle(
        fontFamily = displayFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.2).sp,
      ),
    headlineMedium =
      TextStyle(
        fontFamily = displayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
      ),
    headlineSmall =
      TextStyle(
        fontFamily = displayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
      ),
    titleLarge =
      TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
      ),
    titleMedium =
      TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
      ),
    titleSmall =
      TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
      ),
    bodyLarge =
      TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
      ),
    bodyMedium =
      TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
      ),
    bodySmall =
      TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
      ),
    labelLarge =
      TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
      ),
    labelMedium =
      TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
      ),
    labelSmall =
      TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp,
      ),
  )
}

val AynoxTypography = typographyForChoice(com.example.data.local.AppFontChoice.PLUS_JAKARTA)
