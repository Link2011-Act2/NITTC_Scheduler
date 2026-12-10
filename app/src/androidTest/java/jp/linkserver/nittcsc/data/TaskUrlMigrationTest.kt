package jp.linkserver.nittcsc.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test

class TaskUrlMigrationTest {
    @Test fun addsNullableColumnToBothExistingTables() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .callback(object : SupportSQLiteOpenHelper.Callback(61) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    for (table in listOf("tasks", "plans")) {
                        db.execSQL("CREATE TABLE $table (id INTEGER PRIMARY KEY, title TEXT NOT NULL)")
                        db.execSQL("INSERT INTO $table VALUES (17, '移行前')")
                    }
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            val db = helper.writableDatabase
            AppDatabase.MIGRATION_61_62.migrate(db)
            AppDatabase.MIGRATION_62_63.migrate(db)
            for (table in listOf("tasks", "plans")) {
                db.query("SELECT id, title, submissionUrl, attachments FROM $table").use { rows ->
                    assertTrue(rows.moveToFirst())
                    assertEquals(17, rows.getInt(0))
                    assertEquals("移行前", rows.getString(1))
                    assertTrue(rows.isNull(2))
                    assertEquals("[]", rows.getString(3))
                }
            }
        }
    }
}
