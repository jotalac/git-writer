package dev.jotalac.feature.editor.ui.components.editor_find

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Where [findAll] found the query in the note's text - [start, end). */
data class FindMatch(
    val start: Int,
    val end: Int,
)


fun findAll(text: String, query: String, ignoreCase: Boolean = true): List<FindMatch> {
    if (query.isEmpty()) return emptyList()

    val result = mutableListOf<FindMatch>()
    var from = 0
    while (true) {
        val found = text.indexOf(query, startIndex = from, ignoreCase = ignoreCase)
        if (found == -1) break
        result.add(FindMatch(found, found + query.length))
        from = found + query.length
    }
    return result
}

/** State for the editor's find bar (Ctrl+F) and its replace row (Ctrl+R). */
@Stable
class MarkdownFindState {
    var isEnabled by mutableStateOf(true)
    var isOpen by mutableStateOf(false)
        private set
    var query by mutableStateOf("")
        private set
    var matches by mutableStateOf<List<FindMatch>>(emptyList())
        private set
    var currentIndex by mutableStateOf(0)
        private set
    var isReplaceShown by mutableStateOf(false)
        private set
    var replacement by mutableStateOf("")
        private set

    val currentMatch: FindMatch? get() = matches.getOrNull(currentIndex)

    fun open(withReplace: Boolean = false) {
        isOpen = true
        if (withReplace) isReplaceShown = true
    }

    fun close() {
        isOpen = false
        query = ""
        matches = emptyList()
        currentIndex = 0
        isReplaceShown = false
        replacement = ""
    }

    fun toggleReplace() {
        isReplaceShown = !isReplaceShown
    }

    fun updateReplacement(newReplacement: String) {
        replacement = newReplacement
    }

    fun updateQuery(newQuery: String, text: String) {
        query = newQuery
        matches = findAll(text, newQuery)
        currentIndex = 0
    }

    // the note was edited while searching - the matches move with the text, the current one stays where it was
    fun updateText(text: String) {
        if (query.isEmpty()) return
        matches = findAll(text, query)
        currentIndex = currentIndex.coerceIn(0, (matches.size - 1).coerceAtLeast(0))
    }

    fun findNext(): FindMatch? {
        if (matches.isEmpty()) return null
        currentIndex = (currentIndex + 1) % matches.size
        return matches[currentIndex]
    }

    fun findPrevious(): FindMatch? {
        if (matches.isEmpty()) return null
        currentIndex = (currentIndex - 1 + matches.size) % matches.size
        return matches[currentIndex]
    }

    // text with the current match replaced with the replace word - null when nothing matches
    fun replaceCurrent(text: String): String? {
        updateText(text)
        val match = currentMatch ?: return null

        val newText = text.replaceRange(match.start, match.end, replacement)
        val replacedEnd = match.start + replacement.length
        matches = findAll(newText, query)
        currentIndex = matches.indexOfFirst { it.start >= replacedEnd }.takeIf { it != -1 } ?: 0
        return newText
    }

    // text with every match replaced, or null without a match.
    fun replaceAll(text: String): String? {
        val all = findAll(text, query)
        if (all.isEmpty()) return null

        val newText = buildString {
            var copiedUntil = 0
            for ((start, end) in all) {
                append(text, copiedUntil, start)
                append(replacement)
                copiedUntil = end
            }
            append(text, copiedUntil, text.length)
        }
        matches = findAll(newText, query)
        currentIndex = 0
        return newText
    }
}
