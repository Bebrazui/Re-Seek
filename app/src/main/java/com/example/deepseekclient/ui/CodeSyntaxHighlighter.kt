package com.example.deepseekclient.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle

/**
 * Lightweight, dependency-free syntax highlighter for chat code blocks.
 * It intentionally keeps the grammar simple: comments, strings, numbers,
 * keywords, function calls, types and markup tags/attributes.
 */
object CodeSyntaxHighlighter {

    private data class SyntaxPalette(
        val comment: Color,
        val keyword: Color,
        val string: Color,
        val number: Color,
        val function: Color,
        val type: Color,
        val tag: Color,
        val attr: Color,
        val punctuation: Color
    )

    private val darkPalette = SyntaxPalette(
        comment = Color(0xFF7C7C93),
        keyword = Color(0xFFC792EA),
        string = Color(0xFFA5D6A7),
        number = Color(0xFFF6C177),
        function = Color(0xFF82AAFF),
        type = Color(0xFF7FDBCA),
        tag = Color(0xFFF07178),
        attr = Color(0xFFF6C177),
        punctuation = Color(0xFFB8B8C8)
    )

    private val lightPalette = SyntaxPalette(
        comment = Color(0xFF6B7280),
        keyword = Color(0xFF7C3AED),
        string = Color(0xFF047857),
        number = Color(0xFFB45309),
        function = Color(0xFF2563EB),
        type = Color(0xFF0F766E),
        tag = Color(0xFFBE123C),
        attr = Color(0xFFB45309),
        punctuation = Color(0xFF525252)
    )

    private enum class LangKind {
        C_LIKE, PYTHON, SHELL, SQL, CSS, JSON, MARKUP, PLAIN;

        val supportsSlashStar: Boolean
            get() = this == C_LIKE || this == SQL || this == CSS || this == JSON
        val supportsSlashLine: Boolean
            get() = this == C_LIKE || this == JSON
        val supportsHashLine: Boolean
            get() = this == PYTHON || this == SHELL
        val supportsTripleQuotes: Boolean
            get() = this == C_LIKE || this == PYTHON
        val supportsBacktick: Boolean
            get() = this == C_LIKE
        val supportsDashLine: Boolean
            get() = this == SQL
        val highlightTypes: Boolean
            get() = this == C_LIKE || this == PYTHON
    }

