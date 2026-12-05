package dev.hydrogen.tieba.ui

import dev.hydrogen.tieba.data.FontScript

/** UTF-16 offsets, as used by Compose spans and IME selections. */
internal data class ScriptRange(val script: FontScript, val start: Int, val end: Int)

internal fun scriptRanges(text: String): List<ScriptRange> {
    val result = mutableListOf<ScriptRange>()
    var current: FontScript? = null
    var start = 0
    var offset = 0
    while (offset < text.length) {
        val cp = text.codePointAt(offset)
        val next = offset + Character.charCount(cp)
        val inherited = Character.getType(cp) in combiningTypes
        val script = when {
            inherited -> current
            // Keep keycap emoji such as 1️⃣ in the default font, including their base digit.
            (cp in '0'.code..'9'.code || cp == '#'.code || cp == '*'.code) && isKeycap(text, next) -> null
            cp in 0x21..0x7E || cp in 0xFF10..0xFF19 -> FontScript.Latin
            cp < 0x80 -> null
            else -> when (Character.UnicodeScript.of(cp)) {
                Character.UnicodeScript.LATIN -> FontScript.Latin
                Character.UnicodeScript.HAN, Character.UnicodeScript.BOPOMOFO -> FontScript.Chinese
                else -> if (cp in 0x3000..0x303F || cp in 0xFE10..0xFE1F || cp in 0xFE30..0xFE4F || cp in 0xFF01..0xFF60)
                    FontScript.Chinese else null
            }
        }
        if (script != current) {
            current?.let { result.add(ScriptRange(it, start, offset)) }
            current = script
            start = offset
        }
        offset = next
    }
    current?.let { result.add(ScriptRange(it, start, offset)) }
    return result
}

private val combiningTypes = setOf(Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt())

private fun isKeycap(text: String, afterBase: Int): Boolean =
    text.getOrNull(afterBase) == '\u20E3' ||
        (text.getOrNull(afterBase) == '\uFE0F' && text.getOrNull(afterBase + 1) == '\u20E3')
