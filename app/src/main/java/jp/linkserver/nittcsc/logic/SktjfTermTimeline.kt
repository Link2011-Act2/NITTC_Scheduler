package jp.linkserver.nittcsc.logic

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 配信時間割の手動取り込みで使う、学期タイムラインの表示計算。
 *
 * 次の3つを別々に扱う。
 * - 選択中の学期：取り込み対象。大きさ（展開表示）で表す。
 * - 推奨学期：初期選択と強調色。選択を変えても変わらない。
 * - 実際の現在の年度・学期：初期表示でどの学期を点状に省略するかを決める。先行配信では切り替わらない。
 *
 * 表示状態は「窓」の左端位置 [anchor]（学期の添字単位の連続値）だけで決まる。
 * 窓の中の学期は縦長の縮小表示（選択中なら展開表示）、窓から離れるほど点状表示を経て画面外へ移る。
 * 配信や取り込みの状態は持たない。
 */
object SktjfTermTimeline {
    /** 片側に並べる点状表示の最大数。 */
    const val MAX_DOTS_PER_SIDE = 4

    /** 窓に収める学期数の上限。広い画面でも縮小表示が並びすぎないようにする。 */
    const val MAX_CAPACITY = 10

    /**
     * 推奨学期。既存の自動確認と同じく「現在の学期」と「次学期（準備）」を対象にし、
     * 次学期の配信があればそれを、なければ現在の学期を推奨する。
     * どちらもない場合は次学期より前で最も新しい配信、それもなければ最も古い配信を推奨する。
     * リビジョン番号や公開日時は使わないため、過去の学期の修正版が出ても推奨は過去へ戻らない。
     */
    fun recommended(published: Collection<SchoolTermRef>, current: SchoolTermRef, semestersEnabled: Boolean): SchoolTermRef? {
        if (published.isEmpty()) return null
        val (currentTarget, nextTarget) = automaticSchoolTermTargets(current, semestersEnabled).map { it.ref }
        return when {
            nextTarget in published -> nextTarget
            currentTarget in published -> currentTarget
            else -> published.filter { it <= nextTarget }.maxOrNull() ?: published.min()
        }
    }

    /** 同じ年度の前期・後期の間ではなく、年度が変わる位置か（[index] の直前に年度の区切りがあるか）。 */
    fun isYearBoundaryBefore(items: List<SchoolTermRef>, index: Int): Boolean =
        index in 1..items.lastIndex && items[index].academicYear != items[index - 1].academicYear

    /**
     * 初期表示の窓の左端。実際の現在の年度より前の学期は点状に省略し、現在の年度以降（先行配信を含む）は窓に入れる。
     * 推奨学期が窓から外れる場合（画面が狭いなど）は推奨学期が窓の右端に来るようにずらす。
     */
    fun initialWindowStart(items: List<SchoolTermRef>, actualCurrentYear: Int, recommendedIndex: Int, capacity: Int): Int {
        if (items.isEmpty()) return 0
        val focus = recommendedIndex.takeIf { it in items.indices } ?: items.lastIndex
        val firstCurrentYear = items.indexOfFirst { it.academicYear >= actualCurrentYear }.takeIf { it >= 0 } ?: items.size
        var start = minOf(firstCurrentYear, focus)
        if (focus > start + capacity - 1) start = focus - capacity + 1
        return start.coerceAtLeast(0)
    }

    /** 窓の左端が取りうる範囲。最も古い学期まで戻れ、初期表示より新しい側へは最新の学期が窓の右端に来るまで進める。 */
    fun anchorRange(count: Int, initialStart: Int, capacity: Int): ClosedFloatingPointRange<Float> =
        0f..maxOf(initialStart, count - capacity, 0).toFloat()

    /** 窓の外側への距離（学期数）。窓の中は0。 */
    fun distanceOutside(index: Int, anchor: Float, capacity: Int): Float =
        maxOf(0f, anchor - index, index - (anchor + capacity - 1))

    /** 縮小表示らしさ。1で縮小表示（窓の中）、0で点状表示。境界で切り替えず距離に応じて連続的に変わる。 */
    fun fullness(distance: Float): Float = (1f - distance).coerceIn(0f, 1f)

    /** 存在感。点状表示の最大数を超える位置で連続的に0になり、画面外へ消える。 */
    fun presence(distance: Float): Float = (MAX_DOTS_PER_SIDE + 1 - distance).coerceIn(0f, 1f)

