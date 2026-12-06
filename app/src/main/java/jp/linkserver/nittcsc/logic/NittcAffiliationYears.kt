package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcYearTransitionEntity
import jp.linkserver.nittcsc.data.SchedulerUsageMode
import java.time.LocalDate

/**
 * 学校と所属の設定で使う、年度別の所属の分類。データは移動・複製せず、現在の年度との関係だけで分ける。
 * 年度は [academicYearForDate]（4月1日始まり）で決まり、年度が変わると旧年度の所属は自動的に過去の所属になる。
 */
internal data class NittcAffiliationOverview(
    val currentYear: Int,
    val current: NittcProfileEntity?,
    /** 現在の年度より前の所属。新しい年度から順に並べる。 */
    val past: List<NittcProfileEntity>,
    /** 事前設定の対象になる直近の次年度。範囲外なら null。 */
    val nextYear: Int?,
    val next: NittcProfileEntity?
)

internal fun nittcAffiliationOverview(profiles: List<NittcProfileEntity>, today: LocalDate): NittcAffiliationOverview {
    val year = academicYearForDate(today)
    val nextYear = (year + 1).takeIf { it <= 9998 }
    return NittcAffiliationOverview(
        currentYear = year,
        current = profiles.singleOrNull { it.academicYear == year },
        past = profiles.filter { it.academicYear < year }.sortedByDescending { it.academicYear },
        nextYear = nextYear,
        next = nextYear?.let { target -> profiles.singleOrNull { it.academicYear == target } }
    )
}

/**
 * 来年度の所属を事前設定できるか。原則として年度末の1月1日から（学年度の後半の1〜3月）。
 * それより前でも、次年度の時間割の先行配信を検出していれば設定できる。設定済みなら再編集できるよう常に開ける。
 */
internal fun nextYearAffiliationAvailable(today: LocalDate, upcomingAnnounced: Boolean, profiles: List<NittcProfileEntity>): Boolean {
    val overview = nittcAffiliationOverview(profiles, today)
    if (overview.nextYear == null) return false
    return today.monthValue in 1..3 || upcomingAnnounced || overview.next != null
}

/** 過去の所属として追加できる年度。現在・未来の年度と登録済みの年度は除く。新しい年度から順に並べる。 */
internal fun pastAffiliationYearChoices(currentYear: Int, registeredYears: Set<Int>, span: Int = 10): List<Int> =
    ((currentYear - 1) downTo maxOf(1900, currentYear - span)).filter { it !in registeredYears }

/** 配信の検出から開いた進路確認がまだ必要か。所属を設定済み、または卒業済みなら不要。 */
internal fun nittcYearOfferStillNeeded(year: Int, mode: String?, profiles: List<NittcProfileEntity>,
    transitions: List<NittcYearTransitionEntity>): Boolean =
    mode == SchedulerUsageMode.NITTC.name && profiles.none { it.academicYear == year } && !nittcGraduatedForYear(year, profiles, transitions)
