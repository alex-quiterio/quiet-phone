package dev.quiet.phone.domain

/** Identifies one launchable screen of an app, written "package/activity". */
@JvmInline
value class AppId(val value: String) {
    val packageName: String get() = value.substringBefore('/')
}

/** An app the phone can open, under the name the user sees. */
data class App(val id: AppId, val label: String)
