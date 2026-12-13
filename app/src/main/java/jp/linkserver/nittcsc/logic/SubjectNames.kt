package jp.linkserver.nittcsc.logic

import java.text.Normalizer
import java.util.Locale

/** Convert only Roman numeral glyphs, without changing the stored or displayed name. */
fun normalizeSubjectRomanNumerals(value: String): String {
    val first = value.indexOfFirst { it in '\u2160'..'\u217f' }
    if (first < 0) return value
    return buildString(value.length) {
        append(value, 0, first)
        for (i in first until value.length) {
            val character = value[i]
            if (character in '\u2160'..'\u217f') {
                append(Normalizer.normalize(character.toString(), Normalizer.Form.NFKC))
            } else {
                append(character)
            }
        }
    }
}

/** Exact identity matching; unlike general search, this does not fold unrelated characters. */
fun subjectIdentityKey(value: String): String = normalizeSubjectRomanNumerals(value).trim().lowercase(Locale.ROOT)
fun sameSubject(left: String, right: String): Boolean = subjectIdentityKey(left) == subjectIdentityKey(right)
fun subjectContains(value: String, query: String): Boolean = subjectIdentityKey(value).contains(subjectIdentityKey(query))
