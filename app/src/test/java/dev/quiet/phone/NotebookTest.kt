package dev.quiet.phone

import dev.quiet.phone.application.Notebook
import dev.quiet.phone.domain.Note
import dev.quiet.phone.domain.NotesRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotebookTest {
    private val kept = mutableListOf<String>()

    private val notes = object : NotesRepository {
        override fun notes(): List<String> = kept

        override fun keep(note: String) = kept.add(0, note)

        override fun drop(index: Int) {
            kept.removeAt(index)
        }
    }

    private val notebook = Notebook(notes)

    @Test
    fun `a line that starts with a full stop is a note`() {
        assertTrue(Note.isNote(".buy oat milk"))
        assertFalse(Note.isNote("maps"))
        assertFalse(Note.isNote(""))
    }

    @Test
    fun `the note is the line without its full stop`() {
        assertEquals("buy oat milk", Note.textOf(". buy oat milk "))
        assertEquals("v1.2 is out", Note.textOf(".v1.2 is out"))
    }

    @Test
    fun `a full stop alone is not a note to keep`() {
        assertNull(Note.textOf("."))
        assertFalse(notebook.write(". "))
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `a search is never kept`() {
        assertFalse(notebook.write("maps"))
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `notes are listed newest first and can be deleted`() {
        notebook.write(".buy oat milk")
        notebook.write(".call the dentist")
        assertEquals(listOf("call the dentist", "buy oat milk"), notebook.all())
        notebook.delete(0)
        assertEquals(listOf("buy oat milk"), notebook.all())
    }
}
