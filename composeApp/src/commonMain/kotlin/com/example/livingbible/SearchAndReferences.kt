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
// Правая панель поиска на широком экране.
fun ResultsPanel(
    results: List<SearchResult>,
    searchQuery: String,
    searchOpen: Boolean,
    searchPerformed: Boolean,
    searching: Boolean,
    references: List<CrossReference>,
    panelColor: Color,
    textColor: Color,
    onCloseSearch: () -> Unit,
    onResultSelected: (SearchResult) -> Unit,
    onReferenceSelected: (CrossReference) -> Unit
) {
    Column(
        modifier = Modifier
            .width(330.dp)
            .fillMaxHeight()
            .background(panelColor.copy(alpha = 0.76f))
            .padding(18.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (searchOpen) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Поиск", color = Blue, fontWeight = FontWeight.ExtraBold)
                TextButton(onClick = onCloseSearch) {
                    Text("Ссылки")
                }
            }
            SearchResultsContent(
                results = results,
                searchQuery = searchQuery,
                searchPerformed = searchPerformed,
                searching = searching,
                textColor = textColor,
                onResultSelected = onResultSelected
            )
        } else {
            Text("Связанные места", color = Blue, fontWeight = FontWeight.ExtraBold)
            if (references.isEmpty()) {
                Text("Выберите стих, чтобы увидеть ссылки.", color = textColor.copy(alpha = 0.68f), fontSize = 13.sp)
            } else {
                references.forEach { reference ->
                    SmallInfoCard(
                        title = reference.referenceText,
                        body = reference.text,
                        onClick = { onReferenceSelected(reference) }
                    )
                }
            }
        }
    }
}

@Composable
// Диалог результатов поиска для компактного режима.
fun SearchResultsDialog(
    results: List<SearchResult>,
    searchQuery: String,
    searchPerformed: Boolean,
    searching: Boolean,
    onDismiss: () -> Unit,
    onResultSelected: (SearchResult) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Поиск") },
        text = {
            LazyColumn(
                modifier = Modifier.height(420.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    SearchResultsContent(
                        results = results,
                        searchQuery = searchQuery,
                        searchPerformed = searchPerformed,
                        searching = searching,
                        textColor = Ink,
                        onResultSelected = onResultSelected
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
// Общая отрисовка списка результатов поиска.
private fun SearchResultsContent(
    results: List<SearchResult>,
    searchQuery: String,
    searchPerformed: Boolean,
    searching: Boolean,
    textColor: Color,
    onResultSelected: (SearchResult) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            searching -> Text("Идет поиск...", color = textColor.copy(alpha = 0.68f), fontSize = 13.sp)
            !searchPerformed -> Text("Введите слово или фразу.", color = textColor.copy(alpha = 0.68f), fontSize = 13.sp)
            results.isEmpty() -> Text("Ничего не найдено: ${searchQuery.trim()}", color = textColor.copy(alpha = 0.68f), fontSize = 13.sp)
            else -> results.forEach { result ->
                SmallInfoCard(
                    title = "${result.bookTitle} ${result.chapter}:${result.verse}",
                    body = result.text,
                    onClick = { onResultSelected(result) }
                )
            }
        }
    }
}

@Composable
// Отдельный диалог связанных мест. Сейчас основная логика использует боковые панели, но компонент полезен.
fun ReferencesDialog(
    references: List<CrossReference>,
    onDismiss: () -> Unit,
    onReferenceSelected: (CrossReference) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Связанные места") },
        text = {
            LazyColumn(
                modifier = Modifier.height(360.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(references, key = { "${it.targetBookId}-${it.targetChapter}-${it.targetStartVerse}-${it.targetEndVerse}" }) { reference ->
                    SmallInfoCard(
                        title = reference.referenceText,
                        body = reference.text,
                        onClick = { onReferenceSelected(reference) }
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
// Маленькая карточка для результата поиска или связанного места.
fun SmallInfoCard(title: String, body: String, onClick: (() -> Unit)? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.86f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(title, color = Color(0xFF0F2557), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(body, color = Color(0xFF334155), maxLines = 4, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
    }
}