    /** 描画が必要な学期の範囲。窓と両側の点状表示だけを構成し、長い配信履歴でも負荷を抑える。 */
    fun composedRange(anchor: Float, capacity: Int, count: Int): IntRange {
        if (count == 0) return IntRange.EMPTY
        val first = floor(anchor).toInt() - MAX_DOTS_PER_SIDE - 1
        val last = floor(anchor).toInt() + capacity + MAX_DOTS_PER_SIDE
        return first.coerceAtLeast(0)..last.coerceAtMost(count - 1)
    }

    /** [index] の学期を窓に入れるための左端。すでに窓の中なら動かさない。 */
    fun anchorToReveal(index: Int, anchor: Float, capacity: Int, range: ClosedFloatingPointRange<Float>): Float = when {
        index < anchor -> index.toFloat()
        index > anchor + capacity - 1 -> (index - capacity + 1).toFloat()
        else -> anchor
    }.coerceIn(range)

    /** スクロールを止めた位置。形状が中途半端なまま止まらないよう学期単位にそろえる。 */
    fun snap(anchor: Float, range: ClosedFloatingPointRange<Float>): Float =
        anchor.roundToInt().toFloat().coerceIn(range)

    /**
     * 窓に収める学期数。展開表示1つと両側の点状表示を置いた残りに、縮小表示が何本入るかで決める。
     * 寸法はすべて同じ単位（px）で渡す。
     */
    fun capacity(available: Float, expanded: Float, compact: Float, dot: Float, gap: Float, dotYearGap: Float, barYearGap: Float): Int {
        // 前期・後期が交互に並ぶため、間隔は通常の間隔と年度の区切りの平均で見積もる。点状表示は両側に最大数ずつ置く。
        val reserved = expanded + 2 * MAX_DOTS_PER_SIDE * (dot + (gap + dotYearGap) / 2f)
        val perItem = compact + (gap + barYearGap) / 2f
        val extra = if (perItem <= 0f) 0 else floor(((available - reserved) / perItem).coerceAtLeast(0f)).toInt()
        return (1 + extra).coerceIn(1, MAX_CAPACITY)
    }
}

/**
 * 開発者向けの学期タイムライン検証用設定。表示の検証だけに使い、実際の判定・取得・適用には渡さない。
 */
data class SktjfTimelineSimulation(
    val enabled: Boolean = false,
    val currentYear: Int = 2026,
    val currentTerm: TimetableTerm = TimetableTerm.SECOND,
    val published: Set<SchoolTermRef> = emptySet()
) {
    val current: SchoolTermRef get() = SchoolTermRef(currentYear, currentTerm)

    companion object {
        /** "2026S,2026F" の形式。読めない要素は捨てる。 */
        fun encodePublished(terms: Set<SchoolTermRef>): String =
            terms.sorted().joinToString(",") { "${it.academicYear}${it.sktjfCode}" }

        fun decodePublished(value: String?): Set<SchoolTermRef> =
            value.orEmpty().split(',').mapNotNull { token ->
                val match = Regex("([0-9]{4})([SF])").matchEntire(token.trim()) ?: return@mapNotNull null
                val term = timetableTermFromSktjfCode(match.groupValues[2]) ?: return@mapNotNull null
                SchoolTermRef(match.groupValues[1].toInt(), term)
            }.toSet()
    }
}

/** 学期タイムラインに渡す入力。[simulated] のときは配信の取得・適用を行わない。 */
data class SktjfTimelineInput(val actualCurrent: SchoolTermRef, val published: List<SchoolTermRef>?, val simulated: Boolean)

/**
 * シミュレーションは開発者向けビルドで有効にした場合だけ使う。それ以外は実際の現在と実際の配信一覧をそのまま返す。
 * [actualPublished] は未取得なら null。
 */
fun resolveSktjfTimelineInput(
    simulation: SktjfTimelineSimulation?, developerBuild: Boolean,
    actualCurrent: SchoolTermRef, actualPublished: List<SchoolTermRef>?
): SktjfTimelineInput =
    if (developerBuild && simulation?.enabled == true)
        SktjfTimelineInput(simulation.current, simulation.published.sorted(), simulated = true)
    else SktjfTimelineInput(actualCurrent, actualPublished?.distinct()?.sorted(), simulated = false)
