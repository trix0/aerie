package app.aerie.projects.application

/**
 * Use case: the user chose a picture or a script for a terminal button; Aerie keeps a copy and the button refers to
 * it by the returned name (null: the file cannot be used). Files no button uses any more go when the buttons are saved.
 */
class ImportActionFile(private val files: ActionFiles) {
    fun icon(path: String): String? = files.importIcon(path)

    fun script(path: String): String? = files.importScript(path)
}
