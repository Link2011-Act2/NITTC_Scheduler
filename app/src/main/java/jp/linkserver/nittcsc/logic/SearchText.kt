package jp.linkserver.nittcsc.logic

import java.text.Normalizer
import java.time.DayOfWeek

private val separators = Regex("""[\s　,，、・/／\-ー_:.：]+""")
private val queryParts = Regex(""""([^"]*)"|[^\s　"]+""")
private val romanGlyphs = Regex("[Ⅰ-ⅿ]+")
private val subjectParts = Regex("[a-z]+|[0-9]+")
private val romanNumber = Regex("m{0,3}(cm|cd|d?c{0,3})(xc|xl|l?x{0,3})(ix|iv|v?i{0,3})")

internal data class SearchTerm(val text: String, val subjectKey: String, val exact: Boolean) {
    // 「iv」で civil などの英単語の一部も検索できるようにする。
    val literalPart = text.takeIf { it != subjectKey && it.all { c -> c in 'a'..'z' } }
}

/** 閉じていない引用符は読み飛ばし、入力中の語を通常の部分一致として扱う。 */
internal fun tokenizeSearchQuery(query: String): List<SearchTerm> {
    val input = query.replace('＂', '"').replace('“', '"').replace('”', '"')
    return queryParts.findAll(input).mapNotNull { match ->
        val quoted = match.groups[1]
        val value = foldSubject(quoted?.value ?: match.value)
        val text = value.replace(separators, "")
        if (text.isBlank()) null else SearchTerm(text, subjectSearchKey(value), quoted != null)
    }.toList()
}

private fun foldSubject(value: String): String {
    // EnglishⅡ のように英字に続く数字の境界を NFKC の前に残す。
    val spaced = romanGlyphs.replace(value.trim(), " $0 ")
    return Normalizer.normalize(spaced, Normalizer.Form.NFKC).lowercase()
}

private fun normalizeSearchText(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase().replace(separators, "")

private fun romanValue(number: String): Int {
    var total = 0
    var previous = 0
    for (index in number.indices.reversed()) {
        val value = when (number[index]) {
            'i' -> 1
            'v' -> 5
            'x' -> 10
            'l' -> 50
            'c' -> 100
            'd' -> 500
            else -> 1000
        }
        total += if (value < previous) -value else value
        previous = value
    }
    return total
}

// 区切りを消す前に英字の連続部分全体を判定する。数字は両端を囲み、1 が 10 や 21 に一致するのを防ぐ。
private fun subjectSearchKey(folded: String): String = subjectParts.replace(folded) { match ->
    val part = match.value
    val number = when {
        part[0].isDigit() -> part.trimStart('0').ifEmpty { "0" }
        // C言語、MIX など、科目名の先頭の英字を大きな番号に読み替えない。
        match.range.first == 0 && part.any { it in "lcdm" } -> return@replace part
        romanNumber.matches(part) -> romanValue(part).toString()
        else -> return@replace part
    }
    "\u0001$number\u0002"
}.replace(separators, "")

internal class SearchText(subject: String, vararg fields: String) {
    private val subjectKey = subjectSearchKey(foldSubject(subject))
    private val values = fields.map(::normalizeSearchText)

    fun matches(terms: List<SearchTerm>): Boolean = terms.all { term ->
        if (term.exact) {
            subjectKey == term.subjectKey || term.text in values
        } else {
            subjectKey.contains(term.subjectKey) ||
                (term.literalPart != null && subjectKey.contains(term.literalPart)) ||
                values.any { it.contains(term.text) }
        }
    }
}

internal fun daySearchFields(day: DayOfWeek): Array<String> {
    val short = "月火水木金土日"[day.value - 1].toString()
    return arrayOf(short + "曜日", short + "曜", short)
}
