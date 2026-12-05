package dev.hydrogen.tieba.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptFontSettingsTest {
    private val file = FontSelection.Imported("f".repeat(64))

    @Test fun `existing selections migrate to both languages`() {
        val builtIn = FontSelection.BuiltIn(AppFont.WenKai)
        assertEquals(ScriptFontSettings(builtIn, builtIn), ScriptFontSettings.restore("WenKai", null, null))
        assertEquals(ScriptFontSettings(file, file), ScriptFontSettings.restore(file.encode(), null, null))
    }

    @Test fun `explicit per-language settings override the legacy selection independently`() {
        val fonts = ScriptFontSettings.restore("WenKai", "SourceHanSerif", "Inter")
        assertEquals(FontSelection.BuiltIn(AppFont.SourceHanSerif), fonts[FontScript.Chinese])
        assertEquals(FontSelection.BuiltIn(AppFont.Inter), fonts[FontScript.Latin])
        val changed = fonts.change(FontScript.Latin, file)
        assertEquals(fonts[FontScript.Chinese], changed[FontScript.Chinese])
        assertEquals(file, changed[FontScript.Latin])
    }

    @Test fun `removing an imported font preserves the other language unless both share it`() {
        val latin = FontSelection.BuiltIn(AppFont.Lora)
        val settings = ScriptFontSettings(file, latin)
        assertEquals(settings, settings.resetImportedIf { it == "other" })
        assertEquals(ScriptFontSettings(FontSelection.Default, latin), settings.resetImportedIf { it == file.id })
        assertEquals(ScriptFontSettings(), ScriptFontSettings(file, file).resetImportedIf { it == file.id })
        assertEquals(FontSelection.Default, FontSelection.decode("imported:../../other"))
    }
}
