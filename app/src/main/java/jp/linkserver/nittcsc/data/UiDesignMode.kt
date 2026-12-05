package jp.linkserver.nittcsc.data

enum class UiDesignMode {
    MATERIAL_3,
    MATERIAL_3_EXPRESSIVE;

    companion object {
        // v2.0.0以降の標準デザイン。明示的な選択が保存されていない場合（新規インストール、
        // 選択肢が非表示だったv1.1.x以前からの更新、データ消去後）はこの値を使う。
        val DEFAULT: UiDesignMode = MATERIAL_3_EXPRESSIVE

        fun fromStoredValue(value: String?): UiDesignMode =
            entries.firstOrNull { it.name == value } ?: DEFAULT
    }
}
