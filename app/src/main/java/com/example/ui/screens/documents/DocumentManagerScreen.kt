package com.example.ui.screens.documents

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.attachments.StudyAttachmentEntity
import com.example.data.attachments.StudyAttachmentRepository
import com.example.ui.components.AmbientGlowBackground
import com.example.ui.components.AttachmentErrorBanner
import com.example.ui.theme.SageCardBorder
import com.example.ui.theme.SageError
import com.example.ui.theme.SageGlassBorder
import com.example.ui.theme.SageGold
import com.example.ui.theme.SagePrimary
import com.example.ui.theme.SagePrimaryLight
import com.example.ui.theme.SageRaisedSurface
import com.example.ui.theme.SageSuccess
import com.example.ui.theme.SageSurface
import com.example.ui.theme.SageTextMuted
import com.example.ui.theme.SageTextPrimary
import com.example.ui.theme.SageTextSecondary
import java.util.Locale

private val SUPPORTED_DOCUMENT_MIMES = arrayOf(
    "application/pdf",
    "image/*",
    "text/plain",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentManagerScreen(
    attachments: List<StudyAttachmentEntity>,
    onBack: () -> Unit,
    onRemoveFromContext: (String) -> Unit,
    onDeletePermanently: (String) -> Unit,
    onRetry: (String) -> Unit,
    onUploadNew: () -> Unit = {},
    onAddFiles: ((List<Uri>) -> Unit)? = null,
    attachmentError: String? = null,
    attachmentErrors: Map<String, String> = emptyMap(),
    onDismissAttachmentError: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("ALL") }
    var viewingSummaryAttachment by remember { mutableStateOf<StudyAttachmentEntity?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            onAddFiles?.invoke(uris)
        }
    }

    val launchAddFiles: () -> Unit = {
        if (onAddFiles != null) {
            filePickerLauncher.launch(SUPPORTED_DOCUMENT_MIMES)
        } else {
            onUploadNew()
        }
    }

    BackHandler {
        if (viewingSummaryAttachment != null) {
            viewingSummaryAttachment = null
        } else {
            onBack()
        }
    }

    val filteredAttachments = remember(attachments, searchQuery, selectedFilter) {
        attachments.filter { att ->
            val matchesSearch = searchQuery.isBlank() || att.originalFileName.contains(searchQuery, ignoreCase = true)
            val mime = att.mimeType.lowercase(Locale.US)
            val matchesFilter = when (selectedFilter) {
                "PDF" -> mime.contains("pdf")
                "IMAGE" -> mime.contains("image")
                "WORD" -> mime.contains("word") || mime.contains("docx")
                "PPTX" -> mime.contains("presentation") || mime.contains("pptx")
                "TEXT" -> mime.contains("text")
                else -> true
            }
            matchesSearch && matchesFilter
        }
    }

    AmbientGlowBackground(modifier = modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "UNIVERSAL STUDY ATTACHMENTS",
                                color = SageGold,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = "Document Manager",
                                color = SageTextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .testTag("doc_manager_back_button")
                                .padding(start = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = SageTextPrimary
                            )
                        }
                    },
                    actions = {
                        if (onAddFiles != null) {
                            TextButton(
                                onClick = launchAddFiles,
                                modifier = Modifier.testTag("doc_manager_add_file_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Add PDF or document",
                                    tint = SagePrimaryLight,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Add PDF",
                                    color = SagePrimaryLight,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AttachmentErrorBanner(
                    errorMessage = attachmentError,
                    onDismiss = onDismissAttachmentError
                )

                // Search bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search attached documents by filename...", color = SageTextMuted, fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SagePrimaryLight) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", tint = SageTextMuted)
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("doc_manager_search_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SageRaisedSurface,
                        unfocusedContainerColor = SageSurface,
                        focusedBorderColor = SagePrimaryLight,
                        unfocusedBorderColor = SageCardBorder,
                        focusedTextColor = SageTextPrimary,
                        unfocusedTextColor = SageTextPrimary
                    )
                )

                // Filter row
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val filters = listOf(
                        "ALL" to "All Files",
                        "PDF" to "PDFs",
                        "IMAGE" to "Images",
                        "WORD" to "DOCX",
                        "PPTX" to "PPTX",
                        "TEXT" to "Text"
                    )
                    items(filters) { (key, label) ->
                        val isSelected = selectedFilter == key
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (isSelected) SagePrimary.copy(alpha = 0.3f) else SageSurface)
                                .border(1.dp, if (isSelected) SagePrimaryLight else SageCardBorder, RoundedCornerShape(20.dp))
                                .clickable { selectedFilter = key }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                                .testTag("doc_filter_$key")
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) SagePrimaryLight else SageTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                // Stats Banner
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = SageSurface,
                    border = BorderStroke(1.dp, SageCardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${filteredAttachments.size} Document(s) Managed",
                                color = SageTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Cached safely on device for reliable AI grounding & retries.",
                                color = SageTextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                if (filteredAttachments.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = SageTextMuted,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) "No documents match '$searchQuery'" else "No study attachments yet",
                                color = SageTextSecondary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (onAddFiles != null && searchQuery.isBlank()) {
                                Button(
                                    onClick = launchAddFiles,
                                    colors = ButtonDefaults.buttonColors(containerColor = SagePrimary),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("doc_manager_empty_add_button")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Attach PDF or Study File", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(filteredAttachments, key = { it.attachmentId }) { att ->
                            DocumentItemCard(
                                attachment = att,
                                errorReason = attachmentErrors[att.attachmentId],
                                onViewSummary = { viewingSummaryAttachment = att },
                                onRemoveFromContext = { onRemoveFromContext(att.attachmentId) },
                                onDeletePermanently = { onDeletePermanently(att.attachmentId) },
                                onRetry = { onRetry(att.attachmentId) }
                            )
                        }
                    }
                }
            }
        }

        // Opaque Summary Dialog
        viewingSummaryAttachment?.let { att ->
            AlertDialog(
                onDismissRequest = { viewingSummaryAttachment = null },
                containerColor = SageSurface,
                shape = RoundedCornerShape(20.dp),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = SagePrimaryLight)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = att.originalFileName,
                            color = SageTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Format: ${att.mimeType} • Size: ${formatSize(att.fileSize)}",
                            color = SageGold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        val syncModeLabel = if (att.syncStatus == StudyAttachmentRepository.SYNC_STATUS_LOCAL_READY) {
                            "Storage: Cached & Extracted On-Device"
                        } else {
                            "Storage: ${att.syncStatus}"
                        }
                        Text(
                            text = syncModeLabel,
                            color = SageSuccess,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        HorizontalDivider(color = SageGlassBorder)
                        Text(
                            text = if (!att.extractedSummary.isNullOrBlank()) {
                                att.extractedSummary
                            } else {
                                "Document cached and verified for Sage AI grounding context."
                            },
                            color = SageTextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { viewingSummaryAttachment = null }) {
                        Text("Close", color = SagePrimaryLight, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    }
}

@Composable
private fun DocumentItemCard(
    attachment: StudyAttachmentEntity,
    errorReason: String?,
    onViewSummary: () -> Unit,
    onRemoveFromContext: () -> Unit,
    onDeletePermanently: () -> Unit,
    onRetry: () -> Unit
) {
    val (badgeText, badgeColor) = when {
        attachment.mimeType.contains("pdf") -> "PDF" to Color(0xFFE53935)
        attachment.mimeType.contains("image") -> "IMG" to Color(0xFF1E88E5)
        attachment.mimeType.contains("word") || attachment.mimeType.contains("docx") -> "DOCX" to Color(0xFF1565C0)
        attachment.mimeType.contains("presentation") || attachment.mimeType.contains("pptx") -> "PPTX" to Color(0xFFE65100)
        else -> "TXT" to Color(0xFF43A047)
    }

    val isFailed = attachment.uploadStatus.contains("FAILED") || attachment.processingStatus.contains("FAILED")
    val isProcessed = !isFailed && (attachment.uploadStatus == "ATTACHED" || attachment.processingStatus == "COMPLETED")
    val isLocalReady = isProcessed && attachment.syncStatus == StudyAttachmentRepository.SYNC_STATUS_LOCAL_READY

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("doc_item_${attachment.attachmentId}"),
        shape = RoundedCornerShape(16.dp),
        color = SageRaisedSurface,
        border = BorderStroke(
            1.dp,
            if (isFailed) SageError.copy(alpha = 0.65f) else SageCardBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(badgeColor.copy(alpha = 0.2f))
                            .border(1.dp, badgeColor, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = badgeText,
                            color = badgeColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = attachment.originalFileName,
                            color = SageTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${formatSize(attachment.fileSize)} • ${attachment.contextType}",
                            color = SageTextMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            when {
                                isProcessed -> SageSuccess.copy(alpha = 0.15f)
                                isFailed -> SageError.copy(alpha = 0.15f)
                                else -> SageGold.copy(alpha = 0.15f)
                            }
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = when {
                            isLocalReady -> "LOCAL READY"
                            isProcessed -> "READY"
                            isFailed -> "FAILED"
                            else -> "PROCESSING"
                        },
                        color = when {
                            isProcessed -> SageSuccess
                            isFailed -> SageError
                            else -> SageGold
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (isFailed) {
                Text(
                    text = errorReason ?: "Upload did not complete. Tap Retry to recover from local cache.",
                    color = SageError,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isProcessed) {
                    TextButton(onClick = onViewSummary) {
                        Text("Summary", color = SagePrimaryLight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (isFailed) {
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("doc_retry_${attachment.attachmentId}")
                    ) {
                        Text("Retry", color = SageGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                TextButton(onClick = onRemoveFromContext) {
                    Text("Detach", color = SageTextSecondary, fontSize = 12.sp)
                }

                TextButton(onClick = onDeletePermanently) {
                    Text("Delete", color = SageError, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String {
    return when {
        bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
