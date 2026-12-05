package dev.hydrogen.tieba.data

internal enum class FontScript(val label: String) { Chinese("中文"), Latin("英文") }

internal sealed interface FontSelection {
    data class BuiltIn(val font: AppFont) : FontSelection
    data class Imported(val id: String) : FontSelection

    fun encode(): String = when (this) {
        is BuiltIn -> font.name
        is Imported -> "imported:$id"
    }

    companion object {
        val Default = BuiltIn(AppFont.Theme)
        private val importedKey = Regex("imported:([0-9a-f]{64})")

        fun decode(value: String?): FontSelection =
            value?.let(importedKey::matchEntire)?.groupValues?.get(1)?.let(::Imported)
                ?: BuiltIn(AppFont.fromStored(value))
    }
}

internal data class ScriptFontSettings(
    val chinese: FontSelection = FontSelection.Default,
    val latin: FontSelection = FontSelection.Default,
) {
    operator fun get(script: FontScript): FontSelection = when (script) {
        FontScript.Chinese -> chinese
        FontScript.Latin -> latin
    }

    fun change(script: FontScript, selection: FontSelection): ScriptFontSettings = when (script) {
        FontScript.Chinese -> copy(chinese = selection)
        FontScript.Latin -> copy(latin = selection)
    }

    fun resetImportedIf(unavailable: (String) -> Boolean): ScriptFontSettings {
        fun keep(selection: FontSelection): FontSelection =
            if (selection is FontSelection.Imported && unavailable(selection.id)) FontSelection.Default else selection
        return ScriptFontSettings(keep(chinese), keep(latin))
    }

    companion object {
        fun restore(legacy: String?, chinese: String?, latin: String?) =
            ScriptFontSettings(FontSelection.decode(chinese ?: legacy), FontSelection.decode(latin ?: legacy))
    }
}
