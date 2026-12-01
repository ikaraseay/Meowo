package com.meowo.platform

/**
 * Filling a template with named values, in **one pass**.
 *
 * The rule exists because of a bug that has been made twice: a value that came out of the template and
 * contained a placeholder of its own was scanned again by the next replacement, so the sentence a player
 * read was not the sentence that was written. A player's own name is exactly the kind of value that can
 * contain a brace.
 *
 * A placeholder with no value is left alone rather than blanked: a visible typo is better than a
 * silently missing argument, and the missing value is a bug in the caller rather than in the template.
 */
object Templates {

    private val PLACEHOLDER = Regex("""\{([A-Za-z0-9_-]+)}""")

    /** Replaces every `{name}` in [template] with the matching value, in a single pass. */
    fun fill(template: String, values: Map<String, String>): String {
        if (values.isEmpty()) return template
        return PLACEHOLDER.replace(template) { match ->
            values[match.groupValues[1]] ?: match.value
        }
    }
}
