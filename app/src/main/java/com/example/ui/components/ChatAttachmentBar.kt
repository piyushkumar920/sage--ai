package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.attachments.AttachmentProcessingStatus
import com.example.data.attachments.AttachmentUploadStatus
import com.example.data.attachments.StudyAttachmentEntity
import com.example.data.attachments.StudyAttachmentRepository
import com.example.ui.theme.SageBackground
import com.example.ui.theme.SageCardBorder
import com.example.ui.theme.SageError
import com.example.ui.theme.SageGlassBorderGlow
import com.example.ui.theme.SageGlassL1
import com.example.ui.theme.SageGold
import com.example.ui.theme.SagePrimaryLight
import com.example.ui.theme.SageRaisedSurface
import com.example.ui.theme.SageSuccess
import com.example.ui.theme.SageSurface
import com.example.ui.theme.SageTextMuted
import com.example.ui.theme.SageTextPrimary
import com.example.ui.theme.SageTextSecondary
import java.util.Locale

fun getAttachmentIcon(mimeType: String): ImageVector {
    val lower = mimeType.lowercase(Locale.US)
    return when {
        lower.contains("pdf") -> Icons.Default.PictureAsPdf
        lower.contains("image") -> Icons.Default.Image
        lower.contains("presentation") || lower.contains("powerpoint") -> Icons.Default.Slideshow
        lower.contains("word") || lower.contains("officedocument.wordprocessing") -> Icons.Default.Description
        else -> Icons.AutoMirrored.Filled.Article
    }
}

fun getAttachmentFormatColor(mimeType: String): Color {
    val lower = mimeType.lowercase(Locale.US)
    return when {
        lower.contains("pdf") -> Color(0xFFEF5350)
        lower.contains("image") -> Color(0xFF26A69A)
        lower.contains("presentation") || lower.contains("powerpoint") -> Color(0xFFFFB74D)
        lower.contains("word") || lower.contains("officedocument.wordprocessing") -> Color(0xFF42A5F5)
        else -> Color(0xFFB0BEC5)
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

@Composable
fun AttachmentErrorBanner(
    errorMessage: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !errorMessage.isNullOrBlank(),
        enter = fadeIn() + slideInVertically(initialOffsetY = { -it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -it / 2 })
    ) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .testTag("attachment_error_banner"),
            shape = RoundedCornerShape(12.dp),
            color = SageError.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, SageError.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "Attachment error",
                    tint = SageError,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = errorMessage.orEmpty(),
                    color = SageTextPrimary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("dismiss_attachment_error_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss attachment error",
                        tint = SageTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ChatAttachmentChip(
    attachment: StudyAttachmentEntity,
    onRemove: () -> Unit,
    onRetry: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isUploadingOrProcessing = attachment.uploadStatus == AttachmentUploadStatus.UPLOADING.name ||
        attachment.uploadStatus == AttachmentUploadStatus.PROCESSING.name ||
        attachment.uploadStatus == AttachmentUploadStatus.VALIDATING.name ||
        attachment.uploadStatus == AttachmentUploadStatus.READY_TO_UPLOAD.name
    val isFailed = attachment.uploadStatus.contains("FAILED") ||
        attachment.processingStatus == AttachmentProcessingStatus.FAILED.name
    val isReady = (attachment.uploadStatus == AttachmentUploadStatus.ATTACHED.name ||
        attachment.uploadStatus == AttachmentUploadStatus.PROCESSED.name) && !isFailed
    val isLocalReady = isReady && attachment.syncStatus == StudyAttachmentRepository.SYNC_STATUS_LOCAL_READY

    val icon = getAttachmentIcon(attachment.mimeType)
    val formatColor = getAttachmentFormatColor(attachment.mimeType)

    Row(
        modifier = modifier
            .widthIn(min = 152.dp, max = 260.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SageRaisedSurface)
            .border(
                1.dp,
                if (isFailed) SageError.copy(alpha = 0.7f) else SageCardBorder,
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("attachment_chip_${attachment.attachmentId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(formatColor.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = attachment.mimeType,
                tint = formatColor,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = attachment.originalFileName,
                color = SageTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatFileSize(attachment.fileSize),
                    color = SageTextMuted,
                    fontSize = 10.sp
                )

                if (isUploadingOrProcessing) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "• Processing",
                        color = SagePrimaryLight,
                        fontSize = 10.sp
                    )
                } else if (isFailed) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "• Failed",
                        color = SageError,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else if (isLocalReady) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "• Local Ready",
                        color = SageSuccess,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else if (isReady) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "• Ready",
                        color = SageSuccess,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        if (isUploadingOrProcessing) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = SagePrimaryLight,
                strokeWidth = 2.dp
            )
        } else if (isFailed) {
            IconButton(
                onClick = onRetry,
                modifier = Modifier
                    .size(28.dp)
                    .testTag("retry_attachment_${attachment.attachmentId}")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Retry upload",
                    tint = SageGold,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        IconButton(
            onClick = onRemove,
            modifier = Modifier
                .size(28.dp)
                .testTag("remove_attachment_${attachment.attachmentId}")
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Remove attachment",
                tint = SageTextMuted,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
fun ChatAttachmentPreviewRow(
    attachments: List<StudyAttachmentEntity>,
    onRemove: (String) -> Unit,
    onRetry: (String) -> Unit,
    onOpenManagement: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = attachments.isNotEmpty(),
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(SageGlassL1)
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(SageGlassBorderGlow.copy(alpha = 0.2f), Color.Transparent)
                    ),
                    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
                )
                .padding(vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ATTACHED STUDY DOCUMENTS (${attachments.size})",
                    color = SageGold,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )

                Text(
                    text = "Manage All",
                    color = SagePrimaryLight,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable { onOpenManagement() }
                        .padding(4.dp)
                        .testTag("manage_attachments_button")
                )
            }

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(attachments, key = { it.attachmentId }) { att ->
                    ChatAttachmentChip(
                        attachment = att,
                        onRemove = { onRemove(att.attachmentId) },
                        onRetry = { onRetry(att.attachmentId) },
                        onClick = onOpenManagement
                    )
                }
            }
        }
    }
}

