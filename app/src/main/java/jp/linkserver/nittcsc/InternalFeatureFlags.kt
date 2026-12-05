package jp.linkserver.nittcsc

object InternalFeatureFlags {
    // QRによる一方向のデータ共有（Beta）。保存状態に関係なく入口と処理を無効化できる。
    const val QR_SHARE_BETA = true

    // falseにすると設定項目を隠し、保存済みの選択に関係なく標準Material 3へ戻す。
    const val MATERIAL_3_EXPRESSIVE = true

    // falseにすると新規利用者は学校標準の初期値で直接開始する。
    // 汎用モードの初期設定でA/B・試験時間割を選べるため、有効時はSPECIAL_TIMETABLE_TOGGLESも有効にする。
    const val INITIAL_SETUP = true

    // falseにすると有効/無効スイッチを隠し、起動時にA/B・試験時間割を有効へ戻す（入力済みデータは保持）。
    const val SPECIAL_TIMETABLE_TOGGLES = true

    // falseにすると設定項目を隠し、保存済み設定に関係なく機能を無効化する。
    const val NATURAL_LANGUAGE_TASK_ADD = false

    // タブレット・折りたたみ端末向けの大画面レイアウトをまとめて無効化できる。
    const val ADAPTIVE_LARGE_SCREEN_LAYOUT = true
}
