package dev.ehsanfahad.darkchamber.app.export

/**
 * The name to try for [name] on its [attempt]-th try, when the app writes into a folder itself (iOS;
 * Android's providers settle a name already taken on their own). Try 0 is the stored name; try n puts
 * " (n)" before the last extension, as the platforms' own copies are named — "IMG_1 (1).jpg",
 * "README (1)". A leading dot (a hidden file's name) and a trailing dot are not extensions.
 *
 * The stored name is written unchanged — never translated, never cleaned — except where it could not
 * be a file's name in that folder: a slash would reach into another folder and a NUL ends the name,
 * so each becomes "_"; an empty name, "." and ".." name no file and become "_".
 */
internal fun exportFileName(
    name: String,
    attempt: Int,
): String {
    val safe = writableName(name)
    if (attempt == 0) return safe
    val dot = safe.lastIndexOf('.')
    val hasExtension = dot > 0 && dot < safe.length - 1
    return if (hasExtension) {
        "${safe.substring(0, dot)} ($attempt)${safe.substring(dot)}"
    } else {
        "$safe ($attempt)"
    }
}

private fun writableName(name: String): String {
    val replaced = name.replace('/', UNDERSCORE).replace(Char(0), UNDERSCORE)
    return if (replaced.isEmpty() || replaced == "." || replaced == "..") UNDERSCORE.toString() else replaced
}

private const val UNDERSCORE = '_'

/** How many names are tried before a folder is taken to have no room for one more. */
internal const val MAX_NAME_TRIES = 1000

/**
 * The first name [tryCreate] could create for [name], trying [exportFileName]'s names in order, or
 * `null` when [MAX_NAME_TRIES] were all taken. [tryCreate] answers `false` for "taken" and throws for
 * any other failure, which ends the search: a full disk is not a reason to try the next name.
 */
internal fun firstFreeName(
    name: String,
    tryCreate: (String) -> Boolean,
): String? =
    (0 until MAX_NAME_TRIES)
        .asSequence()
        .map { exportFileName(name, it) }
        .firstOrNull(tryCreate)
