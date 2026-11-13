package app.aerie.projects.application

import java.io.File

/**
 * Port: the pictures and scripts of the projects' terminal buttons. Aerie keeps a copy of each file the user chooses
 * (so moving or deleting the original does not matter, and it is synced with the projects).
 */
interface ActionFiles {
    /** Keeps a copy of the picture at [path] and returns its name; null when it is not a picture Aerie can show. */
    fun importIcon(path: String): String?

    /** Keeps a copy of the script at [path] and returns its name; null when it is not a file Aerie can keep. */
    fun importScript(path: String): String?

    /** The kept file [name], or null when it is gone (or not one of Aerie's names). */
    fun file(name: String): File?

    /** Deletes the kept files not in [used] (after the buttons changed). */
    fun keepOnly(used: Set<String>)
}
