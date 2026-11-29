package com.aislebyte.mira.documents

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.text.Normalizer
import java.util.Locale

internal const val MAX_DOCUMENT_BYTES = 10 * 1024 * 1024
internal const val MAX_PLAIN_BYTES = 256 * 1024
internal const val MAX_PDF_PAGES = 60
internal const val MAX_EXTRACTED_CHARS = 96_000
// Includes starting the isolated reader and loading the bundled OCR engine on its first use.
internal const val DOCUMENT_TIMEOUT_MS = 45_000L

internal data class DocumentQuote(val location: Int, val text: String) {
    override fun toString() = "DocumentQuote(location=$location)"
}

internal enum class DocumentIndicatorKind { EMAIL, PHONE, KOREAN_ID, ACCOUNT, SECRET }
internal data class DocumentIndicator(
    val kind: DocumentIndicatorKind,
    val locations: List<Int>,
)

internal class DocumentReview(
    val pdf: Boolean,
    val sourceCount: Int,
    val summary: List<DocumentQuote>,
    val keywords: List<String>,
    val indicators: List<DocumentIndicator>,
    val blankPdfPages: List<Int>,
    val ocrPdfPages: List<Int>,
    val unreadOcrPages: List<Int>,
    val uncheckedImages: Boolean,
    private val lines: List<DocumentQuote>,
) {
    fun evidence(keyword: String): List<DocumentQuote> {
        if (keyword.isEmpty()) return emptyList()
        return lines.asSequence().mapNotNull { line ->
            val word = WORD.findAll(line.text).firstOrNull { it.value.equals(keyword, ignoreCase = true) }
                ?: return@mapNotNull null
            val start = maxOf(0, word.range.first - 64)
            DocumentQuote(line.location, line.text.documentExcerpt(start))
        }.take(12).toList()
    }
}

private const val EXCERPT_CHARS = 220
private val WORD = Regex("""\p{L}[\p{L}\p{M}]{1,29}""")
private val SENTENCE_END = Regex("""[.!?。！？](?=\s|$)""")
private val STOP_WORDS = setOf(
    "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "has", "in", "is", "it", "of",
    "on", "or", "the", "that", "this", "to", "was", "were", "will", "with", "및", "그리고", "또는",
    "있는", "대한", "합니다", "따라", "위해", "경우", "해당", "이를",
)
private const val KOREAN_AREA = "1[016789]|2|3[123]|4[1234]|5[12345]|6[1234]|70|80|50[2-8]"
private const val KOREAN_PHONE =
    """(?:(?:\(0(?:$KOREAN_AREA)\)|0(?:$KOREAN_AREA))|\+82[ .-]?(?:\(0\)[ .-]?)?(?:$KOREAN_AREA))[ .-]?[0-9]{3,4}[ .-]?[0-9]{4}"""
private const val NORTH_AMERICAN_PHONE =
    """(?:\+?1[ .-]?)?(?:\([2-9][0-9]{2}\)[ .-]?|[2-9][0-9]{2}[ .-])[0-9]{3}[ .-][0-9]{4}"""
// Printed IBANs use groups of four, with a shorter final group. Compact IBANs use 15–34 characters.
private const val IBAN_SPACE = """[ \t\u00a0\u202f]"""
private const val IBAN_VALUE =
    """[A-Z]{2}[0-9]{2}(?:[A-Z0-9]{11,30}|(?:$IBAN_SPACE+[A-Z0-9]{4}){2,7}$IBAN_SPACE+[A-Z0-9]{1,4}|(?:$IBAN_SPACE+[A-Z0-9]{4}){3,7})(?![A-Z0-9])"""
private val ALTERNATIVE_HYPHENS = Regex("[‐‑‒–−]")
private val SENSITIVE_PATTERNS = mapOf(
    DocumentIndicatorKind.EMAIL to Regex("""(?<![\p{L}\p{N}._%+-])[\p{L}\p{N}._%+-]{1,64}@(?:[\p{L}\p{N}-]{1,63}\.){1,8}\p{L}{2,24}(?![\p{L}\p{N}_-])"""),
    DocumentIndicatorKind.PHONE to Regex("""(?<!\p{N})(?:$KOREAN_PHONE|$NORTH_AMERICAN_PHONE)(?!\p{N})"""),
    DocumentIndicatorKind.KOREAN_ID to Regex("""(?<!\p{N})[0-9]{6}[ -]?[1-8][0-9]{6}(?!\p{N})"""),
    DocumentIndicatorKind.ACCOUNT to Regex(
        """\bIBAN[ \t:=：-]{0,8}$IBAN_VALUE|(?:계좌(?:번호)?|카드번호|account[ \t]+number|card[ \t]+number)[ \t:=：-]{0,8}[A-Z0-9][0-9 -]{6,22}[0-9]""",
        RegexOption.IGNORE_CASE,
    ),
    DocumentIndicatorKind.SECRET to Regex(
        """(?:비밀번호|접근[ \t]*토큰|API[ _-]?KEY|password|access[ _-]?token|secret[ _-]?key)[ \t]{0,8}[:=：][ \t]{0,8}\S+""",
        RegexOption.IGNORE_CASE,
    ),
)

