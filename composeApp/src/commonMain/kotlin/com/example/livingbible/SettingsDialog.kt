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
// Окно настроек: тема, шрифт, размер текста, параллельное чтение и управление переводами.
fun SettingsDialog(
    settings: ReaderSettings,
    translations: List<Translation>,
    projectorScreens: List<ProjectorScreen>,
    database: BibleDatabase,
    onDismiss: () -> Unit,
    onSettingsChange: (ReaderSettings) -> Unit,
    onChooseProjectorBackground: () -> Unit,
    onTranslationsChanged: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var catalog by remember { mutableStateOf<List<RemoteTranslation>>(emptyList()) }
    var selectedRemote by remember { mutableStateOf<RemoteTranslation?>(null) }
    var status by remember { mutableStateOf("Каталог переводов не загружен") }
    var busy by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("") }

    fun loadCatalog() {
        scope.launch {
            busy = true
            status = "Загрузка каталога..."
            progressText = ""
            runCatching {
                withContext(Dispatchers.Default) { database.remoteTranslations() }
            }.onSuccess {
                catalog = it
                status = "Найдено переводов: ${it.size}"
                busy = false
            }.onFailure {
                status = it.message ?: "Не удалось загрузить каталог"
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadCatalog()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Настройки") },
        text = {
            Column(
                modifier = Modifier.width(560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                SettingBlock("Тема") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(if (settings.darkTheme) "Темная" else "Светлая")
                        Switch(
                            checked = settings.darkTheme,
                            onCheckedChange = { onSettingsChange(settings.copy(darkTheme = it)) }
                        )
                    }
                }
                SettingBlock("Шрифт для чтения") {
                    var fontMenuOpen by remember { mutableStateOf(false) }
                    Box {
                        Button(onClick = { fontMenuOpen = true }, shape = RoundedCornerShape(8.dp)) {
                            Text(settings.fontFamilyName)
                        }
                        DropdownMenu(expanded = fontMenuOpen, onDismissRequest = { fontMenuOpen = false }) {
                            ReadingFonts.forEach { font ->
                                DropdownMenuItem(
                                    text = { Text(font) },
                                    onClick = {
                                        fontMenuOpen = false
                                        onSettingsChange(settings.copy(fontFamilyName = font))
                                    }
                                )
                            }
                        }
                    }
                }
                SettingBlock("Размер текста") {
                    val textSize = settings.fontSize.coerceIn(MinReaderTextPt, MaxReaderTextPt)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Slider(
                            value = textSize,
                            onValueChange = { onSettingsChange(settings.copy(fontSize = it)) },
                            valueRange = MinReaderTextPt..MaxReaderTextPt,
                            steps = 12,
                            modifier = Modifier.weight(1f)
                        )
                        Text("${textSize.roundToInt()} pt", fontWeight = FontWeight.Bold)
                    }
                }
                SettingBlock("Параллельное чтение") {
                    var translationMenuOpen by remember { mutableStateOf(false) }
                    val selectedParallel = translations.firstOrNull { it.code == settings.parallelTranslationCode }
                        ?: translations.firstOrNull()
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Показывать два перевода рядом")
                            Switch(
                                checked = settings.parallelReadingEnabled,
                                onCheckedChange = { enabled ->
                                    onSettingsChange(
                                        settings.copy(
                                            parallelReadingEnabled = enabled,
                                            parallelTranslationCode = selectedParallel?.code.orEmpty()
                                        )
                                    )
                                }
                            )
                        }
                        Box {
                            Button(
                                onClick = { translationMenuOpen = true },
                                enabled = translations.isNotEmpty(),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(selectedParallel?.displayName ?: "Выберите перевод")
                            }
                            DropdownMenu(expanded = translationMenuOpen, onDismissRequest = { translationMenuOpen = false }) {
                                translations.forEach { translation ->
                                    DropdownMenuItem(
                                        text = { Text(translation.displayName) },
                                        onClick = {
                                            translationMenuOpen = false
                                            onSettingsChange(settings.copy(parallelTranslationCode = translation.code))
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                SettingBlock("Показ стихов на проекторе") {
                    val selectedScreenIds = decodeProjectorScreenIds(settings.projectorScreenIds)
                        .ifEmpty { listOf(settings.projectorScreenId).filter { it.isNotBlank() } }
                    val selectedScreen = selectedScreenIds.firstNotNullOfOrNull { screenId ->
                        projectorScreens.firstOrNull { it.id == screenId }
                    }
                        ?: projectorScreens.firstOrNull()
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Открывать стих по двойному клику")
                            Switch(
                                checked = settings.projectorEnabled,
                                onCheckedChange = { enabled ->
                                    onSettingsChange(
                                        settings.copy(
                                            projectorEnabled = enabled,
                                            projectorScreenId = selectedScreen?.id.orEmpty(),
                                            projectorScreenIds = encodeProjectorScreenIds(selectedScreenIds.ifEmpty {
                                                listOf(selectedScreen?.id.orEmpty())
                                            })
                                        )
                                    )
                                }
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Экраны для стихов и слайдов", color = Color(0xFF64748B), fontSize = 13.sp)
                            if (projectorScreens.isEmpty()) {
                                Text("Экран не найден", color = Color(0xFF64748B), fontSize = 13.sp)
                            }
                            projectorScreens.forEach { screen ->
                                val checked = screen.id in selectedScreenIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (checked) SoftBlue else Color.White.copy(alpha = 0.72f))
                                        .clickable {
                                            val updatedIds = if (checked) {
                                                selectedScreenIds.filterNot { it == screen.id }
                                            } else {
                                                selectedScreenIds + screen.id
                                            }.ifEmpty { listOf(screen.id) }
                                            onSettingsChange(
                                                settings.copy(
                                                    projectorScreenId = updatedIds.first(),
                                                    projectorScreenIds = encodeProjectorScreenIds(updatedIds)
                                                )
                                            )
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            val updatedIds = if (isChecked) {
                                                selectedScreenIds + screen.id
                                            } else {
                                                selectedScreenIds.filterNot { it == screen.id }
                                            }.ifEmpty { listOf(screen.id) }
                                            onSettingsChange(
                                                settings.copy(
                                                    projectorScreenId = updatedIds.first(),
                                                    projectorScreenIds = encodeProjectorScreenIds(updatedIds)
                                                )
                                            )
                                        }
                                    )
                                    Text(screen.name, color = Ink, fontSize = 13.sp)
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onChooseProjectorBackground,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("Выбрать фон")
                            }
                            TextButton(
                                onClick = { onSettingsChange(settings.copy(projectorBackgroundPath = "")) },
                                enabled = settings.projectorBackgroundPath.isNotBlank(),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("Убрать фон")
                            }
                        }
                        val backgroundName = settings.projectorBackgroundPath
                            .substringAfterLast("/")
                            .substringAfterLast("\\")
                        Text(
                            if (backgroundName.isBlank()) "Фон: черный экран" else "Фон: $backgroundName",
                            color = Color(0xFF64748B),
                            fontSize = 13.sp
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Цвет текста", color = Color(0xFF64748B), fontSize = 13.sp)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProjectorTextColors.forEach { option ->
                                    val selected = settings.projectorTextColor.equals(option.hex, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(option.color)
                                            .border(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) Blue else Color(0xFFCBD5E1),
                                                shape = CircleShape
                                            )
                                            .clickable { onSettingsChange(settings.copy(projectorTextColor = option.hex)) }
                                    )
                                }
                            }
                        }
                    }
                }
                SettingBlock("Переводы") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = ::loadCatalog,
                                enabled = !busy,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("Обновить")
                            }
                            Button(
                                onClick = {
                                    val selected = selectedRemote ?: return@Button
                                    scope.launch {
                                        busy = true
                                        status = "Скачивание..."
                                        progressText = ""
                                        runCatching {
                                            withContext(Dispatchers.Default) {
                                                database.downloadTranslation(selected) { downloaded, total ->
                                                    progressText = if (total > 0) {
                                                        "${formatBytes(downloaded)} / ${formatBytes(total)}"
                                                    } else {
                                                        formatBytes(downloaded)
                                                    }
                                                }
                                            }
                                        }.onSuccess {
                                            status = "Скачано: ${selected.title}"
                                            busy = false
                                            onTranslationsChanged()
                                        }.onFailure {
                                            status = it.message ?: "Не удалось скачать перевод"
                                            busy = false
                                        }
                                    }
                                },
                                enabled = selectedRemote != null && !busy && !database.translationInstalled(selectedRemote!!.code),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("Скачать")
                            }
                            TextButton(
                                onClick = {
                                    val selected = selectedRemote ?: return@TextButton
                                    scope.launch {
                                        withContext(Dispatchers.Default) { database.deleteTranslation(selected) }
                                        status = "Удалено: ${selected.title}"
                                        if (settings.parallelTranslationCode == selected.code) {
                                            onSettingsChange(settings.copy(parallelReadingEnabled = false, parallelTranslationCode = ""))
                                        }
                                        onTranslationsChanged()
                                    }
                                },
                                enabled = selectedRemote != null && !busy && canDeleteTranslation(selectedRemote!!, translations, database),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("Удалить")
                            }
                        }
                        Text(status, color = Color(0xFF64748B), fontSize = 13.sp)
                        if (progressText.isNotBlank()) {
                            Text(progressText, color = Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        LazyColumn(
                            modifier = Modifier.height(220.dp).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(catalog, key = { it.code }) { translation ->
                                val selected = selectedRemote == translation
                                val installed = database.translationInstalled(translation.code)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) SoftBlue else Color.White.copy(alpha = 0.82f))
                                        .clickable { selectedRemote = translation }
                                        .padding(10.dp)
                                ) {
                                    Text(translation.displayName, color = Ink, fontWeight = FontWeight.Bold)
                                    val state = if (installed) {
                                        if (canDeleteTranslation(translation, translations, database)) "установлен" else "обязательный"
                                    } else {
                                        "можно скачать"
                                    }
                                    Text(state, color = Color(0xFF64748B), fontSize = 12.sp)
                                }
                            }
                        }
                    }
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
// Единый блок настроек с заголовком, чтобы диалог не превращался в кашу.
private fun SettingBlock(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Blue, fontWeight = FontWeight.ExtraBold)
        content()
    }
}

