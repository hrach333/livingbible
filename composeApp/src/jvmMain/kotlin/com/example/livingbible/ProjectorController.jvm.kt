package com.example.livingbible

import java.awt.Color
import java.awt.Font
import java.awt.FontMetrics
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsDevice
import java.awt.GraphicsEnvironment
import java.awt.Image
import java.awt.Label
import java.awt.RenderingHints
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.font.TextAttribute
import java.io.File
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.JFrame
import javax.swing.JPanel
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.math.max
import kotlin.math.roundToInt
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.component.EmbeddedMediaPlayerComponent

actual class ProjectorController actual constructor() {
    private var frame: JFrame? = null
    private var currentDevice: GraphicsDevice? = null
    private var canvas: ProjectorCanvas? = null
    private val projectorWindows = mutableMapOf<String, ProjectorWindow>()
    private var mediaPlayerComponent: EmbeddedMediaPlayerComponent? = null
    private var videoPlaylist: List<String> = emptyList()
    private var videoIndex: Int = 0
    private var onPrevious: () -> Unit = {}
    private var onNext: () -> Unit = {}

    actual fun screens(): List<ProjectorScreen> {
        val systemNames = bestDisplayNamesForCurrentOs()
        return GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.mapIndexed { index, device ->
            val mode = device.displayMode
            val bounds = device.defaultConfiguration.bounds
            val systemName = systemNames.getOrNull(index)
                ?.takeIf { it.isNotBlank() }
                ?.let { "$it - " }
                .orEmpty()
            ProjectorScreen(
                id = device.getIDstring(),
                name = "${systemName}Экран ${index + 1} (${mode.width} x ${mode.height}, ${bounds.x}:${bounds.y})"
            )
        }
    }

    actual fun chooseBackgroundImage(): String? {
        val chooser = JFileChooser().apply {
            dialogTitle = "Выберите фон для проектора"
            fileFilter = FileNameExtensionFilter("Изображения", "jpg", "jpeg", "png", "bmp", "gif")
        }
        return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            chooser.selectedFile.absolutePath
        } else {
            null
        }
    }

    actual fun chooseVideoFiles(): List<String> {
        val chooser = JFileChooser().apply {
            dialogTitle = "Выберите видео для плейлиста"
            isMultiSelectionEnabled = true
            fileFilter = FileNameExtensionFilter("Видео", "mp4", "mkv", "mov", "avi", "webm", "m4v")
        }
        return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            chooser.selectedFiles.map { it.absolutePath }
        } else {
            emptyList()
        }
    }

    actual fun setNavigationHandlers(onPrevious: () -> Unit, onNext: () -> Unit) {
        this.onPrevious = onPrevious
        this.onNext = onNext
    }

    actual fun showVerse(screenId: String, verse: ProjectorVerse) {
        showVerseOnScreens(listOf(screenId), verse)
    }

    actual fun showVerseOnScreens(screenIds: List<String>, verse: ProjectorVerse) {
        SwingUtilities.invokeLater {
            closeVideoWindow()
            val devices = findDevices(screenIds)
            val activeIds = devices.map { it.getIDstring() }.toSet()
            projectorWindows
                .filterKeys { it !in activeIds }
                .values
                .forEach(::closeProjectorWindow)
            projectorWindows.keys.removeAll { it !in activeIds }
            devices.forEach { device ->
                val id = device.getIDstring()
                val window = projectorWindows[id] ?: createProjectorWindow(device).also {
                    projectorWindows[id] = it
                }
                window.canvas.verse = verse
                window.canvas.repaint()
                window.frame.isVisible = true
                window.frame.toFront()
                window.frame.requestFocus()
            }
        }
    }

    actual fun playVideoPlaylist(screenId: String, videos: List<String>, startIndex: Int) {
        if (videos.isEmpty()) return
        SwingUtilities.invokeLater {
            val device = findDevice(screenId)
            closeProjectorWindows()
            if (frame == null || currentDevice?.getIDstring() != device.getIDstring() || mediaPlayerComponent == null) {
                closeVideoWindow()
                createVideoWindow(device)
            }
            videoPlaylist = videos
            videoIndex = startIndex.coerceIn(0, videos.lastIndex)
            playCurrentVideo()
            frame?.isVisible = true
            frame?.toFront()
            frame?.requestFocus()
        }
    }

    actual fun close() {
        SwingUtilities.invokeLater {
            closeOnSwingThread()
        }
    }

    private fun findDevice(screenId: String): GraphicsDevice {
        val devices = GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices
        return devices.firstOrNull { it.getIDstring() == screenId } ?: devices.first()
    }

    private fun findDevices(screenIds: List<String>): List<GraphicsDevice> {
        val devices = GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.toList()
        val requested = screenIds.filter { it.isNotBlank() }.distinct()
        val selected = requested.mapNotNull { screenId ->
            devices.firstOrNull { it.getIDstring() == screenId }
        }
        return selected.ifEmpty { listOf(devices.first()) }
    }

    private fun createProjectorWindow(device: GraphicsDevice): ProjectorWindow {
        val bounds = device.defaultConfiguration.bounds
        val projectorCanvas = ProjectorCanvas()
        val newFrame = JFrame("Показ стиха").apply {
            isUndecorated = true
            defaultCloseOperation = JFrame.HIDE_ON_CLOSE
            background = Color.BLACK
            contentPane = projectorCanvas
            addKeyListener(object : KeyAdapter() {
                override fun keyPressed(event: KeyEvent) {
                    when (event.keyCode) {
                        KeyEvent.VK_ESCAPE -> closeOnSwingThread()
                        KeyEvent.VK_LEFT -> if (mediaPlayerComponent != null) playAdjacentVideo(-1) else onPrevious()
                        KeyEvent.VK_RIGHT -> if (mediaPlayerComponent != null) playAdjacentVideo(1) else onNext()
                    }
                }
            })
            setBounds(bounds)
        }
        if (device.isFullScreenSupported) {
            device.fullScreenWindow = newFrame
        } else {
            newFrame.extendedState = JFrame.MAXIMIZED_BOTH
        }
        return ProjectorWindow(device, newFrame, projectorCanvas)
    }

    private fun createVideoWindow(device: GraphicsDevice) {
        currentDevice = device
        val bounds = device.defaultConfiguration.bounds
        val component = runCatching {
            EmbeddedMediaPlayerComponent().also { playerComponent ->
                playerComponent.mediaPlayer().events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
                    override fun finished(mediaPlayer: MediaPlayer) {
                        SwingUtilities.invokeLater { playAdjacentVideo(1) }
                    }
                })
            }
        }.getOrElse { error ->
            createErrorWindow(device, "Не удалось запустить видеоплеер. Установите VLC/libVLC.\n${error.message.orEmpty()}")
            return
        }
        mediaPlayerComponent = component
        val newFrame = JFrame("Видео").apply {
            isUndecorated = true
            defaultCloseOperation = JFrame.HIDE_ON_CLOSE
            background = Color.BLACK
            contentPane = component
            addKeyListener(object : KeyAdapter() {
                override fun keyPressed(event: KeyEvent) {
                    when (event.keyCode) {
                        KeyEvent.VK_ESCAPE -> closeOnSwingThread()
                        KeyEvent.VK_LEFT -> playAdjacentVideo(-1)
                        KeyEvent.VK_RIGHT -> playAdjacentVideo(1)
                    }
                }
            })
            setBounds(bounds)
        }
        frame = newFrame
        if (device.isFullScreenSupported) {
            device.fullScreenWindow = newFrame
        } else {
            newFrame.extendedState = JFrame.MAXIMIZED_BOTH
        }
    }

    private fun createErrorWindow(device: GraphicsDevice, message: String) {
        currentDevice = device
        val bounds = device.defaultConfiguration.bounds
        val newFrame = JFrame("Видео").apply {
            isUndecorated = true
            defaultCloseOperation = JFrame.HIDE_ON_CLOSE
            background = Color.BLACK
            add(Label(message, Label.CENTER).apply {
                foreground = Color.WHITE
                background = Color.BLACK
                font = Font(Font.SANS_SERIF, Font.PLAIN, 28)
            })
            addKeyListener(object : KeyAdapter() {
                override fun keyPressed(event: KeyEvent) {
                    if (event.keyCode == KeyEvent.VK_ESCAPE) closeOnSwingThread()
                }
            })
            setBounds(bounds)
        }
        frame = newFrame
        if (device.isFullScreenSupported) {
            device.fullScreenWindow = newFrame
        } else {
            newFrame.extendedState = JFrame.MAXIMIZED_BOTH
        }
        newFrame.isVisible = true
    }

    private fun playCurrentVideo() {
        val path = videoPlaylist.getOrNull(videoIndex) ?: return
        mediaPlayerComponent?.mediaPlayer()?.media()?.play(path)
    }

    private fun playAdjacentVideo(offset: Int) {
        if (videoPlaylist.isEmpty()) return
        val nextIndex = videoIndex + offset
        if (nextIndex !in videoPlaylist.indices) return
        videoIndex = nextIndex
        playCurrentVideo()
    }

    private fun closeOnSwingThread() {
        closeProjectorWindows()
        closeVideoWindow()
    }

    private fun closeProjectorWindows() {
        projectorWindows.values.forEach(::closeProjectorWindow)
        projectorWindows.clear()
    }

    private fun closeProjectorWindow(window: ProjectorWindow) {
        window.device.takeIf { it.fullScreenWindow == window.frame }?.fullScreenWindow = null
        window.frame.dispose()
    }

    private fun closeVideoWindow() {
        mediaPlayerComponent?.mediaPlayer()?.controls()?.stop()
        mediaPlayerComponent?.release()
        currentDevice?.takeIf { it.fullScreenWindow == frame }?.fullScreenWindow = null
        frame?.dispose()
        frame = null
        currentDevice = null
        canvas = null
        mediaPlayerComponent = null
        videoPlaylist = emptyList()
        videoIndex = 0
    }
}

