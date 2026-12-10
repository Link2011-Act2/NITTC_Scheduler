package jp.linkserver.nittcsc.data

internal fun rebuildLegacyItemTable(sql: android.database.sqlite.SQLiteDatabase, table: String, removeExtraLesson: Boolean = false) {
    require(table == "tasks" || table == "plans")
    val create = sql.rawQuery("SELECT sql FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(table)).use { cursor ->
        check(cursor.moveToFirst()); cursor.getString(0)
    }
    var oldCreate = create.replace(", `submissionUrl` TEXT", "")
        .replace(", `attachments` TEXT NOT NULL DEFAULT '[]'", "")
    if (removeExtraLesson) oldCreate = oldCreate.replace(", `extraLessonId` TEXT", "")
    check(oldCreate != create)
    val oldTable = "${table}_v57_fixture"
    sql.execSQL("ALTER TABLE `$table` RENAME TO `$oldTable`")
    sql.execSQL(oldCreate)
    val columns = sql.rawQuery("PRAGMA table_info(`$table`)", null).use { cursor ->
        val names = mutableListOf<String>()
        while (cursor.moveToNext()) names += "`${cursor.getString(1)}`"
        names.joinToString(", ")
    }
    sql.execSQL("INSERT INTO `$table` ($columns) SELECT $columns FROM `$oldTable`")
    sql.execSQL("DROP TABLE `$oldTable`")
    sql.execSQL("CREATE INDEX IF NOT EXISTS `index_${table}_dueDate` ON `$table` (`dueDate`)")
}
