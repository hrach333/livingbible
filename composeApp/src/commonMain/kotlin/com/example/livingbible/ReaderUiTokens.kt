package com.example.livingbible

import androidx.compose.ui.graphics.Color

// Общие цвета и размеры читателя. Храним отдельно, чтобы UI-файлы не спорили о палитре.
val Ink = Color(0xFF14213D)
val Blue = Color(0xFF2563EB)
val SoftBlue = Color(0xFFDBEAFE)
val Paper = Color(0xFFFFFFFF)
val BackgroundTop = Color(0xFFF8FBFF)
val BackgroundBottom = Color(0xFFE7F0FF)
val DarkTop = Color(0xFF2B2B2B)
val DarkBottom = Color(0xFF333333)
val DarkPanel = Color(0xFF333333)
val ReadingFonts = listOf("Ubuntu", "Noto Serif", "PT Serif", "Literata")
const val MinReaderTextPt = 12f
const val MaxReaderTextPt = 25f
