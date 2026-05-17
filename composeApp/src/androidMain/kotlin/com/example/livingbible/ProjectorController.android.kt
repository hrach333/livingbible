package com.example.livingbible

actual class ProjectorController actual constructor() {
    actual fun screens(): List<ProjectorScreen> = emptyList()

    actual fun chooseBackgroundImage(): String? = null

    actual fun chooseVideoFiles(): List<String> = emptyList()

    actual fun setNavigationHandlers(onPrevious: () -> Unit, onNext: () -> Unit) = Unit

    actual fun showVerse(screenId: String, verse: ProjectorVerse) = Unit

    actual fun showVerseOnScreens(screenIds: List<String>, verse: ProjectorVerse) = Unit

    actual fun playVideoPlaylist(screenId: String, videos: List<String>, startIndex: Int) = Unit

    actual fun close() = Unit
}
