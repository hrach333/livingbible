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

@Composable
// Компактный экран для маленькой ширины: книга, вкладки, глава, стихи и выдвижные ссылки.
fun CompactReaderLayout(
    books: List<BibleBook>,
    selectedBook: BibleBook?,
    readerTabs: List<ReaderTabState>,
    activeTabId: Int?,
    selectedChapter: Int,
    chapters: List<Int>,
    verses: List<Verse>,
    parallelVerses: List<Verse>,
    selectedVerse: Verse?,
    readingPositionVerse: Int?,
    crossReferences: List<CrossReference>,
    settings: ReaderSettings,
    textColor: Color,
    darkTheme: Boolean,
    loading: Boolean,
    error: String?,
    onBookSelected: (BibleBook) -> Unit,
    onTabSelected: (ReaderTabState) -> Unit,
    onTabClosed: (ReaderTabState) -> Unit,
    onNewTab: () -> Unit,
    onChapterSelected: (Int) -> Unit,
    onVerseSelected: (Verse) -> Unit,
    onVerseDoubleClicked: (Verse) -> Unit,
    onReadingPositionChanged: (Verse) -> Unit,
    onReferenceSelected: (CrossReference) -> Unit
) {
    var booksOpen by remember { mutableStateOf(false) }
    var referencesOpen by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    Button(onClick = { booksOpen = true }, shape = RoundedCornerShape(8.dp)) {
                        Text(selectedBook?.title ?: "Книга", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded = booksOpen, onDismissRequest = { booksOpen = false }) {
                        books.forEach { book ->
                            DropdownMenuItem(
                                text = { Text(book.title) },
                                onClick = {
                                    booksOpen = false
                                    onBookSelected(book)
                                }
                            )
                        }
                    }
                }
            }
            ReaderTabs(
                tabs = readerTabs,
                activeTabId = activeTabId,
                onSelect = onTabSelected,
                onClose = onTabClosed,
                onNewTab = onNewTab
            )
            ReaderHeader(
                book = selectedBook,
                chapter = selectedChapter,
                chapters = chapters,
                textColor = textColor,
                onChapterSelected = onChapterSelected
            )
            when {
                error != null -> MessageCard(error)
                loading -> MessageCard("Загрузка...")
                else -> VerseList(
                    verses = verses,
                    parallelVerses = parallelVerses,
                    selectedVerse = selectedVerse,
                    readingPositionVerse = readingPositionVerse,
                    settings = settings,
                    darkTheme = darkTheme,
                    compact = true,
                    onVerseSelected = onVerseSelected,
                    onVerseDoubleClicked = onVerseDoubleClicked,
                    onReadingPositionChanged = onReadingPositionChanged
                )
            }
        }
        if (crossReferences.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(28.dp)
                    .height(96.dp)
                    .clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
                    .background(Blue)
                    .pointerInput(crossReferences) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            if (!referencesOpen && dragAmount < -18 && crossReferences.isNotEmpty()) {
                                referencesOpen = true
                            }
                            if (referencesOpen && dragAmount > 18) {
                                referencesOpen = false
                            }
                        }
                    }
                    .clickable { referencesOpen = !referencesOpen },
                contentAlignment = Alignment.Center
            ) {
                Text(if (referencesOpen) ">" else "<", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        if (referencesOpen) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(330.dp)
                    .clip(RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp))
                    .background(if (darkTheme) Color(0xFF111827) else Color.White)
                    .pointerInput(crossReferences) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            if (dragAmount > 18) {
                                referencesOpen = false
                            }
                        }
                    }
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Связанные места", color = Blue, fontWeight = FontWeight.ExtraBold)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(crossReferences, key = { index, item -> referenceItemKey(index, item) }) { _, reference ->
                        SmallInfoCard(
                            title = reference.referenceText,
                            body = reference.text,
                            onClick = {
                                referencesOpen = false
                                onReferenceSelected(reference)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
// Боковая выдвижная панель со связанными местами на широком экране.
fun BoxScope.ReferencesSideDrawer(
    references: List<CrossReference>,
    darkTheme: Boolean,
    onReferenceSelected: (CrossReference) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    if (references.isEmpty()) return
    Box(
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .width(30.dp)
            .height(110.dp)
            .clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
            .background(Blue)
            .pointerInput(references) {
                detectHorizontalDragGestures { _, dragAmount ->
                    if (!open && dragAmount < -18) {
                        open = true
                    }
                    if (open && dragAmount > 18) {
                        open = false
                    }
                }
            }
            .clickable { open = !open },
        contentAlignment = Alignment.Center
    ) {
        Text(if (open) ">" else "<", color = Color.White, fontWeight = FontWeight.Bold)
    }
    if (open) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(340.dp)
                .clip(RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp))
                .background(if (darkTheme) Color(0xFF111827) else Color.White)
                .pointerInput(references) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        if (dragAmount > 18) {
                            open = false
                        }
                    }
                }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Связанные места", color = Blue, fontWeight = FontWeight.ExtraBold)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(references, key = { index, item -> referenceItemKey(index, item) }) { _, reference ->
                    SmallInfoCard(
                        title = reference.referenceText,
                        body = reference.text,
                        onClick = {
                            open = false
                            onReferenceSelected(reference)
                        }
                    )
                }
            }
        }
    }
}

