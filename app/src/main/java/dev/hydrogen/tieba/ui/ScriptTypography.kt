package dev.hydrogen.tieba.ui

import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import dev.hydrogen.tieba.data.AppFont
import dev.hydrogen.tieba.data.FontScript
import dev.hydrogen.tieba.data.FontSelection
import dev.hydrogen.tieba.ui.theme.appFontFamily

internal data class ScriptFontFamilies(val chinese: FontFamily? = null, val latin: FontFamily? = null) {
    val hasOverrides get() = chinese != null || latin != null

    fun apply(value: AnnotatedString): AnnotatedString {
        if (!hasOverrides || value.isEmpty()) return value
        val ranges = scriptRanges(value.text)
        if (ranges.isEmpty()) return value
        return buildAnnotatedString {
            append(value) // Retains existing colors, links and inline-content annotations.
            for (range in ranges) {
                val font = if (range.script == FontScript.Chinese) chinese else latin
                if (font != null) addStyle(SpanStyle(fontFamily = font), range.start, range.end)
            }
        }
    }
}

internal val LocalScriptFonts = staticCompositionLocalOf { ScriptFontFamilies() }

@Composable
internal fun selectScriptFonts(model: TiebaViewModel) = ScriptFontFamilies(
    selectedFontFamily(model, FontScript.Chinese), selectedFontFamily(model, FontScript.Latin),
)

@Composable
private fun selectedFontFamily(model: TiebaViewModel, script: FontScript): FontFamily? = when (val selection = model.scriptFontSettings[script]) {
    is FontSelection.BuiltIn -> if (selection.font == AppFont.Theme) null else appFontFamily(selection.font)
    is FontSelection.Imported -> model.loadedImportedFont(selection.id)
}

@Composable
internal fun scriptFontInputTransformation(): VisualTransformation {
    val families = LocalScriptFonts.current
    return remember(families) {
        if (!families.hasOverrides) VisualTransformation.None
        else VisualTransformation { value -> TransformedText(families.apply(value), OffsetMapping.Identity) }
    }
}

/** Shared text entry point for native pages; use an explicit family to render a single-face specimen. */
@Composable
internal fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    if (fontFamily == null && LocalScriptFonts.current.hasOverrides) {
        val annotated = remember(text) { AnnotatedString(text) }
        Text(annotated, modifier, color, fontSize, fontStyle, fontWeight, null, letterSpacing, textDecoration,
            textAlign, lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout = onTextLayout ?: {}, style = style)
    } else {
        MaterialText(text = text, modifier = modifier, color = color, fontSize = fontSize,
            fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily, letterSpacing = letterSpacing,
            textDecoration = textDecoration, textAlign = textAlign, lineHeight = lineHeight, overflow = overflow,
            softWrap = softWrap, maxLines = maxLines, minLines = minLines, onTextLayout = onTextLayout, style = style)
    }
}

@Composable
internal fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    val families = LocalScriptFonts.current
    val styled = remember(text, fontFamily, families) { if (fontFamily == null) families.apply(text) else text }
    MaterialText(text = styled, modifier = modifier, color = color, fontSize = fontSize,
        fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily, letterSpacing = letterSpacing,
        textDecoration = textDecoration, textAlign = textAlign, lineHeight = lineHeight, overflow = overflow,
        softWrap = softWrap, maxLines = maxLines, minLines = minLines, inlineContent = inlineContent,
        onTextLayout = onTextLayout, style = style)
}
