package app.tasker.ui.common

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

/** Aerie's icon for its windows (the packages carry their own copies, see packaging/make-icons.ps1). */
val appIcon: Painter? by lazy {
    try {
        AppIconHolder::class.java.getResourceAsStream("/icons/aerie.png")?.use { stream ->
            BitmapPainter(Image.makeFromEncoded(stream.readBytes()).toComposeImageBitmap())
        }
    } catch (_: Exception) {
        null
    }
}

private object AppIconHolder