private data class ProjectorTextColorOption(val hex: String, val color: Color)

private val ProjectorTextColors = listOf(
    ProjectorTextColorOption("#FFFFFF", Color.White),
    ProjectorTextColorOption("#FDE68A", Color(0xFFFDE68A)),
    ProjectorTextColorOption("#FCA5A5", Color(0xFFFCA5A5)),
    ProjectorTextColorOption("#A7F3D0", Color(0xFFA7F3D0)),
    ProjectorTextColorOption("#BFDBFE", Color(0xFFBFDBFE)),
    ProjectorTextColorOption("#E9D5FF", Color(0xFFE9D5FF)),
    ProjectorTextColorOption("#111827", Color(0xFF111827)),
    ProjectorTextColorOption("#000000", Color.Black)
)

// Не даем удалить последний английский перевод: он нужен как надежный базовый вариант.
private fun canDeleteTranslation(
    translation: RemoteTranslation,
    installedTranslations: List<Translation>,
    database: BibleDatabase
): Boolean {
    if (!database.translationInstalled(translation.code)) return false
    if (translation.code == "kjv" || translation.language == "en") return false
    return installedTranslations.any { it.code == "kjv" || it.language == "en" }
            && installedTranslations.count { it.code != translation.code } >= 1
}

// Показываем размер загрузки в человекочитаемом виде.
private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "${kb.roundToInt()} KB"
    val mb = kb / 1024.0
    return "${(mb * 10).roundToInt() / 10.0} MB"
}
