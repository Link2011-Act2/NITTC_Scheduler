package jp.linkserver.nittcsc.data

// API 26 の SQLite でも DROP COLUMN を使わず、59 以前の構成を再現する。
internal fun rebuildLegacySourceTable(sql: android.database.sqlite.SQLiteDatabase) {
    sql.execSQL("DROP TABLE school_calendar_revisions")
    sql.execSQL("ALTER TABLE sktjf_source_state RENAME TO old_source")
    sql.execSQL("""CREATE TABLE sktjf_source_state (
        academicYear INTEGER NOT NULL, term TEXT NOT NULL, classId TEXT NOT NULL, revision TEXT NOT NULL,
        baselineJson TEXT NOT NULL, requiresRelinking INTEGER NOT NULL, linksJson TEXT NOT NULL,
        PRIMARY KEY(academicYear, term, classId))""")
    sql.execSQL("""INSERT INTO sktjf_source_state SELECT academicYear, term, classId, revision,
        baselineJson, requiresRelinking, linksJson FROM old_source""")
    sql.execSQL("DROP TABLE old_source")
}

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