    fun highlight(code: String, lang: String, isDark: Boolean): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        val palette = if (isDark) darkPalette else lightPalette
        val kind = kindFor(lang, code)
        return when (kind) {
            LangKind.MARKUP -> highlightMarkup(code, palette)
            LangKind.PLAIN -> AnnotatedString(code)
            else -> highlightCode(code, kind, palette)
        }
    }

    private fun kindFor(rawLang: String, code: String): LangKind {
        val lang = rawLang.trim().lowercase()
            .substringBefore(' ')
            .substringBefore('{')
            .removePrefix("language-")
            .trim()
        return when (lang) {
            "html", "htm", "xhtml", "xml", "svg", "vue", "svelte" -> LangKind.MARKUP
            "json", "jsonc", "json5" -> LangKind.JSON
            "python", "py", "pyw" -> LangKind.PYTHON
            "bash", "sh", "zsh", "shell", "console", "powershell", "ps1" -> LangKind.SHELL
            "sql", "mysql", "postgres", "postgresql", "sqlite" -> LangKind.SQL
            "css", "scss", "sass", "less" -> LangKind.CSS
            "text", "txt", "plaintext", "plain", "log", "output" -> LangKind.PLAIN
            "kotlin", "kt", "kts", "java", "javascript", "js", "jsx", "typescript", "ts", "tsx",
            "c", "h", "cpp", "c++", "cc", "hpp", "csharp", "cs", "go", "golang", "rust", "rs",
            "swift", "dart", "php", "scala", "groovy", "gradle", "lua", "r" -> LangKind.C_LIKE
            "" -> inferKind(code)
            else -> LangKind.C_LIKE
        }
    }

    private fun inferKind(code: String): LangKind {
        val head = code.trimStart().take(200).lowercase()
        return when {
            head.startsWith("<!doctype") || head.startsWith("<html") || head.startsWith("<svg") ||
                head.startsWith("<?xml") || (head.startsWith("<") && head.contains(">")) -> LangKind.MARKUP
            head.startsWith("{") || head.startsWith("[") -> LangKind.JSON
            else -> LangKind.C_LIKE
        }
    }

    private fun highlightCode(
        code: String,
        kind: LangKind,
        palette: SyntaxPalette
    ): AnnotatedString = buildAnnotatedString {
        val keywords = keywordsFor(kind)
        val n = code.length
        var i = 0

        while (i < n) {
            val c = code[i]

            // /* ... */ comments
            if (kind.supportsSlashStar && c == '/' && i + 1 < n && code[i + 1] == '*') {
                val close = code.indexOf("*/", i + 2)
                val end = if (close < 0) n else close + 2
                styled(code.substring(i, end), palette.comment, italic = true)
                i = end
                continue
            }

            // // ... comments
            if (kind.supportsSlashLine && c == '/' && i + 1 < n && code[i + 1] == '/') {
                val newline = code.indexOf('\n', i + 2)
                val end = if (newline < 0) n else newline
                styled(code.substring(i, end), palette.comment, italic = true)
                i = end
                continue
            }

            // -- ... comments (SQL)
            if (kind.supportsDashLine && c == '-' && i + 1 < n && code[i + 1] == '-') {
                val newline = code.indexOf('\n', i + 2)
                val end = if (newline < 0) n else newline
                styled(code.substring(i, end), palette.comment, italic = true)
                i = end
                continue
            }

            // # ... comments (Python / shell)
            if (kind.supportsHashLine && c == '#' && isHashCommentStart(code, i)) {
                val newline = code.indexOf('\n', i + 1)
                val end = if (newline < 0) n else newline
                styled(code.substring(i, end), palette.comment, italic = true)
                i = end
                continue
            }

            // Preprocessor directive (#include, #define, ...)
            if (kind == LangKind.C_LIKE && c == '#' && isLineStart(code, i)) {
                var end = i + 1
                while (end < n && isIdentPart(code[end])) end++
                if (end > i + 1) {
                    styled(code.substring(i, end), palette.keyword)
                    i = end
                    continue
                }
            }

            // CSS hex colors (#fff, #112233)
            if (kind == LangKind.CSS && c == '#') {
                var end = i + 1
                while (end < n && (code[end].isDigit() || code[end].lowercaseChar() in 'a'..'f')) end++
                if (end > i + 1) {
                    styled(code.substring(i, end), palette.number)
                    i = end
                    continue
                }
            }

            // Triple-quoted strings.
            if (kind.supportsTripleQuotes &&
                (code.startsWith("\"\"\"", i) || code.startsWith("'''", i))
            ) {
                val quote = code[i]
                val closing = "$quote$quote$quote"
                val close = code.indexOf(closing, i + 3)
                val end = if (close < 0) n else close + 3
                styled(code.substring(i, end), palette.string)
                i = end
                continue
            }

            // Quoted strings.
            if (c == '"' || c == '\'' || (c == '`' && kind.supportsBacktick)) {
                val end = scanString(code, i, c)
                val isJsonKey = kind == LangKind.JSON && nextNonSpace(code, end)?.let { code[it] } == ':'
                styled(
                    code.substring(i, end),
                    if (isJsonKey) palette.attr else palette.string
                )
                i = end
                continue
            }

            // Annotations (@Composable, @Override) and CSS at-rules (@media).
            if (c == '@' && kind != LangKind.JSON && kind != LangKind.PLAIN) {
                var end = i + 1
                while (end < n && (isIdentPart(code[end]) || code[end] == '-' || code[end] == '.')) end++
                if (end > i + 1) {
                    styled(
                        code.substring(i, end),
                        if (kind == LangKind.CSS) palette.keyword else palette.type
                    )
                    i = end
                    continue
                }
            }

            // Shell variable ($HOME, ${name}).
            if (kind == LangKind.SHELL && c == '$') {
                var end = i + 1
                if (end < n && code[end] == '{') {
                    val close = code.indexOf('}', end + 1)
                    end = if (close < 0) n else close + 1
                } else {
                    while (end < n && (isIdentPart(code[end]) || code[end] == '?' || code[end] == '#')) end++
                }
                if (end > i + 1) {
                    styled(code.substring(i, end), palette.attr)
                    i = end
                    continue
                }
            }

            // Numbers.
            if (c.isDigit() && (i == 0 || !(isIdentPart(code[i - 1]) || code[i - 1] == '.'))) {
                val end = scanNumber(code, i)
                styled(code.substring(i, end), palette.number)
                i = end
                continue
            }

            // Identifiers: keywords, functions, types, properties.
            if (isIdentStart(c)) {
                var end = i + 1
                while (end < n && isIdentPart(code[end])) end++
                val word = code.substring(i, end)
                val next = nextNonSpace(code, end)?.let { code[it] }
                when {
                    word in keywords -> styled(word, palette.keyword)
                    (kind == LangKind.CSS || kind == LangKind.JSON) && next == ':' ->
                        styled(word, palette.attr)
                    next == '(' -> styled(word, palette.function)
                    kind.highlightTypes && word.first().isUpperCase() -> styled(word, palette.type)
                    else -> append(word)
                }
                i = end
                continue
            }

            append(c)
            i++
        }
    }

    private fun highlightMarkup(code: String, palette: SyntaxPalette): AnnotatedString =
        buildAnnotatedString {
            val n = code.length
            var i = 0

            while (i < n) {
                if (code.startsWith("<!--", i)) {
                    val close = code.indexOf("-->", i + 4)
                    val end = if (close < 0) n else close + 3
                    styled(code.substring(i, end), palette.comment, italic = true)
                    i = end
                    continue
                }

                if (code[i] == '<') {
                    val tagEnd = findTagEnd(code, i)
                    val afterOpen = code.getOrNull(i + 1)
                    val isDeclaration = afterOpen == '!' || afterOpen == '?'
                    var j = i
                    styled("<", palette.punctuation)
                    j++
                    if (j < tagEnd && (code[j] == '/' || code[j] == '!' || code[j] == '?')) {
                        styled(code[j].toString(), palette.punctuation)
                        j++
                    }
                    while (j < tagEnd && code[j].isWhitespace()) {
                        append(code[j])
                        j++
                    }
                    val nameStart = j
                    while (j < tagEnd && (isIdentPart(code[j]) || code[j] == '-' || code[j] == ':')) j++
                    if (j > nameStart) {
                        styled(
                            code.substring(nameStart, j),
                            if (isDeclaration) palette.keyword else palette.tag
                        )
                    }
                    while (j < tagEnd) {
                        val ch = code[j]
                        when {
                            ch.isWhitespace() -> {
                                append(ch)
                                j++
                            }
                            ch == '=' || ch == '/' || ch == '?' -> {
                                styled(ch.toString(), palette.punctuation)
                                j++
                            }
                            ch == '"' || ch == '\'' -> {
                                val end = scanString(code, j, ch)
                                styled(code.substring(j, end), palette.string)
                                j = end
                            }
                            isIdentPart(ch) || ch == '-' || ch == ':' || ch == '@' -> {
                                var end = j + 1
                                while (end < tagEnd &&
                                    (isIdentPart(code[end]) || code[end] == '-' ||
                                        code[end] == ':' || code[end] == '.')
                                ) end++
                                styled(code.substring(j, end), palette.attr)
                                j = end
                            }
                            else -> {
                                append(ch)
                                j++
                            }
                        }
                    }
                    if (j < n && code[j] == '>') {
                        styled(">", palette.punctuation)
                        j++
                    }
                    i = j
                    continue
                }

                if (code[i] == '&') {
                    val semi = code.indexOf(';', i + 1)
                    if (semi in (i + 2)..(i + 10)) {
                        styled(code.substring(i, semi + 1), palette.number)
                        i = semi + 1
                        continue
                    }
                }

                append(code[i])
                i++
            }
        }

    private fun keywordsFor(kind: LangKind): Set<String> = when (kind) {
        LangKind.PYTHON -> PYTHON_KEYWORDS
        LangKind.SHELL -> SHELL_KEYWORDS
        LangKind.SQL -> SQL_KEYWORDS
        LangKind.CSS -> CSS_KEYWORDS
        LangKind.JSON -> JSON_KEYWORDS
        else -> C_LIKE_KEYWORDS
    }

    private fun findTagEnd(code: String, start: Int): Int {
        var j = start + 1
        var quote: Char? = null
        while (j < code.length) {
            val c = code[j]
            if (quote != null) {
                if (c == quote && code.getOrNull(j - 1) != '\\') quote = null
            } else if (c == '"' || c == '\'') {
                quote = c
            } else if (c == '>') {
                return j
            }
            j++
        }
        return code.length
    }

    private fun scanString(code: String, start: Int, quote: Char): Int {
        val n = code.length
        var j = start + 1
        while (j < n) {
            val ch = code[j]
            if (ch == '\\') {
                j += 2
                continue
            }
            if (ch == quote) return j + 1
            if (ch == '\n' && quote != '`') return j
            j++
        }
        return n
    }

    private fun scanNumber(code: String, start: Int): Int {
        val n = code.length
        var j = start
        if (code[j] == '0' && j + 1 < n && code[j + 1].lowercaseChar() in setOf('x', 'b', 'o')) {
            j += 2
            while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
            return j
        }
        while (j < n && (code[j].isDigit() || code[j] == '_')) j++
        if (j + 1 < n && code[j] == '.' && code[j + 1].isDigit()) {
            j++
            while (j < n && (code[j].isDigit() || code[j] == '_')) j++
        }
        if (j < n && (code[j] == 'e' || code[j] == 'E')) {
            var k = j + 1
            if (k < n && (code[k] == '+' || code[k] == '-')) k++
            if (k < n && code[k].isDigit()) {
                j = k + 1
                while (j < n && (code[j].isDigit() || code[j] == '_')) j++
            }
        }
        if (j < n && code[j] in "fFdDlLuU") j++
        return j
    }

    private fun nextNonSpace(code: String, from: Int): Int? {
        var i = from
        while (i < code.length && code[i].isWhitespace()) i++
        return i.takeIf { it < code.length }
    }

    private fun isLineStart(code: String, index: Int): Boolean {
        var i = index - 1
        while (i >= 0 && (code[i] == ' ' || code[i] == '\t')) i--
        return i < 0 || code[i] == '\n'
    }

    private fun isHashCommentStart(code: String, index: Int): Boolean {
        if (index == 0) return true
        val prev = code[index - 1]
        return prev == '\n' || prev.isWhitespace() || prev == ';' || prev == '(' || prev == ')' || prev == '|' || prev == '&'
    }

    private fun isIdentStart(c: Char): Boolean = c == '_' || c.isLetter()
    private fun isIdentPart(c: Char): Boolean = c == '_' || c.isLetterOrDigit()

    private fun AnnotatedString.Builder.styled(
        text: String,
        color: Color,
        italic: Boolean = false
    ) {
        if (text.isEmpty()) return
        pushStyle(SpanStyle(color = color, fontStyle = if (italic) FontStyle.Italic else null))
        append(text)
        pop()
    }

    private val JSON_KEYWORDS = setOf("true", "false", "null")

    private val CSS_KEYWORDS = setOf(
        "important", "media", "import", "keyframes", "font-face", "supports", "layer",
        "from", "to", "and", "not", "only", "screen", "print", "all", "inherit", "initial",
        "unset", "none", "auto"
    )

    private val C_LIKE_KEYWORDS = setOf(
        "abstract", "actual", "and", "annotation", "as", "async", "await", "boolean", "break",
        "byte", "case", "catch", "char", "class", "companion", "const", "constructor", "continue",
        "crate", "data", "default", "delegate", "delete", "do", "double", "dynamic", "else", "enum",
        "expect", "export", "extends", "external", "false", "final", "finally", "float", "fn", "for",
        "from", "fun", "func", "function", "get", "goto", "if", "implements", "import", "in", "inline",
        "instanceof", "int", "interface", "internal", "is", "lateinit", "let", "long", "loop",
        "match", "mod", "module", "mut", "namespace", "native", "new", "nil", "noinline", "nonlocal",
        "null", "object", "open", "operator", "out", "override", "package", "private", "protected",
        "pub", "public", "readonly", "record", "ref", "return", "sealed", "self", "Self", "set",
        "short", "sizeof", "static", "strictfp", "struct", "super", "suspend", "switch", "synchronized",
        "this", "throw", "throws", "trait", "transient", "true", "try", "type", "typealias", "typeof",
        "typeof", "unsafe", "unsigned", "use", "using", "val", "var", "virtual", "void", "volatile",
        "when", "where", "while", "with", "yield"
    )

    private val PYTHON_KEYWORDS = setOf(
        "and", "as", "assert", "async", "await", "break", "class", "continue", "def", "del", "elif",
        "else", "except", "False", "finally", "for", "from", "global", "if", "import", "in", "is",
        "lambda", "None", "nonlocal", "not", "or", "pass", "raise", "return", "True", "try", "while",
        "with", "yield", "match", "case", "self", "cls"
    )

    private val SHELL_KEYWORDS = setOf(
        "if", "then", "else", "elif", "fi", "for", "while", "until", "do", "done", "case", "esac",
        "function", "in", "select", "time", "return", "exit", "export", "local", "readonly",
        "declare", "typeset", "unset", "shift", "source", "alias", "echo", "cd", "pwd", "set",
        "read", "printf", "test", "true", "false", "sudo", "command", "exec", "eval", "trap", "wait"
    )

    private val SQL_KEYWORDS = setOf(
        "select", "from", "where", "insert", "into", "values", "update", "set", "delete", "create",
        "table", "alter", "drop", "index", "view", "join", "inner", "left", "right", "full", "outer",
        "on", "group", "by", "order", "having", "limit", "offset", "distinct", "as", "and", "or",
        "not", "null", "is", "in", "like", "between", "union", "all", "exists", "case", "when",
        "then", "else", "end", "primary", "key", "foreign", "references", "default", "constraint",
        "unique", "check", "asc", "desc", "count", "sum", "avg", "min", "max", "true", "false",
        "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE", "CREATE",
        "TABLE", "ALTER", "DROP", "INDEX", "VIEW", "JOIN", "INNER", "LEFT", "RIGHT", "FULL", "OUTER",
        "ON", "GROUP", "BY", "ORDER", "HAVING", "LIMIT", "OFFSET", "DISTINCT", "AS", "AND", "OR",
        "NOT", "NULL", "IS", "IN", "LIKE", "BETWEEN", "UNION", "ALL", "EXISTS", "CASE", "WHEN",
        "THEN", "ELSE", "END", "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "DEFAULT", "CONSTRAINT",
        "UNIQUE", "CHECK", "ASC", "DESC", "COUNT", "SUM", "AVG", "MIN", "MAX", "TRUE", "FALSE"
    )
}
