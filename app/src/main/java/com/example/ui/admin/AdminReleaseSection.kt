package com.example.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.update.AppReleaseConfig
import com.example.ui.components.GlassButton
import com.example.ui.components.GlassButtonVariant
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassLevel
import com.example.ui.theme.SageCardBorder
import com.example.ui.theme.SageError
import com.example.ui.theme.SageGold
import com.example.ui.theme.SagePrimary
import com.example.ui.theme.SagePrimaryLight
import com.example.ui.theme.SageRaisedSurface
import com.example.ui.theme.SageSuccess
import com.example.ui.theme.SageTextMuted
import com.example.ui.theme.SageTextPrimary
import com.example.ui.theme.SageTextSecondary

/**
 * Admin-only release manager for editing and publishing Firestore `appConfig/android_update`.
 */
@Composable
fun AdminReleaseSection(
    adminViewModel: AdminViewModel,
    modifier: Modifier = Modifier
) {
    val currentConfig by adminViewModel.releaseConfig.collectAsState()
    val isLoading by adminViewModel.isLoadingReleaseConfig.collectAsState()
    val isPublishing by adminViewModel.isPublishingReleaseConfig.collectAsState()
    val statusMessage by adminViewModel.releaseConfigMessage.collectAsState()
    val isError by adminViewModel.releaseConfigIsError.collectAsState()

    var latestCodeText by remember { mutableStateOf(BuildConfig.VERSION_CODE.toString()) }
    var latestNameText by remember { mutableStateOf(BuildConfig.VERSION_NAME) }
    var minSupportedCodeText by remember { mutableStateOf("1") }
    var downloadUrlText by remember { mutableStateOf("") }
    var releaseNotesText by remember { mutableStateOf("") }
    var forceUpdate by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        adminViewModel.loadReleaseConfig()
    }

    LaunchedEffect(currentConfig) {
        currentConfig?.let { cfg ->
            if (cfg.latestVersionCode > 0) latestCodeText = cfg.latestVersionCode.toString()
            if (cfg.latestVersionName.isNotBlank()) latestNameText = cfg.latestVersionName
            minSupportedCodeText = cfg.minSupportedVersionCode.toString()
            downloadUrlText = cfg.downloadUrl
            releaseNotesText = cfg.releaseNotes
            forceUpdate = cfg.forceUpdate
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SagePrimaryLight,
        unfocusedBorderColor = SageCardBorder,
        focusedTextColor = SageTextPrimary,
        unfocusedTextColor = SageTextPrimary,
        focusedLabelColor = SagePrimaryLight,
        unfocusedLabelColor = SageTextSecondary,
        cursorColor = SagePrimaryLight
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header & Live Build Info Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            level = GlassLevel.L2,
            shape = RoundedCornerShape(18.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SageGold.copy(alpha = 0.16f))
                            .border(1.dp, SageGold.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = SageGold,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "App Update Publisher",
                            color = SageTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "This device: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • Firestore: appConfig/android_update",
                            color = SageTextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
                IconButton(
                    onClick = { adminViewModel.loadReleaseConfig() },
                    enabled = !isLoading,
                    modifier = Modifier.testTag("admin_release_refresh_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = SageGold,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reload release config",
                            tint = SageGold
                        )
                    }
                }
            }
        }

        // Release Config Form
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            level = GlassLevel.L1,
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = latestCodeText,
                        onValueChange = { latestCodeText = it.filter(Char::isDigit) },
                        label = { Text("Latest Code") },
                        placeholder = { Text("e.g. 3") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_release_version_code_input")
                    )
                    OutlinedTextField(
                        value = latestNameText,
                        onValueChange = { latestNameText = it },
                        label = { Text("Version Name") },
                        placeholder = { Text("e.g. 1.0.2") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_release_version_name_input")
                    )
                }

                OutlinedTextField(
                    value = minSupportedCodeText,
                    onValueChange = { minSupportedCodeText = it.filter(Char::isDigit) },
                    label = { Text("Min Supported Code (forces update below this)") },
                    placeholder = { Text("e.g. 1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_release_min_code_input")
                )

                OutlinedTextField(
                    value = downloadUrlText,
                    onValueChange = { downloadUrlText = it },
                    label = { Text("HTTPS APK Download URL") },
                    placeholder = { Text("https://github.com/.../releases/latest") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_release_download_url_input")
                )

                OutlinedTextField(
                    value = releaseNotesText,
                    onValueChange = { releaseNotesText = it },
                    label = { Text("Release Notes (shown to users)") },
                    placeholder = { Text("• Fixed PDF reading in AI chat\n• Faster roadmap loading") },
                    minLines = 3,
                    maxLines = 5,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_release_notes_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SageRaisedSurface)
                        .border(1.dp, SageCardBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mandatory Update",
                            color = SageTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "Block older versions until users tap Update Now",
                            color = SageTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = forceUpdate,
                        onCheckedChange = { forceUpdate = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = SageGold
                        ),
                        modifier = Modifier.testTag("admin_release_force_switch")
                    )
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage!!,
                        color = if (isError) SageError else SageSuccess,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("admin_release_status_message")
                    )
                }

                GlassButton(
                    text = if (isPublishing) "Publishing..." else "Publish Update Config",
                    onClick = {
                        val config = AppReleaseConfig(
                            latestVersionCode = latestCodeText.toIntOrNull() ?: 0,
                            latestVersionName = latestNameText.trim(),
                            minSupportedVersionCode = minSupportedCodeText.toIntOrNull() ?: 0,
                            forceUpdate = forceUpdate,
                            downloadUrl = downloadUrlText.trim(),
                            releaseNotes = releaseNotesText.trim()
                        )
                        adminViewModel.publishReleaseConfig(config)
                    },
                    variant = GlassButtonVariant.Primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_release_publish_button")
                )
            }
        }

        // Quick Release Checklist Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            level = GlassLevel.L1,
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CloudUpload,
                        contentDescription = null,
                        tint = SagePrimaryLight,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Release Checklist",
                        color = SageTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                Text(
                    text = "1. Increase versionCode (+1) & versionName in app/build.gradle.kts before exporting the APK.\n" +
                        "2. Upload the APK to GitHub Releases, Google Drive, or your website.\n" +
                        "3. Enter the new code, version name, HTTPS download link, and release notes above, then tap Publish.\n" +
                        "4. Make sure app/firestore.rules (appConfig public read) is deployed in Firebase Console.",
                    color = SageTextMuted,
                    fontSize = 11.sp,
                    lineHeight = 17.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
