package com.kenshin.extensionmaker

import javafx.application.Application
import javafx.scene.Scene
import javafx.stage.Stage

class MainApp : Application() {
    override fun start(stage: Stage) {
        val mainView = MainView()
        val scene = Scene(mainView, 1280.0, 800.0)

        // Load CSS
        val css = javaClass.getResource("/com/kenshin/extensionmaker/styles/dark-theme.css")
        if (css != null) {
            scene.stylesheets.add(css.toExternalForm())
        }

        stage.title = "VReader Extension Maker"
        stage.scene = scene
        stage.minWidth = 900.0
        stage.minHeight = 600.0
        stage.show()
    }
}

fun main() {
    Application.launch(MainApp::class.java)
}

