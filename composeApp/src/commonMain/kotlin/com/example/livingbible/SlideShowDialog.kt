package com.example.livingbible

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun SlideShowDialog(
    settings: ReaderSettings,
    onDismiss: () -> Unit,
    onSettingsChange: (ReaderSettings) -> Unit,
    onChooseVideos: () -> List<String>,
    onPlayVideo: (Int) -> Unit,
    onShowSlides: (String) -> Unit
) {
    val savedSlideShows = decodeProjectorSlideShows(settings.projectorSlideShows)
    val videoPlaylist = decodeVideoPlaylist(settings.projectorVideoPlaylist)
    var selectedTitle by remember { mutableStateOf("") }
    var slides by remember { mutableStateOf(listOf(TextFieldValue(""))) }
    var slideSelections by remember { mutableStateOf(listOf(TextRange.Zero)) }
    var fontMenuOpen by remember { mutableStateOf(false) }
    var activeSlideIndex by remember { mutableStateOf(0) }
    var editorHeight by remember { mutableStateOf(320.dp) }

    fun loadSlideShow(item: SavedProjectorSlideShow) {
        selectedTitle = item.title
        slides = parseProjectorSlides(item.text, settings.projectorAutoSplitSlides)
            .ifEmpty { listOf("") }
            .map { TextFieldValue(it) }
        slideSelections = slides.map { TextRange.Zero }
        activeSlideIndex = 0
    }

    fun currentText(): String = joinProjectorSlides(slides.map { it.text })

    fun applyMarker(marker: String) {
        val index = activeSlideIndex.coerceIn(0, slides.lastIndex)
        val field = slides.getOrNull(index) ?: return
        val rememberedSelection = slideSelections.getOrNull(index) ?: TextRange.Zero
        val selection = if (field.selection.collapsed && !rememberedSelection.collapsed) rememberedSelection else field.selection
        val safeStart = minOf(selection.start, selection.end).coerceIn(0, field.text.length)
        val safeEnd = maxOf(selection.start, selection.end).coerceIn(0, field.text.length)
        val text = field.text
        val updatedText = if (safeStart == safeEnd) {
            text.substring(0, safeStart) + marker + marker + text.substring(safeEnd)
        } else {
            text.substring(0, safeStart) + marker + text.substring(safeStart, safeEnd) + marker + text.substring(safeEnd)
        }
        val cursor = if (safeStart == safeEnd) safeStart + marker.length else safeEnd + marker.length * 2
        slides = slides.mapIndexed { itemIndex, item ->
            if (itemIndex == index) TextFieldValue(updatedText, selection = TextRange(cursor)) else item
        }
        slideSelections = slideSelections.mapIndexed { itemIndex, item ->
            if (itemIndex == index) TextRange(cursor) else item
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.92f),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Создать слайды", fontSize = 32.sp, color = Ink)
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    modifier = Modifier.width(250.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Сохраненные тексты", color = Blue, fontWeight = FontWeight.ExtraBold)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                        itemsIndexed(savedSlideShows, key = { _, item -> item.title }) { index, item ->
                            val selected = item.title == selectedTitle
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) SoftBlue else Color.White.copy(alpha = 0.82f))
                                    .clickable { loadSlideShow(item) }
                                    .padding(10.dp)
                            ) {
                                Text(item.title, color = Ink, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${countProjectorSlides(item.text, settings.projectorAutoSplitSlides)} слайдов", color = Color(0xFF64748B), fontSize = 12.sp)
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            selectedTitle = ""
                            slides = listOf(TextFieldValue(""))
                            slideSelections = listOf(TextRange.Zero)
                            activeSlideIndex = 0
                        },
                        modifier = Modifier.height(40.dp)
                    ) {
                        Text("Новый текст")
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = selectedTitle,
                        onValueChange = { selectedTitle = it },
                        placeholder = { Text("Название: песня, Символ веры...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Авторазделение", color = Color(0xFF64748B), fontSize = 13.sp)
                            Switch(
                                checked = settings.projectorAutoSplitSlides,
                                onCheckedChange = { onSettingsChange(settings.copy(projectorAutoSplitSlides = it)) }
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StyleButton("B", fontWeight = FontWeight.Bold) { applyMarker("**") }
                            StyleButton("I", fontStyle = FontStyle.Italic) { applyMarker("//") }
                            StyleButton("U", textDecoration = TextDecoration.Underline) { applyMarker("__") }
                            Box {
                                Button(
                                    onClick = { fontMenuOpen = true },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Text(settings.projectorTextFontFamily)
                                }
                                DropdownMenu(expanded = fontMenuOpen, onDismissRequest = { fontMenuOpen = false }) {
                                    ProjectorEditorFonts.forEach { font ->
                                        DropdownMenuItem(
                                            text = { Text(font) },
                                            onClick = {
                                                fontMenuOpen = false
                                                onSettingsChange(settings.copy(projectorTextFontFamily = font))
                                            }
                                        )
                                    }
                                }
                            }
                            Text(
                                "Высота поля",
                                color = Color(0xFF64748B),
                                fontSize = 13.sp,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            Button(
                                onClick = { editorHeight = (editorHeight - 60.dp).coerceAtLeast(220.dp) },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("-")
                            }
                            Button(
                                onClick = { editorHeight = (editorHeight + 60.dp).coerceAtMost(620.dp) },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("+")
                            }
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                        itemsIndexed(slides) { index, slide ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Spacer(Modifier.weight(1f))
                                    TextButton(
                                        onClick = {
                                            slides = slides.filterIndexed { itemIndex, _ -> itemIndex != index }.ifEmpty { listOf(TextFieldValue("")) }
                                            slideSelections = slideSelections.filterIndexed { itemIndex, _ -> itemIndex != index }.ifEmpty { listOf(TextRange.Zero) }
                                            activeSlideIndex = activeSlideIndex.coerceAtMost(slides.lastIndex)
                                        },
                                        enabled = slides.size > 1
                                    ) {
                                        Text("Удалить")
                                    }
                                }
                                OutlinedTextField(
                                    value = slide,
                                    onValueChange = { value ->
                                        activeSlideIndex = index
                                        slides = slides.mapIndexed { itemIndex, item -> if (itemIndex == index) value else item }
                                        val previousSelection = slideSelections.getOrNull(index) ?: TextRange.Zero
                                        val selectionToRemember = if (value.selection.collapsed) previousSelection else value.selection
                                        slideSelections = slideSelections.mapIndexed { itemIndex, item ->
                                            if (itemIndex == index) selectionToRemember else item
                                        }
                                    },
                                    minLines = 7,
                                    maxLines = 14,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(editorHeight)
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                activeSlideIndex = index
                                            }
                                        }
                                )
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                slides = slides + TextFieldValue("")
                                slideSelections = slideSelections + TextRange.Zero
                                activeSlideIndex = slides.size
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text("+ Новый слайд")
                        }
                        Button(
                            onClick = {
                                val title = selectedTitle.trim()
                                val text = currentText()
                                if (title.isNotBlank() && text.isNotBlank()) {
                                    val updated = upsertProjectorSlideShow(savedSlideShows, title, text)
                                    onSettingsChange(settings.copy(projectorSlideShows = encodeProjectorSlideShows(updated), projectorSlideText = text))
                                }
                            },
                            enabled = selectedTitle.isNotBlank() && currentText().isNotBlank(),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text("Сохранить")
                        }
                        Button(
                            onClick = {
                                val text = currentText()
                                if (text.isNotBlank()) {
                                    onSettingsChange(settings.copy(projectorSlideText = text))
                                    onShowSlides(text)
                                }
                            },
                            enabled = currentText().isNotBlank(),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text("Показать")
                        }
                        TextButton(
                            onClick = {
                                val title = selectedTitle.trim()
                                val updated = savedSlideShows.filterNot { it.title == title }
                                selectedTitle = ""
                                slides = listOf(TextFieldValue(""))
                                slideSelections = listOf(TextRange.Zero)
                                activeSlideIndex = 0
                                onSettingsChange(settings.copy(projectorSlideShows = encodeProjectorSlideShows(updated)))
                            },
                            enabled = savedSlideShows.any { it.title == selectedTitle.trim() },
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text("Удалить текст")
                        }
                    }
                }
                Column(
                    modifier = Modifier.width(360.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ProjectorSlidePreview(
                        settings = settings,
                        text = slides.getOrNull(activeSlideIndex)?.text.orEmpty(),
                        slideNumber = activeSlideIndex + 1,
                        modifier = Modifier.fillMaxWidth().height(260.dp)
                    )
                    VideoPlaylistPanel(
                        videos = videoPlaylist,
                        onAddVideos = {
                            val chosen = onChooseVideos()
                            if (chosen.isNotEmpty()) {
                                onSettingsChange(settings.copy(projectorVideoPlaylist = encodeVideoPlaylist(videoPlaylist + chosen)))
                            }
                        },
                        onRemoveVideo = { path ->
                            onSettingsChange(settings.copy(projectorVideoPlaylist = encodeVideoPlaylist(videoPlaylist.filterNot { it == path })))
                        },
                        onPlayVideo = onPlayVideo,
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                }
            }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("Закрыть")
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoPlaylistPanel(
    videos: List<String>,
    onAddVideos: () -> Unit,
    onRemoveVideo: (String) -> Unit,
    onPlayVideo: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Видео-плейлист", color = Blue, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Button(onClick = onAddVideos, shape = RoundedCornerShape(8.dp), modifier = Modifier.height(36.dp)) {
                Text("+")
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            itemsIndexed(videos, key = { _, item -> item }) { index, path ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.82f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("${index + 1}. ${videoFileName(path)}", color = Ink, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(path, color = Color(0xFF64748B), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onPlayVideo(index) }, shape = RoundedCornerShape(8.dp), modifier = Modifier.height(32.dp)) {
                            Text("Пуск")
                        }
                        TextButton(onClick = { onRemoveVideo(path) }, modifier = Modifier.height(32.dp)) {
                            Text("Удалить")
                        }
                    }
                }
            }
        }
    }
}

