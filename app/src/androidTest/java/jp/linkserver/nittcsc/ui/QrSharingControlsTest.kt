package jp.linkserver.nittcsc.ui

import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.*
import jp.linkserver.nittcsc.logic.LargeQrFrames
import jp.linkserver.nittcsc.logic.QrDisplaySpeed
import jp.linkserver.nittcsc.qr.QrShareMedia
import jp.linkserver.nittcsc.ui.theme.AppTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File

@RunWith(Parameterized::class)
class QrSharingControlsTest(private val mode: UiDesignMode) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun modes() = listOf(UiDesignMode.MATERIAL_3, UiDesignMode.MATERIAL_3_EXPRESSIVE)
    }
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int) = context.getString(id)
    private fun capture(node: SemanticsNodeInteraction, name: String) {
        val dir = File(context.getExternalFilesDir(null), "sherum-ui").apply { mkdirs() }
        val bitmap = if (android.os.Build.VERSION.SDK_INT >= 28) node.captureToImage().asAndroidBitmap()
            else requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        File(dir, "$mode-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun attachmentChoiceAndSystemBackRequireAnExplicitDecision() {
        var open by mutableStateOf(true)
        var supported by mutableStateOf(true)
        val decisions = mutableListOf<Boolean>()
        compose.setContent {
            AppTheme(mode, darkTheme = mode == UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) {
                if (open) {
                    val ref = TaskAttachment("sample", "application/octet-stream",
                        if (supported) 1024 * 1024L else LargeQrFrames.MAX_BYTES, "a".repeat(64))
                    val choice = QrAttachmentChoice(QrShareSelection(2026, emptySet()), QrSharePayload(2026, emptySet(), 10, 1),
                        LargeQrPackage.Layout(byteArrayOf(0), listOf(ref)))
                    AttachmentChoiceDialog(choice, { decisions += it; open = false }, { open = false })
                }
            }
        }
        val exclude = compose.onNodeWithText(text(R.string.qrf_exclude))
        val include = compose.onNodeWithText(text(R.string.qrf_include))
        val top = exclude.getUnclippedBoundsInRoot()
        val bottom = include.getUnclippedBoundsInRoot()
        assertTrue(top.bottom <= bottom.top)
        assertEquals(top.right - top.left, bottom.right - bottom.left)
        compose.onNodeWithText(text(R.string.btn_cancel)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.qr_display_speed)).assertDoesNotExist()
        capture(compose.onNode(isDialog()), "choice")
        Espresso.pressBack()
        compose.runOnIdle { assertFalse(open); assertTrue(decisions.isEmpty()); open = true }
        exclude.performClick()
        compose.runOnIdle { open = true }
        include.performClick()
        compose.runOnIdle { supported = false; open = true }
        include.assertIsNotEnabled()
        exclude.assertIsEnabled()
        assertEquals(listOf(false, true), decisions)
    }

    @Test fun cameraControlsStayInPlaceForLargeTransferProgress() {
        var large by mutableStateOf(false)
        var cancelled = false
        compose.setContent {
            AppTheme(mode, darkTheme = false, dynamicColor = false) {
                QrScannerChrome(visual = jp.linkserver.nittcsc.logic.QrScannerVisualState(
                    jp.linkserver.nittcsc.logic.QrScannerPhase.Receiving, null, 2, if (large) 34953 else 7),
                    largeFrame = if (large) 2 else null, onCancelLarge = { cancelled = true },
                    preview = null, active = false, fragmentSession = Unit, receivedFragmentIndices = setOf(0, 2),
                    fragmentReceiptTimes = emptyMap(), hasPermission = true, cameraError = false, loading = false,
                    galleryEnabled = true, backEnabled = true, snackbar = remember { androidx.compose.material3.SnackbarHostState() },
                    onBack = {}, onGallery = {}, onPermission = {}, onRetryCamera = {}) {}
            }
        }
        val gallery = compose.onNodeWithContentDescription(text(R.string.qr_read_image))
        val original = gallery.getUnclippedBoundsInRoot()
        capture(compose.onRoot(), "normal-receive")
        compose.runOnIdle { large = true }
        assertEquals(original, gallery.getUnclippedBoundsInRoot())
        capture(compose.onRoot(), "large-receive")
        compose.onNodeWithText(text(R.string.btn_cancel)).performClick()
        compose.runOnIdle { assertTrue(cancelled) }
    }

    @Test fun shareButtonSpeedAndFrameUseTheSameLayout() {
        val file = File.createTempFile("ui-qr", ".qrf", context.cacheDir).apply { writeBytes(ByteArray(960)) }
        LargeQrFrames.Sender(file).use { sender ->
            var large by mutableStateOf(false)
            var speed by mutableStateOf(QrDisplaySpeed.FAST)
            var shares = 0
            val frame = QrShareMedia.nativeQrBitmap(sender.frame(0)).asImageBitmap()
            compose.setContent {
                AppTheme(mode, darkTheme = mode == UiDesignMode.MATERIAL_3_EXPRESSIVE, dynamicColor = false) {
                    Surface {
                        if (large) LargeQrDisplay(sender, true, speed, { speed = it }, { shares++ })
                        else QrDisplayContent(frame, 0, 2, true, speed, { speed = it }, { shares++ })
                    }
                }
            }
            val share = compose.onNodeWithText(text(R.string.qr_image_share))
            val original = share.getUnclippedBoundsInRoot()
            capture(compose.onRoot(), "normal-qr")
            share.performScrollTo().performClick()
            compose.runOnIdle { large = true }
            compose.waitUntil(10000) { compose.onAllNodesWithContentDescription(context.getString(R.string.qr_part_number, 1, 2)).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithContentDescription(context.getString(R.string.qr_part_number, 2, 2)).fetchSemanticsNodes().isNotEmpty() }
            val current = share.getUnclippedBoundsInRoot()
            assertEquals(original.right - original.left, current.right - current.left)
            capture(compose.onRoot(), "large-qr")
            compose.onNodeWithText(text(R.string.qrf_pause)).performScrollTo().performClick()
            compose.onNode(hasSetTextAction()).performTextReplacement("2")
            compose.onNodeWithText(text(R.string.qrf_jump)).performClick()
            val label = context.getString(R.string.qr_part_number, 2, 2)
            compose.waitUntil(5000) { compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(label).assertExists()
            share.performScrollTo().performClick()
            assertEquals(2, shares)
        }
    }
}
