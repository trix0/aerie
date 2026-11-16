package app.aerie.sharing.application

import app.aerie.sharing.domain.SharedSetup
import java.io.File

/** Port: setup files (`.aerie-setup`), which hold a [SharedSetup] and the files it uses (buttons' pictures and scripts, background pictures). */
interface SetupFiles {
    /** Writes [setup] with [attachments] (by the name the setup uses for each) to [target]. */
    fun write(target: File, setup: SharedSetup, attachments: Map<String, File>)

    /** Reads the setup file [source]; its attachments are unpacked into a temporary folder. Throws [SetupException]. */
    fun read(source: File): OpenedSetup
}

/** A setup file read: the setup and its attached files (name → unpacked file). */
data class OpenedSetup(val setup: SharedSetup, val attachments: Map<String, File>, val source: File)

class SetupException(message: String) : Exception(message)

/** The file name extension of setup files, without the dot. */
const val SETUP_EXTENSION = "aerie-setup"
