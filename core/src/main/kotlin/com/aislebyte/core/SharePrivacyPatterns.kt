package com.aislebyte.core

/** Deterministic sharing rules. Ranges always refer to the original text and never include line breaks. */
object SharePrivacyPatterns {
    enum class Kind { ADDRESS, SECRET, PATH }
    data class Hit(val kind: Kind, val range: IntRange)

    private const val HEADER = """(?:(?:proxy-)?authorization|(?:set-)?cookie)"""
    private const val KEY = """(?:x[-_]api[-_]key|x[-_]auth[-_]token|(?:[a-z][a-z0-9]*[_-])?api[ _-]?key|access[ _-]?token|refresh[ _-]?token|client[ _-]?secret|secret[ _-]?key|password|비밀번호|접근[ \t]*토큰)"""
    private const val ASSIGN = """["']?[ \t]*[:=][ \t]*"""
    // Accept escaped quotes and mask up to end of line when a logged quoted field was cut short.
    private const val QUOTED = """(?:"((?:[^"\\\r\n]++|\\[^\r\n]?)*+)["]?|'((?:[^'\\\r\n]++|\\[^\r\n]?)*+)[']?)"""
    private const val QUOTED_OR_TOKEN = """(?:$QUOTED|([^\s,;"'}\]]+))"""
    private const val HOME = """(?:[A-Z]:[\\/]{1,2}Users[\\/]{1,2}|/(?:Users|home|sdcard)/|/storage/emulated/[0-9]{1,8}/|~[A-Za-z0-9_.-]{0,32}/)"""
    // The ampersand and fragment marker are delimiters only inside a URL query.
    private const val QUERY_VALUE = """(?:$QUOTED|([^\s&#"'}\]]*))"""
    private val assignedCredential = Regex(
        """(?<=[?&])$KEY=$QUERY_VALUE|(?<![\p{L}\p{N}])$KEY$ASSIGN$QUOTED_OR_TOKEN""", RegexOption.IGNORE_CASE,
    )
    // Look ahead so an empty field never consumes the next field's label as a match boundary.
    private val continuedCredential = Regex(
        """^[ \t]*["']?(?:$KEY$ASSIGN|$HEADER$ASSIGN(?:Bearer|Basic|Token)?[ \t]*)(?:\r\n|[\r\n])(?=[ \t]*(?:$QUOTED|([^ \t\r\n](?:[^\r\n]*[^ \t\r\n])?)))""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE),
    )
    private val rules = listOf(
        Kind.SECRET to assignedCredential,
        Kind.SECRET to continuedCredential,
        // Header credentials can contain multiple parameters, e.g. Digest or AWS signatures.
        Kind.SECRET to Regex("""\b$HEADER$ASSIGN(?:$QUOTED|((?:Bearer|Basic|Token)[ \t]+[^\s,;"'}\]]+)|([^\r\n]+))""", RegexOption.IGNORE_CASE),
        Kind.SECRET to Regex("""\b(?:Bearer|Basic)[ \t]+([A-Za-z0-9_./+~=-]{8,})""", RegexOption.IGNORE_CASE),
        Kind.SECRET to Regex("""(?<![A-Za-z0-9])((?:sk-(?:proj-|ant-)?|gh[pousr]_|github_pat_|xox[baprs]-)[A-Za-z0-9_-]{12,}|AIza[A-Za-z0-9_-]{35}|(?:AKIA|ASIA)[A-Z0-9]{16})(?![A-Za-z0-9_-])"""),
        Kind.ADDRESS to Regex("""(?:도로명[ \t]*주소|집[ \t]*주소|배송[ \t]*주소|거주지|주소|\b(?:(?:home|street|shipping|billing|postal|mailing)[ \t]+)?address)$ASSIGN(?:$QUOTED|([^\r\n;|]+))""", RegexOption.IGNORE_CASE),
        Kind.ADDRESS to Regex("""(?<![가-힣])((?:(?:[가-힣]{1,10}(?:특별자치도|특별시|광역시|도|시|군|구|읍|면|동)|서울|부산|대구|인천|광주|대전|울산|세종|제주)[ \t]+){0,5}[가-힣A-Za-z0-9·.]{1,30}(?:대로|로|길)[ \t]+[0-9]{1,5}(?:-[0-9]{1,5})?(?:[ \t,]+[0-9]{1,5}(?:동|호|층)){0,3})"""),
        Kind.ADDRESS to Regex("""(?i)\b([0-9]{1,6}[ \t]+(?:[A-Za-z][A-Za-z.'-]{0,24}[ \t]+){1,5}(?:Street|St|Road|Rd|Avenue|Ave|Lane|Ln|Drive|Dr|Boulevard|Blvd|Court|Ct)\b\.?(?:[ \t,]+(?:Apt\.?|Unit|Suite|#)[ \t]*[A-Za-z0-9-]+)?(?:,[ \t]*[A-Za-z][A-Za-z .'-]{0,30},[ \t]*[A-Z]{2}[ \t]+[0-9]{5}(?:-[0-9]{4})?)?)"""),
    )

    private val credentialLabel = Regex(
        """(?:$KEY[ \t]*[:=]?|$HEADER[ \t]*(?:[:=][ \t]*(?:Bearer|Basic|Token)?)?)""",
        RegexOption.IGNORE_CASE,
    )

    internal fun isCredentialLabel(text: String) = credentialLabel.matches(text.trim())

    private val homeRoot = Regex("""(?<![A-Za-z0-9])$HOME""", RegexOption.IGNORE_CASE)

    private val frameExtension = Regex("""\.[a-zA-Z0-9_]{1,16}$""")

    private fun pathRanges(text: String): List<IntRange> = buildList {
        var next = 0
        while (next < text.length) {
            val root = homeRoot.find(text, next) ?: break
            val start = root.range.first
            val quote = text.getOrNull(start - 1)?.takeIf { it == '"' || it == '\'' }
            var end = root.range.last + 1
            var firstSpace = -1
            while (end < text.length) {
                val ch = text[end]
                if (ch in "\r\n" || ch == quote) break
                if (quote == null) {
                    if (ch in "\t:\"'<>|,;()[]{}") break
                    // Keep spaces in directory names, e.g. C:\Users\Demo User\Work Folder\log.txt.
                    if (ch == '/' || ch == '\\') firstSpace = -1
                    if (ch == ' ' && firstSpace < 0) firstSpace = end
                }
                end++
            }
            // A stack frame's extension and :line suffix also delimit an unquoted filename containing spaces.
            val hasLineNumber = text.getOrNull(end) == ':' && text.getOrNull(end + 1)?.isDigit() == true
            val filenameHasExtension = firstSpace >= 0 && hasLineNumber &&
                frameExtension.containsMatchIn(text.substring(firstSpace + 1, end))
            val stop = if (firstSpace >= 0 && !filenameHasExtension) firstSpace else end
            if (stop > root.range.last + 1) add(start until stop)
            next = maxOf(stop, root.range.last + 1)
        }
    }

    fun matches(source: String): List<Hit> {
        // Normalize only one-to-one characters to preserve exact offsets (including CRLF and surrogate pairs).
        val normalized = buildString(source.length) {
            for (ch in source) append(when (ch) {
                in '！'..'～' -> (ch.code - 0xfee0).toChar()
                in "‐‑‒–−" -> '-'
                '　' -> ' '
                else -> ch
            })
        }
        return buildList {
            pathRanges(normalized).forEach { add(Hit(Kind.PATH, it)) }
            for ((kind, rule) in rules) {
                for (match in rule.findAll(normalized)) {
                    val value = (1 until match.groups.size).firstNotNullOf { match.groups[it] }
                    if (value.value.isNotEmpty()) add(Hit(kind, value.range))
                }
            }
        }
    }
}