private data class ProjectorWindow(
    val device: GraphicsDevice,
    val frame: JFrame,
    val canvas: ProjectorCanvas
)

private data class DisplayName(
    val connector: String,
    val model: String?
) {
    val label: String
        get() = when {
            model.isNullOrBlank() -> connector
            model.equals(connector, ignoreCase = true) -> connector
            else -> "$model ($connector)"
        }
}

private fun bestDisplayNamesForCurrentOs(): List<String> {
    val osName = System.getProperty("os.name").lowercase()
    return when {
        "linux" in osName -> linuxDisplayNames()
        "windows" in osName -> windowsDisplayNames()
        "mac" in osName -> macDisplayNames()
        else -> emptyList()
    }
}

private fun linuxDisplayNames(): List<String> {
    val edidNamesByConnector = linuxEdidNamesByConnector()
    val xrandrConnectors = commandOutput("xrandr", "--query")
        ?.lineSequence()
        ?.mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            parts.firstOrNull()?.takeIf { parts.getOrNull(1) == "connected" }
        }
        ?.toList()
        .orEmpty()
    if (xrandrConnectors.isNotEmpty()) {
        return xrandrConnectors.map { connector ->
            DisplayName(connector, edidNamesByConnector[connector]).label
        }
    }
    return edidNamesByConnector.map { (connector, model) ->
        DisplayName(connector, model).label
    }
}

