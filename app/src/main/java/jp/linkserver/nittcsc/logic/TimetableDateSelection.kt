package jp.linkserver.nittcsc.logic

import java.time.LocalDate

/** 選択日の通知と Pager の着地を区別する。週末の初期表示だけは選択日と表示日が異なる。 */
internal class TimetableDateSelection(
    initialDate: LocalDate,
    private val navigationBase: (LocalDate) -> LocalDate
) {
    private var observed = initialDate
    private var selected = initialDate
    var pageDate = navigationBase(initialDate)
        private set

    fun moveTo(selectedDate: LocalDate, requestedDate: LocalDate?): Boolean {
        val external = selectedDate.takeIf { it != observed && it != selected }
        observed = selectedDate
        // ボタンは選択日と同じ日を指していても、進行中の移動を取り消す。
        selected = requestedDate ?: external ?: return false
        pageDate = navigationBase(selected)
        return true
    }

    fun settle(date: LocalDate): Boolean {
        if (date == pageDate) return false
        selected = date
        pageDate = date
        return true
    }
}
