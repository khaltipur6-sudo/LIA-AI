package com.lia.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

sealed class Segment {
    data class Text(val text: String) : Segment()
    data class Code(val lang: String, val code: String) : Segment()
}

/** Splits a reply into plain text and fenced ``` code blocks. A block still streaming (no closing fence) is treated as code. */
fun parseSegments(src: String): List<Segment> {
    val out = mutableListOf<Segment>()
    var i = 0
    while (i < src.length) {
        val start = src.indexOf("```", i)
        if (start < 0) {
            out += Segment.Text(src.substring(i)); break
        }
        if (start > i) out += Segment.Text(src.substring(i, start))
        val langEnd = src.indexOf('\n', start + 3).let { if (it < 0) src.length else it }
        val lang = src.substring(start + 3, langEnd).trim()
        val end = src.indexOf("```", langEnd)
        if (end < 0) {
            out += Segment.Code(lang, src.substring(minOf(langEnd + 1, src.length)).trimEnd())
            break
        }
        out += Segment.Code(lang, src.substring(minOf(langEnd + 1, end), end).trimEnd('\n'))
        i = end + 3
    }
    return out.filter { it !is Segment.Text || it.text.isNotBlank() }
}

fun extensionFor(lang: String): String = when (lang.lowercase()) {
    "kotlin", "kt" -> "kt"
    "java" -> "java"
    "python", "py" -> "py"
    "javascript", "js" -> "js"
    "typescript", "ts" -> "ts"
    "html" -> "html"
    "css" -> "css"
    "c++", "cpp" -> "cpp"
    "c" -> "c"
    "csharp", "c#" -> "cs"
    "go" -> "go"
    "rust", "rs" -> "rs"
    "php" -> "php"
    "ruby", "rb" -> "rb"
    "swift" -> "swift"
    "bash", "sh", "shell" -> "sh"
    "json" -> "json"
    "xml" -> "xml"
    "sql" -> "sql"
    else -> "txt"
}

private val KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "if", "else", "when", "for", "while", "do", "return", "import", "package",
    "def", "lambda", "from", "as", "in", "is", "not", "and", "or", "None", "True", "False", "pass", "with", "try", "except", "finally", "raise",
    "function", "const", "let", "new", "this", "null", "true", "false", "undefined", "async", "await", "export", "default", "switch", "case", "break", "continue",
    "public", "private", "protected", "static", "void", "int", "long", "float", "double", "boolean", "char", "String", "extends", "implements", "throws", "throw", "catch",
    "include", "using", "namespace", "template", "typename", "struct", "enum", "auto", "nullptr", "std", "override", "suspend", "data", "sealed", "companion",
    "select", "where", "insert", "update", "delete", "create", "table", "begin", "end"
)

fun highlight(code: String, lang: String): AnnotatedString {
    val kw = Color(0xFFC792EA)
    val str = Color(0xFFC3E88D)
    val com = Color(0xFF6B7394)
    val num = Color(0xFFF78C6C)
    val tag = Color(0xFF38BDF8)
    val isMarkup = lang.lowercase() in setOf("html", "xml", "svg")
    val hashComments = lang.lowercase() in setOf("python", "py", "bash", "sh", "shell", "ruby", "rb", "yaml", "yml")

    return buildAnnotatedString {
        var i = 0
        val n = code.length
        while (i < n) {
            val c = code[i]
            when {
                // comments
                code.startsWith("//", i) && !isMarkup || (hashComments && c == '#') -> {
                    val e = code.indexOf('\n', i).let { if (it < 0) n else it }
                    withStyle(SpanStyle(color = com)) { append(code.substring(i, e)) }
                    i = e
                }
                code.startsWith("/*", i) -> {
                    val e = code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                    withStyle(SpanStyle(color = com)) { append(code.substring(i, e)) }
                    i = e
                }
                code.startsWith("<!--", i) -> {
                    val e = code.indexOf("-->", i + 4).let { if (it < 0) n else it + 3 }
                    withStyle(SpanStyle(color = com)) { append(code.substring(i, e)) }
                    i = e
                }
                // strings
                c == '"' || c == '\'' || c == '`' -> {
                    var j = i + 1
                    while (j < n && code[j] != c && code[j] != '\n') {
                        if (code[j] == '\\') j++
                        j++
                    }
                    val e = minOf(j + 1, n)
                    withStyle(SpanStyle(color = str)) { append(code.substring(i, e)) }
                    i = e
                }
                // html tags
                isMarkup && c == '<' -> {
                    val e = code.indexOf('>', i).let { if (it < 0) n else it + 1 }
                    withStyle(SpanStyle(color = tag)) { append(code.substring(i, e)) }
                    i = e
                }
                // numbers
                c.isDigit() -> {
                    var j = i
                    while (j < n && (code[j].isDigit() || code[j] == '.')) j++
                    withStyle(SpanStyle(color = num)) { append(code.substring(i, j)) }
                    i = j
                }
                // words
                c.isLetter() || c == '_' -> {
                    var j = i
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                    val w = code.substring(i, j)
                    if (!isMarkup && w in KEYWORDS) withStyle(SpanStyle(color = kw)) { append(w) } else append(w)
                    i = j
                }
                else -> {
                    append(c); i++
                }
            }
        }
    }
}

@Composable
fun CodeBlock(lang: String, code: String, onCopy: () -> Unit, onSave: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(Color(0xFF0A0D1F), RoundedCornerShape(12.dp))
            .border(1.dp, Color(0x3338BDF8), RoundedCornerShape(12.dp))
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xFF151A38), RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(lang.ifBlank { "code" }, color = NeonBlue, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Row {
                IconButton(onClick = onCopy) { Icon(Icons.Filled.ContentCopy, "Copy code", tint = TextHi) }
                IconButton(onClick = onSave) { Icon(Icons.Filled.Save, "Save code to file", tint = TextHi) }
            }
        }
        Text(
            text = highlight(code, lang),
            color = Color(0xFFD6DEFF),
            fontFamily = FontFamily.Monospace,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        )
    }
}
