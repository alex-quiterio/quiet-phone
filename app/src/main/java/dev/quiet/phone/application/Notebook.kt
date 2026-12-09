package dev.quiet.phone.application

import dev.quiet.phone.domain.Note
import dev.quiet.phone.domain.NotesRepository

/** The notes written in the search field. */
class Notebook(private val notes: NotesRepository) {
    fun isNote(line: String): Boolean = Note.isNote(line)

    /** Keeps the line as a note. False when it has no words to keep. */
    fun write(line: String): Boolean {
        val text = Note.textOf(line) ?: return false
        notes.keep(text)
        return true
    }

    /** Newest first. */
    fun all(): List<String> = notes.notes()

    fun delete(index: Int) = notes.drop(index)
}
