package com.example.livingbible

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
@Preview
fun App() {
    MaterialTheme {
        BibleReaderApp()
    }
}

fun decodeProjectorScreenIds(value: String): List<String> =
    value.lineSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .toList()

fun encodeProjectorScreenIds(ids: List<String>): String =
    ids.map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString("\n")

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BibleReaderApp() {
    val database = remember { BibleDatabase() }
    val settingsStore = remember { SettingsStore() }
    val projectorController = remember { ProjectorController() }
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(settingsStore.load()) }
    var settingsOpen by remember { mutableStateOf(false) }
    var translations by remember { mutableStateOf<List<Translation>>(emptyList()) }
    var selectedTranslation by remember { mutableStateOf<Translation?>(null) }
    var books by remember { mutableStateOf<List<BibleBook>>(emptyList()) }
    var selectedBook by remember { mutableStateOf<BibleBook?>(null) }
    var chapters by remember { mutableStateOf<List<Int>>(emptyList()) }
    var selectedChapter by remember { mutableStateOf(1) }
    var verses by remember { mutableStateOf<List<Verse>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchPerformed by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var slideShowOpen by remember { mutableStateOf(false) }
    var selectedVerse by remember { mutableStateOf<Verse?>(null) }
    var crossReferences by remember { mutableStateOf<List<CrossReference>>(emptyList()) }
    var parallelVerses by remember { mutableStateOf<List<Verse>>(emptyList()) }
    var projectorScreens by remember { mutableStateOf<List<ProjectorScreen>>(emptyList()) }
    var projectorSlideShowActive by remember { mutableStateOf(false) }
    var projectorSlides by remember { mutableStateOf<List<String>>(emptyList()) }
    var projectorSlideIndex by remember { mutableStateOf(0) }
    var readerTabs by remember { mutableStateOf<List<ReaderTabState>>(emptyList()) }
    var activeTabId by remember { mutableStateOf<Int?>(null) }
    var nextTabId by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var compactMode by remember { mutableStateOf(false) }

    // Выбираем перевод для первого открытия: сначала KJV/английский, потом любой доступный.
    fun chooseFallbackTranslation(list: List<Translation>): Translation? =
        list.firstOrNull { it.code == "kjv" }
            ?: list.firstOrNull { it.language == "en" }
            ?: list.firstOrNull()

    // Сохраняем открытые вкладки в короткую строку для SettingsStore.
    fun encodeReaderTabs(tabs: List<ReaderTabState>): String =
        tabs.joinToString(";") { tab ->
            listOf(
                tab.translation.code,
                tab.book.id.toString(),
                tab.chapter.toString(),
                (tab.selectedVerse?.number ?: 0).toString(),
                (tab.readingPositionVerse ?: tab.selectedVerse?.number ?: 0).toString()
            ).joinToString("|")
        }

    // Разбираем сохраненную строку вкладок обратно в понятные параметры.
    fun parseSavedTabs(raw: String): List<SavedTabSpec> =
        raw.split(";")
            .mapNotNull { item ->
                val parts = item.split("|")
                if (parts.size !in 4..5) return@mapNotNull null
                val bookId = parts[1].toIntOrNull() ?: return@mapNotNull null
                val chapter = parts[2].toIntOrNull() ?: return@mapNotNull null
                val selectedVerse = parts[3].toIntOrNull() ?: 0
                val readingPositionVerse = parts.getOrNull(4)?.toIntOrNull() ?: selectedVerse
                SavedTabSpec(parts[0], bookId, chapter, selectedVerse, readingPositionVerse)
            }
            .filter { it.translationCode.isNotBlank() && it.bookId > 0 && it.chapter > 0 }

    fun selectedProjectorScreenIds(): List<String> {
        val storedIds = decodeProjectorScreenIds(settings.projectorScreenIds)
            .ifEmpty { listOf(settings.projectorScreenId).filter { it.isNotBlank() } }
        val availableIds = projectorScreens.map { it.id }.toSet()
        return storedIds.filter { it in availableIds }
            .ifEmpty { projectorScreens.firstOrNull()?.id?.let(::listOf).orEmpty() }
    }

    fun primaryProjectorScreenId(): String =
        selectedProjectorScreenIds().firstOrNull()
            ?: settings.projectorScreenId.ifBlank { projectorScreens.firstOrNull()?.id.orEmpty() }

    // Восстанавливаем прошлую сессию: вкладки, активную книгу, главу и выбранный стих.
    suspend fun restoreSavedSession(availableTranslations: List<Translation>): RestoredReaderSession? =
        withContext(Dispatchers.Default) {
            val specs = parseSavedTabs(settings.sessionTabs)
            if (specs.isEmpty()) return@withContext null
            val restoredTabs = specs.mapIndexedNotNull { index, spec ->
                val translation = availableTranslations.firstOrNull { it.code == spec.translationCode } ?: return@mapIndexedNotNull null
                val tabBooks = database.books(translation)
                val book = tabBooks.firstOrNull { it.id == spec.bookId } ?: return@mapIndexedNotNull null
                val loadedVerses = database.verses(translation, book, spec.chapter)
                if (loadedVerses.isEmpty()) return@mapIndexedNotNull null
                val selected = loadedVerses.firstOrNull { it.number == spec.selectedVerse }
                    ?: loadedVerses.firstOrNull { it.number == spec.readingPositionVerse }
                    ?: loadedVerses.firstOrNull()
                val readingPosition = loadedVerses.firstOrNull { it.number == spec.readingPositionVerse }?.number
                    ?: selected?.number
                val references = selected?.let {
                    database.crossReferences(translation, book, spec.chapter, it.number, 8)
                }.orEmpty()
                ReaderTabState(
                    id = index + 1,
                    title = "${book.title} ${spec.chapter}",
                    translation = translation,
                    book = book,
                    chapter = spec.chapter,
                    verses = loadedVerses,
                    selectedVerse = selected,
                    readingPositionVerse = readingPosition,
                    crossReferences = references
                )
            }
            if (restoredTabs.isEmpty()) return@withContext null
            val active = restoredTabs.getOrNull(settings.sessionActiveIndex.coerceIn(0, restoredTabs.lastIndex))
                ?: restoredTabs.first()
            RestoredReaderSession(
                tabs = restoredTabs,
                activeTab = active,
                activeBooks = database.books(active.translation),
                activeChapters = database.chapters(active.translation, active.book)
            )
        }

    // Обновляем второй перевод для режима параллельного чтения.
    fun refreshParallelVerses(translationList: List<Translation> = translations, book: BibleBook? = selectedBook, chapter: Int = selectedChapter) {
        val parallelTranslation = translationList.firstOrNull { it.code == settings.parallelTranslationCode }
        if (!settings.parallelReadingEnabled || parallelTranslation == null || book == null) {
            parallelVerses = emptyList()
            return
        }
        scope.launch {
            parallelVerses = withContext(Dispatchers.Default) {
                database.verses(parallelTranslation, book, chapter)
            }
        }
    }

    // Запоминаем текущее место чтения во вкладке, чтобы его можно было восстановить.
    fun rememberActiveTab(
        translation: Translation,
        book: BibleBook,
        chapter: Int,
        loadedVerses: List<Verse>,
        verse: Verse?,
        references: List<CrossReference>,
        readingPositionVerse: Int? = verse?.number
    ) {
        val id = activeTabId ?: nextTabId.also {
            activeTabId = it
            nextTabId = it + 1
        }
        val tab = ReaderTabState(
            id = id,
            title = "${book.title} $chapter",
            translation = translation,
            book = book,
            chapter = chapter,
            verses = loadedVerses,
            selectedVerse = verse,
            readingPositionVerse = readingPositionVerse,
            crossReferences = references
        )
        readerTabs = if (readerTabs.any { it.id == id }) {
            readerTabs.map { existing -> if (existing.id == id) tab else existing }
        } else {
            readerTabs + tab
        }
    }

    // Заменяем данные активной вкладки после смены главы, книги или перевода.
    fun replaceActiveTab(tab: ReaderTabState) {
        readerTabs = if (readerTabs.any { it.id == tab.id }) {
            readerTabs.map { existing -> if (existing.id == tab.id) tab else existing }
        } else {
            readerTabs + tab
        }
    }

    // Переключаемся на уже открытую вкладку и подтягиваем для нее список книг/глав.
    fun activateTab(tab: ReaderTabState) {
        activeTabId = tab.id
        selectedTranslation = tab.translation
        selectedBook = tab.book
        selectedChapter = tab.chapter
        verses = tab.verses
        selectedVerse = tab.selectedVerse
        crossReferences = tab.crossReferences
        scope.launch {
            val loadedBooks = withContext(Dispatchers.Default) { database.books(tab.translation) }
            val localizedBook = loadedBooks.firstOrNull { it.id == tab.book.id } ?: tab.book
            val loadedChapters = withContext(Dispatchers.Default) { database.chapters(tab.translation, localizedBook) }
            books = loadedBooks
            selectedBook = localizedBook
            chapters = loadedChapters
            if (localizedBook != tab.book || tab.title != "${localizedBook.title} ${tab.chapter}") {
                replaceActiveTab(tab.copy(book = localizedBook, title = "${localizedBook.title} ${tab.chapter}"))
            }
            refreshParallelVerses(book = localizedBook, chapter = tab.chapter)
        }
    }

    // Запоминаем первый видимый стих, чтобы при возврате во вкладку открыть то же место.
    fun updateReadingPosition(verse: Verse) {
        val id = activeTabId ?: return
        readerTabs = readerTabs.map { tab ->
            if (tab.id == id && tab.readingPositionVerse != verse.number) {
                tab.copy(readingPositionVerse = verse.number)
            } else {
                tab
            }
        }
    }

    // Загружаем главу из базы и обновляем экран чтения.
    fun loadChapter(translation: Translation, book: BibleBook, chapter: Int, asNewTab: Boolean = false, highlightVerse: Int? = null) {
        scope.launch {
            loading = true
            error = null
            if (asNewTab) {
                activeTabId = nextTabId
                nextTabId += 1
            }
            runCatching {
                withContext(Dispatchers.Default) {
                    val loadedVerses = database.verses(translation, book, chapter)
                    val selected = highlightVerse?.let { target -> loadedVerses.firstOrNull { it.number == target } }
                        ?: loadedVerses.firstOrNull()
                    val references = selected?.let {
                        database.crossReferences(translation, book, chapter, it.number, 8)
                    }.orEmpty()
                    Triple(loadedVerses, selected, references)
                }
            }.onSuccess { (loadedVerses, selected, references) ->
                selectedTranslation = translation
                selectedBook = book
                selectedChapter = chapter
                verses = loadedVerses
                selectedVerse = selected
                crossReferences = references
                rememberActiveTab(translation, book, chapter, loadedVerses, selected, references)
                refreshParallelVerses(book = book, chapter = chapter)
                loading = false
            }.onFailure {
                error = it.message ?: "Не удалось открыть главу"
                loading = false
            }
        }
    }

    // Меняем перевод, стараясь оставить ту же книгу, главу и стих.
    fun switchActiveTranslation(translation: Translation) {
        val currentBook = selectedBook
        val currentTab = readerTabs.firstOrNull { it.id == activeTabId }
        scope.launch {
            loading = true
            error = null
            runCatching {
                withContext(Dispatchers.Default) {
                    val loadedBooks = database.books(translation)
                    val localizedBook = currentBook?.let { book -> loadedBooks.firstOrNull { it.id == book.id } }
                        ?: loadedBooks.firstOrNull()
                        ?: error("В переводе нет книг")
                    val loadedChapters = database.chapters(translation, localizedBook)
                    val targetChapter = selectedChapter.takeIf { it in loadedChapters }
                        ?: loadedChapters.firstOrNull()
                        ?: 1
                    val loadedVerses = database.verses(translation, localizedBook, targetChapter)
                    val targetVerseNumber = currentTab?.selectedVerse?.number
                        ?: currentTab?.readingPositionVerse
                        ?: selectedVerse?.number
                    val selected = targetVerseNumber?.let { target ->
                        loadedVerses.firstOrNull { it.number == target }
                    } ?: loadedVerses.firstOrNull()
                    val readingPosition = currentTab?.readingPositionVerse?.let { target ->
                        loadedVerses.firstOrNull { it.number == target }?.number
                    } ?: selected?.number
                    val references = selected?.let {
                        database.crossReferences(translation, localizedBook, targetChapter, it.number, 8)
                    }.orEmpty()
                    SwitchTranslationResult(loadedBooks, localizedBook, loadedChapters, targetChapter, loadedVerses, selected, readingPosition, references)
                }
            }.onSuccess { result ->
                selectedTranslation = translation
                books = result.books
                selectedBook = result.book
                chapters = result.chapters
                selectedChapter = result.chapter
                verses = result.verses
                selectedVerse = result.selectedVerse
                crossReferences = result.references
                val id = activeTabId ?: nextTabId.also {
                    activeTabId = it
                    nextTabId = it + 1
                }
                replaceActiveTab(
                    ReaderTabState(
                        id = id,
                        title = "${result.book.title} ${result.chapter}",
                        translation = translation,
                        book = result.book,
                        chapter = result.chapter,
                        verses = result.verses,
                        selectedVerse = result.selectedVerse,
                        readingPositionVerse = result.readingPositionVerse,
                        crossReferences = result.references
                    )
                )
                refreshParallelVerses(book = result.book, chapter = result.chapter)
                loading = false
            }.onFailure {
                error = it.message ?: "Не удалось сменить перевод"
                loading = false
            }
        }
    }

    // Загружаем книги выбранного перевода и открываем первую доступную главу.
    fun loadBooks(translation: Translation) {
        scope.launch {
            loading = true
            error = null
            runCatching {
                withContext(Dispatchers.Default) {
                    val loadedBooks = database.books(translation)
                    val book = loadedBooks.firstOrNull()
                    val loadedChapters = book?.let { database.chapters(translation, it) }.orEmpty()
                    Triple(loadedBooks, book, loadedChapters)
                }
            }.onSuccess { (loadedBooks, book, loadedChapters) ->
                books = loadedBooks
                selectedBook = book
                chapters = loadedChapters
                if (book != null) {
                    activeTabId = null
                    loadChapter(translation, book, loadedChapters.firstOrNull() ?: 1)
                } else {
                    verses = emptyList()
                    loading = false
                }
            }.onFailure {
                error = it.message ?: "Не удалось загрузить книги"
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching {
            withContext(Dispatchers.Default) { database.translations() }
        }.onSuccess {
            translations = it
            val restored = restoreSavedSession(it)
            if (restored != null) {
                readerTabs = restored.tabs
                activeTabId = restored.activeTab.id
                nextTabId = restored.tabs.maxOf { tab -> tab.id } + 1
                selectedTranslation = restored.activeTab.translation
                selectedBook = restored.activeTab.book
                selectedChapter = restored.activeTab.chapter
                books = restored.activeBooks
                chapters = restored.activeChapters
                verses = restored.activeTab.verses
                selectedVerse = restored.activeTab.selectedVerse
                crossReferences = restored.activeTab.crossReferences
                refreshParallelVerses(it, restored.activeTab.book, restored.activeTab.chapter)
                loading = false
            } else {
                val initial = chooseFallbackTranslation(it)
                selectedTranslation = initial
                initial?.let(::loadBooks) ?: run { loading = false }
            }
        }.onFailure {
            error = it.message ?: "Не удалось открыть SQLite-базу"
            loading = false
        }
    }

    LaunchedEffect(readerTabs, activeTabId) {
        val activeIndex = readerTabs.indexOfFirst { it.id == activeTabId }
        if (readerTabs.isNotEmpty() && activeIndex >= 0) {
            val updated = settings.copy(
                sessionTabs = encodeReaderTabs(readerTabs),
                sessionActiveIndex = activeIndex
            )
            settings = updated
            settingsStore.save(updated)
        }
    }

    // Выбираем стих и показываем связанные места для него.
    fun selectVerse(verse: Verse) {
        val translation = selectedTranslation ?: return
        val book = selectedBook ?: return
        selectedVerse = verse
        scope.launch {
            val references = withContext(Dispatchers.Default) {
                database.crossReferences(translation, book, selectedChapter, verse.number, 8)
            }
            crossReferences = references
            rememberActiveTab(translation, book, selectedChapter, verses, verse, references)
        }
    }

    fun showVerseOnProjector(verse: Verse) {
        selectVerse(verse)
        if (!settings.projectorEnabled) return
        projectorSlideShowActive = false
        val book = selectedBook ?: return
        projectorController.showVerseOnScreens(
            screenIds = selectedProjectorScreenIds(),
            verse = ProjectorVerse(
                reference = "${book.title} $selectedChapter:${verse.number}",
                text = verse.text,
                backgroundPath = settings.projectorBackgroundPath,
                textColor = settings.projectorTextColor,
                fontFamilyName = settings.projectorTextFontFamily,
                bold = settings.projectorTextBold,
                italic = settings.projectorTextItalic,
                underline = settings.projectorTextUnderline
            )
        )
    }

    fun showProjectorSlide(index: Int, sourceSlides: List<String> = projectorSlides) {
        if (!settings.projectorEnabled || sourceSlides.isEmpty()) return
        val safeIndex = index.coerceIn(0, sourceSlides.lastIndex)
        projectorSlideIndex = safeIndex
        projectorController.showVerseOnScreens(
            screenIds = selectedProjectorScreenIds(),
            verse = ProjectorVerse(
                reference = "",
                text = sourceSlides[safeIndex],
                backgroundPath = settings.projectorBackgroundPath,
                textColor = settings.projectorTextColor,
                fontFamilyName = settings.projectorTextFontFamily,
                bold = settings.projectorTextBold,
                italic = settings.projectorTextItalic,
                underline = settings.projectorTextUnderline
            )
        )
    }

    fun startProjectorSlideShowFromText(text: String) {
        val slides = parseProjectorSlides(text, settings.projectorAutoSplitSlides)
        if (slides.isEmpty()) return
        val updatedSettings = if (settings.projectorEnabled) settings else settings.copy(projectorEnabled = true)
        if (updatedSettings != settings) {
            settings = updatedSettings
            settingsStore.save(updatedSettings)
        }
        projectorSlideShowActive = true
        projectorSlides = slides
        showProjectorSlide(0, slides)
    }

    fun startProjectorSlideShow() {
        startProjectorSlideShowFromText(settings.projectorSlideText)
    }

    fun showAdjacentVerseOnProjector(offset: Int) {
        if (projectorSlideShowActive) {
            showProjectorSlide(projectorSlideIndex + offset)
            return
        }
        if (!settings.projectorEnabled || verses.isEmpty()) return
        val currentVerse = selectedVerse ?: verses.firstOrNull() ?: return
        val currentIndex = verses.indexOfFirst { it.number == currentVerse.number }
            .takeIf { it >= 0 }
            ?: return
        val nextVerse = verses.getOrNull(currentIndex + offset) ?: return
        showVerseOnProjector(nextVerse)
    }

    SideEffect {
        projectorController.setNavigationHandlers(
            onPrevious = { showAdjacentVerseOnProjector(-1) },
            onNext = { showAdjacentVerseOnProjector(1) }
        )
    }

    // Открываем связанную ссылку в новой вкладке, не теряя текущую главу.
    fun openReferenceInNewTab(reference: CrossReference) {
        val translation = selectedTranslation ?: return
        val targetBook = books.firstOrNull { it.id == reference.targetBookId } ?: return
        loadChapter(
            translation = translation,
            book = targetBook,
            chapter = reference.targetChapter,
            asNewTab = true,
            highlightVerse = reference.targetStartVerse
        )
    }

    fun openCurrentChapterInNewTab() {
        val translation = selectedTranslation ?: return
        val book = selectedBook ?: return
        loadChapter(
            translation = translation,
            book = book,
            chapter = selectedChapter,
            asNewTab = true,
            highlightVerse = selectedVerse?.number
        )
    }

    // Запускаем поиск по текущему переводу.
    fun runSearch() {
        val translation = selectedTranslation ?: return
        val query = searchQuery.trim()
        if (query.length < 2) {
            searchResults = emptyList()
            searchPerformed = false
            return
        }
        scope.launch {
            searchOpen = true
            searching = true
            searchPerformed = true
            searchResults = withContext(Dispatchers.Default) { database.search(translation, query) }
            searching = false
        }
    }

    val topColor = if (settings.darkTheme) DarkTop else BackgroundTop
    val bottomColor = if (settings.darkTheme) DarkBottom else BackgroundBottom
    val panelColor = if (settings.darkTheme) Color(0xFF111827) else Color(0xFFF8FBFF)
    val textColor = if (settings.darkTheme) Color(0xFFE5E7EB) else Ink

    LaunchedEffect(Unit) {
        projectorScreens = projectorController.screens()
    }

    LaunchedEffect(settings.projectorEnabled) {
        if (!settings.projectorEnabled) {
            projectorController.close()
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .safeContentPadding(),
        color = Color.Transparent
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 920.dp
            LaunchedEffect(compact) {
                compactMode = compact
            }
            Column(Modifier.fillMaxSize()) {
                TopBar(
                    translations = translations,
                    selectedTranslation = selectedTranslation,
                    searchQuery = searchQuery,
                    darkTheme = settings.darkTheme,
                    compact = compact,
                    onSearchQueryChange = { searchQuery = it },
                    onSearch = ::runSearch,
                    onSlides = { slideShowOpen = true },
                    onSettings = { settingsOpen = true },
                    onTranslationSelected = { translation ->
                        searchResults = emptyList()
                        searchOpen = false
                        searchPerformed = false
                        switchActiveTranslation(translation)
                    }
                )
                if (compact) {
                    CompactReaderLayout(
                    books = books,
                    selectedBook = selectedBook,
                    readerTabs = readerTabs,
                    activeTabId = activeTabId,
                    selectedChapter = selectedChapter,
                    chapters = chapters,
                    verses = verses,
                    parallelVerses = parallelVerses,
                    selectedVerse = selectedVerse,
                    readingPositionVerse = readerTabs.firstOrNull { it.id == activeTabId }?.readingPositionVerse,
                    crossReferences = crossReferences,
                    settings = settings,
                    textColor = textColor,
                    darkTheme = settings.darkTheme,
                    loading = loading,
                    error = error,
                    onBookSelected = { book ->
                        val translation = selectedTranslation ?: return@CompactReaderLayout
                        selectedBook = book
                        scope.launch {
                            val loadedChapters = withContext(Dispatchers.Default) { database.chapters(translation, book) }
                            chapters = loadedChapters
                            loadChapter(translation, book, loadedChapters.firstOrNull() ?: 1)
                        }
                    },
                    onTabSelected = ::activateTab,
                    onTabClosed = { tab ->
                        val remaining = readerTabs.filterNot { it.id == tab.id }
                        readerTabs = remaining
                        if (activeTabId == tab.id) {
                            remaining.lastOrNull()?.let(::activateTab)
                        }
                    },
                    onNewTab = ::openCurrentChapterInNewTab,
                    onChapterSelected = { chapter ->
                        val translation = selectedTranslation ?: return@CompactReaderLayout
                        val book = selectedBook ?: return@CompactReaderLayout
                        loadChapter(translation, book, chapter)
                    },
                    onVerseSelected = ::selectVerse,
                    onVerseDoubleClicked = ::showVerseOnProjector,
                    onReadingPositionChanged = ::updateReadingPosition,
                    onReferenceSelected = ::openReferenceInNewTab
                )
                } else {
                    Box(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxSize()) {
                            Sidebar(
                                books = books,
                                selectedBook = selectedBook,
                                panelColor = panelColor,
                                textColor = textColor,
                                onBookSelected = { book ->
                                    val translation = selectedTranslation ?: return@Sidebar
                                    selectedBook = book
                                    scope.launch {
                                        val loadedChapters = withContext(Dispatchers.Default) { database.chapters(translation, book) }
                                        chapters = loadedChapters
                                        loadChapter(translation, book, loadedChapters.firstOrNull() ?: 1)
                                    }
                                }
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .padding(20.dp)
                            ) {
                                ReaderTabs(
                                    tabs = readerTabs,
                                    activeTabId = activeTabId,
                                    onSelect = ::activateTab,
                                    onClose = { tab ->
                                        val remaining = readerTabs.filterNot { it.id == tab.id }
                                        readerTabs = remaining
                                        if (activeTabId == tab.id) {
                                            remaining.lastOrNull()?.let(::activateTab)
                                        }
                                    },
                                    onNewTab = ::openCurrentChapterInNewTab
                                )
                                Spacer(Modifier.height(10.dp))
                                ReaderHeader(
                                    book = selectedBook,
                                    chapter = selectedChapter,
                                    chapters = chapters,
                                    textColor = textColor,
                                    onChapterSelected = { chapter ->
                                        val translation = selectedTranslation ?: return@ReaderHeader
                                        val book = selectedBook ?: return@ReaderHeader
                                        loadChapter(translation, book, chapter)
                                    }
                                )
                                Spacer(Modifier.height(14.dp))
                                when {
                                    error != null -> MessageCard(error.orEmpty())
                                    loading -> MessageCard("Загрузка...")
                                    else -> VerseList(
                                        verses = verses,
                                        parallelVerses = parallelVerses,
                                        selectedVerse = selectedVerse,
                                        readingPositionVerse = readerTabs.firstOrNull { it.id == activeTabId }?.readingPositionVerse,
                                        settings = settings,
                                        darkTheme = settings.darkTheme,
                                        compact = false,
                                        onVerseSelected = ::selectVerse,
                                        onVerseDoubleClicked = ::showVerseOnProjector,
                                        onReadingPositionChanged = ::updateReadingPosition
                                    )
                                }
                            }
                            if (searchOpen) {
                                ResultsPanel(
                                    results = searchResults,
                                    searchQuery = searchQuery,
                                    searchOpen = searchOpen,
                                    searchPerformed = searchPerformed,
                                    searching = searching,
                                    references = emptyList(),
                                    panelColor = panelColor,
                                    textColor = textColor,
                                    onCloseSearch = { searchOpen = false },
                                    onResultSelected = { result ->
                                        val translation = selectedTranslation ?: return@ResultsPanel
                                        val book = books.firstOrNull { it.id == result.bookId } ?: return@ResultsPanel
                                        loadChapter(
                                            translation = translation,
                                            book = book,
                                            chapter = result.chapter,
                                            asNewTab = true,
                                            highlightVerse = result.verse
                                        )
                                        searchOpen = false
                                    },
                                    onReferenceSelected = ::openReferenceInNewTab
                                )
                            }
                        }
                        if (!searchOpen) {
                            ReferencesSideDrawer(
                                references = crossReferences,
                                darkTheme = settings.darkTheme,
                                onReferenceSelected = ::openReferenceInNewTab
                            )
                        }
                    }
                }
            }
        }
    }
    if (settingsOpen) {
        SettingsDialog(
            settings = settings,
            translations = translations,
            projectorScreens = projectorScreens,
            database = database,
            onDismiss = { settingsOpen = false },
            onSettingsChange = {
                settings = it
                settingsStore.save(it)
                refreshParallelVerses()
            },
            onChooseProjectorBackground = {
                projectorController.chooseBackgroundImage()?.let { path ->
                    val updated = settings.copy(projectorBackgroundPath = path)
                    settings = updated
                    settingsStore.save(updated)
                }
            },
            onTranslationsChanged = {
                scope.launch {
                    val freshTranslations = withContext(Dispatchers.Default) { database.translations() }
                    translations = freshTranslations
                    val stillSelected = selectedTranslation?.let { current ->
                        freshTranslations.firstOrNull { it.code == current.code }
                    }
                    val next = stillSelected ?: chooseFallbackTranslation(freshTranslations)
                    readerTabs = readerTabs.filter { tab -> freshTranslations.any { it.code == tab.translation.code } }
                    if (next != null && next.code != selectedTranslation?.code) {
                        activeTabId = null
                        loadBooks(next)
                    } else if (next == null) {
                        selectedTranslation = null
                        books = emptyList()
                        chapters = emptyList()
                        verses = emptyList()
                        parallelVerses = emptyList()
                    }
                }
            }
        )
    }
    if (slideShowOpen) {
        SlideShowDialog(
            settings = settings,
            onDismiss = { slideShowOpen = false },
            onSettingsChange = {
                settings = it
                settingsStore.save(it)
            },
            onChooseVideos = { projectorController.chooseVideoFiles() },
            onPlayVideo = { index ->
                val playlist = decodeVideoPlaylist(settings.projectorVideoPlaylist)
                val screenId = primaryProjectorScreenId()
                projectorController.playVideoPlaylist(screenId, playlist, index)
            },
            onShowSlides = { text ->
                val updated = settings.copy(projectorSlideText = text)
                settings = updated
                settingsStore.save(updated)
                startProjectorSlideShowFromText(text)
            }
        )
    }
    if (searchOpen && compactMode) {
        SearchResultsDialog(
            results = searchResults,
            searchQuery = searchQuery,
            searchPerformed = searchPerformed,
            searching = searching,
            onDismiss = { searchOpen = false },
            onResultSelected = { result ->
                val translation = selectedTranslation ?: return@SearchResultsDialog
                val book = books.firstOrNull { it.id == result.bookId } ?: return@SearchResultsDialog
                loadChapter(
                    translation = translation,
                    book = book,
                    chapter = result.chapter,
                    asNewTab = true,
                    highlightVerse = result.verse
                )
                searchOpen = false
            }
        )
    }
}