private val ProjectorEditorFonts = listOf(
    "Serif",
    "SansSerif",
    "Ubuntu",
    "Literata",
    "Noto Serif",
    "PT Serif"
)

@Composable
private fun StyleButton(
    label: String,
    fontWeight: FontWeight? = null,
    fontStyle: FontStyle? = null,
    textDecoration: TextDecoration? = null,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(width = 64.dp, height = 40.dp)
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            },
        shape = RoundedCornerShape(8.dp),
        color = Color.White.copy(alpha = 0.72f),
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, Color(0xFFCBD5E1))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                fontWeight = fontWeight,
                fontStyle = fontStyle,
                textDecoration = textDecoration,
                fontSize = 18.sp
            )
        }
    }
}

@Composable
private fun ProjectorSlidePreview(
    settings: ReaderSettings,
    text: String,
    slideNumber: Int,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Предпросмотр", color = Color(0xFF64748B), fontSize = 13.sp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black)
                .padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = previewAnnotatedText(text),
                color = parsePreviewColor(settings.projectorTextColor),
                fontSize = 24.sp,
                lineHeight = 32.sp,
                fontFamily = previewFontFamily(settings.projectorTextFontFamily),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun previewFontFamily(name: String): FontFamily =
    when (name) {
        "SansSerif" -> FontFamily.SansSerif
        "Serif", "Noto Serif", "PT Serif", "Literata" -> FontFamily.Serif
        else -> FontFamily.Default
    }

private fun parsePreviewColor(hex: String): Color =
    runCatching {
        val clean = hex.removePrefix("#")
        val rgb = clean.toLong(16)
        Color(0xFF000000 or rgb)
    }.getOrDefault(Color.White)

private fun previewAnnotatedText(text: String): AnnotatedString =
    buildAnnotatedString {
        var bold = false
        var italic = false
        var underline = false
        var index = 0
        while (index < text.length) {
            when {
                text.startsWith("**", index) -> {
                    bold = !bold
                    index += 2
                }
                text.startsWith("//", index) -> {
                    italic = !italic
                    index += 2
                }
                text.startsWith("__", index) -> {
                    underline = !underline
                    index += 2
                }
                else -> {
                    val style = SpanStyle(
                        fontWeight = if (bold) FontWeight.Bold else null,
                        fontStyle = if (italic) FontStyle.Italic else null,
                        textDecoration = if (underline) TextDecoration.Underline else null
                    )
                    withStyle(style) {
                        append(text[index])
                    }
                    index += 1
                }
            }
        }
    }
