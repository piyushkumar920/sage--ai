package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.data.update.AppReleaseConfig
import com.example.data.update.AppUpdateEvaluator
import com.example.data.update.AppUpdateRepository
import com.example.data.update.AppUpdateUiState
import com.example.data.update.AppUpdateValidator
import com.example.ui.components.AppUpdateDialog
import com.example.ui.theme.SageTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdatePipelineTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var prefs: PreferencesManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = PreferencesManager(context)
        prefs.clearOptionalUpdateDismissal()
    }

    @Test
    fun evaluator_detectsOptionalUpdateAndRespectsSnooze() {
        val release = AppReleaseConfig(
            latestVersionCode = 5,
            latestVersionName = "1.2.0",
            minSupportedVersionCode = 2,
            forceUpdate = false,
            downloadUrl = "https://github.com/example/sage/releases/latest",
            releaseNotes = "• Faster PDF reading\n• New study tools"
        )

        val firstLaunch = AppUpdateEvaluator.evaluate(
            config = release,
            currentVersionCode = 3,
            currentVersionName = "1.1.0",
            isManual = false,
            isSnoozed = false
        )
        assertTrue(firstLaunch is AppUpdateUiState.OptionalUpdateAvailable)
        assertTrue((firstLaunch as AppUpdateUiState.OptionalUpdateAvailable).isDialogVisible)

        val snoozedLaunch = AppUpdateEvaluator.evaluate(
            config = release,
            currentVersionCode = 3,
            currentVersionName = "1.1.0",
            isManual = false,
            isSnoozed = true
        )
        assertTrue(snoozedLaunch is AppUpdateUiState.OptionalUpdateAvailable)
        assertFalse((snoozedLaunch as AppUpdateUiState.OptionalUpdateAvailable).isDialogVisible)

        val manualCheckOverridesSnooze = AppUpdateEvaluator.evaluate(
            config = release,
            currentVersionCode = 3,
            currentVersionName = "1.1.0",
            isManual = true,
            isSnoozed = true
        )
        assertTrue(manualCheckOverridesSnooze is AppUpdateUiState.OptionalUpdateAvailable)
        assertTrue((manualCheckOverridesSnooze as AppUpdateUiState.OptionalUpdateAvailable).isDialogVisible)
    }

    @Test
    fun evaluator_enforcesMandatoryUpdateWhenBelowMinSupportedOrForceFlagEnabled() {
        val minVersionRelease = AppReleaseConfig(
            latestVersionCode = 6,
            latestVersionName = "1.3.0",
            minSupportedVersionCode = 4,
            forceUpdate = false,
            downloadUrl = "https://github.com/example/sage/releases/latest"
        )
        val belowMin = AppUpdateEvaluator.evaluate(
            config = minVersionRelease,
            currentVersionCode = 2,
            currentVersionName = "1.0.1",
            isManual = false,
            isSnoozed = true
        )
        assertTrue(belowMin is AppUpdateUiState.MandatoryUpdateRequired)

        val forceRelease = minVersionRelease.copy(minSupportedVersionCode = 1, forceUpdate = true)
        val forced = AppUpdateEvaluator.evaluate(
            config = forceRelease,
            currentVersionCode = 5,
            currentVersionName = "1.2.0",
            isManual = false,
            isSnoozed = true
        )
        assertTrue(forced is AppUpdateUiState.MandatoryUpdateRequired)
    }

    @Test
    fun repository_snoozesDismissedOptionalUpdateAndResetsOnNewerVersion() = runTest {
        val now = 1_700_000_000_000L
        var remoteConfig = AppReleaseConfig(
            latestVersionCode = 3,
            latestVersionName = "1.0.2",
            minSupportedVersionCode = 1,
            forceUpdate = false,
            downloadUrl = "https://github.com/example/sage/releases/tag/v1.0.2",
            releaseNotes = "• Bug fixes"
        )

        val repo = AppUpdateRepository(
            preferencesManager = prefs,
            firestoreProvider = { null },
            adminCheckProvider = { false },
            remoteFetcherOverride = { Result.success(remoteConfig) }
        )

        val initial = repo.checkForUpdate(isManual = false, currentVersionCode = 2, currentVersionName = "1.0.1", nowMs = now)
        assertTrue(initial is AppUpdateUiState.OptionalUpdateAvailable && initial.isDialogVisible)

        // User taps Later
        repo.dismissOptionalUpdate(versionCode = 3, nowMs = now)

        // 1 hour later -> still snoozed for v3
        val snoozed = repo.checkForUpdate(
            isManual = false,
            currentVersionCode = 2,
            currentVersionName = "1.0.1",
            nowMs = now + 60L * 60L * 1000L
        )
        assertTrue(snoozed is AppUpdateUiState.OptionalUpdateAvailable && !snoozed.isDialogVisible)

        // Developer publishes v4 -> immediately re-prompts even within 24h window
        remoteConfig = remoteConfig.copy(latestVersionCode = 4, latestVersionName = "1.0.3")
        val newerRelease = repo.checkForUpdate(
            isManual = false,
            currentVersionCode = 2,
            currentVersionName = "1.0.1",
            nowMs = now + 60L * 60L * 1000L
        )
        assertTrue(newerRelease is AppUpdateUiState.OptionalUpdateAvailable && newerRelease.isDialogVisible)
    }

    @Test
    fun validator_andAdminGuard_blockUnsafeUrlsAndNonAdminPublishes() = runTest {
        assertFalse(AppUpdateValidator.isSafeDownloadUrl("http://insecure.example.com/app.apk"))
        assertFalse(AppUpdateValidator.isSafeDownloadUrl("javascript:alert(1)"))
        assertTrue(AppUpdateValidator.isSafeDownloadUrl("https://github.com/user/sage/releases/latest"))

        val invalidMin = AppUpdateValidator.validateDraft(
            latestVersionCode = 3,
            latestVersionName = "1.0.2",
            minSupportedVersionCode = 5,
            downloadUrl = "https://github.com/user/sage/releases/latest"
        )
        assertFalse(invalidMin.isValid)

        val repo = AppUpdateRepository(
            preferencesManager = prefs,
            firestoreProvider = { null },
            adminCheckProvider = { false }
        )
        val publishResult = repo.publishReleaseConfig(
            AppReleaseConfig(
                latestVersionCode = 3,
                latestVersionName = "1.0.2",
                minSupportedVersionCode = 1,
                downloadUrl = "https://github.com/user/sage/releases/latest"
            )
        )
        assertTrue(publishResult.isFailure)
        assertTrue(publishResult.exceptionOrNull() is SecurityException)
    }

    @Test
    fun optionalUpdateDialog_showsVersionNotesAndTriggersActions() {
        var openedUrl: String? = null
        var dismissed = false

        val release = AppReleaseConfig(
            latestVersionCode = 3,
            latestVersionName = "1.0.2",
            minSupportedVersionCode = 1,
            forceUpdate = false,
            downloadUrl = "https://github.com/example/sage/releases/tag/v1.0.2",
            releaseNotes = "• Improved PDF reader\n• Fixed topic picker overlap"
        )

        composeTestRule.setContent {
            SageTheme {
                AppUpdateDialog(
                    release = release,
                    currentVersionName = "1.0.1",
                    currentVersionCode = 2,
                    isMandatory = false,
                    onDismissOptional = { dismissed = true },
                    onOpenDownloadUrl = { url ->
                        openedUrl = url
                        true
                    }
                )
            }
        }

        composeTestRule.onNodeWithTag("optional_update_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("v1.0.1 → v1.0.2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_update_release_notes").assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_update_now_button").performClick()
        assertEquals(release.downloadUrl, openedUrl)

        composeTestRule.onNodeWithTag("app_update_later_button").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun mandatoryUpdateDialog_hidesLaterAndShowsCopyLinkFallback() {
        val release = AppReleaseConfig(
            latestVersionCode = 4,
            latestVersionName = "1.1.0",
            minSupportedVersionCode = 4,
            forceUpdate = true,
            downloadUrl = "https://github.com/example/sage/releases/tag/v1.1.0",
            releaseNotes = "• Critical security and backend compatibility update"
        )

        composeTestRule.setContent {
            SageTheme {
                AppUpdateDialog(
                    release = release,
                    currentVersionName = "1.0.1",
                    currentVersionCode = 2,
                    isMandatory = true,
                    onDismissOptional = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("mandatory_update_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_update_now_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_update_copy_link_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_update_later_button").assertDoesNotExist()
    }
}
