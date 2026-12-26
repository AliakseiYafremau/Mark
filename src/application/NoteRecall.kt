package application

import domain.Note
import domain.NoteTags

/** Local candidate retrieval. The Assistant supplies semantic associations and query variants. */
class NoteRecall(private val notes: NoteRepository) {
    fun tagCatalog(): List<String> = NoteTags.normalize(notes.list().flatMap { it.tags }).sorted()

    fun search(
        query: String = "",
        keywords: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        tagMode: String = "broad",
        limit: Int = 10,
        offset: Int = 0,
    ): NoteRecallPage {
        require(tagMode in setOf("broad", "any", "all")) { "tagMode must be broad, any or all." }
        require(limit in 1..50) { "limit must be between 1 and 50." }
        require(offset >= 0) { "offset must not be negative." }
        val selectedTags = NoteTags.normalize(tags)
        val phrase = NoteTags.normalizeText(query)
        val terms = (listOf(phrase) + keywords.map(NoteTags::normalizeText))
            .flatMap { WORD.findAll(it).map { word -> word.value }.toList() }
            .filterNot { it in STOP_WORDS }.distinct()
        require(terms.isNotEmpty() || selectedTags.isNotEmpty()) { "Provide query, keywords or tags." }
        require(tagMode == "broad" || selectedTags.isNotEmpty()) { "Strict tag filters require tags." }

        val ranked = notes.list().mapNotNull { note ->
            val text = NoteTags.normalizeText(note.text)
            val noteTags = NoteTags.normalize(note.tags)
            val matchedTags = selectedTags.count { it in noteTags }
            val termMatches = terms.count { term -> text.contains(term) || noteTags.any { it.contains(term) } }
            val selected = when (tagMode) {
                "any" -> matchedTags > 0
                "all" -> matchedTags == selectedTags.size
                else -> matchedTags > 0 || termMatches > 0
            }
            if (!selected) null else {
                val phraseMatch = phrase.isNotEmpty() && text.contains(phrase)
                note to (matchedTags * 10 + termMatches * 2 + if (phraseMatch) 5 else 0)
            }
        }.sortedWith(compareByDescending<Pair<Note, Int>> { it.second }
            .thenByDescending { it.first.updatedAt }.thenBy { it.first.id })
        val page = ranked.drop(offset).take(limit).map { it.first }
        return NoteRecallPage(
            notes = page,
            total = ranked.size,
            nextOffset = if (offset.toLong() + page.size < ranked.size) offset + page.size else null,
        )
    }

    private companion object {
        val WORD = Regex("[\\p{L}\\p{N}]+")
        // Function words must not make an unrelated note look like a memory match.
        val STOP_WORDS = setOf(
            "а", "в", "во", "и", "из", "к", "на", "о", "об", "по", "с", "со", "у", "что", "как", "для", "это", "я", "мне", "мой", "моя", "мои",
            "a", "an", "the", "and", "or", "in", "on", "at", "to", "of", "for", "is", "are", "i", "my", "me", "what", "how",
            "el", "la", "los", "las", "un", "una", "y", "o", "en", "de", "del", "para", "que", "qué", "mi", "mis",
        )
    }
}

data class NoteRecallPage(val notes: List<Note>, val total: Int, val nextOffset: Int?)
