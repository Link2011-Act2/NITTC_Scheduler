package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jp.linkserver.nittcsc.data.ResolvedLesson
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.ui.theme.AppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WeekLessonTextTest {
    @get:Rule val compose = createComposeRule()

    @Test fun matchesSeparateTextFieldsAcrossChangesAndFontScales() {
        val reference = mutableStateOf(false)
        val large = mutableStateOf(false)
        val lesson = mutableStateOf(ResolvedLesson("電気工学", "佐藤先生", "第1教室"))
        val memo = mutableStateOf("実習の準備")
        compose.setContent {
            AppTheme(UiDesignMode.MATERIAL_3_EXPRESSIVE, darkTheme = large.value, dynamicColor = false) {
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, if (large.value) 1.8f else 1f),
                    LocalLayoutDirection provides if (large.value) LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    val colors = MaterialTheme.colorScheme
                    val label = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                    val styles = WeekCellStyles(
                        MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface, fontWeight = FontWeight.Bold),
                        label.copy(color = colors.onSurfaceVariant),
                        label.copy(color = colors.onSurface.copy(alpha = 0.8f)),
                        label.copy(color = colors.onSurface.copy(alpha = 0.8f), fontSize = 8.sp)
                    )
                    val measurer = rememberTextMeasurer()
                    val current = lesson.value
                    Box(Modifier.size(52.dp, 116.dp).background(colors.surface).semantics(mergeDescendants = true) {}.testTag("cell")) {
                        if (reference.value) {
                            BasicText(current.subject, style = styles.subject, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Column(Modifier.align(Alignment.BottomStart)) {
                                BasicText(memo.value, style = styles.memo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                BasicText(current.teacher, style = styles.teacher, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                BasicText(current.location.orEmpty(), style = styles.room, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            WeekLessonText(current, memo.value, styles, measurer)
                        }
                    }
                }
            }
        }
        val node = compose.onNodeWithTag("cell")
        for (expanded in listOf(false, true, false)) {
            compose.runOnIdle {
                large.value = expanded
                reference.value = false
                if (expanded) {
                    lesson.value = ResolvedLesson("精密機械工学", "渡辺先生", "実習室")
                    memo.value = "次回までに提出する資料"
                }
            }
            val current = lesson.value
            node.assertTextEquals(current.subject, memo.value, current.teacher, current.location.orEmpty())
            val actual = node.captureToImage().asAndroidBitmap()
            compose.runOnIdle { reference.value = true }
            val expected = node.captureToImage().asAndroidBitmap()
            assertTrue("fontScale enlarged=$expanded", actual.sameAs(expected))
        }
    }
}
