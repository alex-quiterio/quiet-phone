package dev.quiet.phone.domain

/** How long an app may be used each day. */
data class Allowance(val minutesPerDay: Int) {
    /** Milliseconds left today. Zero or less means used up. */
    fun left(usedMillis: Long): Long = minutesPerDay * MILLIS_PER_MINUTE - usedMillis

    companion object {
        private const val MILLIS_PER_MINUTE = 60_000L
        val CHOICES = listOf(5, 15, 30, 60)
    }
}
