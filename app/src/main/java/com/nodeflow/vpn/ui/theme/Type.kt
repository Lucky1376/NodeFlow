package com.nodeflow.vpn.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Typography = Typography(

    headlineLarge = TextStyle(fontFamily = InterFontFamily, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontFamily = InterFontFamily, fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 16.sp
    ),

    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 14.sp
    ),

    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 12.sp
    ),

    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 20.sp
    ),

    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 18.sp
    ),

    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontSize = 16.sp
    ),

    labelMedium = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp
    )
)
