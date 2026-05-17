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

private val SearchIcon: ImageVector = ImageVector.Builder(
    name = "Search",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply {
    path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
        moveTo(9.5f, 4f)
        curveTo(6.46f, 4f, 4f, 6.46f, 4f, 9.5f)
        curveTo(4f, 12.54f, 6.46f, 15f, 9.5f, 15f)
        curveTo(12.54f, 15f, 15f, 12.54f, 15f, 9.5f)
        curveTo(15f, 6.46f, 12.54f, 4f, 9.5f, 4f)
        close()
        moveTo(2f, 9.5f)
        curveTo(2f, 5.36f, 5.36f, 2f, 9.5f, 2f)
        curveTo(13.64f, 2f, 17f, 5.36f, 17f, 9.5f)
        curveTo(17f, 11.25f, 16.4f, 12.86f, 15.4f, 14.14f)
        lineTo(21.7f, 20.43f)
        lineTo(20.43f, 21.7f)
        lineTo(14.14f, 15.4f)
        curveTo(12.86f, 16.4f, 11.25f, 17f, 9.5f, 17f)
        curveTo(5.36f, 17f, 2f, 13.64f, 2f, 9.5f)
        close()
    }
}.build()

@Composable
// Верхняя панель: логотип, поиск, выбор перевода и кнопка настроек.
fun TopBar(
    translations: List<Translation>,
    selectedTranslation: Translation?,
    searchQuery: String,
    darkTheme: Boolean,
    compact: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSlides: () -> Unit,
    onSettings: () -> Unit,
    onTranslationSelected: (Translation) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val showSlidesButton = remember { !getPlatform().name.startsWith("Android") }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (darkTheme) Color(0xFF111827).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.88f))
            .padding(horizontal = if (compact) 10.dp else 22.dp, vertical = if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Image(
            painter = org.jetbrains.compose.resources.painterResource(Res.drawable.mai_icon),
            contentDescription = "Living Bible",
            modifier = Modifier.size(if (compact) 50.dp else 68.dp),
            contentScale = ContentScale.Fit
        )
        if (!compact) {
            Text("Living Bible", color = if (darkTheme) Color.White else Color(0xFF0F2557), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.weight(1f))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            singleLine = true,
            placeholder = { Text("Поиск") },
            textStyle = androidx.compose.ui.text.TextStyle(
                fontSize = 14.sp,
                color = if (darkTheme) Color.White else Ink
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = if (darkTheme) Color.White else Ink,
                unfocusedTextColor = if (darkTheme) Color.White else Ink,
                cursorColor = Blue,
                focusedBorderColor = Blue,
                unfocusedBorderColor = if (darkTheme) Color(0xFF6B7280) else Color(0xFF94A3B8),
                focusedPlaceholderColor = if (darkTheme) Color(0xFFCBD5E1) else Color(0xFF64748B),
                unfocusedPlaceholderColor = if (darkTheme) Color(0xFFCBD5E1) else Color(0xFF64748B)
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.width(if (compact) 118.dp else 190.dp).height(56.dp)
        )
        if (compact) {
            IconButton(onClick = onSearch, modifier = Modifier.size(46.dp)) {
                Icon(SearchIcon, contentDescription = "Поиск", tint = Blue)
            }
            if (showSlidesButton) {
                TextButton(onClick = onSlides, modifier = Modifier.height(42.dp)) {
                    Text("Слайды")
                }
            }
        } else {
            Button(onClick = onSearch, shape = RoundedCornerShape(10.dp), modifier = Modifier.height(42.dp)) {
                Icon(SearchIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Поиск")
            }
            if (showSlidesButton) {
                Button(onClick = onSlides, shape = RoundedCornerShape(10.dp), modifier = Modifier.height(42.dp)) {
                    Text("Создать слайды")
                }
            }
        }
        Box {
            TextButton(onClick = { expanded = true }) {
                Text(
                    if (compact) selectedTranslation?.code?.uppercase().orEmpty() else selectedTranslation?.displayName ?: "Перевод",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                translations.forEach { translation ->
                    DropdownMenuItem(
                        text = { Text(translation.displayName) },
                        onClick = {
                            expanded = false
                            onTranslationSelected(translation)
                        }
                    )
                }
            }
        }
        IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
            Image(
                painter = org.jetbrains.compose.resources.painterResource(Res.drawable.settings),
                contentDescription = "Настройки",
                modifier = Modifier.size(34.dp)
            )
        }
    }
}
