package com.kenshin.extensionmaker

import com.google.gson.GsonBuilder
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.scene.control.*
import javafx.scene.layout.*
import okhttp3.OkHttpClient
import org.jsoup.Jsoup
import org.mozilla.javascript.Context
import org.mozilla.javascript.NativeArray
import org.mozilla.javascript.NativeObject
import org.mozilla.javascript.ScriptableObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

class ToolbarView(
        private val treeView: ExtensionTreeView,
        private val editor: CodeEditorView,
        private val result: ResultView,
) : HBox() {

    private val client = OkHttpClient()
    private val gson   = GsonBuilder().setPrettyPrinting().create()
    private val paramField = TextField().apply {
        promptText = "Input params (mỗi dòng 1 param)"
        prefWidth  = 300.0
    }
    private var lastDevice: String = "emulator-5554" 

    init {
        spacing = 8.0
        padding = Insets(8.0)
        style   = "-fx-background-color: #3c3f41; -fx-border-color: #555; -fx-border-width: 0 0 1 0;"

        val btnSave  = makeButton("💾 Save",  "#4CAF50")
        val btnRun   = makeButton("▶ Run",    "#2196F3")
        val btnBuild = makeButton("📦 Build", "#FF9800")
        val btnClear = makeButton("🗑 Clear",  "#666666")
        val btnDeploy = makeButton("📱 Deploy", "#9C27B0")
        val btnPair = makeButton("🔗 Pair", "#607D8B")
        val btnManage = makeButton("🗂 Manage", "#455A64")

        // Label params
        val paramLabel = Label("Params:").apply {
            style = "-fx-text-fill: #bbbbbb; -fx-font-size: 12px;"
        }

        btnSave.setOnAction  { saveCurrentFile() }
        btnRun.setOnAction   { runCurrentScript() }
        btnBuild.setOnAction { buildExtension() }
        btnClear.setOnAction { result.clear() }
        btnDeploy.setOnAction { deployToDevice() }
        btnPair.setOnAction { showPairDialog() }
        btnManage.setOnAction { showManageDialog() }

        val spacer = Region().apply { HBox.setHgrow(this, Priority.ALWAYS) }

        children.addAll(
                btnSave, btnRun,
                Separator(),
                paramLabel, paramField,
                Separator(),
                btnBuild, btnDeploy, btnPair, btnManage, btnClear,
                spacer,
        )

        // Khi chọn file trong tree → load vào editor
        treeView.onFileSelected = { file ->
            if (file.extension == "js" || file.extension == "json") {
                editor.loadFile(file)
                result.log("Đã mở: ${file.name}")
            }
        }
    }

    // ── Save ──────────────────────────────────────────────────────────────────

    private fun saveCurrentFile() {
        editor.saveFile()
        result.log("Đã lưu: ${editor.currentFile?.name ?: "unknown"}")
    }

    // ── Run script ────────────────────────────────────────────────────────────

    private fun runCurrentScript() {
        val code = editor.getCode()
        if (code.isBlank()) {
            result.log("Không có code để chạy!", isError = true)
            return
        }

        // Lấy params từ text field
        val params = paramField.text
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toTypedArray()

        result.clear()
        result.log("▶ Đang chạy script...")

        thread {
            try {
                val cx = Context.enter()
                cx.optimizationLevel = -1

                val scope = cx.initStandardObjects()

                // Inject fetch
                injectFetch(cx, scope)
                injectResponse(cx, scope)
                injectHtml(cx, scope)
                injectConsole(cx, scope)

                // Chạy script
                cx.evaluateString(scope, code, "script", 1, null)

                // Gọi execute()
                val fn = scope.get("execute", scope) as? org.mozilla.javascript.Function
                if (fn == null) {
                    result.log("Không tìm thấy hàm execute()!", isError = true)
                    return@thread
                }

                val output = fn.call(cx, scope, scope, params)
                Context.exit()

                // Hiển thị kết quả
                val json = gson.toJson(convertToJava(output))
                result.log("✅ Script chạy thành công!")
                result.showJson(json)

                // Nếu là list truyện thì hiện preview
                if (output is NativeObject) {
                    val data = output.get("data")
                    if (data is NativeArray) {
                        val mangas = (0 until data.length).mapNotNull { i ->
                            val item = data[i] as? NativeObject ?: return@mapNotNull null
                            mapOf(
                                    "name"  to (item.get("name")?.toString() ?: ""),
                                    "link"  to (item.get("link")?.toString() ?: ""),
                                    "cover" to (item.get("cover")?.toString() ?: ""),
                            )
                        }
                        if (mangas.isNotEmpty()) result.showMangaList(mangas)
                    }
                }

            } catch (e: Exception) {
                try { Context.exit() } catch (_: Exception) {}
                result.log("Lỗi: ${e.message}", isError = true)
                Platform.runLater {
                    result.showJson("Error: ${e.message}")
                }
            }
        }
    }

    // ── Build extension thành .zip ────────────────────────────────────────────

    private fun buildExtension() {
        val workspace = treeView.workspaceDir ?: run {
            showAlert("Vui lòng mở workspace trước!")
            return
        }

        val selected = treeView.treeView.selectionModel.selectedItem?.value?.file
        val extDir = when {
            selected == null -> null
            selected.isDirectory -> selected
            else -> selected.parentFile?.let {
                if (it.name == "src") it.parentFile else it
            }
        }

        if (extDir == null || !extDir.isDirectory) {
            showAlert("Vui lòng chọn extension cần build!")
            return
        }

        val zipFile = File(workspace, "${extDir.name}.zip")
        ZipOutputStream(zipFile.outputStream()).use { zos ->
            extDir.walkTopDown().forEach { file ->
                if (file.isFile) {
                    val entryName = file.relativeTo(extDir.parentFile).path
                            .replace("\\", "/")
                    zos.putNextEntry(ZipEntry(entryName))
                    zos.write(file.readBytes())
                    zos.closeEntry()
                }
            }
        }

        result.log("📦 Build thành công: ${zipFile.absolutePath}")
        showInfo("Build thành công!\nFile: ${zipFile.absolutePath}")
    }

    // ── JS API injection ──────────────────────────────────────────────────────

    private fun injectFetch(cx: Context, scope: ScriptableObject) {
        val fetchFunc = object : org.mozilla.javascript.BaseFunction() {
            override fun call(
                    cx: Context, scope: org.mozilla.javascript.Scriptable,
                    thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>
            ): Any {
                val url     = args.getOrNull(0)?.toString() ?: return Context.getUndefinedValue()
                val options = args.getOrNull(1) as? NativeObject

                return try {
                    val method  = options?.get("method")?.toString() ?: "GET"
                    val request = okhttp3.Request.Builder().url(url)
                            .header("User-Agent", "Mozilla/5.0")
                            .build()
                    val response = client.newCall(request).execute()
                    val bodyBytes = response.body?.bytes() ?: byteArrayOf()

                    val obj = cx.newObject(scope) as NativeObject
                    obj.put("status", obj, response.code)
                    obj.put("ok", obj, response.isSuccessful)

                    ScriptableObject.putProperty(obj, "text", object : org.mozilla.javascript.BaseFunction() {
                        override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any {
                            return bodyBytes.toString(Charsets.UTF_8)
                        }
                    })

                    ScriptableObject.putProperty(obj, "html", object : org.mozilla.javascript.BaseFunction() {
                        override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any {
                            val doc = Jsoup.parse(bodyBytes.toString(Charsets.UTF_8), url)
                            return wrapDocument(cx, scope, doc)
                        }
                    })

                    ScriptableObject.putProperty(obj, "json", object : org.mozilla.javascript.BaseFunction() {
                        override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any? {
                            val text = bodyBytes.toString(Charsets.UTF_8)
                            return cx.evaluateString(scope, "($text)", "json", 1, null)
                        }
                    })

                    obj
                } catch (e: Exception) {
                    result.log("fetch error: ${e.message}", isError = true)
                    Context.getUndefinedValue()
                }
            }
        }
        ScriptableObject.putProperty(scope, "fetch", fetchFunc)
    }

    private fun injectResponse(cx: Context, scope: ScriptableObject) {
        val responseObj = cx.newObject(scope) as NativeObject
        ScriptableObject.putProperty(responseObj, "success", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any {
                val obj = cx.newObject(scope) as NativeObject
                obj.put("success", obj, true)
                obj.put("data",    obj, args.getOrNull(0))
                obj.put("data2",   obj, args.getOrNull(1))
                return obj
            }
        })
        ScriptableObject.putProperty(responseObj, "error", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any {
                val obj = cx.newObject(scope) as NativeObject
                obj.put("success", obj, false)
                obj.put("error",   obj, args.getOrNull(0)?.toString())
                return obj
            }
        })
        ScriptableObject.putProperty(scope, "Response", responseObj)
    }

    private fun injectHtml(cx: Context, scope: ScriptableObject) {
        val htmlObj = cx.newObject(scope) as NativeObject
        ScriptableObject.putProperty(htmlObj, "parse", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any {
                val text = args.getOrNull(0)?.toString() ?: return Context.getUndefinedValue()
                val doc  = Jsoup.parse(text)
                return wrapDocument(cx, scope, doc)
            }
        })
        ScriptableObject.putProperty(scope, "Html", htmlObj)
    }

    private fun injectConsole(cx: Context, scope: ScriptableObject) {
        val consoleObj = cx.newObject(scope) as NativeObject
        ScriptableObject.putProperty(consoleObj, "log", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any {
                result.log("[JS] ${args.joinToString(" ") { it?.toString() ?: "null" }}")
                return Context.getUndefinedValue()
            }
        })
        ScriptableObject.putProperty(scope, "Console", consoleObj)
    }

    private fun wrapDocument(
            cx: Context,
            scope: org.mozilla.javascript.Scriptable,
            doc: org.jsoup.nodes.Document,
    ): NativeObject {
        val obj = cx.newObject(scope) as NativeObject

        ScriptableObject.putProperty(obj, "select", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any {
                val selector = args.getOrNull(0)?.toString() ?: return cx.newArray(scope, emptyArray())
                val elements = doc.select(selector)
                val arr = cx.newArray(scope, elements.size)
                elements.forEachIndexed { i, el ->
                    (arr as NativeArray).put(i, arr, wrapElement(cx, scope, el))
                }
                return arr
            }
        })

        ScriptableObject.putProperty(obj, "selectFirst", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any? {
                val selector = args.getOrNull(0)?.toString() ?: return null
                val el = doc.selectFirst(selector) ?: return null
                return wrapElement(cx, scope, el)
            }
        })

        ScriptableObject.putProperty(obj, "text", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any = doc.text()
        })

        ScriptableObject.putProperty(obj, "html", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any = doc.html()
        })

        return obj
    }

    private fun wrapElement(
            cx: Context,
            scope: org.mozilla.javascript.Scriptable,
            el: org.jsoup.nodes.Element,
    ): NativeObject {
        val obj = cx.newObject(scope) as NativeObject

        ScriptableObject.putProperty(obj, "select", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any {
                val selector = args.getOrNull(0)?.toString() ?: return cx.newArray(scope, emptyArray())
                val elements = el.select(selector)
                val arr = cx.newArray(scope, elements.size)
                elements.forEachIndexed { i, child ->
                    (arr as NativeArray).put(i, arr, wrapElement(cx, scope, child))
                }
                return arr
            }
        })

        ScriptableObject.putProperty(obj, "selectFirst", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any? {
                val selector = args.getOrNull(0)?.toString() ?: return null
                val child = el.selectFirst(selector) ?: return null
                return wrapElement(cx, scope, child)
            }
        })

        ScriptableObject.putProperty(obj, "text", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any = el.text()
        })

        ScriptableObject.putProperty(obj, "attr", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any {
                return el.attr(args.getOrNull(0)?.toString() ?: "")
            }
        })

        ScriptableObject.putProperty(obj, "html", object : org.mozilla.javascript.BaseFunction() {
            override fun call(cx: Context, scope: org.mozilla.javascript.Scriptable, thisObj: org.mozilla.javascript.Scriptable, args: Array<out Any?>): Any = el.html()
        })

        return obj
    }

    // ── Convert Rhino object sang Java object để serialize JSON ───────────────

    private fun convertToJava(obj: Any?): Any? = when (obj) {
        is NativeObject -> obj.entries.associate { (k, v) -> k.toString() to convertToJava(v) }
        is NativeArray  -> (0 until obj.length).map { convertToJava(obj[it]) }
        is String, is Number, is Boolean -> obj
        null, Context.getUndefinedValue() -> null
        else -> obj.toString()
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun makeButton(text: String, color: String) = Button(text).apply {
        style = """
            -fx-background-color: $color;
            -fx-text-fill: white;
            -fx-font-weight: bold;
            -fx-padding: 6 16 6 16;
            -fx-cursor: hand;
            -fx-background-radius: 4;
        """.trimIndent()
    }

    private fun showAlert(msg: String) {
        Platform.runLater {
            Alert(Alert.AlertType.WARNING).apply {
                title = "Thông báo"
                contentText = msg
                showAndWait()
            }
        }
    }

    // ── Deploy qua ADB WiFi ───────────────────────────────────────────────────

    private fun deployToDevice() {
        val workspace = treeView.workspaceDir ?: run {
            showAlert("Vui lòng mở workspace trước!")
            return
        }

        val selected = treeView.treeView.selectionModel.selectedItem?.value?.file
        val extDir = when {
            selected == null -> null
            selected.isDirectory -> selected
            else -> selected.parentFile?.let {
                if (it.name == "src") it.parentFile else it
            }
        }

        if (extDir == null || !extDir.isDirectory) {
            showAlert("Vui lòng chọn extension cần deploy!")
            return
        }

        val dialog = TextInputDialog(lastDevice).apply {
            title = "Deploy qua ADB"
            headerText = "Nhập thiết bị\n- Emulator: emulator-5554\n- WiFi: 192.168.1.x:5555"
            contentText = "Thiết bị:"
        }

        dialog.showAndWait().ifPresent { device ->
            if (device.isBlank()) return@ifPresent
            lastDevice = device
            result.clear()
            result.log("📱 Đang deploy tới $lastDevice...")

            thread {
                try {
                    // Chỉ connect nếu là WiFi (có dấu chấm trong IP)
                    if (device.contains(".")) {
                        val connectResult = runAdb("connect $device")
                        result.log(connectResult)
                        if (!connectResult.contains("connected")) {
                            result.log("❌ Không thể kết nối WiFi!", isError = true)
                            return@thread
                        }
                    }

                    // Kiểm tra device có online không
                    val devices = runAdb("devices")
                    if (!devices.contains(device)) {
                        result.log("❌ Không tìm thấy thiết bị $device!", isError = true)
                        return@thread
                    }

                    // Tạo thư mục trên thiết bị
                    val remotePath = "/sdcard/Android/data/com.kenshin.vreader2/files/extensions/${extDir.name}"
                    runAdb("-s $device shell mkdir -p $remotePath/src")
                    result.log("📁 Tạo thư mục: $remotePath")

                    // Push từng file
                    var fileCount = 0
                    extDir.walkTopDown().forEach { file ->
                        if (file.isFile) {
                            val relativePath = file.relativeTo(extDir).path
                                    .replace("\\", "/")
                            val remoteFilePath = "$remotePath/$relativePath"
                            runAdb("-s $device push \"${file.absolutePath}\" \"$remoteFilePath\"")
                            result.log("⬆ ${file.name}")
                            fileCount++
                        }
                    }

                    result.log("✅ Deploy thành công! $fileCount files đã được copy.")
                    showInfo("Deploy thành công!\nExtension '${extDir.name}' đã cài vào thiết bị.\n\nKhởi động lại app VReader để load.")

                } catch (e: Exception) {
                    result.log("❌ Lỗi: ${e.message}", isError = true)
                }
            }
        }
    }

    private fun runAdb(command: String): String {
        return try {
            val process = ProcessBuilder(
                    *("adb $command").split(" ").toTypedArray()
            )
                    .redirectErrorStream(true)
                    .start()
            process.waitFor()
            process.inputStream.bufferedReader().readText().trim()
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    private fun showInfo(msg: String) {
        Platform.runLater {
            Alert(Alert.AlertType.INFORMATION).apply {
                title = "Thông báo"
                contentText = msg
                showAndWait()
            }
        }
    }

    // ── Ghép nối không dây (Pairing) ──────────────────────────────────────────

    private fun showPairDialog() {
        val dialog = Dialog<Pair<String, String>>().apply {
            title = "Ghép nối không dây (ADB Pair)"
            headerText = "Nhập thông tin Ghép nối từ điện thoại\n(Mục: Ghép nối thiết bị bằng mã ghép nối)"
        }

        val btnType = ButtonType("Xác nhận", ButtonBar.ButtonData.OK_DONE)
        dialog.dialogPane.buttonTypes.addAll(btnType, ButtonType.CANCEL)

        val grid = GridPane().apply {
            hgap = 10.0
            vgap = 10.0
            padding = Insets(20.0, 150.0, 10.0, 10.0)
        }
        val ipField = TextField().apply { promptText = "192.168.1.x:xxxxx" }
        val codeField = TextField().apply { promptText = "6 chữ số" }

        grid.add(Label("IP:Cổng ghép nối:"), 0, 0)
        grid.add(ipField, 1, 0)
        grid.add(Label("Mã ghép nối:"), 0, 1)
        grid.add(codeField, 1, 1)

        dialog.dialogPane.content = grid
        dialog.setResultConverter { if (it == btnType) Pair(ipField.text, codeField.text) else null }

        dialog.showAndWait().ifPresent { (ipPort, code) ->
            if (ipPort.isBlank() || code.isBlank()) return@ifPresent
            result.clear()
            result.log("🔗 Đang ghép nối với $ipPort...")
            thread {
                val output = runAdbWithInput("pair $ipPort", code)
                result.log(output)
                if (output.contains("paired")) {
                    showInfo("Ghép nối thành công!\nBây giờ bạn có thể dùng nút Deploy với IP kết nối.")
                } else {
                    result.log("❌ Ghép nối thất bại!", isError = true)
                }
            }
        }
    }

    private fun runAdbWithInput(command: String, input: String): String {
        return try {
            val process = ProcessBuilder(*("adb $command").split(" ").toTypedArray())
                    .redirectErrorStream(true)
                    .start()
            val writer = process.outputStream.bufferedWriter()
            writer.write(input)
            writer.newLine()
            writer.flush()
            process.waitFor()
            process.inputStream.bufferedReader().readText().trim()
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    // ── Quản lý Extension trên thiết bị ───────────────────────────────────────

    private fun showManageDialog() {
        val deviceInput = TextInputDialog(lastDevice).apply {
            title = "Quản lý Extension"
            headerText = "Nhập ID thiết bị để quét danh sách extension"
            contentText = "Thiết bị (ID hoặc IP:Port):"
        }

        deviceInput.showAndWait().ifPresent { device ->
            if (device.isBlank()) return@ifPresent
            lastDevice = device

            val dialog = Dialog<Unit>().apply {
                title = "Quản lý Extension - $device"
            }
            val btnClose = ButtonType("Đóng", ButtonBar.ButtonData.CANCEL_CLOSE)
            dialog.dialogPane.buttonTypes.add(btnClose)

            val listView = ListView<String>().apply {
                setPrefSize(350.0, 400.0)
                style = "-fx-background-color: #2b2b2b; -fx-control-inner-background: #2b2b2b; -fx-text-fill: #bbbbbb;"
            }

            val btnUninstall = Button("🗑 Gỡ cài đặt").apply {
                style = """
                    -fx-background-color: #f44336;
                    -fx-text-fill: white;
                    -fx-font-weight: bold;
                    -fx-padding: 8 16;
                    -fx-cursor: hand;
                """.trimIndent()
                maxWidth = Double.MAX_VALUE
            }

            val container = VBox(10.0, Label("Các extension hiện có trên điện thoại:").apply { style = "-fx-text-fill: #bbbbbb;" }, listView, btnUninstall).apply {
                padding = Insets(15.0)
                style = "-fx-background-color: #3c3f41;"
            }
            dialog.dialogPane.content = container

            fun refresh() {
                listView.items.clear()
                thread {
                    val output = runAdb("-s $device shell ls /sdcard/Android/data/com.kenshin.vreader2/files/extensions/")
                    val lines = output.split("\n", "\r")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() && !it.contains("error") && !it.contains("device not found") }
                    
                    Platform.runLater {
                        if (lines.isEmpty()) {
                            listView.items.add("(Không tìm thấy extension nào)")
                        } else {
                            listView.items.addAll(lines)
                        }
                    }
                }
            }

            btnUninstall.setOnAction {
                val selected = listView.selectionModel.selectedItem
                if (selected == null || selected == "(Không tìm thấy extension nào)") return@setOnAction

                val confirm = Alert(Alert.AlertType.CONFIRMATION).apply {
                    title = "Xác nhận gỡ"
                    headerText = "Gỡ bỏ extension '$selected'?"
                    contentText = "Hành động này sẽ xóa vĩnh viễn dữ liệu extension này trên thiết bị."
                }
                if (confirm.showAndWait().get() == ButtonType.OK) {
                    thread {
                        runAdb("-s $device shell rm -rf /sdcard/Android/data/com.kenshin.vreader2/files/extensions/$selected")
                        Platform.runLater {
                            result.log("🗑 Đã gỡ bỏ: $selected")
                            refresh()
                        }
                    }
                }
            }

            refresh()
            dialog.show()
        }
    }
}

