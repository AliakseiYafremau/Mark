package domain

import java.text.Normalizer
import java.util.Locale

object NoteTags {
    fun normalize(tags: List<String>): List<String> = tags.map(::normalizeText)
        .filter { it.isNotBlank() }
        .distinct()

    fun normalizeText(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC)
        .trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
}
