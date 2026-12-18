package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.api.GeminiClient
import com.example.data.api.GeminiContent
import com.example.data.api.GeminiResult
import com.example.data.attachments.AttachmentContext
import com.example.data.attachments.AttachmentContextType
import com.example.data.attachments.AttachmentProcessingStatus
import com.example.data.attachments.AttachmentUploadStatus
import com.example.data.attachments.LocalDocumentExtractor
import com.example.data.attachments.StudyAttachmentEntity
import com.example.data.attachments.StudyAttachmentRepository
import com.example.data.local.PreferencesManager
import com.example.data.local.SageDatabase
import com.example.data.local.TopicEntity
import com.example.data.repository.SageRepository
import com.example.ui.components.AttachmentErrorBanner
import com.example.ui.components.ChatAttachmentPreviewRow
import com.example.ui.screens.documents.DocumentManagerScreen
import com.example.ui.theme.SageTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfAttachmentPipelineTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: SageDatabase
    private lateinit var repository: StudyAttachmentRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SageDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = StudyAttachmentRepository(
            context = context,
            dao = db.sageDao(),
            geminiClient = GeminiClient(backendUrlProvider = { "https://invalid.local/" }),
            authRepository = null,
            firestore = null
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun buildSamplePdfBytes(text: String): ByteArray {
        val pdf = """
            %PDF-1.4
            1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R /Contents 4 0 R >> endobj
            4 0 obj << /Length 64 >>
            stream
            BT /F1 12 Tf 72 720 Td ($text) Tj ET
            endstream
            endobj
            %%EOF
        """.trimIndent()
        return pdf.toByteArray(StandardCharsets.ISO_8859_1)
    }

    @Test
    fun validateBytes_acceptsPdfWithLeadingWhitespaceAndGenericMime() {
        val bytes = ("  \n" + String(buildSamplePdfBytes("Unit 1 Algorithms"), StandardCharsets.ISO_8859_1))
            .toByteArray(StandardCharsets.ISO_8859_1)

        val result = StudyAttachmentRepository.validateBytes(
            bytes = bytes,
            fileName = "algorithms_notes.pdf",
            declaredMimeType = "application/octet-stream"
        )

        assertTrue("Valid PDF with leading whitespace should pass validation", result.isValid)
        assertEquals("application/pdf", result.detectedMimeType)
    }

    @Test
    fun validateBytes_rejectsCorruptedNonPdfFileWithClearReason() {
        val invalidBytes = "NOT_A_REAL_PDF_HEADER".toByteArray(StandardCharsets.UTF_8)
        val result = StudyAttachmentRepository.validateBytes(
            bytes = invalidBytes,
            fileName = "broken.pdf",
            declaredMimeType = "application/pdf"
        )

        assertFalse(result.isValid)
        assertEquals("INVALID_FILE_SIGNATURE", result.errorCode)
        assertNotNull(result.errorMessage)
    }

    @Test
    fun addAndProcessPdf_fallsBackToLocalExtractionAndBuildsAiGroundingContext() = runTest {
        val pdfBytes = buildSamplePdfBytes("Operating Systems Deadlock Prevention Bankers Algorithm")
        val tempPdf = File(context.cacheDir, "os_unit3.pdf").apply { writeBytes(pdfBytes) }

        val ctx = AttachmentContext(
            contextType = AttachmentContextType.CHAT_CONVERSATION,
            contextId = "42",
            ownerUid = "local_user"
        )

        val result = repository.addAttachmentFromUri(ctx, Uri.fromFile(tempPdf))
        assertTrue("Expected attachment to succeed via local fallback, got $result", result is GeminiResult.Success)

        val saved = (result as GeminiResult.Success).data
        assertEquals(AttachmentUploadStatus.ATTACHED.name, saved.uploadStatus)
        assertEquals(AttachmentProcessingStatus.COMPLETED.name, saved.processingStatus)
        assertEquals(StudyAttachmentRepository.SYNC_STATUS_LOCAL_READY, saved.syncStatus)
        assertTrue(
            "Extracted summary should mention Bankers Algorithm",
            saved.extractedSummary.orEmpty().contains("Bankers Algorithm")
        )

        val grounding = repository.buildAttachmentGroundingContext(listOf(saved))
        assertTrue(grounding.contains("os_unit3.pdf"))
        assertTrue(grounding.contains("Operating Systems Deadlock Prevention"))

        // Clean up cached copy via deletePermanently
        repository.deletePermanently(saved.attachmentId)
        val cachedPath = Uri.parse(saved.localUri).path
        assertNotNull(cachedPath)
        assertFalse("Cached file should be removed on permanent delete", File(cachedPath!!).exists())
    }

    @Test
    fun retryAttachmentUpload_recoversPreviouslyFailedPdfFromLocalCache() = runTest {
        val pdfBytes = buildSamplePdfBytes("Database Normalization BCNF and 3NF")
        val ctx = AttachmentContext(
            contextType = AttachmentContextType.CHAT_CONVERSATION,
            contextId = "99",
            ownerUid = "local_user"
        )

        val cached = LocalDocumentExtractor.cacheAttachmentBytes(
            context = context,
            attachmentId = "att_retry_test",
            fileName = "dbms_notes.pdf",
            bytes = pdfBytes
        )

        val draft = repository.createAttachmentDraft(
            context = ctx,
            fileName = "dbms_notes.pdf",
            mimeType = "application/pdf",
            fileSize = pdfBytes.size.toLong(),
            localUri = Uri.fromFile(cached).toString(),
            attachmentId = "att_retry_test"
        )
        db.sageDao().updateAttachmentStatus(
            draft.attachmentId,
            AttachmentUploadStatus.UPLOAD_FAILED.name,
            AttachmentProcessingStatus.FAILED.name
        )

        val retryRes = repository.retryAttachmentUpload(draft.attachmentId)
        assertTrue("Retry should recover cleanly instead of looping failed", retryRes is GeminiResult.Success)

        val recovered = (retryRes as GeminiResult.Success).data
        assertEquals(AttachmentUploadStatus.ATTACHED.name, recovered.uploadStatus)
        assertEquals(StudyAttachmentRepository.SYNC_STATUS_LOCAL_READY, recovered.syncStatus)
        assertTrue(recovered.extractedSummary.orEmpty().contains("Database Normalization"))
    }

    @Test
    fun retryAttachmentUpload_surfacesClearMessageWhenOriginalUriExpired() = runTest {
        val ctx = AttachmentContext(
            contextType = AttachmentContextType.CHAT_CONVERSATION,
            contextId = "100",
            ownerUid = "local_user"
        )
        val draft = repository.createAttachmentDraft(
            context = ctx,
            fileName = "expired_file.pdf",
            mimeType = "application/pdf",
            fileSize = 2048L,
            localUri = "file:///nonexistent/path/expired_file.pdf",
            attachmentId = "att_expired_test"
        )

        val retryRes = repository.retryAttachmentUpload(draft.attachmentId)
        assertTrue(retryRes is GeminiResult.Error)
        val err = retryRes as GeminiResult.Error
        assertTrue(err.message.contains("expired", ignoreCase = true))
        assertEquals(err.message, repository.attachmentErrors.value[draft.attachmentId])
    }

    @Test
    fun attachmentUi_displaysLocalReadyBadgeErrorBannerAndAddPdfAction() {
        val localReadyPdf = StudyAttachmentEntity(
            attachmentId = "att_ui_1",
            ownerUid = "local_user",
            documentId = "doc_1",
            contextType = AttachmentContextType.CHAT_CONVERSATION.name,
            contextId = "1",
            originalFileName = "operating_systems_syllabus.pdf",
            mimeType = "application/pdf",
            fileSize = 102400L,
            uploadStatus = AttachmentUploadStatus.ATTACHED.name,
            processingStatus = AttachmentProcessingStatus.COMPLETED.name,
            extractedSummary = "Local PDF (3 pages): Operating Systems syllabus overview",
            syncStatus = StudyAttachmentRepository.SYNC_STATUS_LOCAL_READY
        )

        composeTestRule.setContent {
            SageTheme {
                DocumentManagerScreen(
                    attachments = listOf(localReadyPdf),
                    onBack = {},
                    onRemoveFromContext = {},
                    onDeletePermanently = {},
                    onRetry = {},
                    onAddFiles = {},
                    attachmentError = "File size (18.0 MB) exceeds the 15 MB limit.",
                    onDismissAttachmentError = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("doc_manager_add_file_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("attachment_error_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("File size (18.0 MB) exceeds the 15 MB limit.").assertIsDisplayed()
        composeTestRule.onNodeWithText("operating_systems_syllabus.pdf").assertIsDisplayed()
        composeTestRule.onNodeWithText("LOCAL READY").assertIsDisplayed()
    }

    private fun buildRealMultiPagePdfBytes(pageTexts: List<String>): ByteArray {
        PDFBoxResourceLoader.init(context)
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            for (text in pageTexts) {
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { stream ->
                    stream.beginText()
                    stream.setFont(PDType1Font.HELVETICA, 12f)
                    stream.newLineAtOffset(50f, 700f)
                    stream.showText(text)
                    stream.endText()
                }
            }
            doc.save(out)
        }
        return out.toByteArray()
    }

    @Test
    fun localDocumentExtractor_extractsRealMultiPagePdfViaPdfBox() {
        val pdfBytes = buildRealMultiPagePdfBytes(
            listOf(
                "CS301 Computer Networks: TCP Three Way Handshake and Congestion Control",
                "Module 2: Dijkstra Shortest Path Algorithm and OSPF Routing Protocol"
            )
        )
        val result = LocalDocumentExtractor.extract(
            context = context,
            cachedFile = null,
            bytes = pdfBytes,
            fileName = "networks_lecture.pdf",
            mimeType = "application/pdf"
        )

        assertEquals(2, result.pageCount)
        assertFalse("Digital text PDF should not require Vision OCR", result.needsVisionOcr)
        assertTrue(result.extractedText.contains("--- Page 1 ---"))
        assertTrue(result.extractedText.contains("TCP Three Way Handshake"))
        assertTrue(result.extractedText.contains("--- Page 2 ---"))
        assertTrue(result.extractedText.contains("Dijkstra Shortest Path Algorithm"))
    }

    @Test
    fun isReadableText_rejectsGarbledNoiseAndAcceptsStudyContent() {
        assertFalse(LocalDocumentExtractor.isReadableText("\u0001\u0002!!!@@@###"))
        assertFalse(LocalDocumentExtractor.isReadableText("a"))
        assertTrue(
            LocalDocumentExtractor.isReadableText(
                "Theorem 1: Every finite integral domain is a field. Example: Z_p where p is prime."
            )
        )
    }

    @Test
    fun buildAttachmentGroundingContext_autoReextractsStalePdfWithoutSidecar() = runTest {
        val pdfBytes = buildRealMultiPagePdfBytes(
            listOf("Quantum Mechanics Assignment: Schrodinger Time Independent Wave Equation")
        )
        val cached = LocalDocumentExtractor.cacheAttachmentBytes(
            context = context,
            attachmentId = "att_stale_pdf",
            fileName = "quantum_assignment.pdf",
            bytes = pdfBytes
        )
        // Simulate a stale pre-fix attachment that has a placeholder summary and NO sidecar text file
        val staleAttachment = StudyAttachmentEntity(
            attachmentId = "att_stale_pdf",
            ownerUid = "local_user",
            documentId = "doc_stale",
            contextType = AttachmentContextType.CHAT_CONVERSATION.name,
            contextId = "77",
            originalFileName = "quantum_assignment.pdf",
            mimeType = "application/pdf",
            fileSize = pdfBytes.size.toLong(),
            uploadStatus = AttachmentUploadStatus.ATTACHED.name,
            processingStatus = AttachmentProcessingStatus.COMPLETED.name,
            localUri = Uri.fromFile(cached).toString(),
            extractedSummary = "Local PDF (1 page) attached. Text could not be extracted.",
            syncStatus = StudyAttachmentRepository.SYNC_STATUS_LOCAL_READY
        )
        db.sageDao().insertAttachment(staleAttachment)

        val grounding = repository.buildAttachmentGroundingContext(listOf(staleAttachment))
        assertTrue(
            "Stale PDF should be automatically re-extracted via PDFBox",
            grounding.contains("Schrodinger Time Independent Wave Equation")
        )
        assertTrue(grounding.contains("--- BEGIN FILE CONTENT ---"))
        assertFalse(
            "Placeholder summary must not leak as extracted content",
            grounding.contains("Text could not be extracted.")
        )
    }

    @Test
    fun buildAttachmentGroundingContext_addsAntiHallucinationRuleForUnreadablePdf() = runTest {
        val emptyPdfBytes = buildRealMultiPagePdfBytes(listOf(""))
        val cached = LocalDocumentExtractor.cacheAttachmentBytes(
            context = context,
            attachmentId = "att_blank_pdf",
            fileName = "scanned_blank.pdf",
            bytes = emptyPdfBytes
        )
        val attachment = StudyAttachmentEntity(
            attachmentId = "att_blank_pdf",
            ownerUid = "local_user",
            documentId = "doc_blank",
            contextType = AttachmentContextType.CHAT_CONVERSATION.name,
            contextId = "78",
            originalFileName = "scanned_blank.pdf",
            mimeType = "application/pdf",
            fileSize = emptyPdfBytes.size.toLong(),
            uploadStatus = AttachmentUploadStatus.ATTACHED.name,
            processingStatus = AttachmentProcessingStatus.COMPLETED.name,
            localUri = Uri.fromFile(cached).toString(),
            extractedSummary = "PDF (1 page) attached. Appears to contain scanned/image pages.",
            syncStatus = StudyAttachmentRepository.SYNC_STATUS_LOCAL_READY
        )

        val grounding = repository.buildAttachmentGroundingContext(listOf(attachment))
        assertTrue(grounding.contains("scanned_blank.pdf"))
        assertTrue(
            "Must include explicit anti-hallucination rule when no text could be read",
            grounding.contains("Do NOT guess, invent, or fabricate")
        )
    }

    @Test
    fun sageRepository_injectsAttachmentContentIntoOutgoingUserTurnWithoutPollutingRoom() = runTest {
        var capturedHistory: List<GeminiContent> = emptyList()
        var capturedSystemPrompt = ""

        val recordingClient = object : GeminiClient() {
            override suspend fun generateContent(
                history: List<GeminiContent>,
                systemPrompt: String,
                mode: String,
                conversationId: String?,
                attachmentIds: List<String>,
                idToken: String?
            ): GeminiResult<String> {
                capturedHistory = history
                capturedSystemPrompt = systemPrompt
                return GeminiResult.Success("The file discusses Merge Sort with O(n log n) complexity.")
            }
        }

        val sageRepo = SageRepository(
            dao = db.sageDao(),
            geminiClient = recordingClient,
            preferencesManager = PreferencesManager(context)
        )
        val topicId = db.sageDao().insertTopic(TopicEntity(title = "Algorithms Chat", mode = "NORMAL"))

        val attachmentContext = """
            === ATTACHED STUDY FILES (1 active) ===
            [ATTACHED FILE: sorting_notes.pdf (application/pdf)]
            --- BEGIN FILE CONTENT ---
            Merge Sort uses Divide and Conquer with O(n log n) worst-case time complexity.
            --- END FILE CONTENT ---
        """.trimIndent()

        val result = sageRepo.sendMessage(
            topicId = topicId,
            userText = "What is inside the attached file?",
            currentMode = "NORMAL",
            attachmentContext = attachmentContext
        )

        assertTrue(result.isSuccess)
        val sentUserTurn = capturedHistory.last { it.role == "user" }.parts.joinToString("\n") { it.text }
        assertTrue(
            "Outgoing user turn must contain the extracted PDF content",
            sentUserTurn.contains("Merge Sort uses Divide and Conquer")
        )
        assertTrue(
            "Outgoing user turn must preserve the original user prompt",
            sentUserTurn.contains("What is inside the attached file?")
        )
        assertTrue(
            "System prompt should include the attached file grounding directive",
            capturedSystemPrompt.contains("ATTACHED FILE GROUNDING DIRECTIVE")
        )

        // Verify Room saved the clean user message only (without the injected file dump)
        val savedUserMsg = db.sageDao().getMessagesForTopicOnce(topicId).first { it.role == "user" }
        assertEquals("What is inside the attached file?", savedUserMsg.content)
    }
}
