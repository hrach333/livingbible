package com.example.livingbible

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import livingbible.composeapp.generated.resources.Res
import livingbible.composeapp.generated.resources.literata_regular
import livingbible.composeapp.generated.resources.mai_icon
import livingbible.composeapp.generated.resources.noto_serif_regular
import livingbible.composeapp.generated.resources.pt_serif_regular
import livingbible.composeapp.generated.resources.settings
import livingbible.composeapp.generated.resources.ubuntu_bold
import livingbible.composeapp.generated.resources.ubuntu_regular
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
// Основной список стихов. Он сам запоминает позицию прокрутки и подсвечивает выбранный стих.
fun VerseList(
    verses: List<Verse>,
    parallelVerses: List<Verse>,
    selectedVerse: Verse?,
    readingPositionVerse: Int?,
    settings: ReaderSettings,
    darkTheme: Boolean,
    compact: Boolean,
    onVerseSelected: (Verse) -> Unit,
    onVerseDoubleClicked: (Verse) -> Unit,
    onReadingPositionChanged: (Verse) -> Unit
) {
    val listState = rememberLazyListState()
    val cardColor = if (darkTheme) Color(0xFF111827) else Paper.copy(alpha = 0.92f)
    val verseColor = if (darkTheme) Color(0xFFF3F4F6) else Color(0xFF172033)
    val readerFontSize = settings.fontSize.coerceIn(MinReaderTextPt, MaxReaderTextPt)
    LaunchedEffect(readingPositionVerse, selectedVerse?.number, verses) {
        val targetVerse = readingPositionVerse ?: selectedVerse?.number
        val index = verses.indexOfFirst { it.number == targetVerse }
        if (index >= 0) {
            listState.scrollToItem(index)
        }
    }
    LaunchedEffect(verses, listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { index ->
                verses.getOrNull(index)?.let(onReadingPositionChanged)
            }
    }
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(verses, key = { it.number }) { verse ->
                val selected = verse == selectedVerse
                val parallelVerse = parallelVerses.firstOrNull { it.number == verse.number }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) SoftBlue.copy(alpha = 0.8f) else Color.Transparent)
                        .combinedClickable(
                            onClick = { onVerseSelected(verse) },
                            onDoubleClick = { onVerseDoubleClicked(verse) }
                        )
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        verse.number.toString(),
                        color = Blue,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(34.dp)
                    )
                    Text(
                        verse.text,
                        color = verseColor,
                        fontSize = readerFontSize.sp,
                        lineHeight = (readerFontSize * 1.55f).sp,
                        fontFamily = settings.fontFamily(),
                        modifier = Modifier.weight(1f)
                    )
                    if (settings.parallelReadingEnabled && parallelVerse != null && !compact) {
                        Text(
                            parallelVerse.text,
                            color = verseColor.copy(alpha = 0.82f),
                            fontSize = readerFontSize.sp,
                            lineHeight = (readerFontSize * 1.55f).sp,
                            fontFamily = settings.fontFamily(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (settings.parallelReadingEnabled && parallelVerse != null && compact) {
                    Text(
                        parallelVerse.text,
                        color = verseColor.copy(alpha = 0.82f),
                        fontSize = readerFontSize.sp,
                        lineHeight = (readerFontSize * 1.55f).sp,
                        fontFamily = settings.fontFamily(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 58.dp, end = 12.dp, bottom = 12.dp)
                    )
                }
            }
        }
    }
}


@Composable
// Подбираем шрифт чтения по имени из настроек.
private fun ReaderSettings.fontFamily(): FontFamily =
    when (fontFamilyName) {
        "Ubuntu" -> FontFamily(
            org.jetbrains.compose.resources.Font(Res.font.ubuntu_regular),
            org.jetbrains.compose.resources.Font(Res.font.ubuntu_bold, weight = FontWeight.Bold)
        )
        "Noto Serif" -> FontFamily(org.jetbrains.compose.resources.Font(Res.font.noto_serif_regular))
        "PT Serif" -> FontFamily(org.jetbrains.compose.resources.Font(Res.font.pt_serif_regular))
        "Literata" -> FontFamily(org.jetbrains.compose.resources.Font(Res.font.literata_regular))
        else -> FontFamily(org.jetbrains.compose.resources.Font(Res.font.ubuntu_regular))
    }
