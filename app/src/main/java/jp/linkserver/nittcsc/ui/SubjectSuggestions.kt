package jp.linkserver.nittcsc.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import jp.linkserver.nittcsc.logic.SearchText
import jp.linkserver.nittcsc.logic.subjectIdentityKey
import jp.linkserver.nittcsc.logic.tokenizeSearchQuery

@Composable
internal fun rememberSubjectSuggestions(
    suggestions: List<String>,
    query: String,
    preserveOrder: Boolean = false
): List<String> {
    val candidates = remember(suggestions, preserveOrder) {
        val names = suggestions.map { it.trim() }.filter { it.isNotBlank() }.distinctBy(::subjectIdentityKey)
        (if (preserveOrder) names else names.sorted()).map { it to SearchText(it) }
    }
    return remember(candidates, query) {
        val terms = tokenizeSearchQuery(query)
        candidates.asSequence().filter { it.second.matches(terms) }.take(8).map { it.first }.toList()
    }
}
