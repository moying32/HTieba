package dev.hydrogen.tieba.data

import com.google.re2j.Pattern
import com.google.re2j.PatternSyntaxException

/** RE2/J keeps user-defined expressions from backtracking while rendering replies. */
@ConsistentCopyVisibility
data class CommentKeyword private constructor(val text: String, val regex: Boolean) {
    internal val pattern: Pattern? = if (regex) Pattern.compile(text, Pattern.CASE_INSENSITIVE) else null

    companion object {
        const val MaxLength = 120
        const val MaxRules = 32

        internal fun parse(input: String, regex: Boolean): CommentKeyword? {
            val text = input.trim()
            if (text.isEmpty() || text.length > MaxLength) return null
            return try {
                CommentKeyword(text, regex)
            } catch (_: PatternSyntaxException) {
                null
            }
        }
    }
}
