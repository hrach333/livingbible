package com.example.livingbible

data class Translation(
    val id: Int,
    val code: String,
    val title: String,
    val language: String,
    val external: Boolean = false
) {
    val displayName: String = "$title · $language"
}

data class BibleBook(val id: Int, val number: Int, val code: String, val title: String)

data class Verse(val number: Int, val text: String)

data class SearchResult(
    val bookId: Int,
    val bookTitle: String,
    val chapter: Int,
    val verse: Int,
    val text: String
)

data class CrossReference(
    val targetBookId: Int,
    val targetBookTitle: String,
    val targetBookShortTitle: String?,
    val targetChapter: Int,
    val targetStartVerse: Int,
    val targetEndVerse: Int?,
    val text: String
) {
    val referenceText: String
        get() {
            val title = targetBookShortTitle?.takeIf { it.isNotBlank() } ?: targetBookTitle
            val end = targetEndVerse?.let { "-$it" }.orEmpty()
            return "$title $targetChapter:$targetStartVerse$end"
        }
}

data class RemoteTranslation(
    val code: String,
    val title: String,
    val language: String,
    val url: String,
    val sizeBytes: Long
) {
    val displayName: String = "$title · $language"
}

data class ReaderSettings(
    val darkTheme: Boolean = false,
    val fontFamilyName: String = "Serif",
    val fontSize: Float = 18f,
    val parallelReadingEnabled: Boolean = false,
    val parallelTranslationCode: String = "",
    val projectorEnabled: Boolean = false,
    val projectorScreenId: String = "",
    val projectorScreenIds: String = "",
    val projectorBackgroundPath: String = "",
    val projectorTextColor: String = "#FFFFFF",
    val projectorSlideText: String = "",
    val projectorSlideShows: String = "",
    val projectorAutoSplitSlides: Boolean = false,
    val projectorTextBold: Boolean = false,
    val projectorTextItalic: Boolean = false,
    val projectorTextUnderline: Boolean = false,
    val projectorTextFontFamily: String = "Serif",
    val projectorVideoPlaylist: String = "",
    val sessionTabs: String = "",
    val sessionActiveIndex: Int = 0
)

data class ProjectorScreen(
    val id: String,
    val name: String
)

data class ProjectorVerse(
    val reference: String,
    val text: String,
    val backgroundPath: String = "",
    val textColor: String = "#FFFFFF",
    val fontFamilyName: String = "Serif",
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false
)

expect class BibleDatabase() {
    fun translations(): List<Translation>
    fun remoteTranslations(): List<RemoteTranslation>
    fun translationInstalled(code: String): Boolean
    fun downloadTranslation(translation: RemoteTranslation, onProgress: (downloaded: Long, total: Long) -> Unit)
    fun deleteTranslation(translation: RemoteTranslation)
    fun books(translation: Translation): List<BibleBook>
    fun chapters(translation: Translation, book: BibleBook): List<Int>
    fun verses(translation: Translation, book: BibleBook, chapter: Int): List<Verse>
    fun search(translation: Translation, phrase: String): List<SearchResult>
    fun crossReferences(
        translation: Translation,
        book: BibleBook,
        chapter: Int,
        verse: Int,
        limit: Int
    ): List<CrossReference>
}

expect class SettingsStore() {
    fun load(): ReaderSettings
    fun save(settings: ReaderSettings)
}

expect class ProjectorController() {
    fun screens(): List<ProjectorScreen>
    fun chooseBackgroundImage(): String?
    fun chooseVideoFiles(): List<String>
    fun setNavigationHandlers(onPrevious: () -> Unit, onNext: () -> Unit)
    fun showVerse(screenId: String, verse: ProjectorVerse)
    fun showVerseOnScreens(screenIds: List<String>, verse: ProjectorVerse)
    fun playVideoPlaylist(screenId: String, videos: List<String>, startIndex: Int)
    fun close()
}
