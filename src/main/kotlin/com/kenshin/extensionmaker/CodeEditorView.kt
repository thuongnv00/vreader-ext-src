package com.kenshin.extensionmaker

import javafx.scene.input.KeyCode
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
                "(?<KEYWORD>${keywords.joinToString("|") { "\\b$it\\b" }})" +
                        "|(?<API>${apiKeywords.joinToString("|") { "\\b$it\\b" }})" +
                        "|(?<FUNCTION>\\b[a-zA-Z_]\\w*(?=\\s*\\())" +
                        "|(?<MEMBER>\\.[a-zA-Z_]\\w*\\b)" +
                        "|(?<STRING>\"[^\"]*\"|'[^']*'|`[^`]*`)" +
                        "|(?<COMMENT>//[^\n]*|/\\*[^*]*\\*+(?:[^/*][^*]*\\*+)*/)" +
                        "|(?<NUMBER>\\b\\d+(\\.\\d+)?\\b)" +
                        "|(?<PAREN>[()])" +
                        "|(?<BRACE>[{}])" +
                        "|(?<BRACKET>[\\[\\]])" +
                        "|(?<SEMICOLON>;)"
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
                matcher.group("KEYWORD") != null -> "keyword"
                matcher.group("API")     != null -> "api"
                matcher.group("FUNCTION") != null -> "function"
                matcher.group("MEMBER")   != null -> "member"
                matcher.group("STRING")  != null -> "string"
                matcher.group("COMMENT") != null -> "comment"
                matcher.group("NUMBER")  != null -> "number"
                matcher.group("PAREN")   != null -> "paren"
                matcher.group("BRACE")   != null -> "brace"
                matcher.group("BRACKET") != null -> "bracket"
                matcher.group("SEMICOLON") != null -> "semicolon"
                else -> null
            }
            spansBuilder.add(emptyList(), matcher.start() - lastEnd)
            spansBuilder.add(listOfNotNull(styleClass), matcher.end() - matcher.start())
            lastEnd = matcher.end()
        }
        spansBuilder.add(emptyList(), text.length - lastEnd)
        return spansBuilder.create()
    }
}