@Composable
fun ChatAttachmentManagementDialog(
    attachments: List<StudyAttachmentEntity>,
    onDismiss: () -> Unit,
    onRemoveFromChat: (String) -> Unit,
    onDeletePermanently: (String) -> Unit,
    attachmentErrors: Map<String, String> = emptyMap(),
    onRetry: ((String) -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SageSurface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Description,
                    contentDescription = null,
                    tint = SageGold,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Conversation Attachments",
                    color = SageTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
        },
        text = {
            if (attachments.isEmpty()) {
                Text(
                    text = "No study documents are currently attached to this conversation.",
                    color = SageTextMuted,
                    fontSize = 13.sp
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(attachments, key = { it.attachmentId }) { att ->
                        val formatColor = getAttachmentFormatColor(att.mimeType)
                        val icon = getAttachmentIcon(att.mimeType)
                        val isFailed = att.uploadStatus.contains("FAILED") ||
                            att.processingStatus == AttachmentProcessingStatus.FAILED.name
                        val isLocalReady = !isFailed && att.syncStatus == StudyAttachmentRepository.SYNC_STATUS_LOCAL_READY
                        val itemError = attachmentErrors[att.attachmentId]

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = SageRaisedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isFailed) SageError.copy(alpha = 0.65f) else SageCardBorder
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(formatColor.copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = formatColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = att.originalFileName,
                                            color = SageTextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val statusLabel = when {
                                            isFailed -> "Failed"
                                            isLocalReady -> "Local Ready"
                                            att.uploadStatus == AttachmentUploadStatus.ATTACHED.name -> "Cloud Synced"
                                            else -> "Processing"
                                        }
                                        Text(
                                            text = "${formatFileSize(att.fileSize)} • $statusLabel",
                                            color = when {
                                                isFailed -> SageError
                                                isLocalReady || att.uploadStatus == AttachmentUploadStatus.ATTACHED.name -> SageSuccess
                                                else -> SageTextMuted
                                            },
                                            fontSize = 11.sp
                                        )
                                    }
                                }

                                if (isFailed) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = itemError ?: "Upload failed. Tap Retry to re-process using cached copy or local PDF extraction.",
                                        color = SageError,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(SageError.copy(alpha = 0.12f))
                                            .padding(8.dp)
                                    )
                                } else if (!att.extractedSummary.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = att.extractedSummary,
                                        color = SageTextSecondary,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(SageBackground)
                                            .padding(8.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    if (isFailed && onRetry != null) {
                                        TextButton(
                                            onClick = { onRetry(att.attachmentId) },
                                            modifier = Modifier.testTag("dialog_retry_attachment_${att.attachmentId}")
                                        ) {
                                            Text(
                                                text = "Retry",
                                                color = SageGold,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    TextButton(
                                        onClick = { onRemoveFromChat(att.attachmentId) },
                                        modifier = Modifier.testTag("dialog_remove_from_chat_${att.attachmentId}")
                                    ) {
                                        Text(
                                            text = "Remove",
                                            color = SageTextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }

                                    TextButton(
                                        onClick = { onDeletePermanently(att.attachmentId) },
                                        modifier = Modifier.testTag("dialog_delete_permanently_${att.attachmentId}")
                                    ) {
                                        Text(
                                            text = "Delete File",
                                            color = SageError,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_attachment_dialog")
            ) {
                Text("Close", color = SagePrimaryLight, fontWeight = FontWeight.Bold)
            }
        }
    )
}
