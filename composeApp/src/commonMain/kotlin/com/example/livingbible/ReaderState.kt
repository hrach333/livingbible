package com.example.livingbible

// Одна открытая вкладка чтения: где мы были, какие стихи загружены и какой стих выбран.
data class ReaderTabState(
    val id: Int,
    val title: String,
    val translation: Translation,
    val book: BibleBook,
    val chapter: Int,
    val verses: List<Verse>,
    val selectedVerse: Verse?,
    val readingPositionVerse: Int?,
    val crossReferences: List<CrossReference>
)

// Короткое описание вкладки, сохраненное в настройках между запусками.
data class SavedTabSpec(
    val translationCode: String,
    val bookId: Int,
    val chapter: Int,
    val selectedVerse: Int,
    val readingPositionVerse: Int
)

// Полностью восстановленная сессия после запуска приложения.
data class RestoredReaderSession(
    val tabs: List<ReaderTabState>,
    val activeTab: ReaderTabState,
    val activeBooks: List<BibleBook>,
    val activeChapters: List<Int>
)

// Результат смены перевода, чтобы одним объектом вернуть все обновленные данные на экран.
data class SwitchTranslationResult(
    val books: List<BibleBook>,
    val book: BibleBook,
    val chapters: List<Int>,
    val chapter: Int,
    val verses: List<Verse>,
    val selectedVerse: Verse?,
    val readingPositionVerse: Int?,
    val references: List<CrossReference>
)
