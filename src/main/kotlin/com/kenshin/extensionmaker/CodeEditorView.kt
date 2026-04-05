package com.kenshin.extensionmaker

import javafx.scene.input.KeyCode
import javafx.scene.input.MouseButton
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import org.fxmisc.richtext.CodeArea
import org.fxmisc.richtext.LineNumberFactory
import org.fxmisc.richtext.model.StyleSpans
import org.fxmisc.richtext.model.StyleSpansBuilder
import java.io.File
import java.util.regex.Pattern

class CodeEditorView : VBox() {

    val codeArea = CodeArea()
    var currentFile: File? = null

    private val keywords = arrayOf(
            "function", "var", "let", "const", "return", "if", "else",
            "for", "while", "break", "continue", "new", "this", "null",
            "undefined", "true", "false", "typeof", "instanceof",
            "async", "await", "export", "import", "class", "extends", "try", "catch", "finally", "throw"
    )

    private val apiKeywords = arrayOf(
            "fetch", "Response", "Html", "Console", "load", "sleep",
            "console", "URL", "document", "window", "JSON", "Promise"
    )

    private val pattern: Pattern by lazy {
        Pattern.compile(
                "(?<COMMENT>//[^\n]*|/\\*[^*]*\\*+(?:[^/*][^*]*\\*+)*/)" +
                        "|(?<KEYWORD>${keywords.joinToString("|") { "\\b$it\\b" }})" +
                        "|(?<API>${apiKeywords.joinToString("|") { "\\b$it\\b" }})" +
                        "|(?<STRING>\"[^\"]*\"|'[^']*'|`[^`]*`)" +
                        "|(?<NUMBER>\\b\\d+(\\.\\d+)?\\b)" +
                        "|(?<FUNCTION>\\b[a-zA-Z_]\\w*(?=\\s*\\())" +
                        "|(?<KEY>\\b\\w+(?=\\s*:))" +
                        "|(?<MEMBER>\\.[a-zA-Z_]\\w*\\b)" +
                        "|(?<IDENTIFIER>\\b[a-zA-Z_]\\w*\\b)" +
                        "|(?<PAREN>[()])" +
                        "|(?<BRACE>[{}])" +
                        "|(?<BRACKET>[\\[\\]])" +
                        "|(?<SEMICOLON>;)" +
                        "|(?<COMMA>,)" +
                        "|(?<OP>[!%&*+\\-/\\\\:=<>?^|~]+)"
        )
    }

    init {
        codeArea.paragraphGraphicFactory = LineNumberFactory.get(codeArea)
        codeArea.isWrapText = false

        // Syntax highlighting
        codeArea.textProperty().addListener { _, _, newText ->
            codeArea.setStyleSpans(0, computeHighlighting(newText))
        }

        // Ctrl+S để save
        codeArea.setOnKeyPressed { event ->
            if (event.isControlDown && event.code == KeyCode.S) {
                saveFile()
                event.consume()
            }
        }

        // Ctrl+Click để Go to Definition
        codeArea.setOnMouseClicked { event ->
            if (event.isControlDown && event.button == MouseButton.PRIMARY) {
                val hit = codeArea.hit(event.x, event.y)
                hit.characterIndex.ifPresent { index ->
                    val word = getWordAt(index)
                    if (word.isNotEmpty()) {
                        goToDefinition(word)
                    }
                }
            }
        }

        codeArea.style = "-fx-font-family: 'JetBrains Mono', 'Consolas', monospace; -fx-font-size: 13px;"
        codeArea.styleClass.add("code-area")

        VBox.setVgrow(codeArea, Priority.ALWAYS)
        children.add(codeArea)

        codeArea.replaceText("""
// Chọn file .js từ panel bên trái để chỉnh sửa
// hoặc tạo extension mới

function execute() {
  return Response.success([]);
}
        """.trimIndent())
    }

    fun loadFile(file: File) {
        currentFile = file
        codeArea.replaceText(file.readText())
    }

    fun saveFile() {
        currentFile?.writeText(codeArea.text)
    }

    fun getCode(): String = codeArea.text

    private fun computeHighlighting(text: String): StyleSpans<Collection<String>> {
        val matcher = pattern.matcher(text)
        val spansBuilder = StyleSpansBuilder<Collection<String>>()
        var lastEnd = 0

        while (matcher.find()) {
            val styleClass = when {
                matcher.group("COMMENT") != null -> "comment"
                matcher.group("KEYWORD") != null -> "keyword"
                matcher.group("API")     != null -> "api"
                matcher.group("STRING")  != null -> "string"
                matcher.group("NUMBER")  != null -> "number"
                matcher.group("FUNCTION") != null -> "function"
                matcher.group("KEY")      != null -> "key"
                matcher.group("MEMBER")   != null -> "member"
                matcher.group("IDENTIFIER") != null -> "identifier"
                matcher.group("PAREN")   != null -> "paren"
                matcher.group("BRACE")   != null -> "brace"
                matcher.group("BRACKET") != null -> "bracket"
                matcher.group("SEMICOLON") != null -> "semicolon"
                matcher.group("COMMA")     != null -> "comma"
                matcher.group("OP")        != null -> "op"
                else -> null
            }
            spansBuilder.add(emptyList(), matcher.start() - lastEnd)
            spansBuilder.add(listOfNotNull(styleClass), matcher.end() - matcher.start())
            lastEnd = matcher.end()
        }
        spansBuilder.add(emptyList(), text.length - lastEnd)
        return spansBuilder.create()
    }

    private fun getWordAt(index: Int): String {
        val text = codeArea.text
        if (index < 0 || index >= text.length) return ""

        var start = index
        while (start > 0 && Character.isJavaIdentifierPart(text[start - 1])) {
            start--
        }

        var end = index
        while (end < text.length && Character.isJavaIdentifierPart(text[end])) {
            end++
        }

        return text.substring(start, end).trim()
    }

    private fun goToDefinition(word: String) {
        val text = codeArea.text
        // Search for: var word, let word, const word, function word, async function word
        val patterns = listOf(
                "\\b(var|let|const|function)\\s+\\Q$word\\E\\b",
                "\\b(async\\s+function)\\s+\\Q$word\\E\\b",
                "\\b\\Q$word\\E\\s*[:=]"
        )

        for (patternStr in patterns) {
            val p = Pattern.compile(patternStr)
            val m = p.matcher(text)
            if (m.find()) {
                val start = m.start()
                val wordIndex = text.indexOf(word, start)
                if (wordIndex != -1) {
                    codeArea.moveTo(wordIndex)
                    codeArea.requestFollowCaret()
                    codeArea.selectRange(wordIndex, wordIndex + word.length)
                    return
                }
            }
        }
    }
}