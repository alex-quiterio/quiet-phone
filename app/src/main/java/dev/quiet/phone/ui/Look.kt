package dev.quiet.phone.ui

import android.content.Context
import dev.quiet.phone.R
import dev.quiet.phone.quiet

/** The three looks. Each is a theme, a background, a text colour and a dimmed text colour. */
enum class Look(val title: String, val style: Int, val bg: Int, val fg: Int, val dim: Int) {
    BLACK("Black", R.style.Quiet, 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF8A8A8A.toInt()),
    WHITE("White", R.style.Quiet_White, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF8A8A8A.toInt()),
    PURPLE("Purple", R.style.Quiet_Purple, 0xFF120A21.toInt(), 0xFFE9DFFF.toInt(), 0xFF8F7BB8.toInt());

    companion object {
        /** The look the user chose, or black. */
        fun chosen(context: Context): Look {
            val name = context.quiet.launcher.look
            return entries.firstOrNull { it.name == name } ?: BLACK
        }
    }
}
