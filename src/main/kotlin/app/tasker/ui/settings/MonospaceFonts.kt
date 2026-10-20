package app.tasker.ui.settings

import java.awt.Font
import java.awt.GraphicsEnvironment
import java.awt.image.BufferedImage

/** The monospaced fonts installed on this computer (every character as wide as the next), for the terminal font list. */
object MonospaceFonts {
    @Volatile private var cached: List<String>? = null

    fun installed(): List<String> = cached ?: find().also { cached = it }

    private fun find(): List<String> {
        val graphics = BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics()
        return try {
            GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames
                .filter { name -> !name.startsWith(".") && name !in LOGICAL }
                .filter { name ->
                    val metrics = graphics.getFontMetrics(Font(name, Font.PLAIN, 12))
                    // Narrow and wide letters, and a font that has Latin letters at all.
                    metrics.charWidth('i') == metrics.charWidth('W') && metrics.charWidth('W') == metrics.charWidth('m') &&
                        Font(name, Font.PLAIN, 12).canDisplayUpTo("abcXYZ019") == -1
                }
                .sorted()
        } catch (_: Exception) {
            emptyList()
        } finally {
            graphics.dispose()
        }
    }

    /** Java's own font names, which stand for whatever the system picks. */
    private val LOGICAL = setOf("Dialog", "DialogInput", "Monospaced", "Serif", "SansSerif")
}
