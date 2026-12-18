package com.example.data.attachments

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import com.example.data.api.GeminiClient
import com.example.data.api.GeminiResult
import com.example.data.auth.FirebaseAuthRepository
import com.example.data.documents.UploadedDocumentEntity
import com.example.data.local.SageDao
import com.example.data.studytools.StudySolutionData
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

class StudyAttachmentRepository(
    private val context: Context,
    private val dao: SageDao,
    private val geminiClient: GeminiClient,
    private val authRepository: FirebaseAuthRepository? = runCatching { FirebaseAuthRepository() }.getOrNull(),
    private val firestore: FirebaseFirestore? = runCatching { FirebaseFirestore.getInstance() }.getOrNull()
) {
    companion object {
        private const val TAG = "StudyAttachmentRepo"
        const val MAX_FILE_SIZE_BYTES = 15L * 1024 * 1024 // 15MB
        const val SYNC_STATUS_LOCAL_READY = "LOCAL_READY"
        private const val MAX_TOTAL_CONTEXT_CHARS = 14000
        private const val MAX_SINGLE_FILE_CONTEXT_CHARS = 10000

        val ALLOWED_MIME_TYPES = setOf(
            "application/pdf",
            "image/jpeg",
            "image/jpg",
            "image/png",
            "text/plain",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        )

        fun inferMimeType(fileName: String, declaredMimeType: String?): String {
            val cleaned = declaredMimeType?.trim()?.lowercase(Locale.US).orEmpty()
            if (cleaned.isNotBlank() &&
                cleaned != "application/octet-stream" &&
                cleaned != "binary/octet-stream" &&
                cleaned != "*/*"
            ) {
                return cleaned
            }
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            return when (ext) {
                "pdf" -> "application/pdf"
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "txt" -> "text/plain"
                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                else -> cleaned.ifBlank { "application/octet-stream" }
            }
        }

        fun checkFileSize(sizeBytes: Long): AttachmentValidationResult {
            if (sizeBytes <= 0) {
                return AttachmentValidationResult(false, "File is empty (0 bytes)", "EMPTY_FILE")
            }
            if (sizeBytes > MAX_FILE_SIZE_BYTES) {
                val sizeMb = String.format(Locale.US, "%.1f", sizeBytes / (1024.0 * 1024.0))
                return AttachmentValidationResult(
                    false,
                    "File size (${sizeMb}MB) exceeds the 15MB limit.",
                    "FILE_TOO_LARGE",
                    fileSizeBytes = sizeBytes
                )
            }
            return AttachmentValidationResult(isValid = true, fileSizeBytes = sizeBytes)
        }

        fun validateBytes(
            bytes: ByteArray,
            fileName: String,
            declaredMimeType: String
        ): AttachmentValidationResult {
            if (fileName.isBlank()) {
                return AttachmentValidationResult(false, "Filename cannot be blank.", "EMPTY_FILENAME")
            }
            val sizeCheck = checkFileSize(bytes.size.toLong())
            if (!sizeCheck.isValid) return sizeCheck

            val lowerMime = inferMimeType(fileName, declaredMimeType)
            if (!ALLOWED_MIME_TYPES.contains(lowerMime)) {
                return AttachmentValidationResult(
                    false,
                    "Unsupported format ($lowerMime). Allowed: PDF, JPG, PNG, TXT, DOCX, PPTX.",
                    "UNSUPPORTED_FORMAT",
                    lowerMime,
                    bytes.size.toLong()
                )
            }

            if (bytes.size >= 4) {
                val hex = bytes.take(4).joinToString("") { "%02x".format(it) }
                val signatureValid = when {
                    lowerMime == "application/pdf" -> LocalDocumentExtractor.hasValidPdfHeader(bytes)
                    lowerMime == "image/png" -> hex == "89504e47"
                    lowerMime == "image/jpeg" || lowerMime == "image/jpg" -> hex.startsWith("ffd8")
                    lowerMime.contains("openxmlformats") ||
                        lowerMime.contains("wordprocessingml") ||
                        lowerMime.contains("presentationml") -> hex == "504b0304"
                    lowerMime == "text/plain" -> true
                    else -> false
                }

                if (!signatureValid) {
                    return AttachmentValidationResult(
                        false,
                        "This file does not appear to be a valid ${lowerMime.substringAfter('/').uppercase(Locale.US)} document. It may be corrupted or renamed.",
                        "INVALID_FILE_SIGNATURE",
                        lowerMime,
                        bytes.size.toLong()
                    )
                }
            }

            return AttachmentValidationResult(
                isValid = true,
                detectedMimeType = lowerMime,
                fileSizeBytes = bytes.size.toLong()
            )
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val _attachmentErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val attachmentErrors: StateFlow<Map<String, String>> = _attachmentErrors.asStateFlow()

    private fun recordAttachmentError(attachmentId: String, reason: String) {
        _attachmentErrors.update { it + (attachmentId to reason) }
    }

    private fun clearAttachmentError(attachmentId: String) {
        _attachmentErrors.update { it - attachmentId }
    }

    // --- 1. VALIDATION ---

    fun validateDocument(
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        firstBytes: ByteArray? = null
    ): AttachmentValidationResult {
        if (fileName.isBlank()) {
            return AttachmentValidationResult(false, "Filename cannot be blank.", "EMPTY_FILENAME")
        }
        val sizeCheck = checkFileSize(sizeBytes)
        if (!sizeCheck.isValid) return sizeCheck

        val lowerMime = inferMimeType(fileName, mimeType)
        if (!ALLOWED_MIME_TYPES.contains(lowerMime)) {
            return AttachmentValidationResult(
                false,
                "Unsupported format ($lowerMime). Allowed: PDF, JPG, PNG, TXT, DOCX, PPTX.",
                "UNSUPPORTED_FORMAT",
                lowerMime,
                sizeBytes
            )
        }

        if (firstBytes != null && firstBytes.size >= 4) {
            val hex = firstBytes.take(4).joinToString("") { "%02x".format(it) }
            val signatureValid = when {
                lowerMime == "application/pdf" -> LocalDocumentExtractor.hasValidPdfHeader(firstBytes)
                lowerMime == "image/png" -> hex == "89504e47"
                lowerMime == "image/jpeg" || lowerMime == "image/jpg" -> hex.startsWith("ffd8")
                lowerMime.contains("openxmlformats") ||
                    lowerMime.contains("wordprocessingml") ||
                    lowerMime.contains("presentationml") -> hex == "504b0304"
                lowerMime == "text/plain" -> true
                else -> false
            }

            if (!signatureValid) {
                return AttachmentValidationResult(
                    false,
                    "This file does not appear to be a valid ${lowerMime.substringAfter('/').uppercase(Locale.US)} document. It may be corrupted or renamed.",
                    "INVALID_FILE_SIGNATURE",
                    lowerMime,
                    sizeBytes
                )
            }
        }

        return AttachmentValidationResult(
            isValid = true,
            detectedMimeType = lowerMime,
            fileSizeBytes = sizeBytes
        )
    }

    // --- 2. DRAFT CREATION & CONTEXT BINDING ---

    suspend fun createAttachmentDraft(
        context: AttachmentContext,
        fileName: String,
        mimeType: String,
        fileSize: Long,
        localUri: String? = null,
        documentId: String = "doc_${UUID.randomUUID()}",
        attachmentId: String = "att_${UUID.randomUUID()}"
    ): StudyAttachmentEntity = withContext(Dispatchers.IO) {
        val normalizedMime = inferMimeType(fileName, mimeType)
        val entity = StudyAttachmentEntity(
            attachmentId = attachmentId,
            ownerUid = context.ownerUid,
            documentId = documentId,
            contextType = context.contextType.name,
            contextId = context.contextId,
            originalFileName = fileName,
            mimeType = normalizedMime,
            fileSize = fileSize,
            uploadStatus = AttachmentUploadStatus.LOCAL_SELECTED.name,
            processingStatus = AttachmentProcessingStatus.PENDING.name,
            localUri = localUri,
            isDeleted = false,
            syncStatus = "LOCAL_ONLY"
        )

        val existingDoc = dao.getUploadedDocumentById(documentId)
        if (existingDoc == null) {
            dao.insertUploadedDocument(
                UploadedDocumentEntity(
                    documentId = documentId,
                    userId = context.ownerUid,
                    fileName = fileName,
                    mimeType = normalizedMime,
                    fileSizeBytes = fileSize,
                    fileSignature = normalizedMime,
                    validationStatus = "VALIDATED",
                    syncStatus = "LOCAL_OFFLINE"
                )
            )
        }

        dao.insertAttachment(entity)
        entity
    }

    // --- 3. LIFECYCLE PROGRESSION & UPLOAD PIPELINE WITH SMART LOCAL FALLBACK ---

    suspend fun uploadAndProcessAttachment(
        attachmentId: String,
        fileBase64: String,
        textContent: String = "",
        rawBytes: ByteArray? = null,
        cachedFile: File? = null,
        onProgress: (AttachmentUploadStatus) -> Unit = {}
    ): GeminiResult<AttachmentProcessingResult> = withContext(Dispatchers.IO) {
        val attachment = dao.getAttachmentById(attachmentId)
            ?: return@withContext GeminiResult.Error("Attachment not found: $attachmentId")

        try {
            clearAttachmentError(attachmentId)

            // Step 1: VALIDATING
            dao.updateAttachmentStatus(attachmentId, AttachmentUploadStatus.VALIDATING.name, AttachmentProcessingStatus.PENDING.name)
            onProgress(AttachmentUploadStatus.VALIDATING)

            val resolvedBytes = rawBytes ?: runCatching {
                if (fileBase64.isNotBlank()) Base64.decode(fileBase64, Base64.DEFAULT) else null
            }.getOrNull() ?: LocalDocumentExtractor.readBytesFromLocalUri(context, attachment.localUri)

            val validation = validateDocument(
                fileName = attachment.originalFileName,
                mimeType = attachment.mimeType,
                sizeBytes = if (attachment.fileSize > 0) attachment.fileSize else (resolvedBytes?.size?.toLong() ?: 0L),
                firstBytes = resolvedBytes
            )
            if (!validation.isValid) {
                val errMsg = validation.errorMessage ?: "Validation failed."
                dao.updateAttachmentStatus(attachmentId, AttachmentUploadStatus.VALIDATION_FAILED.name, AttachmentProcessingStatus.FAILED.name)
                recordAttachmentError(attachmentId, errMsg)
                onProgress(AttachmentUploadStatus.VALIDATION_FAILED)
                return@withContext GeminiResult.Error(errMsg, diagnosticMessage = validation.errorCode ?: "")
            }

            // Step 2: READY_TO_UPLOAD
            dao.updateAttachmentStatus(attachmentId, AttachmentUploadStatus.READY_TO_UPLOAD.name, AttachmentProcessingStatus.PENDING.name)
            onProgress(AttachmentUploadStatus.READY_TO_UPLOAD)

            // Step 3: UPLOADING (attempt backend when signed in)
            dao.updateAttachmentStatus(attachmentId, AttachmentUploadStatus.UPLOADING.name, AttachmentProcessingStatus.PROCESSING.name)
            onProgress(AttachmentUploadStatus.UPLOADING)

            val idToken = runCatching { authRepository?.getIdToken(forceRefresh = false) }.getOrNull()
            if (!idToken.isNullOrBlank()) {
                val backendResult = tryBackendUpload(
                    attachment = attachment,
                    fileBase64 = fileBase64,
                    textContent = textContent,
                    idToken = idToken,
                    onProgress = onProgress
                )
                if (backendResult != null) {
                    // Save extracted text sidecar too if we have local bytes so AI grounding always has full file contents
                    if (resolvedBytes != null) {
                        val ensuredFile = cachedFile ?: runCatching {
                            LocalDocumentExtractor.cacheAttachmentBytes(
                                context = context,
                                attachmentId = attachmentId,
                                fileName = attachment.originalFileName,
                                bytes = resolvedBytes
                            )
                        }.getOrNull()
                        val localExtraction = LocalDocumentExtractor.extract(
                            context = context,
                            cachedFile = ensuredFile,
                            bytes = resolvedBytes,
                            fileName = attachment.originalFileName,
                            mimeType = attachment.mimeType
                        )
                        val effectiveText = if (localExtraction.extractedText.isBlank() && localExtraction.needsVisionOcr) {
                            extractTextViaVisionOcr(
                                fileName = attachment.originalFileName,
                                mimeType = attachment.mimeType,
                                bytes = resolvedBytes,
                                cachedFile = ensuredFile
                            )
                        } else {
                            localExtraction.extractedText
                        }
                        if (effectiveText.isNotBlank()) {
                            saveExtractedTextSidecar(attachmentId, effectiveText)
                        }
                    }
                    return@withContext backendResult
                }
            } else {
                Log.i(TAG, "Guest session detected; using smart local PDF/document processing for ${attachment.originalFileName}")
            }

            // Step 4: Smart Local Processing Fallback (guest mode, HTTP 401/404/413/5xx, or network error)
            if (resolvedBytes != null && resolvedBytes.isNotEmpty()) {
                return@withContext completeWithLocalFallback(
                    attachment = attachment,
                    bytes = resolvedBytes,
                    cachedFile = cachedFile,
                    extraTextContent = textContent,
                    onProgress = onProgress
                )
            }

            val errMsg = "Upload failed and local file data could not be read. Please re-attach the file."
            dao.updateAttachmentStatus(attachmentId, AttachmentUploadStatus.UPLOAD_FAILED.name, AttachmentProcessingStatus.FAILED.name)
            recordAttachmentError(attachmentId, errMsg)
            onProgress(AttachmentUploadStatus.UPLOAD_FAILED)
            GeminiResult.Error(errMsg, isNetworkError = true)
        } catch (e: CancellationException) {
            dao.updateAttachmentStatus(attachmentId, AttachmentUploadStatus.CANCELLED.name, AttachmentProcessingStatus.FAILED.name)
            onProgress(AttachmentUploadStatus.CANCELLED)
            throw e
        } catch (e: Exception) {
            // Even on unexpected network errors, attempt local fallback if we have the bytes
            val fallbackBytes = rawBytes ?: LocalDocumentExtractor.readBytesFromLocalUri(context, attachment.localUri)
            if (fallbackBytes != null && fallbackBytes.isNotEmpty()) {
                return@withContext completeWithLocalFallback(
                    attachment = attachment,
                    bytes = fallbackBytes,
                    cachedFile = cachedFile,
                    extraTextContent = textContent,
                    onProgress = onProgress
                )
            }
            val errMsg = "Attachment processing failed: ${e.message ?: "Network error"}"
            dao.updateAttachmentStatus(attachmentId, AttachmentUploadStatus.UPLOAD_FAILED.name, AttachmentProcessingStatus.FAILED.name)
            recordAttachmentError(attachmentId, errMsg)
            onProgress(AttachmentUploadStatus.UPLOAD_FAILED)
            GeminiResult.Error(errMsg, isNetworkError = true)
        }
    }

    /**
     * Attempts server-side upload and processing. Returns GeminiResult.Success on success,
     * or null when the backend is unavailable/rejects the request so the caller can seamlessly
     * fall back to on-device extraction.
     */
    private suspend fun tryBackendUpload(
        attachment: StudyAttachmentEntity,
        fileBase64: String,
        textContent: String,
        idToken: String,
        onProgress: (AttachmentUploadStatus) -> Unit
    ): GeminiResult.Success<AttachmentProcessingResult>? {
        return try {
            val baseUrl = geminiClient.getEffectiveBackendUrl()
            val url = "${baseUrl}api/attachments/upload"

            val uploadRequest = AttachmentUploadRequest(
                documentName = attachment.originalFileName,
                mimeType = attachment.mimeType,
                fileBase64 = fileBase64,
                textContent = textContent,
                contextType = attachment.contextType,
                contextId = attachment.contextId
            )

            val jsonAdapter = moshi.adapter(AttachmentUploadRequest::class.java)
            val jsonBody = jsonAdapter.toJson(uploadRequest)
            val body = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())

            val request = Request.Builder()
                .url(url)
                .post(body)
                .addHeader("Authorization", "Bearer $idToken")
                .addHeader("x-user-uid", attachment.ownerUid)
                .build()

            dao.updateAttachmentStatus(attachment.attachmentId, AttachmentUploadStatus.PROCESSING.name, AttachmentProcessingStatus.PROCESSING.name)
            onProgress(AttachmentUploadStatus.PROCESSING)

            httpClient.newCall(request).execute().use { response ->
                val responseString = response.body?.string() ?: ""
                if (response.isSuccessful && responseString.isNotBlank()) {
                    val respAdapter = moshi.adapter(AttachmentUploadResponse::class.java)
                    val parsed = runCatching { respAdapter.fromJson(responseString) }.getOrNull()

                    if (parsed != null && parsed.success) {
                        val updated = attachment.copy(
                            uploadStatus = AttachmentUploadStatus.ATTACHED.name,
                            processingStatus = AttachmentProcessingStatus.COMPLETED.name,
                            documentId = parsed.documentId ?: attachment.documentId,
                            extractionId = parsed.extractionId,
                            extractedSummary = parsed.summary,
                            syncStatus = "SYNCED",
                            updatedAt = System.currentTimeMillis()
                        )
                        dao.updateAttachment(updated)
                        clearAttachmentError(attachment.attachmentId)
                        onProgress(AttachmentUploadStatus.ATTACHED)

                        syncAttachmentToFirestore(updated)

                        GeminiResult.Success(
                            AttachmentProcessingResult(
                                attachmentId = attachment.attachmentId,
                                documentId = updated.documentId,
                                extractionId = parsed.extractionId,
                                processingStatus = "COMPLETED",
                                extractedTextAvailability = !parsed.summary.isNullOrBlank(),
                                extractionSummary = parsed.summary
                            )
                        )
                    } else {
                        Log.w(TAG, "Backend processing unsuccessful (${parsed?.error}); falling back to local extraction.")
                        null
                    }
                } else {
                    Log.w(TAG, "Backend attachment upload returned HTTP ${response.code}; falling back to local extraction.")
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Backend attachment upload error (${e.message}); falling back to local extraction.")
            null
        }
    }

    private suspend fun completeWithLocalFallback(
        attachment: StudyAttachmentEntity,
        bytes: ByteArray,
        cachedFile: File?,
        extraTextContent: String,
        onProgress: (AttachmentUploadStatus) -> Unit
    ): GeminiResult<AttachmentProcessingResult> {
        dao.updateAttachmentStatus(attachment.attachmentId, AttachmentUploadStatus.PROCESSING.name, AttachmentProcessingStatus.PROCESSING.name)
        onProgress(AttachmentUploadStatus.PROCESSING)

        val ensuredFile = cachedFile ?: runCatching {
            LocalDocumentExtractor.cacheAttachmentBytes(
                context = context,
                attachmentId = attachment.attachmentId,
                fileName = attachment.originalFileName,
                bytes = bytes
            )
        }.getOrNull()

        val extraction = LocalDocumentExtractor.extract(
            context = context,
            cachedFile = ensuredFile,
            bytes = bytes,
            fileName = attachment.originalFileName,
            mimeType = attachment.mimeType
        )

        var resolvedExtractedText = extraction.extractedText
        var resolvedSummary = extraction.summary

        if (resolvedExtractedText.isBlank() && extraction.needsVisionOcr) {
            val ocrText = extractTextViaVisionOcr(
                fileName = attachment.originalFileName,
                mimeType = attachment.mimeType,
                bytes = bytes,
                cachedFile = ensuredFile
            )
            if (ocrText.isNotBlank()) {
                resolvedExtractedText = ocrText
                val sizeLabel = LocalDocumentExtractor.formatReadableSize(bytes.size.toLong())
                val preview = ocrText
                    .replace(Regex("--- Page \\d+ ---\\s*"), "")
                    .take(360)
                    .trim()
                val suffix = if (ocrText.length > 360) "…" else ""
                val kind = if (attachment.mimeType.startsWith("image/")) "Image OCR" else "PDF OCR"
                resolvedSummary = "$kind ($sizeLabel): $preview$suffix"
            }
        }

        val combinedText = buildString {
            if (resolvedExtractedText.isNotBlank()) append(resolvedExtractedText)
            if (extraTextContent.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append(extraTextContent.trim())
            }
        }
        saveExtractedTextSidecar(attachment.attachmentId, combinedText)

        val updated = attachment.copy(
            uploadStatus = AttachmentUploadStatus.ATTACHED.name,
            processingStatus = AttachmentProcessingStatus.COMPLETED.name,
            extractionId = "local_${attachment.attachmentId}",
            extractedSummary = resolvedSummary,
            localUri = ensuredFile?.let { Uri.fromFile(it).toString() } ?: attachment.localUri,
            syncStatus = SYNC_STATUS_LOCAL_READY,
            updatedAt = System.currentTimeMillis()
        )
        dao.updateAttachment(updated)
        clearAttachmentError(attachment.attachmentId)
        onProgress(AttachmentUploadStatus.ATTACHED)

        return GeminiResult.Success(
            AttachmentProcessingResult(
                attachmentId = attachment.attachmentId,
                documentId = updated.documentId,
                extractionId = updated.extractionId,
                processingStatus = "COMPLETED",
                extractedTextAvailability = combinedText.isNotBlank(),
                extractionSummary = updated.extractedSummary
            )
        )
    }

    /**
     * Uses the live multimodal vision endpoint (`solve_image`) to transcribe text verbatim
     * from scanned/image-only PDF pages or attached study photos.
     */
    private suspend fun extractTextViaVisionOcr(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        cachedFile: File?
    ): String {
        return try {
            val lowerMime = mimeType.trim().lowercase(Locale.US)
            val pageImages: List<Pair<Int, String>> = when {
                lowerMime == "application/pdf" || fileName.lowercase(Locale.US).endsWith(".pdf") -> {
                    LocalDocumentExtractor.renderPdfPagesAsJpegBase64(cachedFile, maxPages = 3)
                }
                lowerMime.startsWith("image/") -> {
                    val compressed = LocalDocumentExtractor.compressImageBytesToJpegBase64(bytes)
                    if (!compressed.isNullOrBlank()) listOf(1 to compressed) else emptyList()
                }
                else -> emptyList()
            }

            if (pageImages.isEmpty()) return ""

            val solutionAdapter = moshi.adapter(StudySolutionData::class.java)
            val transcribed = StringBuilder()

            for ((pageNum, b64) in pageImages) {
                if (transcribed.length >= MAX_SINGLE_FILE_CONTEXT_CHARS) break
                val ocrPrompt = "Transcribe ALL visible text, headings, equations, bullet points, code, and table values verbatim from this document page. Put the complete verbatim transcription in the 'answer' field. Do NOT invent, guess, or add anything that is not visibly printed in the image."
                val result = geminiClient.generateStudyTool(
                    operation = "solve_image",
                    topic = fileName,
                    imageBase64 = b64,
                    imageMimeType = "image/jpeg",
                    prompt = ocrPrompt
                )
                if (result is GeminiResult.Success) {
                    val pageText = parseVisionOcrPayload(result.data, solutionAdapter)
                    if (pageText.isNotBlank() && LocalDocumentExtractor.isReadableText(pageText)) {
                        if (transcribed.isNotEmpty()) transcribed.append("\n\n")
                        if (pageImages.size > 1) {
                            transcribed.append("--- Page ").append(pageNum).append(" (OCR) ---\n")
                        }
                        transcribed.append(pageText)
                    }
                }
            }

            LocalDocumentExtractor.normalizeExtractedText(transcribed.toString())
                .take(MAX_SINGLE_FILE_CONTEXT_CHARS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Vision OCR fallback skipped for $fileName: ${e.message}")
            ""
        }
    }

    private fun parseVisionOcrPayload(
        rawJson: String,
        adapter: com.squareup.moshi.JsonAdapter<StudySolutionData>
    ): String {
        val parsed = runCatching { adapter.fromJson(rawJson) }.getOrNull()
        if (parsed != null) {
            val parts = mutableListOf<String>()
            if (parsed.problem.isNotBlank() && !parsed.problem.equals("Transcribe", ignoreCase = true)) {
                parts.add(parsed.problem.trim())
            }
            if (parsed.answer.isNotBlank()) {
                parts.add(parsed.answer.trim())
            } else if (parsed.steps.isNotEmpty()) {
                parts.add(
                    parsed.steps.joinToString("\n") { step ->
                        listOf(step.title, step.explanation).filter { it.isNotBlank() }.joinToString(": ")
                    }
                )
            }
            if (parsed.finalAnswer.isNotBlank() && parts.none { it.contains(parsed.finalAnswer.trim()) }) {
                parts.add(parsed.finalAnswer.trim())
            }
            return LocalDocumentExtractor.normalizeExtractedText(parts.joinToString("\n"))
        }
        return ""
    }

    private fun extractedTextSidecarFile(attachmentId: String): File {
        return File(LocalDocumentExtractor.getAttachmentsDir(context), "${attachmentId}_extracted.txt")
    }

    private fun saveExtractedTextSidecar(attachmentId: String, text: String) {
        if (text.isBlank()) return
        runCatching {
            extractedTextSidecarFile(attachmentId).writeText(text)
        }.onFailure {
            Log.w(TAG, "Failed to persist extracted text sidecar: ${it.message}")
        }
    }

    private fun isPlaceholderSummary(summary: String?): Boolean {
        if (summary.isNullOrBlank()) return true
        val lower = summary.lowercase(Locale.US)
        return lower.contains("text could not be extracted") ||
            lower.contains("appears to contain scanned/image pages") ||
            lower.contains("attached locally") ||
            lower.contains("cached locally") ||
            lower.endsWith("attached.")
    }

    fun readExtractedTextForAttachment(attachment: StudyAttachmentEntity): String {
        val sidecar = extractedTextSidecarFile(attachment.attachmentId)
        if (sidecar.exists() && sidecar.canRead()) {
            val content = runCatching { sidecar.readText() }.getOrNull()?.trim().orEmpty()
            val isPlainText = attachment.mimeType.equals("text/plain", ignoreCase = true)
            if (content.isNotBlank() && (isPlainText || LocalDocumentExtractor.isReadableText(content))) {
                return content
            }
        }
        return ""
    }

    /**
     * Reads cached extracted text for [attachment], and if the sidecar is missing or contains
     * stale/garbled text from an older extractor, automatically re-extracts from the locally
     * cached file (with PDFBox + Vision OCR fallback) and refreshes the cache.
     */
    suspend fun readOrReextractTextForAttachment(attachment: StudyAttachmentEntity): String = withContext(Dispatchers.IO) {
        val existing = readExtractedTextForAttachment(attachment)
        if (existing.isNotBlank()) return@withContext existing

        val bytes = LocalDocumentExtractor.readBytesFromLocalUri(context, attachment.localUri)
        if (bytes != null && bytes.isNotEmpty()) {
            val cachedFile = resolveLocalFile(attachment.localUri) ?: runCatching {
                LocalDocumentExtractor.cacheAttachmentBytes(
                    context = context,
                    attachmentId = attachment.attachmentId,
                    fileName = attachment.originalFileName,
                    bytes = bytes
                )
            }.getOrNull()

            val extraction = LocalDocumentExtractor.extract(
                context = context,
                cachedFile = cachedFile,
                bytes = bytes,
                fileName = attachment.originalFileName,
                mimeType = attachment.mimeType
            )

            var extracted = extraction.extractedText
            var updatedSummary = extraction.summary

            if (extracted.isBlank() && extraction.needsVisionOcr) {
                val ocrText = extractTextViaVisionOcr(
                    fileName = attachment.originalFileName,
                    mimeType = attachment.mimeType,
                    bytes = bytes,
                    cachedFile = cachedFile
                )
                if (ocrText.isNotBlank()) {
                    extracted = ocrText
                    val sizeLabel = LocalDocumentExtractor.formatReadableSize(bytes.size.toLong())
                    val preview = ocrText.replace(Regex("--- Page \\d+ ---\\s*"), "").take(360).trim()
                    val suffix = if (ocrText.length > 360) "…" else ""
                    val kind = if (attachment.mimeType.startsWith("image/")) "Image OCR" else "PDF OCR"
                    updatedSummary = "$kind ($sizeLabel): $preview$suffix"
                }
            }

            if (extracted.isNotBlank()) {
                saveExtractedTextSidecar(attachment.attachmentId, extracted)
                runCatching {
                    dao.updateAttachment(
                        attachment.copy(
                            extractedSummary = updatedSummary,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                return@withContext extracted
            }
        }

        // Only fall back to backend-provided summary if it is genuinely synced content (never a placeholder)
        val summary = attachment.extractedSummary?.trim().orEmpty()
        if (attachment.syncStatus == "SYNCED" &&
            !isPlaceholderSummary(summary) &&
            LocalDocumentExtractor.isReadableText(summary)
        ) {
            return@withContext summary
        }

        ""
    }

    private fun resolveLocalFile(localUri: String?): File? {
        if (localUri.isNullOrBlank()) return null
        val parsed = runCatching { Uri.parse(localUri) }.getOrNull()
        val path = when {
            parsed?.scheme == "file" -> parsed.path
            localUri.startsWith("/") -> localUri
            else -> null
        } ?: return null
        val f = File(path)
        return if (f.exists() && f.canRead()) f else null
    }

    /**
     * Builds a grounded attachment block injected directly into the outgoing chat turn
     * so Sage AI reads the exact extracted document contents and never hallucinates when
     * a file cannot be parsed.
     */
    suspend fun buildAttachmentGroundingContext(attachments: List<StudyAttachmentEntity>): String = withContext(Dispatchers.IO) {
        val ready = attachments.filter {
            !it.isDeleted &&
                (it.uploadStatus == AttachmentUploadStatus.ATTACHED.name ||
                    it.processingStatus == AttachmentProcessingStatus.COMPLETED.name)
        }
        if (ready.isEmpty()) return@withContext ""

        var remainingBudget = MAX_TOTAL_CONTEXT_CHARS
        var anyReadableContent = false

        buildString {
            appendLine("=== ATTACHED STUDY FILES (${ready.size} active) ===")
            for (att in ready) {
                if (remainingBudget <= 250) break
                val text = readOrReextractTextForAttachment(att).trim()
                val header = "[ATTACHED FILE: ${att.originalFileName} (${att.mimeType})]"
                appendLine(header)
                remainingBudget -= header.length

                if (text.isNotBlank()) {
                    anyReadableContent = true
                    val snippet = text.take(minOf(remainingBudget, MAX_SINGLE_FILE_CONTEXT_CHARS))
                    appendLine("--- BEGIN FILE CONTENT ---")
                    appendLine(snippet)
                    appendLine("--- END FILE CONTENT ---")
                    remainingBudget -= snippet.length
                } else {
                    appendLine("STATUS: No readable text could be extracted from this file (it may be scanned without OCR, password-protected, or empty).")
                    appendLine("CRITICAL RULE: Do NOT guess, invent, or fabricate any contents for \"${att.originalFileName}\". Honestly tell the user that you see \"${att.originalFileName}\" attached, explain that readable text could not be extracted from it, and suggest re-attaching a text-selectable PDF or using Scan & Solve.")
                }
                appendLine()
            }

            if (anyReadableContent) {
                appendLine("GROUNDING RULE: Answer the user's question directly and accurately using ONLY the actual content inside the attached file(s) above. When asked what is inside the file, summarize and quote real headings, facts, or points from the file content. Never invent details that are not present in the file.")
            } else {
                appendLine("GROUNDING RULE: Do NOT fabricate, guess, or hallucinate any document contents. Clearly state that no readable text could be extracted from the attached file(s).")
            }
        }.trim()
    }

    // --- 4. ATTACH EXISTING DOCUMENT TO NEW CONTEXT ---

    suspend fun attachExistingDocument(
        sourceDocumentId: String,
        targetContext: AttachmentContext
    ): GeminiResult<StudyAttachmentEntity> = withContext(Dispatchers.IO) {
        val existingDoc = dao.getUploadedDocumentById(sourceDocumentId)
            ?: return@withContext GeminiResult.Error("Source document does not exist: $sourceDocumentId")

        val newAttachmentId = "att_${UUID.randomUUID()}"
        val newAttachment = StudyAttachmentEntity(
            attachmentId = newAttachmentId,
            ownerUid = targetContext.ownerUid,
            documentId = sourceDocumentId,
            contextType = targetContext.contextType.name,
            contextId = targetContext.contextId,
            originalFileName = existingDoc.fileName,
            mimeType = existingDoc.mimeType,
            fileSize = existingDoc.fileSizeBytes,
            uploadStatus = AttachmentUploadStatus.ATTACHED.name,
            processingStatus = AttachmentProcessingStatus.COMPLETED.name,
            isDeleted = false,
            syncStatus = SYNC_STATUS_LOCAL_READY
        )

        dao.insertAttachment(newAttachment)
        syncAttachmentToFirestore(newAttachment)

        try {
            val idToken = authRepository?.getIdToken()
            if (!idToken.isNullOrBlank()) {
                val baseUrl = geminiClient.getEffectiveBackendUrl()
                val url = "${baseUrl}api/attachments/attach"

                val attachReq = AttachmentAttachRequest(
                    documentId = sourceDocumentId,
                    contextType = targetContext.contextType.name,
                    contextId = targetContext.contextId
                )
                val jsonAdapter = moshi.adapter(AttachmentAttachRequest::class.java)
                val body = jsonAdapter.toJson(attachReq).toRequestBody("application/json; charset=utf-8".toMediaType())

                val req = Request.Builder()
                    .url(url)
                    .post(body)
                    .addHeader("Authorization", "Bearer $idToken")
                    .addHeader("x-user-uid", targetContext.ownerUid)
                    .build()

                httpClient.newCall(req).execute().close()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Backend attach sync deferred (offline): ${e.message}")
        }

        GeminiResult.Success(newAttachment)
    }

    // --- 5. CONTEXT-SCOPED RETRIEVAL (FLOW) ---

    fun getAttachmentsForContext(context: AttachmentContext): Flow<List<StudyAttachmentEntity>> {
        return dao.getAttachmentsForContext(context.contextType.name, context.contextId)
    }

    suspend fun getAttachmentsForContextOnce(context: AttachmentContext): List<StudyAttachmentEntity> = withContext(Dispatchers.IO) {
        dao.getAttachmentsForContextOnce(context.contextType.name, context.contextId)
    }

    fun getAllAttachmentsForOwner(ownerUid: String): Flow<List<StudyAttachmentEntity>> {
        return dao.getAllAttachmentsForOwner(ownerUid)
    }

    suspend fun getAttachmentById(attachmentId: String): StudyAttachmentEntity? = withContext(Dispatchers.IO) {
        dao.getAttachmentById(attachmentId)
    }

    // --- 6. REFERENCE-AWARE DELETION ---

    suspend fun removeFromContext(attachmentId: String): Boolean = withContext(Dispatchers.IO) {
        val attachment = dao.getAttachmentById(attachmentId) ?: return@withContext false
        val documentId = attachment.documentId

        dao.softDeleteAttachment(attachmentId)
        clearAttachmentError(attachmentId)

        try {
            if (authRepository?.isUserAuthenticated == true && firestore != null) {
                val uid = attachment.ownerUid
                firestore.collection("users")
                    .document(uid)
                    .collection("attachments")
                    .document(attachmentId)
                    .update("isDeleted", true)
                    .await()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Firestore attachment soft delete deferred: ${e.message}")
        }

        notifyBackendDeletion(attachmentId, permanent = false)

        val remainingReferences = dao.countActiveAttachmentsForDocument(documentId)
        if (remainingReferences == 0) {
            Log.d(TAG, "Document $documentId has no remaining context references.")
        }
        true
    }

    suspend fun deletePermanently(documentId: String, ownerUid: String): Boolean = withContext(Dispatchers.IO) {
        dao.deleteUploadedDocument(documentId)
        notifyBackendDeletion(documentId, permanent = true)
        true
    }

    suspend fun deletePermanently(attachmentId: String): Boolean = withContext(Dispatchers.IO) {
        val attachment = dao.getAttachmentById(attachmentId)
        clearAttachmentError(attachmentId)
        if (attachment != null) {
            LocalDocumentExtractor.deleteCachedFile(context, attachment.localUri)
            runCatching { extractedTextSidecarFile(attachmentId).delete() }

            dao.hardDeleteAttachment(attachmentId)
            notifyBackendDeletion(attachmentId, permanent = true)
            val remaining = dao.countActiveAttachmentsForDocument(attachment.documentId)
            if (remaining == 0) {
                dao.deleteUploadedDocument(attachment.documentId)
            }
        } else {
            notifyBackendDeletion(attachmentId, permanent = true)
        }
        true
    }

    // --- 7. FIRESTORE METADATA SYNCHRONIZATION ---

    suspend fun syncAttachmentToFirestore(attachment: StudyAttachmentEntity) = withContext(Dispatchers.IO) {
        if (authRepository?.isUserAuthenticated != true || firestore == null) return@withContext
        val uid = attachment.ownerUid
        try {
            val firestoreModel = attachment.toFirestoreModel()
            firestore.collection("users")
                .document(uid)
                .collection("attachments")
                .document(attachment.attachmentId)
                .set(firestoreModel)
                .await()

            dao.updateAttachment(attachment.copy(syncStatus = "SYNCED"))
        } catch (e: Exception) {
            Log.w(TAG, "Firestore attachment metadata sync error: ${e.message}")
        }
    }

    private suspend fun notifyBackendDeletion(id: String, permanent: Boolean) {
        try {
            val idToken = authRepository?.getIdToken()
            if (idToken.isNullOrBlank()) return
            val baseUrl = geminiClient.getEffectiveBackendUrl()
            val url = "${baseUrl}api/attachments/$id?permanent=$permanent"

            val req = Request.Builder()
                .url(url)
                .delete()
                .addHeader("Authorization", "Bearer $idToken")
                .build()

            httpClient.newCall(req).execute().close()
        } catch (e: Exception) {
            Log.w(TAG, "Backend delete notification deferred: ${e.message}")
        }
    }

    // --- 8. URI IMPORT & SMART RETRY UTILITIES ---

    data class UriMetadata(
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long
    )

    fun readUriMetadata(uri: Uri): UriMetadata {
        var name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "attachment.pdf"
        var size = 0L
        val rawMime = context.contentResolver.getType(uri)

        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) {
                        val queriedName = cursor.getString(nameIndex)
                        if (!queriedName.isNullOrBlank()) name = queriedName
                    }
                    if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                        size = cursor.getLong(sizeIndex)
                    }
                }
            }
        } catch (_: Exception) {}

        val mime = inferMimeType(name, rawMime)
        return UriMetadata(name, mime, size)
    }

    suspend fun addAttachmentFromUri(
        attachmentContext: AttachmentContext,
        uri: Uri,
        onProgress: (AttachmentUploadStatus) -> Unit = {}
    ): GeminiResult<StudyAttachmentEntity> = withContext(Dispatchers.IO) {
        try {
            val meta = readUriMetadata(uri)
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext GeminiResult.Error(
                    "Could not read \"${meta.fileName}\" from the file picker. Make sure the file is downloaded on your device and try again."
                )

            val effectiveSize = if (meta.sizeBytes > 0) meta.sizeBytes else bytes.size.toLong()
            val validation = validateBytes(bytes, meta.fileName, meta.mimeType)
            if (!validation.isValid) {
                return@withContext GeminiResult.Error(
                    message = validation.errorMessage ?: "Invalid document format or size.",
                    diagnosticMessage = validation.errorCode ?: "VALIDATION_FAILED"
                )
            }

            val attachmentId = "att_${UUID.randomUUID()}"
            val cachedFile = LocalDocumentExtractor.cacheAttachmentBytes(
                context = context,
                attachmentId = attachmentId,
                fileName = meta.fileName,
                bytes = bytes
            )

            val draft = createAttachmentDraft(
                context = attachmentContext,
                fileName = meta.fileName,
                mimeType = validation.detectedMimeType ?: meta.mimeType,
                fileSize = effectiveSize,
                localUri = Uri.fromFile(cachedFile).toString(),
                attachmentId = attachmentId
            )

            val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val uploadRes = uploadAndProcessAttachment(
                attachmentId = draft.attachmentId,
                fileBase64 = base64,
                rawBytes = bytes,
                cachedFile = cachedFile,
                onProgress = onProgress
            )

            when (uploadRes) {
                is GeminiResult.Success -> {
                    val updated = dao.getAttachmentById(draft.attachmentId) ?: draft
                    GeminiResult.Success(updated)
                }
                is GeminiResult.Error -> {
                    GeminiResult.Error(uploadRes.message, uploadRes.diagnosticMessage)
                }
            }
        } catch (e: Exception) {
            GeminiResult.Error("Failed to attach file: ${e.message ?: "Unexpected error"}")
        }
    }

    suspend fun retryAttachmentUpload(
        attachmentId: String,
        onProgress: (AttachmentUploadStatus) -> Unit = {}
    ): GeminiResult<StudyAttachmentEntity> = withContext(Dispatchers.IO) {
        val attachment = dao.getAttachmentById(attachmentId)
            ?: return@withContext GeminiResult.Error("Attachment not found.")

        val bytes = LocalDocumentExtractor.readBytesFromLocalUri(context, attachment.localUri)
        if (bytes == null || bytes.isEmpty()) {
            val expiredMsg = "Original file access expired for \"${attachment.originalFileName}\". Please remove it and attach the PDF again."
            recordAttachmentError(attachmentId, expiredMsg)
            return@withContext GeminiResult.Error(expiredMsg, diagnosticMessage = "FILE_URI_EXPIRED")
        }

        // Ensure cached locally inside app-private storage so future retries never expire
        val cachedFile = LocalDocumentExtractor.cacheAttachmentBytes(
            context = context,
            attachmentId = attachment.attachmentId,
            fileName = attachment.originalFileName,
            bytes = bytes
        )
        val cachedUriStr = Uri.fromFile(cachedFile).toString()
        if (attachment.localUri != cachedUriStr) {
            dao.updateAttachment(attachment.copy(localUri = cachedUriStr, updatedAt = System.currentTimeMillis()))
        }

        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val uploadRes = uploadAndProcessAttachment(
            attachmentId = attachment.attachmentId,
            fileBase64 = base64,
            rawBytes = bytes,
            cachedFile = cachedFile,
            onProgress = onProgress
        )

        when (uploadRes) {
            is GeminiResult.Success -> {
                val updated = dao.getAttachmentById(attachmentId) ?: attachment
                GeminiResult.Success(updated)
            }
            is GeminiResult.Error -> {
                recordAttachmentError(attachmentId, uploadRes.message)
                GeminiResult.Error(uploadRes.message, uploadRes.diagnosticMessage)
            }
        }
    }
}
