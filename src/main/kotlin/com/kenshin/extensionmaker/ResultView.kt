package com.kenshin.extensionmaker

import javafx.application.Platform
import javafx.scene.control.*
import javafx.scene.layout.*
import javafx.scene.paint.Color
import javafx.scene.text.Text
import javafx.scene.text.TextFlow

class ResultView : VBox() {

    private val tabPane = TabPane()

    // Tab Log
    private val logArea = TextArea().apply {
        isEditable = false
        style = """
            -fx-font-family: 'Consolas', monospace;
            -fx-font-size: 12px;
            -fx-background-color: #1e1f22;
            -fx-text-fill: #bbbbbb;
            -fx-control-inner-background: #1e1f22;
        """.trimIndent()
    }

    // Tab JSON result
    private val jsonArea = TextArea().apply {
        isEditable = false
        style = """
            -fx-font-family: 'Consolas', monospace;
            -fx-font-size: 12px;
            -fx-background-color: #1e1f22;
            -fx-text-fill: #a9b7c6;
            -fx-control-inner-background: #1e1f22;
        """.trimIndent()
    }

    // Tab Preview (danh sách truyện)
    private val previewList = ListView<String>().apply {
        style = """
            -fx-background-color: #1e1f22;
            -fx-control-inner-background: #2b2b2b;
            -fx-text-fill: #bbbbbb;
        """.trimIndent()
    }

    init {
        val logTab = Tab("📋 Log", logArea).apply { isClosable = false }
        val jsonTab = Tab("{ } JSON", jsonArea).apply { isClosable = false }
        val previewTab = Tab("👁 Preview", previewList).apply { isClosable = false }

        tabPane.tabs.addAll(logTab, jsonTab, previewTab)
        tabPane.style = "-fx-background-color: #2b2b2b;"

        VBox.setVgrow(tabPane, Priority.ALWAYS)
        children.add(tabPane)
    }

    fun log(message: String, isError: Boolean = false) {
        Platform.runLater {
            val prefix = if (isError) "❌ " else "✅ "
            logArea.appendText("$prefix$message\n")
        }
    }

    fun clear() {
        Platform.runLater {
            logArea.clear()
            jsonArea.clear()
            previewList.items.clear()
        }
    }

    fun showJson(json: String) {
        Platform.runLater {
            jsonArea.text = json
            tabPane.selectionModel.select(1)
        }
    }

    fun showMangaList(mangas: List<Map<String, String>>) {
        Platform.runLater {
            previewList.items.clear()
            mangas.forEach { manga ->
                val name  = manga["name"] ?: "Unknown"
                val link  = manga["link"] ?: ""
                previewList.items.add("📚 $name\n   🔗 $link")
            }
            tabPane.selectionModel.select(2)
        }
    }
}

