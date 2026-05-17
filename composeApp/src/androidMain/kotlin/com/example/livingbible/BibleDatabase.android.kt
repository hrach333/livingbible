package com.example.livingbible

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.net.URI
import java.net.URL

private const val RemoteCatalogUrl = "https://bible.hrach.ru/translations.json"

object LivingBibleContext {
    lateinit var appContext: Context

    fun isReady(): Boolean = ::appContext.isInitialized
}

actual class BibleDatabase actual constructor() {
    private val context: Context
        get() = LivingBibleContext.appContext
    private val appDir: File
        get() = File(context.filesDir, "living-bible")
    private val databaseFile: File
        get() = File(appDir, "bible.db")
    private val translationsDir: File
        get() = File(appDir, "translations")

    init {
        prepare()
    }

    actual fun translations(): List<Translation> {
        val result = mutableListOf<Translation>()
        readable().use { db ->
            db.rawQuery("select id, code, title, language from translations order by language, title", emptyArray()).useRows {
                while (it.moveToNext()) {
                    val id = it.int("id")
                    val code = it.string("code")
                    if (hasInternalVerses(db, id)) {
                        result += Translation(id, code, it.string("title"), it.string("language"))
                    } else {
                        externalTranslation(code)?.let(result::add)
                    }
                }
            }
        }
        externalTranslations().forEach { external ->
            if (result.none { it.code == external.code }) result += external
        }
        return result
    }

    actual fun remoteTranslations(): List<RemoteTranslation> {
        val json = URL(RemoteCatalogUrl).readText()
        return parseRemoteTranslations(json)
    }

    actual fun translationInstalled(code: String): Boolean = externalTranslation(code) != null

    actual fun downloadTranslation(translation: RemoteTranslation, onProgress: (downloaded: Long, total: Long) -> Unit) {
        translationsDir.mkdirs()
        val connection = URL(translation.url).openConnection()
        val total = connection.contentLengthLong.takeIf { it > 0 } ?: translation.sizeBytes
        val temp = File.createTempFile(translation.code, ".download", translationsDir)
        var downloaded = 0L
        connection.getInputStream().use { input ->
            temp.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    downloaded += read
                    onProgress(downloaded, total)
                }
            }
        }
        validateTranslationDatabase(temp, translation.code)
        temp.copyTo(File(translationsDir, "${translation.code}.db"), overwrite = true)
        temp.delete()
        onProgress(downloaded, total)
    }

    actual fun deleteTranslation(translation: RemoteTranslation) {
        if (translation.code == "kjv" || translation.language == "en") return
        File(translationsDir, "${translation.code}.db").delete()
    }

    actual fun books(translation: Translation): List<BibleBook> = readableAttached(translation).use { db ->
        val sql = if (translation.external) {
            """
            select distinct b.id, b.number, b.code, bt.title
            from books b
            join tr.book_titles bt on bt.book_id = b.id
            where bt.translation_id = ?
            order by b.number
            """
        } else {
            "select distinct b.id, b.number, b.code, bt.title from books b join book_titles bt on bt.book_id = b.id where bt.translation_id = ? order by b.number"
        }
        db.rawQuery(sql, arrayOf(translation.id.toString())).useRows {
            buildList {
                while (it.moveToNext()) add(BibleBook(it.int("id"), it.int("number"), it.string("code"), it.string("title")))
            }
        }
    }

    actual fun chapters(translation: Translation, book: BibleBook): List<Int> = readableAttached(translation).use { db ->
        val prefix = if (translation.external) "tr." else ""
        db.rawQuery("select distinct chapter from ${prefix}verses where translation_id = ? and book_id = ? order by chapter", arrayOf(translation.id.toString(), book.id.toString())).useRows {
            buildList {
                while (it.moveToNext()) add(it.getInt(0))
            }
        }
    }

    actual fun verses(translation: Translation, book: BibleBook, chapter: Int): List<Verse> = readableAttached(translation).use { db ->
        val prefix = if (translation.external) "tr." else ""
        db.rawQuery("select verse, text from ${prefix}verses where translation_id = ? and book_id = ? and chapter = ? order by verse", arrayOf(translation.id.toString(), book.id.toString(), chapter.toString())).useRows {
            buildList {
                while (it.moveToNext()) add(Verse(it.int("verse"), it.string("text")))
            }
        }
    }

    actual fun search(translation: Translation, phrase: String): List<SearchResult> = readableAttached(translation).use { db ->
        val prefix = if (translation.external) "tr." else ""
        val sql = """
            select v.book_id, bt.title, v.chapter, v.verse, v.text
            from ${prefix}verses v
            join ${prefix}book_titles bt on bt.book_id = v.book_id and bt.translation_id = v.translation_id
            where v.translation_id = ?
            order by v.book_id, v.chapter, v.verse
        """
        db.rawQuery(sql, arrayOf(translation.id.toString())).useRows {
            buildList {
                while (it.moveToNext() && size < 80) {
                    val text = it.string("text")
                    if (softSearchMatches(text, phrase)) {
                        add(SearchResult(it.int("book_id"), it.string("title"), it.int("chapter"), it.int("verse"), text))
                    }
                }
            }
        }
    }

    actual fun crossReferences(translation: Translation, book: BibleBook, chapter: Int, verse: Int, limit: Int): List<CrossReference> =
        readableAttached(translation).use { db ->
            val prefix = if (translation.external) "tr." else ""
            val sql = """
                select target.id as target_book_id,
                       bt.title as target_book_title,
                       coalesce(ba.short_title, bt.title) as target_book_short_title,
                       cr.target_chapter,
                       cr.target_start_verse,
                       cr.target_end_verse,
                       group_concat(v.text, ' ') as target_text
                from cross_references cr
                join books target on target.id = cr.target_book_id
                join ${prefix}book_titles bt on bt.book_id = target.id
                left join ${prefix}book_abbreviations ba on ba.book_id = target.id and ba.translation_id = bt.translation_id
                left join ${prefix}verses v on v.translation_id = bt.translation_id
                    and v.book_id = cr.target_book_id
                    and v.chapter = cr.target_chapter
                    and v.verse between cr.target_start_verse and coalesce(cr.target_end_verse, cr.target_start_verse)
                where bt.translation_id = ? and cr.source_book_id = ? and cr.source_chapter = ? and cr.source_verse = ?
                group by cr.id
                order by target.number, cr.target_chapter, cr.target_start_verse
                limit ?
            """
            val args = arrayOf(translation.id.toString(), book.id.toString(), chapter.toString(), verse.toString(), limit.toString())
            db.rawQuery(sql, args).useRows {
                buildList {
                    while (it.moveToNext()) {
                        add(
                            CrossReference(
                                it.int("target_book_id"),
                                it.string("target_book_title"),
                                it.string("target_book_short_title"),
                                it.int("target_chapter"),
                                it.int("target_start_verse"),
                                if (it.isNull(it.getColumnIndexOrThrow("target_end_verse"))) null else it.int("target_end_verse"),
                                it.string("target_text")
                            )
                        )
                    }
                }
            }
        }

    private fun externalTranslation(code: String): Translation? {
        val file = File(translationsDir, "$code.db")
        if (!file.exists()) return null
        return runCatching {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                if (!hasAnyVerses(db)) {
                    null
                } else {
                    db.rawQuery("select id, code, title, language from translations limit 1", emptyArray()).useRows {
                        if (it.moveToNext()) Translation(it.int("id"), it.string("code"), it.string("title"), it.string("language"), external = true) else null
                    }
                }
            }
        }.getOrNull()
    }

    private fun hasInternalVerses(db: SQLiteDatabase, translationId: Int): Boolean =
        db.rawQuery("select 1 from verses where translation_id = ? limit 1", arrayOf(translationId.toString())).useRows {
            it.moveToNext()
        }

    private fun hasAnyVerses(db: SQLiteDatabase): Boolean =
        db.rawQuery("select 1 from verses limit 1", emptyArray()).useRows {
            it.moveToNext()
        }

    private fun externalTranslations(): List<Translation> =
        translationsDir.listFiles { file -> file.extension == "db" }
            ?.mapNotNull { externalTranslation(it.nameWithoutExtension) }
            .orEmpty()

    private fun readable(): SQLiteDatabase = SQLiteDatabase.openDatabase(databaseFile.path, null, SQLiteDatabase.OPEN_READONLY)

    private fun readableAttached(translation: Translation): SQLiteDatabase {
        val db = readable()
        if (translation.external) {
            db.execSQL("attach database ? as tr", arrayOf(File(translationsDir, "${translation.code}.db").path))
        }
        return db
    }

    private fun prepare() {
        if (!LivingBibleContext.isReady()) return
        appDir.mkdirs()
        translationsDir.mkdirs()
        copyAssetIfMissing("db/bible.db", databaseFile)
        cleanupLegacyBundledTranslationsOnce()
        restoreBundledDatabaseIfEnglishMissing()
    }

    private fun copyAssetIfMissing(assetPath: String, target: File) {
        if (target.exists()) return
        target.parentFile?.mkdirs()
        context.assets.open(assetPath).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }

    private fun cleanupLegacyBundledTranslationsOnce() {
        val marker = File(appDir, ".legacy-bundled-translations-cleaned")
        if (marker.exists()) return
        val legacyArmenian = File(translationsDir, "armenia.db")
        if (legacyArmenian.exists() && externalTranslation("armenia") == null) {
            legacyArmenian.delete()
        }
        marker.createNewFile()
    }

    private fun restoreBundledDatabaseIfEnglishMissing() {
        val englishAvailable = runCatching {
            readable().use { db ->
                db.rawQuery(
                    "select 1 from translations t join verses v on v.translation_id = t.id where (t.code = 'kjv' or t.language = 'en') limit 1",
                    emptyArray()
                ).useRows { it.moveToNext() }
            }
        }.getOrDefault(false)
        if (!englishAvailable) {
            context.assets.open("db/bible.db").use { input ->
                databaseFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    private fun validateTranslationDatabase(file: File, expectedCode: String) {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("select 1 from translations where code = ?", arrayOf(expectedCode)).useRows {
                if (!it.moveToNext()) error("Код перевода внутри файла не совпадает: $expectedCode")
            }
            db.rawQuery("select count(*) from verses", emptyArray()).useRows {
                if (!it.moveToNext() || it.getInt(0) == 0) error("Файл перевода не содержит стихов")
            }
        }
    }

    private fun parseRemoteTranslations(json: String): List<RemoteTranslation> {
        val objectRegex = Regex("\\{([^{}]*)\\}")
        val fieldRegex = Regex("\"([^\"]+)\"\\s*:\\s*(\"((?:\\\\.|[^\"])*)\"|\\d+)")
        return objectRegex.findAll(json).mapNotNull { objectMatch ->
            val fields = fieldRegex.findAll(objectMatch.groupValues[1]).associate {
                it.groupValues[1] to (it.groupValues[3].ifBlank { it.groupValues[2] })
            }
            val code = fields["code"].orEmpty()
            val title = fields["title"].orEmpty()
            val language = fields["language"].orEmpty()
            val rawUrl = fields["url"].orEmpty()
            val url = if (rawUrl.startsWith("http")) rawUrl else URI.create(RemoteCatalogUrl).resolve(rawUrl).toString()
            val size = fields["sizeBytes"]?.toLongOrNull() ?: 0L
            if (code.isBlank() || title.isBlank() || language.isBlank() || url.isBlank()) null
            else RemoteTranslation(code, title, language, url, size)
        }.toList()
    }
}

private inline fun <T> Cursor.useRows(block: (Cursor) -> T): T = use(block)

private fun Cursor.string(name: String): String = getString(getColumnIndexOrThrow(name)).orEmpty()

private fun Cursor.int(name: String): Int = getInt(getColumnIndexOrThrow(name))

actual class SettingsStore actual constructor() {
    private val preferences
        get() = LivingBibleContext.appContext.getSharedPreferences("reader-settings", Context.MODE_PRIVATE)

    actual fun load(): ReaderSettings = ReaderSettings(
        darkTheme = preferences.getBoolean("darkTheme", false),
        fontFamilyName = preferences.getString("fontFamilyName", "Serif") ?: "Serif",
        fontSize = preferences.getFloat("fontSize", 18f),
        parallelReadingEnabled = preferences.getBoolean("parallelReadingEnabled", false),
        parallelTranslationCode = preferences.getString("parallelTranslationCode", "") ?: "",
        projectorEnabled = preferences.getBoolean("projectorEnabled", false),
        projectorScreenId = preferences.getString("projectorScreenId", "") ?: "",
        projectorScreenIds = preferences.getString("projectorScreenIds", preferences.getString("projectorScreenId", "") ?: "") ?: "",
        projectorBackgroundPath = preferences.getString("projectorBackgroundPath", "") ?: "",
        projectorTextColor = preferences.getString("projectorTextColor", "#FFFFFF") ?: "#FFFFFF",
        projectorSlideText = preferences.getString("projectorSlideText", "") ?: "",
        projectorSlideShows = preferences.getString("projectorSlideShows", "") ?: "",
        projectorAutoSplitSlides = preferences.getBoolean("projectorAutoSplitSlides", false),
        projectorTextBold = preferences.getBoolean("projectorTextBold", false),
        projectorTextItalic = preferences.getBoolean("projectorTextItalic", false),
        projectorTextUnderline = preferences.getBoolean("projectorTextUnderline", false),
        projectorTextFontFamily = preferences.getString("projectorTextFontFamily", "Serif") ?: "Serif",
        projectorVideoPlaylist = preferences.getString("projectorVideoPlaylist", "") ?: "",
        sessionTabs = preferences.getString("sessionTabs", "") ?: "",
        sessionActiveIndex = preferences.getInt("sessionActiveIndex", 0)
    )

    actual fun save(settings: ReaderSettings) {
        preferences.edit()
            .putBoolean("darkTheme", settings.darkTheme)
            .putString("fontFamilyName", settings.fontFamilyName)
            .putFloat("fontSize", settings.fontSize)
            .putBoolean("parallelReadingEnabled", settings.parallelReadingEnabled)
            .putString("parallelTranslationCode", settings.parallelTranslationCode)
            .putBoolean("projectorEnabled", settings.projectorEnabled)
            .putString("projectorScreenId", settings.projectorScreenId)
            .putString("projectorScreenIds", settings.projectorScreenIds)
            .putString("projectorBackgroundPath", settings.projectorBackgroundPath)
            .putString("projectorTextColor", settings.projectorTextColor)
            .putString("projectorSlideText", settings.projectorSlideText)
            .putString("projectorSlideShows", settings.projectorSlideShows)
            .putBoolean("projectorAutoSplitSlides", settings.projectorAutoSplitSlides)
            .putBoolean("projectorTextBold", settings.projectorTextBold)
            .putBoolean("projectorTextItalic", settings.projectorTextItalic)
            .putBoolean("projectorTextUnderline", settings.projectorTextUnderline)
            .putString("projectorTextFontFamily", settings.projectorTextFontFamily)
            .putString("projectorVideoPlaylist", settings.projectorVideoPlaylist)
            .putString("sessionTabs", settings.sessionTabs)
            .putInt("sessionActiveIndex", settings.sessionActiveIndex)
            .apply()
    }
}
