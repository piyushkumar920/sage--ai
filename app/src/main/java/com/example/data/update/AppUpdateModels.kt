package com.example.data.update

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class AppReleaseConfig(
    val latestVersionCode: Int = 0,
    val latestVersionName: String = "",
    val minSupportedVersionCode: Int = 0,
    val forceUpdate: Boolean = false,
    val downloadUrl: String = "",
    val releaseNotes: String = "",
    val updatedAtMs: Long = 0L
)

sealed class AppUpdateUiState {
    data object Idle : AppUpdateUiState()
    data object Checking : AppUpdateUiState()

    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val fromManualCheck: Boolean = false
    ) : AppUpdateUiState()

    data class OptionalUpdateAvailable(
        val release: AppReleaseConfig,
        val currentVersionName: String,
        val currentVersionCode: Int,
        val isDialogVisible: Boolean = true
    ) : AppUpdateUiState()

    data class MandatoryUpdateRequired(
        val release: AppReleaseConfig,
        val currentVersionName: String,
        val currentVersionCode: Int
    ) : AppUpdateUiState()

    data class CheckError(
        val message: String,
        val currentVersionName: String,
        val currentVersionCode: Int
    ) : AppUpdateUiState()
}

data class ReleaseConfigValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null
)

object AppUpdateValidator {
    fun isSafeDownloadUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val hostPart = trimmed.substringAfter("://").substringBefore('/')
        return hostPart.contains('.') && !hostPart.contains(" ")
    }

    fun validateDraft(
        latestVersionCode: Int?,
        latestVersionName: String,
        minSupportedVersionCode: Int?,
        downloadUrl: String
    ): ReleaseConfigValidationResult {
        if (latestVersionCode == null || latestVersionCode < 1) {
            return ReleaseConfigValidationResult(false, "Latest version code must be a whole number (1 or higher).")
        }
        if (latestVersionName.trim().isEmpty()) {
            return ReleaseConfigValidationResult(false, "Latest version name is required (e.g., 1.0.2).")
        }
        val minCode = minSupportedVersionCode ?: 0
        if (minCode < 0) {
            return ReleaseConfigValidationResult(false, "Minimum supported version code cannot be negative.")
        }
        if (minCode > latestVersionCode) {
            return ReleaseConfigValidationResult(
                false,
                "Minimum supported version code ($minCode) cannot be higher than latest version code ($latestVersionCode)."
            )
        }
        if (!isSafeDownloadUrl(downloadUrl)) {
            return ReleaseConfigValidationResult(
                false,
                "Download URL must be a valid https:// link (GitHub Releases, Google Drive, or website)."
            )
        }
        return ReleaseConfigValidationResult(true)
    }
}

object AppUpdateEvaluator {
    fun evaluate(
        config: AppReleaseConfig?,
        currentVersionCode: Int,
        currentVersionName: String,
        isManual: Boolean,
        isSnoozed: Boolean
    ): AppUpdateUiState {
        if (config == null || config.latestVersionCode <= 0) {
            return AppUpdateUiState.UpToDate(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                fromManualCheck = isManual
            )
        }

        val isBelowMinimum = config.minSupportedVersionCode > 0 && currentVersionCode < config.minSupportedVersionCode
        val isOutdated = currentVersionCode < config.latestVersionCode

        if (!isOutdated && !isBelowMinimum) {
            return AppUpdateUiState.UpToDate(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                fromManualCheck = isManual
            )
        }

        if (!AppUpdateValidator.isSafeDownloadUrl(config.downloadUrl)) {
            return if (isManual) {
                AppUpdateUiState.CheckError(
                    message = "An update is listed, but its download link is not configured yet.",
                    currentVersionName = currentVersionName,
                    currentVersionCode = currentVersionCode
                )
            } else {
                AppUpdateUiState.UpToDate(
                    currentVersionName = currentVersionName,
                    currentVersionCode = currentVersionCode,
                    fromManualCheck = false
                )
            }
        }

        val normalizedRelease = config.copy(
            latestVersionName = config.latestVersionName.trim().ifBlank { "Build ${config.latestVersionCode}" },
            downloadUrl = config.downloadUrl.trim(),
            releaseNotes = config.releaseNotes.trim()
        )

        val isMandatory = isBelowMinimum || (isOutdated && config.forceUpdate)
        return if (isMandatory) {
            AppUpdateUiState.MandatoryUpdateRequired(
                release = normalizedRelease,
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode
            )
        } else {
            AppUpdateUiState.OptionalUpdateAvailable(
                release = normalizedRelease,
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                isDialogVisible = isManual || !isSnoozed
            )
        }
    }
}