// One-to-one normalization preserves offsets into the original shared text.
internal fun sensitiveDocumentMatches(source: String): List<Pair<DocumentIndicatorKind, IntRange>> {
    val normalized = source.map { ch ->
        when (ch) {
            in '！'..'～' -> (ch.code - 0xfee0).toChar()
            in "‐‑‒–−" -> '-'
            else -> ch
        }
    }.joinToString("")
    return SENSITIVE_PATTERNS.flatMap { (kind, pattern) ->
        pattern.findAll(normalized).map { kind to it.range }.toList()
    }
}

internal fun decodePlainDocument(bytes: ByteArray): String? {
    val (charset, offset) = when {
        bytes.size >= 3 && bytes[0] == 0xef.toByte() && bytes[1] == 0xbb.toByte() &&
            bytes[2] == 0xbf.toByte() -> Charsets.UTF_8 to 3
        bytes.size >= 2 && bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte() -> Charsets.UTF_16LE to 2
        bytes.size >= 2 && bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte() -> Charsets.UTF_16BE to 2
        else -> Charsets.UTF_8 to 0
    }
    return try {
        charset.newDecoder().decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString().takeUnless { text ->
            text.any { it.isISOControl() && it != '\r' && it != '\n' && it != '\t' }
        }
    } catch (_: CharacterCodingException) {
        null
    }
}

internal fun buildDocumentReview(
    sources: List<String>,
    pdf: Boolean,
    ocrPages: List<Int> = emptyList(),
    unreadOcrPages: List<Int> = emptyList(),
    uncheckedImages: Boolean = false,
): DocumentReview {
    val lines = buildList {
        for ((sourceIndex, source) in sources.withIndex()) {
            for ((lineIndex, line) in source.lineSequence().withIndex()) {
                val location = if (pdf) sourceIndex + 1 else lineIndex + 1
                if (line.isNotBlank()) add(DocumentQuote(location, line.trim()))
            }
        }
    }
    val choices = lines.asSequence().map { line ->
        val sentenceEnd = SENTENCE_END.find(line.text)?.range?.last?.plus(1)
        val excerpt = if (sentenceEnd != null && sentenceEnd in 25..EXCERPT_CHARS) {
            line.text.take(sentenceEnd)
        } else {
            line.text.documentExcerpt()
        }
        DocumentQuote(line.location, excerpt)
    }.distinctBy { it.text }.toList()
    val primary = choices.filter { it.text.length >= 25 }.distinctBy { it.location }
    val summary = (primary.ifEmpty { choices }).take(4)

    val counts = mutableMapOf<String, Int>()
    val locations = mutableMapOf<DocumentIndicatorKind, MutableSet<Int>>()
    for (line in lines) {
        val normalized = Normalizer.normalize(line.text, Normalizer.Form.NFKC).replace(ALTERNATIVE_HYPHENS, "-")
        var hasSensitivePattern = false
        for ((kind, pattern) in SENSITIVE_PATTERNS) {
            if (pattern.containsMatchIn(normalized)) {
                locations.getOrPut(kind, ::linkedSetOf).add(line.location)
                hasSensitivePattern = true
            }
        }
        if (hasSensitivePattern) continue
        WORD.findAll(line.text).forEach { match ->
            val word = match.value.lowercase(Locale.ROOT)
            if (word !in STOP_WORDS) counts[word] = (counts[word] ?: 0) + 1
        }
    }
    val keywords = counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(12).map { it.key }
    return DocumentReview(
        pdf = pdf,
        sourceCount = if (pdf) sources.size else sources.firstOrNull().orEmpty().lineSequence().count(),
        summary = summary,
        keywords = keywords,
        indicators = DocumentIndicatorKind.entries.mapNotNull { kind ->
            locations[kind]?.let { DocumentIndicator(kind, it.toList()) }
        },
        blankPdfPages = if (pdf) {
            sources.indices.mapNotNull { index ->
                (index + 1).takeIf { sources[index].isBlank() && it !in unreadOcrPages }
            }
        } else emptyList(),
        ocrPdfPages = ocrPages,
        unreadOcrPages = unreadOcrPages,
        uncheckedImages = uncheckedImages,
        lines = lines,
    )
}

private fun String.documentExcerpt(start: Int = 0): String {
    val boundedStart = if (start > 0 && this[start].isLowSurrogate()) start - 1 else start
    var end = minOf(length, boundedStart + EXCERPT_CHARS)
    if (end < length && this[end].isLowSurrogate()) end--
    return buildString {
        if (boundedStart > 0) append('…')
        append(this@documentExcerpt, boundedStart, end)
        if (end < this@documentExcerpt.length) append('…')
    }
}