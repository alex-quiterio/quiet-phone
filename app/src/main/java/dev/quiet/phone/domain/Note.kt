package dev.quiet.phone.domain

/** Tells a note from a search: a line that starts with a full stop is a note. */
object Note {
    private const val MARK = '.'

    fun isNote(line: String): Boolean = line.trimStart().startsWith(MARK)

    /** The words of the note, or null when the line is a search or has no words. */
    fun textOf(line: String): String? {
        if (!isNote(line)) {
            return null
        }
        return line.trimStart().trimStart(MARK).trim().takeIf { it.isNotEmpty() }
    }
}
