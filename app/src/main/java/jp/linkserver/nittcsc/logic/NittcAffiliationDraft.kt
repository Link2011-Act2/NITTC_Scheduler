package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.data.NittcProfileEntity
import jp.linkserver.nittcsc.data.NittcProgram
import jp.linkserver.nittcsc.data.validateProfile

/** 学校と所属の設定で編集中の1年度分の所属。学年・組／コース・属性の選択は既存の所属ピッカーと同じ。 */
internal data class NittcAffiliationDraft(
    val selection: NittcAffiliationSelection = NittcAffiliationSelection(),
    val dd: Boolean = false,
    val international: Boolean = false
) {
    val complete: Boolean get() = selection.classId != null

    /** 組・コースが未選択なら null。保存済みの追加属性は引き継ぐ。 */
    fun toProfile(year: Int, stored: NittcProfileEntity?): NittcProfileEntity? = selection.classId?.let { classId ->
        NittcProfileEntity(year, NittcProgram.UNDERGRADUATE.name, selection.grade, classId, dd, international,
            stored?.additionalAttributesJson ?: "[]")
    }

    companion object {
        fun of(profile: NittcProfileEntity?): NittcAffiliationDraft {
            val undergraduate = profile?.takeIf { it.program == NittcProgram.UNDERGRADUATE.name }
            return NittcAffiliationDraft(NittcAffiliationSelection.fromProfile(undergraduate?.grade, undergraduate?.classId),
                profile?.isDd ?: false, profile?.isInternational ?: false)
        }
    }
}

internal fun NittcProfileEntity?.validUndergraduateFor(year: Int): NittcProfileEntity? =
    this?.takeIf { it.academicYear == year && it.program == NittcProgram.UNDERGRADUATE.name &&
        runCatching { it.validateProfile() }.isSuccess }

/** 対象年度に所属があればその値を使い、未設定のときだけ直前年度から進級後の入力値を作る。 */
internal fun yearAffiliationDraft(year: Int, stored: NittcProfileEntity?, previous: NittcProfileEntity?): NittcAffiliationDraft {
    if (stored != null) return NittcAffiliationDraft.of(stored.validUndergraduateFor(year))
    val prior = previous.validUndergraduateFor(year - 1) ?: return NittcAffiliationDraft()
    val draft = NittcAffiliationDraft.of(prior)
    return draft.copy(selection = draft.selection.withGrade((prior.grade + 1).coerceAtMost(5)))
}

/**
 * 編集した年度のうち、保存済みの内容から変わった所属だけを返す。未完成の年度と変更のない年度は書き込まない。
 * 年度ごとに独立して扱うため、来年度や過去の所属を編集しても現在の所属は変わらない。
 */
internal fun changedNittcProfiles(drafts: Map<Int, NittcAffiliationDraft>, stored: List<NittcProfileEntity>): List<NittcProfileEntity> =
    drafts.toSortedMap().mapNotNull { (year, draft) ->
        val before = stored.singleOrNull { it.academicYear == year }
        draft.toProfile(year, before)?.takeIf { it != before }
    }
