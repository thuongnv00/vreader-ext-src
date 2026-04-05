package com.kenshin.extensionmaker

import javafx.geometry.Orientation
import javafx.scene.control.*
import javafx.scene.layout.*

class MainView : BorderPane() {

    private val extensionTree = ExtensionTreeView()
    private val codeEditor    = CodeEditorView()
    private val resultView    = ResultView()
    private val toolbar       = ToolbarView(extensionTree, codeEditor, resultView)

    init {
        // Top toolbar
        top = toolbar

        // Main content — 3 panels
        val leftPanel = VBox().apply {
            prefWidth = 250.0
            children.addAll(
                    Label("Extensions").apply {
                        style = "-fx-font-weight: bold; -fx-padding: 8 12 8 12; -fx-font-size: 13px;"
                    },
                    extensionTree
            )
            VBox.setVgrow(extensionTree, Priority.ALWAYS)
            style = "-fx-background-color: #2b2b2b; -fx-border-color: #3c3f41; -fx-border-width: 0 1 0 0;"
        }

        val centerPanel = VBox().apply {
            children.addAll(
                    Label("Script Editor").apply {
                        style = "-fx-font-weight: bold; -fx-padding: 8 12 8 12; -fx-font-size: 13px;"
                    },
                    codeEditor
            )
            VBox.setVgrow(codeEditor, Priority.ALWAYS)
        }

        val rightPanel = VBox().apply {
            prefWidth = 350.0
            children.addAll(
                    Label("Result").apply {
                        style = "-fx-font-weight: bold; -fx-padding: 8 12 8 12; -fx-font-size: 13px;"
                    },
                    resultView
            )
            VBox.setVgrow(resultView, Priority.ALWAYS)
            style = "-fx-background-color: #2b2b2b; -fx-border-color: #3c3f41; -fx-border-width: 0 0 0 1;"
        }

        val splitPane = SplitPane().apply {
            orientation = Orientation.HORIZONTAL
            items.addAll(leftPanel, centerPanel, rightPanel)
            setDividerPositions(0.2, 0.75)
        }

        center = splitPane
        style = "-fx-background-color: #1e1f22;"
    }
}

