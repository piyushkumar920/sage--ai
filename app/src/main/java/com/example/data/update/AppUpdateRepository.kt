package com.example.data.update

import android.util.Log
import com.example.BuildConfig
import com.example.data.auth.AdminAuthManager
import com.example.data.local.PreferencesManager
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class AppUpdateRepository(
    private val preferencesManager: PreferencesManager,
    private val firestoreProvider: () -> FirebaseFirestore? = {
        runCatching { FirebaseFirestore.getInstance() }.getOrNull()
    },
    private val adminCheckProvider: () -> Boolean = { AdminAuthManager.isAdmin() },
    private val remoteFetcherOverride: (suspend () -> Result<AppReleaseConfig?>)? = null
) {
    companion object {
        private const val TAG = "AppUpdateRepository"
        const val COLLECTION_APP_CONFIG = "appConfig"
        const val DOCUMENT_ANDROID_UPDATE = "android_update"
    }

    suspend fun fetchRemoteReleaseConfig(): Result<AppReleaseConfig?> = withContext(Dispatchers.IO) {
        if (remoteFetcherOverride != null) {
            return@withContext remoteFetcherOverride.invoke()
        }

        val firestore = firestoreProvider()
            ?: return@withContext Result.failure(IllegalStateException("Cloud configuration is unavailable."))

        try {
            val snapshot = firestore.collection(COLLECTION_APP_CONFIG)
                .document(DOCUMENT_ANDROID_UPDATE)
                .get()
                .await()

            if (!snapshot.exists()) {
                return@withContext Result.success(null)
            }

            val data = snapshot.data ?: return@withContext Result.success(null)
            val latestCode = (data["latestVersionCode"] as? Number)?.toInt() ?: 0
            val minSupportedCode = (data["minSupportedVersionCode"] as? Number)?.toInt() ?: 0
            val latestName = (data["latestVersionName"] as? String).orEmpty().trim()
            val forceUpdate = (data["forceUpdate"] as? Boolean)
                ?: (data["isForceUpdate"] as? Boolean)
                ?: false
            val downloadUrl = (data["downloadUrl"] as? String).orEmpty().trim()
            val releaseNotes = (data["releaseNotes"] as? String).orEmpty().trim()
            val updatedAtMs = when (val rawTs = data["updatedAt"]) {
                is Timestamp -> rawTs.toDate().time
                is Number -> rawTs.toLong()
                else -> 0L
            }

            Result.success(
                AppReleaseConfig(
                    latestVersionCode = latestCode,
                    latestVersionName = latestName,
                    minSupportedVersionCode = minSupportedCode,
                    forceUpdate = forceUpdate,
                    downloadUrl = downloadUrl,
                    releaseNotes = releaseNotes,
                    updatedAtMs = updatedAtMs
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch app update config: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun checkForUpdate(
        isManual: Boolean,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        nowMs: Long = System.currentTimeMillis()
    ): AppUpdateUiState {
        val result = fetchRemoteReleaseConfig()
        return result.fold(
            onSuccess = { config ->
                val snoozed = if (config != null && config.latestVersionCode > 0) {
                    preferencesManager.isOptionalUpdateSnoozed(
                        versionCode = config.latestVersionCode,
                        nowMs = nowMs
                    )
                } else {
                    false
                }
                AppUpdateEvaluator.evaluate(
                    config = config,
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName,
                    isManual = isManual,
                    isSnoozed = snoozed
                )
            },
            onFailure = { err ->
                if (isManual) {
                    val friendlyMsg = when {
                        err.message?.contains("PERMISSION_DENIED", ignoreCase = true) == true ->
                            "Update config access is not enabled in Firestore rules yet."
                        err.message?.contains("UNAVAILABLE", ignoreCase = true) == true ||
                            err.message?.contains("offline", ignoreCase = true) == true ->
                            "You appear to be offline. Connect to the internet and try again."
                        else -> "Couldn't check for updates right now. Please try again."
                    }
                    AppUpdateUiState.CheckError(
                        message = friendlyMsg,
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode
                    )
                } else {
                    // Fail silently on startup when offline or unconfigured
                    AppUpdateUiState.Idle
                }
            }
        )
    }

    fun dismissOptionalUpdate(versionCode: Int, nowMs: Long = System.currentTimeMillis()) {
        preferencesManager.recordOptionalUpdateDismissed(versionCode, nowMs)
    }

    suspend fun publishReleaseConfig(config: AppReleaseConfig): Result<Unit> = withContext(Dispatchers.IO) {
        if (!adminCheckProvider()) {
            return@withContext Result.failure(SecurityException("Only the Sage administrator can publish update releases."))
        }

        val validation = AppUpdateValidator.validateDraft(
            latestVersionCode = config.latestVersionCode,
            latestVersionName = config.latestVersionName,
            minSupportedVersionCode = config.minSupportedVersionCode,
            downloadUrl = config.downloadUrl
        )
        if (!validation.isValid) {
            return@withContext Result.failure(IllegalArgumentException(validation.errorMessage ?: "Invalid release configuration."))
        }

        val firestore = firestoreProvider()
            ?: return@withContext Result.failure(IllegalStateException("Firestore is unavailable."))

        try {
            val payload = hashMapOf<String, Any>(
                "latestVersionCode" to config.latestVersionCode,
                "latestVersionName" to config.latestVersionName.trim(),
                "minSupportedVersionCode" to config.minSupportedVersionCode,
                "forceUpdate" to config.forceUpdate,
                "downloadUrl" to config.downloadUrl.trim(),
                "releaseNotes" to config.releaseNotes.trim(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            firestore.collection(COLLECTION_APP_CONFIG)
                .document(DOCUMENT_ANDROID_UPDATE)
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to publish release config: ${e.message}")
            Result.failure(e)
        }
    }
}
