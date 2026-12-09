package dev.quiet.phone.domain

/** Finds apps by name: names that start with the query first, then names that contain it. */
object AppSearch {
    fun find(apps: List<App>, query: String): List<App> {
        val wanted = query.trim().lowercase()
        if (wanted.isEmpty()) {
            return apps
        }
        val (starts, rest) = apps.partition { it.label.lowercase().startsWith(wanted) }
        return starts + rest.filter { it.label.lowercase().contains(wanted) }
    }
}