private fun linuxEdidNamesByConnector(): Map<String, String> {
    val drmDirectory = File("/sys/class/drm")
    val connectorDirectories = drmDirectory.listFiles()
        ?.filter { item -> item.isDirectory && item.name.contains("-") }
        .orEmpty()
    return connectorDirectories.mapNotNull { connectorDirectory ->
        val status = File(connectorDirectory, "status").readTextOrNull()?.trim()
        if (status != "connected") return@mapNotNull null
        val connector = linuxConnectorNameForDisplay(connectorDirectory.name)
        val edid = File(connectorDirectory, "edid").readBytesOrNull()
        val model = edid?.let(::monitorNameFromEdid)
        connector to model.orEmpty()
    }.filter { (_, model) ->
        model.isNotBlank()
    }.toMap()
}

private fun linuxConnectorNameForDisplay(sysfsName: String): String =
    sysfsName
        .replace(Regex("^card\\d+-"), "")
        .replace("HDMI-A-", "HDMI-")
        .replace("HDMI-A", "HDMI")

private fun windowsDisplayNames(): List<String> {
    val script = """
        Get-CimInstance -Namespace root\wmi -ClassName WmiMonitorID |
        ForEach-Object {
            ([System.Text.Encoding]::ASCII.GetString((${'$'}_.UserFriendlyName | Where-Object { ${'$'}_ -ne 0 }))).Trim()
        }
    """.trimIndent()
    return commandOutput("powershell", "-NoProfile", "-Command", script)
        ?.lineSequence()
        ?.map { it.trim() }
        ?.filter { it.isNotBlank() }
        ?.toList()
        .orEmpty()
}

private fun macDisplayNames(): List<String> =
    commandOutput("system_profiler", "SPDisplaysDataType")
        ?.lineSequence()
        ?.map { it.trim() }
        ?.filter { it.endsWith(":") && !it.startsWith("Displays:") && !it.startsWith("Graphics/Displays:") }
        ?.map { it.removeSuffix(":").trim() }
        ?.filter { it.isNotBlank() && !it.contains("Chipset", ignoreCase = true) }
        ?.toList()
        .orEmpty()

