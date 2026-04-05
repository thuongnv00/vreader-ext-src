package com.kenshin.extensionmaker

import javafx.scene.control.*
import javafx.scene.layout.VBox
import javafx.stage.DirectoryChooser
import java.io.File
import java.util.prefs.Preferences

class ExtensionTreeView : VBox() {

    val treeView = TreeView<FileItem>()
    var onFileSelected: ((File) -> Unit)? = null
    var workspaceDir: File? = null
    private val prefs = Preferences.userNodeForPackage(ExtensionTreeView::class.java)
    private val PREF_WORKSPACE = "last_workspace_path"

    init {
        val btnOpen    = Button("📁 Mở thư mục").apply { maxWidth = Double.MAX_VALUE }
        val btnNew     = Button("➕ Tạo extension").apply { maxWidth = Double.MAX_VALUE }
        val btnRefresh = Button("🔄 Refresh").apply { maxWidth = Double.MAX_VALUE }

        btnOpen.setOnAction { openWorkspace() }
        btnNew.setOnAction { createNewExtension() }
        btnRefresh.setOnAction { workspaceDir?.let { refreshTree(it) } }

        treeView.isShowRoot = false
        treeView.setCellFactory { FileTreeCell() }
        VBox.setVgrow(treeView, javafx.scene.layout.Priority.ALWAYS)

        treeView.selectionModel.selectedItemProperty().addListener { _, _, newVal ->
            newVal?.value?.file?.let { file ->
                if (file.isFile) onFileSelected?.invoke(file)
            }
        }

        children.addAll(btnOpen, btnNew, btnRefresh, treeView)

        listOf(btnOpen, btnNew, btnRefresh).forEach {
            it.style = """
                -fx-background-color: #3c3f41;
                -fx-text-fill: #bbbbbb;
                -fx-padding: 6 12 6 12;
                -fx-border-color: #555;
                -fx-border-width: 0 0 1 0;
                -fx-cursor: hand;
            """.trimIndent()
        }

        // Tự động mở workspace: Ưu tiên cache, sau đó là detectWorkspace
        val savedPath = prefs.get(PREF_WORKSPACE, null)
        val initialDir = if (savedPath != null) {
            val f = File(savedPath)
            if (f.exists() && f.isDirectory) f else detectWorkspace()
        } else {
            detectWorkspace()
        }

        if (initialDir != null) {
            workspaceDir = initialDir
            refreshTree(initialDir)
        }
    }

    private fun detectWorkspace(): File? {
        return try {
            // Thử lấy thư mục chứa file jar đang chạy
            val jarPath = object {}.javaClass.protectionDomain?.codeSource?.location?.toURI()
            val jarDir  = jarPath?.let { File(it).parentFile }

            when {
                jarDir != null && jarDir.exists() && jarDir.isDirectory -> jarDir
                else -> File(System.getProperty("user.dir"))
            }
        } catch (e: Exception) {
            File(System.getProperty("user.dir"))
        }
    }

    private fun openWorkspace() {
        val chooser = DirectoryChooser().apply {
            title = "Chọn thư mục workspace extensions"
            initialDirectory = workspaceDir
        }
        val dir = chooser.showDialog(scene?.window) ?: return
        workspaceDir = dir
        prefs.put(PREF_WORKSPACE, dir.absolutePath)
        refreshTree(dir)
    }

    fun refreshTree(dir: File) {
        val root = TreeItem(FileItem(dir)).apply { isExpanded = true }
        buildTree(root, dir)
        treeView.root = root
    }

    private fun buildTree(parent: TreeItem<FileItem>, dir: File) {
        dir.listFiles()
                ?.sortedWith(compareBy({ !it.isDirectory }, { it.name }))
                ?.forEach { file ->
                    val item = TreeItem(FileItem(file)).apply {
                        if (file.isDirectory) isExpanded = true
                    }
                    parent.children.add(item)
                    if (file.isDirectory) buildTree(item, file)
                }
    }

    private fun createNewExtension() {
        val workspace = workspaceDir ?: run {
            showAlert("Vui lòng mở thư mục workspace trước!")
            return
        }

        val dialog = TextInputDialog("my-extension").apply {
            title = "Tạo extension mới"
            headerText = "Nhập tên extension"
            contentText = "Tên:"
        }

        dialog.showAndWait().ifPresent { name ->
            if (name.isBlank()) return@ifPresent
            val extDir = File(workspace, name)
            extDir.mkdirs()
            File(extDir, "src").mkdirs()

            File(extDir, "plugin.json").writeText("""
{
  "metadata": {
    "name": "${name.replaceFirstChar { it.uppercase() }}",
    "author": "",
    "version": 1,
    "source": "https://",
    "regexp": "",
    "description": "",
    "locale": "vi_VN",
    "tag": "",
    "type": "novel"
  },
  "script": {
    "home": "home",
    "detail": "detail",
    "search": "search",
    "toc": "toc",
    "chap": "chap"
  }
}
            """.trimIndent())

            val scripts = mapOf(
                    "home.js" to """
function execute() {
  return Response.success([
    { title: "Trang chủ", input: "https://", script: "homecontent" }
  ]);
}
                """.trimIndent(),
                    "homecontent.js" to """
function execute(url, page) {
  var response = fetch(url);
  var doc = response.html();
  // TODO: parse danh sách truyện
  return Response.success([], null);
}
                """.trimIndent(),
                    "detail.js" to """
function execute(url) {
  var response = fetch(url);
  var doc = response.html();
  // TODO: parse thông tin truyện
  return Response.success({
    name: "",
    cover: "",
    author: "",
    description: "",
    ongoing: true
  });
}
                """.trimIndent(),
                    "toc.js" to """
function execute(url) {
  var response = fetch(url);
  var doc = response.html();
  // TODO: parse danh sách chương
  return Response.success([]);
}
                """.trimIndent(),
                    "search.js" to """
function execute(key, page) {
  var response = fetch("https://search?q=" + key);
  var doc = response.html();
  // TODO: parse kết quả tìm kiếm
  return Response.success([], null);
}
                """.trimIndent(),
                    "chap.js" to """
function execute(url) {
  var response = fetch(url);
  var doc = response.html();
  // TODO: parse nội dung chương
  return Response.success("");
}
                """.trimIndent(),
            )

            scripts.forEach { (scriptName, content) ->
                File(extDir, "src/$scriptName").writeText(content)
            }

            refreshTree(workspace)
        }
    }

    private fun showAlert(msg: String) {
        Alert(Alert.AlertType.WARNING).apply {
            title = "Thông báo"
            contentText = msg
            showAndWait()
        }
    }
}

data class FileItem(val file: File) {
    override fun toString(): String = file.name
}

class FileTreeCell : TreeCell<FileItem>() {
    override fun updateItem(item: FileItem?, empty: Boolean) {
        super.updateItem(item, empty)
        if (empty || item == null) {
            text = null
            graphic = null
        } else {
            val icon = when {
                item.file.isDirectory            -> "📁"
                item.file.name.endsWith(".js")   -> "📜"
                item.file.name.endsWith(".json") -> "📋"
                item.file.name.endsWith(".png")  -> "🖼"
                else                             -> "📄"
            }
            text = "$icon ${item.file.name}"
            style = "-fx-text-fill: #bbbbbb; -fx-font-size: 12px;"
        }
    }
}