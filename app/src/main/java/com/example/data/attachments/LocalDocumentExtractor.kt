package com.example.data.attachments

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.util.Log
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.Inflater
import java.util.zip.ZipInputStream

data class LocalExtractionResult(
    val summary: String,
    val extractedText: String,
    val pageCount: Int? = null,
    val needsVisionOcr: Boolean = false
)

/**
 * Handles app-private attachment caching and full on-device text/metadata extraction
 * (via Apache PDFBox-Android for digital PDFs, ZIP/XML parsing for DOCX/PPTX, and
 * PdfRenderer bitmap rendering for scanned/image PDF OCR fallback).
 */
object LocalDocumentExtractor {

    private const val TAG = "LocalDocExtractor"
    private const val ATTACHMENTS_DIR = "attachments"
    private const val MAX_EXTRACTED_CHARS = 14000
    private const val MAX_SUMMARY_CHARS = 360
    private const val MAX_PDF_PAGES_TO_PARSE = 25

    @Volatile
    private var pdfBoxInitialized = false

    private fun ensurePdfBoxInitialized(context: Context) {
        if (!pdfBoxInitialized) {
            synchronized(this) {
                if (!pdfBoxInitialized) {
                    runCatching {
                        PDFBoxResourceLoader.init(context.applicationContext)
                        pdfBoxInitialized = true
                    }.onFailure {
                        Log.w(TAG, "PDFBoxResourceLoader init warning: ${it.message}")
                    }
                }
            }
        }
    }

