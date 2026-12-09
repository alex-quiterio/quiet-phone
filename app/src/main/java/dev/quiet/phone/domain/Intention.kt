package dev.quiet.phone.domain

/** The one line the user wrote for the day, and the midnight that ends that day. */
data class Intention(val text: String, val until: Long) {
    /** Shown until its midnight, or for as long as it is kept when it stays. */
    fun shows(at: Moment, stays: Boolean): Boolean = stays || at.millis < until
}
