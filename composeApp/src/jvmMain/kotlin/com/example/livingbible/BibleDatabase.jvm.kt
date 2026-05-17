package com.example.livingbible

import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.util.prefs.Preferences
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.StandardCopyOption

private const val RemoteCatalogUrl = "https://bible.hrach.ru/translations.json"

actual class BibleDatabase actual constructor() {
    private val appDir: Path = Path.of(System.getProperty("user.home"), ".living-bible")
    private val databasePath: Path = appDir.resolve("bible.db")
    private val translationsDir: Path = appDir.resolve("translations")

    init {
        Files.createDirectories(translationsDir)
        copyResourceIfMissing("/db/bible.db", databasePath)
        cleanupLegacyBundledTranslationsOnce()
        restoreBundledDatabaseIfEnglishMissing()
    }

    actual fun translations(): List<Translation> = connect().use { connection ->
        val result = mutableListOf<Translation>()
        connection.prepareStatement("select id, code, title, language from translations order by language, title").use { statement ->
            statement.executeQuery().use { rows ->
                while (rows.next()) {
                    val id = rows.getInt("id")
                    val code = rows.getString("code")
                    if (hasInternalVerses(connection, id)) {
                        result += Translation(id, code, rows.getString("title"), rows.getString("language"))
                    } else {
                        externalTranslation(code)?.let { result += it }
                    }
                }
            }
        }
        externalTranslations().forEach { external ->
            if (result.none { it.code == external.code }) result += external
        }
        result
    }

    actual fun remoteTranslations(): List<RemoteTranslation> {
        val request = HttpRequest.newBuilder(URI.create(RemoteCatalogUrl)).GET().build()
        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() !in 200..299) {
            error("Каталог переводов недоступен: HTTP ${response.statusCode()}")
        }
        return parseRemoteTranslations(response.body())
    }

    actual fun translationInstalled(code: String): Boolean = externalTranslation(code) != null

    actual fun downloadTranslation(translation: RemoteTranslation, onProgress: (downloaded: Long, total: Long) -> Unit) {
        Files.createDirectories(translationsDir)
        val request = HttpRequest.newBuilder(URI.create(translation.url)).GET().build()
        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofInputStream())
        if (response.statusCode() !in 200..299) {
            error("Не удалось скачать перевод: HTTP ${response.statusCode()}")
        }
        val total = response.headers().firstValueAsLong("content-length").orElse(translation.sizeBytes)
        val temp = Files.createTempFile(translationsDir, translation.code, ".download")
        var downloaded = 0L
        response.body().use { input ->
            Files.newOutputStream(temp).use { output ->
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
        Files.move(temp, translationsDir.resolve("${translation.code}.db"), StandardCopyOption.REPLACE_EXISTING)
        onProgress(downloaded, total)
    }

    actual fun deleteTranslation(translation: RemoteTranslation) {
        if (translation.code == "kjv" || translation.language == "en") return
        Files.deleteIfExists(translationsDir.resolve("${translation.code}.db"))
    }

    actual fun books(translation: Translation): List<BibleBook> = connectAttached(translation).use { connection ->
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
        connection.prepareStatement(sql).use { statement ->
            statement.setInt(1, translation.id)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) {
                        add(BibleBook(rows.getInt("id"), rows.getInt("number"), rows.getString("code"), rows.getString("title")))
                    }
                }
            }
        }
    }

    actual fun chapters(translation: Translation, book: BibleBook): List<Int> = connectAttached(translation).use { connection ->
        val prefix = if (translation.external) "tr." else ""
        connection.prepareStatement("select distinct chapter from ${prefix}verses where translation_id = ? and book_id = ? order by chapter").use { statement ->
            statement.setInt(1, translation.id)
            statement.setInt(2, book.id)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) add(rows.getInt("chapter"))
                }
            }
        }
    }

    actual fun verses(translation: Translation, book: BibleBook, chapter: Int): List<Verse> = connectAttached(translation).use { connection ->
        val prefix = if (translation.external) "tr." else ""
        connection.prepareStatement("select verse, text from ${prefix}verses where translation_id = ? and book_id = ? and chapter = ? order by verse").use { statement ->
            statement.setInt(1, translation.id)
            statement.setInt(2, book.id)
            statement.setInt(3, chapter)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) add(Verse(rows.getInt("verse"), rows.getString("text")))
                }
            }
        }
    }

    actual fun search(translation: Translation, phrase: String): List<SearchResult> = connectAttached(translation).use { connection ->
        val prefix = if (translation.external) "tr." else ""
        val sql = """
            select v.book_id, bt.title, v.chapter, v.verse, v.text
            from ${prefix}verses v
            join ${prefix}book_titles bt on bt.book_id = v.book_id and bt.translation_id = v.translation_id
            where v.translation_id = ?
            order by v.book_id, v.chapter, v.verse
        """
        connection.prepareStatement(sql).use { statement ->
            statement.setInt(1, translation.id)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next() && size < 80) {
                        val text = rows.getString("text")
                        if (softSearchMatches(text, phrase)) {
                            add(SearchResult(rows.getInt("book_id"), rows.getString("title"), rows.getInt("chapter"), rows.getInt("verse"), text))
                        }
                    }
                }
            }
        }
    }

    actual fun crossReferences(translation: Translation, book: BibleBook, chapter: Int, verse: Int, limit: Int): List<CrossReference> =
        connectAttached(translation).use { connection ->
            val prefix = if (translation.external) "tr." else ""
            val limitSql = if (limit > 0) " limit ?" else ""
            val sql = """
                select target.id as target_book_id,
                       target.code as target_book_code,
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
            """ + limitSql
            connection.prepareStatement(sql).use { statement ->
                statement.setInt(1, translation.id)
                statement.setInt(2, book.id)
                statement.setInt(3, chapter)
                statement.setInt(4, verse)
                if (limit > 0) statement.setInt(5, limit)
                statement.executeQuery().use { rows ->
                    buildList {
                        while (rows.next()) {
                            val endVerse = rows.getInt("target_end_verse").let { if (rows.wasNull()) null else it }
                            add(
                                CrossReference(
                                    rows.getInt("target_book_id"),
                                    rows.getString("target_book_title"),
                                    rows.getString("target_book_short_title"),
                                    rows.getInt("target_chapter"),
                                    rows.getInt("target_start_verse"),
                                    endVerse,
                                    rows.getString("target_text").orEmpty()
                                )
                            )
                        }
                    }
                }
            }
        }

    private fun externalTranslation(code: String): Translation? {
        val path = translationsDir.resolve("$code.db")
        if (Files.notExists(path)) return null
        return runCatching {
            DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
                if (!hasAnyVerses(connection)) {
                    null
                } else {
                    connection.prepareStatement("select id, code, title, language from translations limit 1").use { statement ->
                        statement.executeQuery().use { rows ->
                            if (rows.next()) {
                                Translation(rows.getInt("id"), rows.getString("code"), rows.getString("title"), rows.getString("language"), external = true)
                            } else {
                                null
                            }
                        }
                    }
                }
            }
        }.getOrNull()
    }

    private fun hasInternalVerses(connection: Connection, translationId: Int): Boolean =
        connection.prepareStatement("select 1 from verses where translation_id = ? limit 1").use { statement ->
            statement.setInt(1, translationId)
            statement.executeQuery().use { rows -> rows.next() }
        }

    private fun hasAnyVerses(connection: Connection): Boolean =
        connection.prepareStatement("select 1 from verses limit 1").use { statement ->
            statement.executeQuery().use { rows -> rows.next() }
        }

    private fun externalTranslations(): List<Translation> {
        if (Files.notExists(translationsDir)) return emptyList()
        return Files.list(translationsDir).use { paths ->
            paths.filter { it.fileName.toString().endsWith(".db") }
                .map { it.fileName.toString().removeSuffix(".db") }
                .map { externalTranslation(it) }
                .filter { it != null }
                .map { it!! }
                .toList()
        }
    }

    private fun validateTranslationDatabase(path: Path, expectedCode: String) {
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement("select 1 from translations where code = ?").use { statement ->
                statement.setString(1, expectedCode)
                statement.executeQuery().use { rows ->
                    if (!rows.next()) error("Код перевода внутри файла не совпадает: $expectedCode")
                }
            }
            connection.prepareStatement("select count(*) from verses").use { statement ->
                statement.executeQuery().use { rows ->
                    if (!rows.next() || rows.getInt(1) == 0) error("Файл перевода не содержит стихов")
                }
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

    private fun connect(): Connection = DriverManager.getConnection("jdbc:sqlite:$databasePath")

    private fun connectAttached(translation: Translation): Connection {
        val connection = connect()
        if (translation.external) {
            connection.prepareStatement("attach database ? as tr").use { statement ->
                statement.setString(1, translationsDir.resolve("${translation.code}.db").toString())
                statement.execute()
            }
        }
        return connection
    }

    private fun copyResourceIfMissing(resource: String, target: Path) {
        if (Files.exists(target)) return
        Files.createDirectories(target.parent)
        val input = BibleDatabase::class.java.getResourceAsStream(resource)
            ?: error("Не найден ресурс $resource")
        input.use { Files.copy(it, target) }
    }

    private fun cleanupLegacyBundledTranslationsOnce() {
        val marker = appDir.resolve(".legacy-bundled-translations-cleaned")
        if (Files.exists(marker)) return
        val legacyArmenian = translationsDir.resolve("armenia.db")
        if (Files.exists(legacyArmenian) && externalTranslation("armenia") == null) {
            Files.deleteIfExists(legacyArmenian)
        }
        Files.createFile(marker)
    }

    private fun restoreBundledDatabaseIfEnglishMissing() {
        val englishAvailable = runCatching {
            connect().use { connection ->
                connection.prepareStatement(
                    "select 1 from translations t join verses v on v.translation_id = t.id where (t.code = 'kjv' or t.language = 'en') limit 1"
                ).use { statement ->
                    statement.executeQuery().use { rows -> rows.next() }
                }
            }
        }.getOrDefault(false)
        if (!englishAvailable) {
            val input = BibleDatabase::class.java.getResourceAsStream("/db/bible.db")
                ?: error("Не найден ресурс /db/bible.db")
            input.use { Files.copy(it, databasePath, StandardCopyOption.REPLACE_EXISTING) }
        }
    }
}

actual class SettingsStore actual constructor() {
    private val preferences = Preferences.userNodeForPackage(SettingsStore::class.java)

    actual fun load(): ReaderSettings = ReaderSettings(
        darkTheme = preferences.getBoolean("darkTheme", false),
        fontFamilyName = preferences.get("fontFamilyName", "Serif"),
        fontSize = preferences.getFloat("fontSize", 18f),
        parallelReadingEnabled = preferences.getBoolean("parallelReadingEnabled", false),
        parallelTranslationCode = preferences.get("parallelTranslationCode", ""),
        projectorEnabled = preferences.getBoolean("projectorEnabled", false),
        projectorScreenId = preferences.get("projectorScreenId", ""),
        projectorScreenIds = preferences.get("projectorScreenIds", preferences.get("projectorScreenId", "")),
        projectorBackgroundPath = preferences.get("projectorBackgroundPath", ""),
        projectorTextColor = preferences.get("projectorTextColor", "#FFFFFF"),
        projectorSlideText = preferences.get("projectorSlideText", ""),
        projectorSlideShows = preferences.get("projectorSlideShows", ""),
        projectorAutoSplitSlides = preferences.getBoolean("projectorAutoSplitSlides", false),
        projectorTextBold = preferences.getBoolean("projectorTextBold", false),
        projectorTextItalic = preferences.getBoolean("projectorTextItalic", false),
        projectorTextUnderline = preferences.getBoolean("projectorTextUnderline", false),
        projectorTextFontFamily = preferences.get("projectorTextFontFamily", "Serif"),
        projectorVideoPlaylist = preferences.get("projectorVideoPlaylist", ""),
        sessionTabs = preferences.get("sessionTabs", ""),
        sessionActiveIndex = preferences.getInt("sessionActiveIndex", 0)
    )

    actual fun save(settings: ReaderSettings) {
        preferences.putBoolean("darkTheme", settings.darkTheme)
        preferences.put("fontFamilyName", settings.fontFamilyName)
        preferences.putFloat("fontSize", settings.fontSize)
        preferences.putBoolean("parallelReadingEnabled", settings.parallelReadingEnabled)
        preferences.put("parallelTranslationCode", settings.parallelTranslationCode)
        preferences.putBoolean("projectorEnabled", settings.projectorEnabled)
        preferences.put("projectorScreenId", settings.projectorScreenId)
        preferences.put("projectorScreenIds", settings.projectorScreenIds)
        preferences.put("projectorBackgroundPath", settings.projectorBackgroundPath)
        preferences.put("projectorTextColor", settings.projectorTextColor)
        preferences.put("projectorSlideText", settings.projectorSlideText)
        preferences.put("projectorSlideShows", settings.projectorSlideShows)
        preferences.putBoolean("projectorAutoSplitSlides", settings.projectorAutoSplitSlides)
        preferences.putBoolean("projectorTextBold", settings.projectorTextBold)
        preferences.putBoolean("projectorTextItalic", settings.projectorTextItalic)
        preferences.putBoolean("projectorTextUnderline", settings.projectorTextUnderline)
        preferences.put("projectorTextFontFamily", settings.projectorTextFontFamily)
        preferences.put("projectorVideoPlaylist", settings.projectorVideoPlaylist)
        preferences.put("sessionTabs", settings.sessionTabs)
        preferences.putInt("sessionActiveIndex", settings.sessionActiveIndex)
    }
}
