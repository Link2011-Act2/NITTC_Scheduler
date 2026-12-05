package jp.linkserver.nittcsc.logic

/** 「、」「，」「,」区切りの担当教員欄を名前ごとに分ける。 */
fun splitTeacherNames(teacher: String): List<String> = teacher
    .replace('，', '、')
    .replace(',', '、')
    .split('、')
    .map { it.trim() }
    .filter { it.isNotBlank() }

/**
 * 担当教員の表示候補を、情報量の多い順に返す。
 * 先頭は全員の名前で、以降は表示する人数を1人ずつ減らして残りを [others] でまとめた形。
 * 呼び出し側は表示幅に収まる最初の候補を使う。
 */
fun teacherSummaryCandidates(teacher: String, others: (shown: String, hiddenCount: Int) -> String): List<String> {
    val names = splitTeacherNames(teacher)
    if (names.size <= 1) return listOf(names.firstOrNull() ?: teacher.trim())
    return buildList {
        add(names.joinToString("、"))
        for (shown in names.size - 1 downTo 1) {
            add(others(names.take(shown).joinToString("、"), names.size - shown))
        }
    }
}