private fun commandOutput(vararg command: String): String? =
    runCatching {
        val process = ProcessBuilder(*command)
            .redirectErrorStream(true)
            .start()
        if (!process.waitFor(2, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return@runCatching null
        }
        process.inputStream.bufferedReader().readText().takeIf { process.exitValue() == 0 }
    }.getOrNull()

private fun File.readTextOrNull(): String? =
    runCatching { readText() }.getOrNull()

private fun File.readBytesOrNull(): ByteArray? =
    runCatching { readBytes() }.getOrNull()

private fun monitorNameFromEdid(edid: ByteArray): String? {
    if (edid.size < 128) return null
    val descriptorOffsets = listOf(54, 72, 90, 108)
    return descriptorOffsets.firstNotNullOfOrNull { offset ->
        if (offset + 18 > edid.size) return@firstNotNullOfOrNull null
        val isMonitorNameDescriptor =
            edid[offset] == 0.toByte() &&
                edid[offset + 1] == 0.toByte() &&
                edid[offset + 2] == 0.toByte() &&
                edid[offset + 3] == 0xFC.toByte() &&
                edid[offset + 4] == 0.toByte()
        if (!isMonitorNameDescriptor) return@firstNotNullOfOrNull null
        edid.copyOfRange(offset + 5, offset + 18)
            .map { byte -> byte.toInt().toChar() }
            .joinToString("")
            .replace("\u0000", "")
            .trim()
            .takeIf { it.isNotBlank() }
    }
}

private class ProjectorCanvas : JPanel() {
    var verse: ProjectorVerse = ProjectorVerse("", "")
        set(value) {
            field = value
            if (value.backgroundPath != backgroundPath) {
                backgroundPath = value.backgroundPath
                backgroundImage = loadBackground(value.backgroundPath)
            }
        }

    private var backgroundPath: String = ""
    private var backgroundImage: Image? = null

    init {
        background = Color.BLACK
        isFocusable = true
    }

    override fun paintComponent(graphics: Graphics) {
        super.paintComponent(graphics)
        val g = graphics as Graphics2D
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        drawBackground(g)
        drawVerse(g)
    }

    private fun drawBackground(g: Graphics2D) {
        val image = backgroundImage
        if (image == null) {
            g.color = Color.BLACK
            g.fillRect(0, 0, width, height)
            return
        }
        val imageWidth = image.getWidth(this).takeIf { it > 0 } ?: return
        val imageHeight = image.getHeight(this).takeIf { it > 0 } ?: return
        val scale = max(width / imageWidth.toDouble(), height / imageHeight.toDouble())
        val drawWidth = (imageWidth * scale).roundToInt()
        val drawHeight = (imageHeight * scale).roundToInt()
        val x = (width - drawWidth) / 2
        val y = (height - drawHeight) / 2
        g.drawImage(image, x, y, drawWidth, drawHeight, this)
    }

    private fun drawVerse(g: Graphics2D) {
        val text = verse.text.trim()
        if (text.isBlank()) return
        val maxWidth = (width * 0.82f).roundToInt().coerceAtLeast(320)
        val maxHeight = (height * 0.62f).roundToInt().coerceAtLeast(220)
        val textLayout = chooseTextLayout(g, text, maxWidth, maxHeight)
        val referenceFont = Font(Font.SANS_SERIF, Font.BOLD, (textLayout.fontSize * 0.58f).roundToInt().coerceIn(32, 54))
        val referenceMetrics = g.getFontMetrics(referenceFont)
        val textHeight = textLayout.lines.size * textLayout.lineHeight
        val textTop = ((height - textHeight) / 2).coerceAtLeast(if (verse.reference.isBlank()) 60 else 120)
        val referenceY = (textTop - 42).coerceAtLeast(referenceMetrics.ascent + 42)
        val selectedColor = parseTextColor(verse.textColor)

        if (verse.reference.isNotBlank()) {
            g.font = referenceFont
            g.color = selectedColor
            drawCenteredLine(g, verse.reference, referenceMetrics, referenceY)
        }

        g.color = selectedColor
        var baseline = textTop + textLayout.metrics.ascent
        textLayout.lines.forEach { line ->
            drawCenteredStyledLine(g, line, textLayout.fontSize, selectedColor, baseline)
            baseline += textLayout.lineHeight
        }
    }

    private fun chooseTextLayout(g: Graphics2D, text: String, maxWidth: Int, maxHeight: Int): StyledTextLayout {
        for (fontSize in 82 downTo 44 step 2) {
            val font = projectorFont(fontSize)
            val metrics = g.getFontMetrics(font)
            val lines = wrapText(parseStyledWords(text), fontSize, maxWidth, g)
            val lineHeight = (metrics.height * 1.18f).roundToInt()
            if (lines.size * lineHeight <= maxHeight) {
                return StyledTextLayout(font, metrics, lines, lineHeight, fontSize)
            }
        }
        val font = projectorFont(42)
        val metrics = g.getFontMetrics(font)
        return StyledTextLayout(font, metrics, wrapText(parseStyledWords(text), 42, maxWidth, g), (metrics.height * 1.15f).roundToInt(), 42)
    }

    private fun projectorFont(fontSize: Int, run: StyledWord? = null): Font {
        val family = when (verse.fontFamilyName) {
            "SansSerif" -> Font.SANS_SERIF
            "Serif" -> Font.SERIF
            else -> verse.fontFamilyName
        }
        var style = Font.PLAIN
        if (verse.bold || run?.bold == true) style = style or Font.BOLD
        if (verse.italic || run?.italic == true) style = style or Font.ITALIC
        val font = Font(family, style, fontSize)
        return if (verse.underline || run?.underline == true) {
            font.deriveFont(mapOf(TextAttribute.UNDERLINE to TextAttribute.UNDERLINE_ON))
        } else {
            font
        }
    }

    private fun parseStyledWords(text: String): List<List<StyledWord>> {
        var bold = false
        var italic = false
        var underline = false
        return text.lines().map { paragraph ->
            val words = mutableListOf<StyledWord>()
            val current = StringBuilder()
            fun flush() {
                if (current.isNotBlank()) {
                    words += StyledWord(current.toString(), bold, italic, underline)
                    current.clear()
                }
            }
            var index = 0
            while (index < paragraph.length) {
                when {
                    paragraph.startsWith("**", index) -> {
                        flush()
                        bold = !bold
                        index += 2
                    }
                    paragraph.startsWith("//", index) -> {
                        flush()
                        italic = !italic
                        index += 2
                    }
                    paragraph.startsWith("__", index) -> {
                        flush()
                        underline = !underline
                        index += 2
                    }
                    paragraph[index].isWhitespace() -> {
                        flush()
                        index += 1
                    }
                    else -> {
                        current.append(paragraph[index])
                        index += 1
                    }
                }
            }
            flush()
            words
        }
    }

    private fun wrapText(paragraphs: List<List<StyledWord>>, fontSize: Int, maxWidth: Int, g: Graphics2D): List<List<StyledWord>> {
        val lines = mutableListOf<List<StyledWord>>()
        paragraphs.forEach { paragraph ->
            var current = mutableListOf<StyledWord>()
            paragraph.forEach { word ->
                val candidate = current + word
                if (styledLineWidth(candidate, fontSize, g) <= maxWidth || current.isEmpty()) {
                    current = candidate.toMutableList()
                } else {
                    lines += current
                    current = mutableListOf(word)
                }
            }
            if (current.isNotEmpty()) lines += current
        }
        return lines.ifEmpty { listOf(listOf(StyledWord("", false, false, false))) }
    }

    private fun styledLineWidth(line: List<StyledWord>, fontSize: Int, g: Graphics2D): Int =
        line.foldIndexed(0) { index, width, word ->
            val prefix = if (index == 0) "" else " "
            width + g.getFontMetrics(projectorFont(fontSize, word)).stringWidth(prefix + word.text)
        }

    private fun drawCenteredStyledLine(g: Graphics2D, line: List<StyledWord>, fontSize: Int, color: Color, baseline: Int) {
        var x = (width - styledLineWidth(line, fontSize, g)) / 2
        line.forEachIndexed { index, word ->
            val text = if (index == 0) word.text else " ${word.text}"
            g.font = projectorFont(fontSize, word)
            g.color = color
            g.drawString(text, x, baseline)
            x += g.fontMetrics.stringWidth(text)
        }
    }

    private fun drawCenteredLine(g: Graphics2D, line: String, metrics: FontMetrics, baseline: Int) {
        val x = (width - metrics.stringWidth(line)) / 2
        g.drawString(line, x, baseline)
    }

    private fun loadBackground(path: String): Image? {
        if (path.isBlank()) return null
        return runCatching { ImageIO.read(File(path)) }.getOrNull()
    }

    private fun parseTextColor(hex: String): Color =
        runCatching {
            val clean = hex.removePrefix("#")
            Color(Integer.parseInt(clean, 16))
        }.getOrDefault(Color.WHITE)
}

private data class StyledTextLayout(
    val font: Font,
    val metrics: FontMetrics,
    val lines: List<List<StyledWord>>,
    val lineHeight: Int,
    val fontSize: Int
)

private data class StyledWord(
    val text: String,
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean
)