    fun getAttachmentsDir(context: Context): File {
        val dir = File(context.filesDir, ATTACHMENTS_DIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun cacheAttachmentBytes(
        context: Context,
        attachmentId: String,
        fileName: String,
        bytes: ByteArray
    ): File {
        val safeName = fileName
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .take(80)
            .ifBlank { "document.bin" }
        val target = File(getAttachmentsDir(context), "${attachmentId}_$safeName")
        target.writeBytes(bytes)
        return target
    }

    fun readBytesFromLocalUri(context: Context, localUri: String?): ByteArray? {
        if (localUri.isNullOrBlank()) return null
        return try {
            val parsed = Uri.parse(localUri)
            when {
                parsed.scheme == "file" && !parsed.path.isNullOrBlank() -> {
                    val file = File(parsed.path!!)
                    if (file.exists() && file.canRead()) file.readBytes() else null
                }
                localUri.startsWith("/") -> {
                    val file = File(localUri)
                    if (file.exists() && file.canRead()) file.readBytes() else null
                }
                else -> {
                    context.contentResolver.openInputStream(parsed)?.use { it.readBytes() }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read attachment bytes from $localUri: ${e.message}")
            null
        }
    }

    fun deleteCachedFile(context: Context, localUri: String?) {
        if (localUri.isNullOrBlank()) return
        try {
            val parsed = Uri.parse(localUri)
            val path = when {
                parsed.scheme == "file" -> parsed.path
                localUri.startsWith("/") -> localUri
                else -> null
            } ?: return
            val file = File(path)
            val cacheRoot = getAttachmentsDir(context).canonicalPath
            if (file.exists() && file.canonicalPath.startsWith(cacheRoot)) {
                file.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to delete cached attachment file: ${e.message}")
        }
    }

    /**
     * PDF 1.7 allows `%PDF-` to appear anywhere within the first 1024 bytes.
     */
    fun hasValidPdfHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val scanLimit = minOf(bytes.size, 1024)
        val prefix = String(bytes, 0, scanLimit, StandardCharsets.ISO_8859_1)
        return prefix.contains("%PDF-") || prefix.startsWith("%PDF")
    }

    /**
     * Guards against garbled binary/glyph streams so random noise is never passed to the AI.
     */
    fun isReadableText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 8) return false

        var lettersOrDigits = 0
        var weirdChars = 0
        for (ch in trimmed) {
            when {
                ch.isLetterOrDigit() -> lettersOrDigits++
                ch.isWhitespace() -> Unit
                ch in ".,;:!?()[]{}<>\"'/-_+*=&#@%$|^~\\`" -> Unit
                else -> weirdChars++
            }
        }
        val nonWhitespace = trimmed.count { !it.isWhitespace() }
        if (nonWhitespace == 0) return false

        val alphaRatio = lettersOrDigits.toFloat() / nonWhitespace.toFloat()
        val weirdRatio = weirdChars.toFloat() / nonWhitespace.toFloat()
        val words = trimmed.split(Regex("\\s+")).count { token -> token.count { it.isLetterOrDigit() } >= 2 }

        return alphaRatio >= 0.45f && weirdRatio <= 0.20f && words >= 2
    }

    fun extract(
        context: Context,
        cachedFile: File?,
        bytes: ByteArray,
        fileName: String,
        mimeType: String
    ): LocalExtractionResult {
        val lowerMime = mimeType.trim().lowercase(Locale.US)
        return when {
            lowerMime == "application/pdf" || fileName.lowercase(Locale.US).endsWith(".pdf") -> {
                extractPdf(context, cachedFile, bytes, fileName)
            }
            lowerMime == "text/plain" || fileName.lowercase(Locale.US).endsWith(".txt") -> {
                extractPlainText(bytes, fileName)
            }
            lowerMime.contains("wordprocessingml") || fileName.lowercase(Locale.US).endsWith(".docx") -> {
                extractOfficeXml(bytes, fileName, targetEntryPrefix = "word/document", label = "Word document")
            }
            lowerMime.contains("presentationml") || fileName.lowercase(Locale.US).endsWith(".pptx") -> {
                extractOfficeXml(bytes, fileName, targetEntryPrefix = "ppt/slides/slide", label = "Presentation")
            }
            lowerMime.startsWith("image/") -> {
                extractImageMetadata(bytes, fileName)
            }
            else -> {
                val sizeLabel = formatReadableSize(bytes.size.toLong())
                LocalExtractionResult(
                    summary = "$fileName ($sizeLabel) cached locally.",
                    extractedText = ""
                )
            }
        }
    }

    private fun extractPdf(
        context: Context,
        cachedFile: File?,
        bytes: ByteArray,
        fileName: String
    ): LocalExtractionResult {
        ensurePdfBoxInitialized(context)

        var pageCount: Int? = null
        var extractedText = ""

        // Tier 1: Full Apache PDFBox-Android extraction (handles ToUnicode CMaps, CIDFonts, ObjStm, etc.)
        try {
            PDDocument.load(bytes).use { document ->
                pageCount = document.numberOfPages
                if (!document.isEncrypted && document.numberOfPages > 0) {
                    val stripper = PDFTextStripper().apply {
                        sortByPosition = true
                    }
                    val pagesToParse = minOf(document.numberOfPages, MAX_PDF_PAGES_TO_PARSE)
                    val sb = StringBuilder()
                    for (page in 1..pagesToParse) {
                        if (sb.length >= MAX_EXTRACTED_CHARS) break
                        stripper.startPage = page
                        stripper.endPage = page
                        val pageText = normalizeExtractedText(stripper.getText(document))
                        if (pageText.isNotBlank()) {
                            if (sb.isNotEmpty()) sb.append("\n\n")
                            sb.append("--- Page ").append(page).append(" ---\n")
                            sb.append(pageText)
                        }
                    }
                    val candidate = sb.toString().take(MAX_EXTRACTED_CHARS).trim()
                    if (isReadableText(candidate)) {
                        extractedText = candidate
                    }
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "PDFBox extraction failed for $fileName, falling back to stream parser: ${e.message}")
        }

        if (pageCount == null) {
            pageCount = detectPdfPageCount(cachedFile, bytes)
        }

        // Tier 1b: Lightweight PDF stream fallback (for synthetic/minimal PDFs without full xref)
        if (extractedText.isBlank()) {
            val streamCandidate = extractPdfTextStreams(bytes)
            if (isReadableText(streamCandidate)) {
                extractedText = streamCandidate
            }
        }

        val sizeLabel = formatReadableSize(bytes.size.toLong())
        val pageLabel = when {
            pageCount != null && pageCount == 1 -> "1 page"
            pageCount != null && pageCount!! > 1 -> "$pageCount pages"
            else -> "PDF"
        }

        val summary = if (extractedText.isNotBlank()) {
            val preview = extractedText
                .replace(Regex("--- Page \\d+ ---\\s*"), "")
                .take(MAX_SUMMARY_CHARS)
                .trim()
            val suffix = if (extractedText.length > MAX_SUMMARY_CHARS) "…" else ""
            "PDF ($pageLabel • $sizeLabel): $preview$suffix"
        } else {
            "PDF ($pageLabel • $sizeLabel) attached. Appears to contain scanned/image pages."
        }

        return LocalExtractionResult(
            summary = summary,
            extractedText = extractedText,
            pageCount = pageCount,
            needsVisionOcr = extractedText.isBlank()
        )
    }

    /**
     * Renders up to [maxPages] pages of a scanned/image-only PDF into JPEG Base64 strings
     * for multimodal vision OCR transcription.
     */
    fun renderPdfPagesAsJpegBase64(
        cachedFile: File?,
        maxPages: Int = 3,
        maxWidthPx: Int = 1200
    ): List<Pair<Int, String>> {
        if (cachedFile == null || !cachedFile.exists()) return emptyList()
        val renderedPages = mutableListOf<Pair<Int, String>>()
        try {
            ParcelFileDescriptor.open(cachedFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = minOf(renderer.pageCount, maxPages)
                    for (index in 0 until count) {
                        renderer.openPage(index).use { page ->
                            val scale = if (page.width > 0) {
                                minOf(2.0f, maxWidthPx.toFloat() / page.width.toFloat())
                            } else {
                                1.5f
                            }
                            val targetW = maxOf(1, (page.width * scale).toInt())
                            val targetH = maxOf(1, (page.height * scale).toInt())
                            val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            try {
                                val canvas = Canvas(bitmap)
                                canvas.drawColor(Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                val out = ByteArrayOutputStream()
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                                val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                                renderedPages.add((index + 1) to b64)
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "PdfRenderer page rendering unavailable: ${e.message}")
        }
        return renderedPages
    }

    /**
     * Compresses an attached image byte array into a bounded JPEG Base64 string for OCR.
     */
    fun compressImageBytesToJpegBase64(bytes: ByteArray, maxDimension: Int = 1280): String? {
        return try {
            val original = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val width = original.width
            val height = original.height
            val scaled = if (width > maxDimension || height > maxDimension) {
                val ratio = width.toFloat() / height.toFloat()
                val newW: Int
                val newH: Int
                if (width > height) {
                    newW = maxDimension
                    newH = maxOf(1, (maxDimension / ratio).toInt())
                } else {
                    newH = maxDimension
                    newW = maxOf(1, (maxDimension * ratio).toInt())
                }
                Bitmap.createScaledBitmap(original, newW, newH, true)
            } else {
                original
            }

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            if (scaled !== original) scaled.recycle()
            original.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Throwable) {
            Log.w(TAG, "Image compression for OCR failed: ${e.message}")
            null
        }
    }

    private fun detectPdfPageCount(cachedFile: File?, bytes: ByteArray): Int? {
        if (cachedFile != null && cachedFile.exists()) {
            try {
                ParcelFileDescriptor.open(cachedFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount > 0) return renderer.pageCount
                    }
                }
            } catch (_: Throwable) {
                // Fall back to lightweight structural scan
            }
        }

        return try {
            val raw = String(bytes, StandardCharsets.ISO_8859_1)
            val count = Regex("/Type\\s*/Page\\b(?!s)").findAll(raw).count()
            if (count > 0) count else null
        } catch (_: Exception) {
            null
        }
    }

    internal fun extractPdfTextStreams(bytes: ByteArray): String {
        val raw = String(bytes, StandardCharsets.ISO_8859_1)
        val collected = StringBuilder()

        appendTextOperatorsFromBlock(raw, collected)

        var searchPos = 0
        while (collected.length < MAX_EXTRACTED_CHARS) {
            val streamIdx = raw.indexOf("stream", searchPos)
            if (streamIdx < 0) break

            var dataStart = streamIdx + 6
            if (dataStart < bytes.size && bytes[dataStart] == '\r'.code.toByte()) dataStart++
            if (dataStart < bytes.size && bytes[dataStart] == '\n'.code.toByte()) dataStart++

            val endIdx = raw.indexOf("endstream", dataStart)
            if (endIdx < 0) break

            val streamLength = endIdx - dataStart
            if (streamLength in 2..(4 * 1024 * 1024)) {
                val slice = bytes.copyOfRange(dataStart, endIdx)
                val inflated = tryInflate(slice)
                if (inflated != null) {
                    val decoded = String(inflated, StandardCharsets.ISO_8859_1)
                    appendTextOperatorsFromBlock(decoded, collected)
                }
            }
            searchPos = endIdx + 9
        }

        return normalizeExtractedText(collected.toString()).take(MAX_EXTRACTED_CHARS)
    }

    private fun tryInflate(compressed: ByteArray): ByteArray? {
        return try {
            val inflater = Inflater()
            inflater.setInput(compressed)
            val output = ByteArrayOutputStream(minOf(compressed.size * 3, 256 * 1024))
            val buffer = ByteArray(4096)
            var totalBytes = 0
            val maxDecompressedBytes = 2 * 1024 * 1024
            while (!inflater.finished() && totalBytes < maxDecompressedBytes) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    output.write(buffer, 0, count)
                    totalBytes += count
                }
            }
            inflater.end()
            if (output.size() > 0) output.toByteArray() else null
        } catch (_: Exception) {
            null
        }
    }

    private fun appendTextOperatorsFromBlock(content: String, out: StringBuilder) {
        if (!content.contains("BT") || !content.contains("ET")) return

        val btEtRegex = Regex("BT\\b(.*?)\\bET", setOf(RegexOption.DOT_MATCHES_ALL))
        for (match in btEtRegex.findAll(content)) {
            if (out.length >= MAX_EXTRACTED_CHARS) break
            val block = match.groupValues[1]
            extractParenthesizedPdfStrings(block, out)
            if (out.isNotEmpty() && !out.endsWith('\n')) {
                out.append('\n')
            }
        }
    }

    private fun extractParenthesizedPdfStrings(block: String, out: StringBuilder) {
        var i = 0
        val len = block.length
        while (i < len && out.length < MAX_EXTRACTED_CHARS) {
            if (block[i] == '(') {
                var depth = 1
                val token = StringBuilder()
                i++
                while (i < len && depth > 0) {
                    val ch = block[i]
                    when {
                        ch == '\\' && i + 1 < len -> {
                            val next = block[i + 1]
                            when (next) {
                                'n' -> token.append('\n')
                                'r' -> token.append(' ')
                                't' -> token.append(' ')
                                '(', ')', '\\' -> token.append(next)
                                in '0'..'7' -> {
                                    var octal = ""
                                    var k = i + 1
                                    while (k < len && octal.length < 3 && block[k] in '0'..'7') {
                                        octal += block[k]
                                        k++
                                    }
                                    val code = octal.toIntOrNull(8)
                                    if (code != null && code in 32..126) {
                                        token.append(code.toChar())
                                    }
                                    i = k - 2
                                }
                                else -> token.append(next)
                            }
                            i += 2
                        }
                        ch == '(' -> {
                            depth++
                            token.append(ch)
                            i++
                        }
                        ch == ')' -> {
                            depth--
                            if (depth > 0) token.append(ch)
                            i++
                        }
                        else -> {
                            token.append(ch)
                            i++
                        }
                    }
                }
                val cleaned = token.toString()
                if (cleaned.any { it.isLetterOrDigit() }) {
                    if (out.isNotEmpty() && !out.last().isWhitespace()) {
                        out.append(' ')
                    }
                    out.append(cleaned)
                }
            } else {
                i++
            }
        }
    }

    private fun extractPlainText(bytes: ByteArray, fileName: String): LocalExtractionResult {
        val text = normalizeExtractedText(String(bytes, StandardCharsets.UTF_8)).take(MAX_EXTRACTED_CHARS)
        val sizeLabel = formatReadableSize(bytes.size.toLong())
        val preview = text.take(MAX_SUMMARY_CHARS).trim()
        val summary = if (preview.isNotBlank()) {
            "Text ($sizeLabel): $preview${if (text.length > MAX_SUMMARY_CHARS) "…" else ""}"
        } else {
            "$fileName ($sizeLabel) attached locally."
        }
        return LocalExtractionResult(summary = summary, extractedText = text)
    }

    private fun extractOfficeXml(
        bytes: ByteArray,
        fileName: String,
        targetEntryPrefix: String,
        label: String
    ): LocalExtractionResult {
        val extracted = StringBuilder()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null && extracted.length < MAX_EXTRACTED_CHARS) {
                    val entryName = entry.name.lowercase(Locale.US)
                    if (entryName.startsWith(targetEntryPrefix) && entryName.endsWith(".xml")) {
                        val xml = zis.readBytes().toString(StandardCharsets.UTF_8)
                        val plain = xml
                            .replace(Regex("<[^>]+>"), " ")
                            .replace("&amp;", "&")
                            .replace("&lt;", "<")
                            .replace("&gt;", ">")
                            .replace("&quot;", "\"")
                            .replace("&apos;", "'")
                        extracted.append(plain).append('\n')
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Local XML extraction warning for $fileName: ${e.message}")
        }

        val normalized = normalizeExtractedText(extracted.toString()).take(MAX_EXTRACTED_CHARS)
        val sizeLabel = formatReadableSize(bytes.size.toLong())
        val summary = if (normalized.isNotBlank()) {
            val preview = normalized.take(MAX_SUMMARY_CHARS).trim()
            "$label ($sizeLabel): $preview${if (normalized.length > MAX_SUMMARY_CHARS) "…" else ""}"
        } else {
            "$fileName ($label • $sizeLabel) cached locally."
        }
        return LocalExtractionResult(summary = summary, extractedText = normalized)
    }

    private fun extractImageMetadata(bytes: ByteArray, fileName: String): LocalExtractionResult {
        val sizeLabel = formatReadableSize(bytes.size.toLong())
        val dims = try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) "${opts.outWidth}×${opts.outHeight}px" else null
        } catch (_: Exception) {
            null
        }
        val detail = listOfNotNull(dims, sizeLabel).joinToString(" • ")
        return LocalExtractionResult(
            summary = "Image ($detail): $fileName attached.",
            extractedText = "",
            needsVisionOcr = true
        )
    }

    fun normalizeExtractedText(input: String): String {
        if (input.isBlank()) return ""
        val printable = buildString(input.length) {
            for (ch in input) {
                if (ch == '\n' || ch == '\t' || (ch.code >= 32 && ch.code != 127)) {
                    append(ch)
                }
            }
        }
        return printable
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex(" *\\n *"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    fun formatReadableSize(bytes: Long): String {
        return when {
            bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
