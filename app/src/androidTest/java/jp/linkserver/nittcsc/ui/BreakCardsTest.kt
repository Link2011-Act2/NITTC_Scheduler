package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.sktjf.SktjfVacation
import jp.linkserver.nittcsc.sktjf.SktjfVacationSource
import jp.linkserver.nittcsc.ui.theme.AppTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class BreakCardsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun material() = exercise(UiDesignMode.MATERIAL_3)
    @Test fun expressive() = exercise(UiDesignMode.MATERIAL_3_EXPRESSIVE)

    @Test fun onlyOfficialDatesAreShownAfterCleanup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val (manual, official) = try {
            runBlocking {
                db.schedulerDao().upsertUsageMode(UsageModeEntity(mode = "NITTC"))
                val repo = SchedulerRepository(db, UiDesignPreferences(context))
                val start = LocalDate.parse("2026-12-21")
                val end = LocalDate.parse("2026-12-25")
                repo.upsertLongBreak(null, "冬休み", start, end)
                repo.upsertLongBreak(null, "冬期休業", start.minusDays(2), end.plusDays(2))
                val source = SktjfVacationSource("calendar.pdf", null, "a".repeat(64), 1)
                val winter = SktjfVacation("2026-winter", "winter", "冬季休業", start, end, end, null, listOf(source))
                repo.applySchoolVacations("2026.F.1", listOf(winter))
                repo.longBreaksFlow.first() to repo.schoolVacationsFlow.first()
            }
        } finally {
            db.close()
        }
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3, dynamicColor = false) {
                Column { BreakCards(manual, official, false, { _, _, _, _ -> }, {}, { _, _ -> }) }
            }
        }
        compose.onNodeWithText("冬休み: 2026/12/21 - 2026/12/25").assertIsDisplayed()
        compose.onAllNodesWithContentDescription(context.getString(R.string.btn_delete)).assertCountEquals(1)
    }

    private fun exercise(mode: UiDesignMode) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val start = LocalDate.parse("2027-02-20")
        val through = LocalDate.parse("2027-03-31")
        val pending = SchoolVacationPeriod("学年末休業", start, null, through, null)
        val initial = SchoolVacationEntity("2026-year_end", "2026.F.0.Beta", "[]", pending, pending)
        val school = mutableStateOf(initial)
        val personal = mutableStateOf(listOf(LongBreakEntity(8, "旅行", through.plusDays(1), through.plusDays(2))))
        compose.setContent {
            AppTheme(mode, dynamicColor = false) {
                Surface {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BreakCards(personal.value, listOf(school.value), false,
                            { row, name, first, last ->
                                assertEquals(personal.value.single(), row)
                                personal.value = listOf(LongBreakEntity(requireNotNull(row).id, name, first, last))
                            },
                            { personal.value = personal.value - it },
                            { value, edit -> school.value = value.copy(local = edit) })
                    }
                }
            }
        }
        val first = compose.onNodeWithText("春休み: 2027/02/20 - 4月?日")
        val second = compose.onNodeWithText("旅行: 2027/04/01 - 2027/04/02")
        val a = first.assertIsDisplayed().getUnclippedBoundsInRoot()
        val b = second.assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals(a.right - a.left, b.right - b.left)
        assertEquals(8f, (b.top - a.bottom).value, 0.5f)
        fun rename(node: SemanticsNodeInteraction, title: String) {
            node.performClick()
            compose.onNodeWithText(context.getString(R.string.title_edit_break)).assertIsDisplayed()
            compose.onNode(hasSetTextAction()).performTextReplacement(title)
            compose.onNodeWithText(context.getString(R.string.btn_save)).performClick()
            compose.waitForIdle()
        }
        rename(first, "帰省期間")
        assertNull(school.value.local?.end)
        assertEquals(through, school.value.local?.confirmedThrough)
        compose.onNodeWithText("帰省期間: 2027/02/20 - 4月?日").assertIsDisplayed()
        rename(second, "帰省")
        assertEquals(8L, personal.value.single().id)
        assertEquals("帰省", personal.value.single().name)
        fun deleteFirst() {
            compose.onAllNodesWithContentDescription(context.getString(R.string.btn_delete))[0].performClick()
            compose.onNode(isDialog()).assertDoesNotExist()
        }
        deleteFirst()
        assertNull(school.value.local)
        deleteFirst()
        assertTrue(personal.value.isEmpty())
        compose.runOnIdle {
            val final = pending.copy(end = through.plusDays(5), confirmedThrough = through.plusDays(5))
            school.value = initial.copy(revision = "2027.S.0.Beta", base = final, local = final)
        }
        compose.onNodeWithText("春休み: 2027/02/20 - 2027/04/05").assertIsDisplayed()
    }
}