private fun referenceItemKey(index: Int, reference: CrossReference): String =
    "$index-${reference.targetBookId}-${reference.targetChapter}-${reference.targetStartVerse}-${reference.targetEndVerse}"

@Composable
// Диалог выбора главы. Используется из заголовка чтения.
private fun ChapterPickerDialog(
    chapters: List<Int>,
    selectedChapter: Int,
    onDismiss: () -> Unit,
    onChapterSelected: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Выбор главы") },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chapters.forEach { item ->
                    Text(
                        text = item.toString(),
                        color = if (item == selectedChapter) Color.White else Blue,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (item == selectedChapter) Blue else SoftBlue)
                            .clickable {
                                onChapterSelected(item)
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть")
            }
        }
    )
}

@Composable
// Горизонтальная строка открытых вкладок чтения.
fun ReaderTabs(
    tabs: List<ReaderTabState>,
    activeTabId: Int?,
    onSelect: (ReaderTabState) -> Unit,
    onClose: (ReaderTabState) -> Unit,
    onNewTab: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { tab ->
            val active = tab.id == activeTabId
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) Color.White.copy(alpha = 0.94f) else SoftBlue.copy(alpha = 0.74f))
                    .clickable { onSelect(tab) }
                    .padding(start = 12.dp, top = 7.dp, bottom = 7.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(tab.title, color = Color(0xFF0F2557), fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                if (tabs.size > 1) {
                    Text(
                        "x",
                        color = Color(0xFF64748B),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onClose(tab) }
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Text(
            "+",
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Blue)
                .clickable { onNewTab() }
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}

@Composable
// Левая колонка со списком книг.
fun Sidebar(
    books: List<BibleBook>,
    selectedBook: BibleBook?,
    panelColor: Color,
    textColor: Color,
    onBookSelected: (BibleBook) -> Unit
) {
    Column(
        modifier = Modifier
            .width(280.dp)
            .fillMaxHeight()
            .background(panelColor.copy(alpha = 0.76f))
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Книги", color = Blue, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(books, key = { it.id }) { book ->
                val selected = book == selectedBook
                Text(
                    text = book.title,
                    color = if (selected) Color.White else textColor,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) Blue else Color.Transparent)
                        .clickable { onBookSelected(book) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
// Заголовок текущей книги и кнопка выбора главы.
fun ReaderHeader(book: BibleBook?, chapter: Int, chapters: List<Int>, textColor: Color, onChapterSelected: (Int) -> Unit) {
    var chapterPickerOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = book?.let { "${it.title} $chapter" } ?: "Living Bible",
            color = textColor,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Button(onClick = { chapterPickerOpen = true }, shape = RoundedCornerShape(8.dp)) {
            Text("Глава $chapter")
        }
    }
    if (chapterPickerOpen) {
        ChapterPickerDialog(
            chapters = chapters,
            selectedChapter = chapter,
            onDismiss = { chapterPickerOpen = false },
            onChapterSelected = onChapterSelected
        )
    }
}
