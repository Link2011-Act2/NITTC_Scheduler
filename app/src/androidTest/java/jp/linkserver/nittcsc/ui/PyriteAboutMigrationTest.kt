package jp.linkserver.nittcsc.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.TrickuildMetadata
import jp.linkserver.nittcsc.data.UiDesignMode
import jp.linkserver.nittcsc.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** Offline About rendering and host callbacks; never requests GitHub or installs an update. */
@RunWith(Parameterized::class)
class PyriteAboutMigrationTest(
    private val mode: UiDesignMode, private val dark: Boolean,
    private val dynamic: Boolean, private val fontScale: Float
) {
    @get:Rule val compose = createComposeRule()

    @Test fun metadataDialogsAndUpdateActionsRemainReachable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val englishResources = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) },
        ).resources
        fun text(id: Int) = englishResources.getString(id)
        var backs = 0
        var oss = 0
        var checks = 0
        var cardColor = 0
        val updateState = androidx.compose.runtime.mutableStateOf(jp.linkserver.goldy.GoldyState())
        var densityScale = 1f
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalResources provides englishResources,
            ) {
                AppTheme(mode, darkTheme = dark, dynamicColor = dynamic) {
                    val colors = MaterialTheme.colorScheme
                    SideEffect {
                        cardColor = (if (dark) colors.surfaceContainerHigh else colors.surfaceContainerLowest).toArgb()
                        densityScale = density.density
                    }
                    AboutScreen(onBack = { backs++ }, onCheckForUpdates = {
                        checks++
                        jp.linkserver.goldy.CheckOutcome.UpToDate.also { updateState.value = jp.linkserver.goldy.GoldyState(lastOutcome = it) }
                    }, updateState = updateState.value, onOssLicenses = { oss++ })
                }
            }
        }
        fun capture(part: String) {
            compose.mainClock.advanceTimeBy(1_200)
            compose.waitForIdle()
            val end = SystemClock.uptimeMillis() + 400
            compose.waitUntil(timeoutMillis = 2_000) { SystemClock.uptimeMillis() >= end }
            val phase = InstrumentationRegistry.getArguments().getString("migrationPhase", "after")
            val dir = File(context.getExternalFilesDir(null), "pyrite-migration/$phase").apply { mkdirs() }
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            File(dir, "about-${mode.name}-$dark-$dynamic-$fontScale-$part.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
        compose.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()
        capture("top")
        compose.onNodeWithText(text(R.string.about_overview_channel_title)).performScrollTo().performClick()
        compose.onNodeWithText(text(android.R.string.ok)).performClick()
        compose.onNodeWithText(text(R.string.about_simple_version_title)).performScrollTo().performClick()
        compose.onNodeWithText("バージョン詳細").assertIsDisplayed()
        compose.onNodeWithText("コードネーム").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Version details").assertDoesNotExist()
        compose.onNodeWithTag("version_details_codename").performScrollTo().assertTextEquals(TrickuildMetadata.CODE_NAME)
        compose.onNodeWithTag("version_details_personality").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("version_details_build").performScrollTo().assertTextEquals(TrickuildMetadata.BUILD_NUMBER)
        compose.onNodeWithText(text(android.R.string.ok)).performClick()
        compose.onNodeWithText(text(R.string.about_update_check_button)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.about_update_latest)).performScrollTo().assertIsDisplayed()
        capture("update")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val openedUrls = CopyOnWriteArrayList<String>()
        val links = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW) return null
                openedUrls += intent.dataString.orEmpty()
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(links)
        try {
            compose.onNodeWithText(text(R.string.about_support_open_site)).performScrollTo().performClick()
            val titleBounds = compose.onNodeWithText(text(R.string.about_support_github_title))
                .fetchSemanticsNode().boundsInRoot
            val pixels = compose.onRoot().captureToImage().toPixelMap()
            assertEquals("About cards must follow the selected light/dark theme", cardColor,
                pixels[(titleBounds.left - 14 * densityScale).toInt(), titleBounds.center.y.toInt()].toArgb())
            compose.onNodeWithText(text(R.string.about_support_open_twitter)).performScrollTo().performClick()
            capture("support")
            compose.runOnIdle {
                assertEquals(listOf(text(R.string.about_support_site_url), text(R.string.about_support_twitter_url)), openedUrls)
            }
        } finally {
            instrumentation.removeMonitor(links)
        }
        compose.onNodeWithText(text(R.string.about_oss_open)).performScrollTo().performClick()
        capture("actions")
        compose.onNodeWithContentDescription(text(R.string.cd_back)).performClick()
        compose.runOnIdle { assertEquals(1, checks); assertEquals(1, oss); assertEquals(1, backs) }
    }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0},dark={1},dynamic={2},font={3}")
        fun cases(): List<Array<Any>> = buildList {
            for (mode in UiDesignMode.entries) for (dark in listOf(false, true)) for (dynamic in listOf(false, true)) {
                add(arrayOf(mode, dark, dynamic, 1f))
            }
            add(arrayOf(UiDesignMode.MATERIAL_3_EXPRESSIVE, false, false, 1.8f))
            add(arrayOf(UiDesignMode.MATERIAL_3, true, false, 1.8f))
        }
    }
}
