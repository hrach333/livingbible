package com.example.livingbible

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import livingbible.composeapp.generated.resources.Res
import livingbible.composeapp.generated.resources.mai_icon
import org.jetbrains.compose.resources.painterResource
import java.awt.Dimension

fun main() {
    System.setProperty("compose.application.configure.swing.globals", "true")
    System.setProperty("sun.awt.X11.XWMClass", "LivingBible")

    application {
        val windowState = rememberWindowState(size = DpSize(1280.dp, 820.dp))
        Window(
            onCloseRequest = ::exitApplication,
            title = "Living Bible",
            icon = painterResource(Res.drawable.mai_icon),
            state = windowState,
        ) {
            window.minimumSize = Dimension(900, 640)
            App()
        }
    }
}
