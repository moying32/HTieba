package dev.hydrogen.tieba.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withLink
import dev.hydrogen.tieba.data.FontScript
import org.junit.Assert.*
import org.junit.Test

class ScriptTypographyTest {
    @Test fun `recognizes mixed Han Latin numbers and punctuation with UTF-16 ranges`() {
        val sample = "汉𠮷，Abé42!"
        assertEquals(listOf(
            ScriptRange(FontScript.Chinese, 0, 4), ScriptRange(FontScript.Latin, 4, 10),
        ), scriptRanges(sample))
    }

    @Test fun `combining marks stay with their base and emoji or other scripts stay unstyled`() {
        val sample = "e\u0301 1\uFE0F\u20E3 *\uFE0F\u20E3 👩‍💻 漢\uFE00 カ나"
        assertEquals(listOf(
            FontScript.Latin to "e\u0301", FontScript.Chinese to "漢\uFE00",
        ), scriptRanges(sample).map { it.script to sample.substring(it.start, it.end) })
    }

    @Test fun `styling preserves underlying text inline markers and clickable link annotations`() {
        val original = buildAnnotatedString {
            pushStringAnnotation("inline", "sticker")
            append("表")
            pop()
            withLink(LinkAnnotation.Url("https://example.com")) { append("abc") }
            addStyle(SpanStyle(color = Color.Red), 0, length)
        }
        val styled = ScriptFontFamilies(FontFamily.Serif, FontFamily.Monospace).apply(original)
        assertEquals(original.text, styled.text)
        assertEquals(original.getStringAnnotations(0, original.length), styled.getStringAnnotations(0, styled.length))
        assertEquals(original.getLinkAnnotations(0, original.length), styled.getLinkAnnotations(0, styled.length))
        assertEquals(listOf(null, FontFamily.Serif, FontFamily.Monospace), styled.spanStyles.map { it.item.fontFamily })
        assertEquals(listOf(0 to 4, 0 to 1, 1 to 4), styled.spanStyles.map { it.start to it.end })
    }

    @Test fun `only the overridden language is changed`() {
        val value = AnnotatedString("帖子 Post")
        assertSame(value, ScriptFontFamilies().apply(value))
        val latin = ScriptFontFamilies(latin = FontFamily.Serif).apply(value).spanStyles.single()
        assertEquals(3, latin.start)
        assertEquals(7, latin.end)
    }
}
