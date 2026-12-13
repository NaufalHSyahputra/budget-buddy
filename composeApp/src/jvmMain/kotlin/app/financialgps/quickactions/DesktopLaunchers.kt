package app.financialgps.quickactions

import androidx.compose.ui.input.key.Key
import app.financialgps.ui.navigation.WorkspaceKeyListener

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.type
import app.financialgps.receipts.ReceiptPlatform
import app.financialgps.receipts.ReceiptTextInputFocus
import app.financialgps.reminders.ReminderDestination
import app.financialgps.domain.ReminderTrigger
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Image
import java.awt.KeyboardFocusManager
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import java.awt.event.KeyEvent
import java.io.File
import javax.imageio.ImageIO
import javax.swing.text.JTextComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow

internal val LocalDesktopLaunchers = staticCompositionLocalOf<DesktopLaunchers?> { null }

@Composable
internal actual fun rememberReceiptPlatform(inbox: AppLaunchInbox): ReceiptPlatform =
    LocalDesktopLaunchers.current ?: ReceiptPlatform.None

@Composable
internal actual fun rememberShortcutSyncService(): ShortcutSyncService =
    LocalDesktopLaunchers.current ?: ShortcutSyncService.None

internal class DesktopLaunchers(
    private val window: Frame,
    private val scope: CoroutineScope,
    private val inbox: AppLaunchInbox,
    private val textFocus: ReceiptTextInputFocus,
    private val quit: () -> Unit,
) : ReceiptPlatform, ShortcutSyncService {
    override val engine = DesktopReceiptOcr()
    val reminderDestination = MutableStateFlow<ReminderDestination?>(null)
    private var notification: ReminderDestination? = null
    private var trayIcon: TrayIcon? = null
    private var current = WidgetSnapshot()
    private val statementExtensions = setOf("pdf", "csv")
    private val imageExtensions = setOf("png", "jpg", "jpeg", "webp")

    private var workspaceKeys: ((Key, Boolean, Boolean, Boolean, Boolean) -> Boolean)? = null
    val workspaceKeyListener = WorkspaceKeyListener { handler ->
        workspaceKeys = handler
        { if (workspaceKeys === handler) workspaceKeys = null }
    }

    private val keyDispatcher = java.awt.KeyEventDispatcher { event ->
        val focused = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusedWindow
        if (event.id != KeyEvent.KEY_PRESSED || event.isAltGraphDown || (event.isShiftDown && event.keyCode != KeyEvent.VK_V) ||
            generateSequence(focused) { it.owner }.none { it === window }
        ) {
            false
        } else {
            val command = event.isControlDown || event.isMetaDown
            val nativeInput = event.component is JTextComponent
            val workspaceKey = when (event.keyCode) {
                KeyEvent.VK_K -> Key.K
                KeyEvent.VK_V -> Key.V
                KeyEvent.VK_N -> Key.N
                KeyEvent.VK_F -> Key.F
                KeyEvent.VK_SLASH -> Key.Slash
                KeyEvent.VK_R -> Key.R
                KeyEvent.VK_E -> Key.E
                KeyEvent.VK_UP -> Key.DirectionUp
                KeyEvent.VK_DOWN -> Key.DirectionDown
                KeyEvent.VK_ESCAPE -> Key.Escape
                KeyEvent.VK_DELETE -> Key.Delete
                KeyEvent.VK_BACK_SPACE -> Key.Backspace
                KeyEvent.VK_SPACE -> Key.Spacebar
                KeyEvent.VK_ENTER -> Key.Enter
                else -> null
            }
            val handled = workspaceKey != null && (focused === window || workspaceKey == Key.K && command) &&
                workspaceKeys?.invoke(workspaceKey, command, event.isAltDown, event.isShiftDown, nativeInput) == true
            handled || (!event.isShiftDown && focused !== window && dispatchShortcut(event.keyCode, command, event.isAltDown, nativeInput))
        }
    }

    fun onWindowKey(event: ComposeKeyEvent): Boolean =
        event.type == KeyEventType.KeyDown && !event.isShiftPressed &&
            dispatchShortcut(event.key.nativeKeyCode, event.isCtrlPressed || event.isMetaPressed, event.isAltPressed)

    private fun dispatchShortcut(key: Int, command: Boolean, alt: Boolean, nativeInput: Boolean = false): Boolean =
        when {
            command && !alt && key == KeyEvent.VK_V ->
                !textFocus.hasFocus && !nativeInput && pasteReceipt(reportEmpty = false)
            command && !alt && key in KeyEvent.VK_1..KeyEvent.VK_4 && !textFocus.hasFocus && !nativeInput -> {
                inbox.route(AppRoute.New(QuickEntryType.entries[key - KeyEvent.VK_1]))
                true
            }
            else -> false
        }

    fun attach(): () -> Unit {
        val focusManager = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        focusManager.addKeyEventDispatcher(keyDispatcher)
        val originalDropTarget = window.dropTarget
        DropTarget(window, DnDConstants.ACTION_COPY, object : DropTargetAdapter() {
            override fun drop(event: DropTargetDropEvent) {
                if (!event.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                    event.rejectDrop()
                    return
                }
                val file = runCatching {
                    event.acceptDrop(DnDConstants.ACTION_COPY)
                    (event.transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>)
                        ?.filterIsInstance<File>()?.firstOrNull { it.extension.lowercase() in imageExtensions || it.extension.lowercase() in statementExtensions }
                }.getOrNull()
                event.dropComplete(file != null)
                if (file != null) {
                    if (file.extension.lowercase() in statementExtensions) sendDocument(file)
                    else sendImage { fileReceipt(file) }
                }
            }
        })
        if (SystemTray.isSupported()) runCatching {
            val resource = checkNotNull(javaClass.getResource("/budgetbuddy-icon-64x64.png"))
            val icon = TrayIcon(ImageIO.read(resource), "BudgetBuddy").apply {
                isImageAutoSize = true
                addActionListener {
                    front()
                    notification?.let { reminderDestination.value = it }
                    notification = null
                }
            }
            SystemTray.getSystemTray().add(icon)
            trayIcon = icon
            updateMenu()
        }
        return {
            focusManager.removeKeyEventDispatcher(keyDispatcher)
            window.dropTarget = originalDropTarget
            trayIcon?.let { SystemTray.getSystemTray().remove(it) }
            trayIcon = null
        }
    }

    override suspend fun pushSnapshot(snapshot: WidgetSnapshot) = withContext(Dispatchers.Main) {
        current = snapshot
        updateMenu()
    }

    fun pickStatement() {
        EventQueue.invokeLater {
            FileDialog(window, "Import Receipt / Statement", FileDialog.LOAD).apply {
                setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in statementExtensions }
                try {
                    isVisible = true
                    files.firstOrNull()?.let(::sendDocument)
                } finally {
                    dispose()
                }
            }
        }
    }

    private fun sendDocument(file: File) {
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    require(file.extension.lowercase() in statementExtensions && file.length() in 1..20L * 1024 * 1024)
                    file.inputStream().use { it.readNBytes(20 * 1024 * 1024 + 1) }
                        .also { require(it.size <= 20 * 1024 * 1024) }
                }.getOrNull()
            }
            if (bytes == null) inbox.unavailable() else inbox.document(file.name, bytes)
        }
    }

    override fun pickReceipt() {
        EventQueue.invokeLater {
            FileDialog(window, "Scan Receipt", FileDialog.LOAD).apply {
                setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in imageExtensions }
                try {
                    isVisible = true
                    val selected = files.firstOrNull()
                    if (selected != null) sendImage { fileReceipt(selected) }
                } finally {
                    dispose()
                }
            }
        }
    }

    override suspend fun prepareImage(bytes: ByteArray): ByteArray = withContext(Dispatchers.IO) { prepareDesktopImage(bytes) }

    private fun sendImage(read: () -> ByteArray) {
        scope.launch {
            try {
                inbox.receipt(withContext(Dispatchers.IO) { read() })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                inbox.unavailable()
            }
        }
    }

    private fun pasteReceipt(reportEmpty: Boolean): Boolean {
        val clipboard = runCatching { Toolkit.getDefaultToolkit().systemClipboard }.getOrNull()
        val image = runCatching {
            if (clipboard?.isDataFlavorAvailable(DataFlavor.imageFlavor) == true)
                clipboard.getData(DataFlavor.imageFlavor) as? Image
            else null
        }.getOrNull()
        if (image == null) {
            if (reportEmpty) inbox.unavailable()
            return false
        }
        sendImage { clipboardReceipt(image) }
        return true
    }

    fun notify(trigger: ReminderTrigger) {
        EventQueue.invokeLater {
            notification = ReminderDestination(trigger.accountId, trigger.assetId, trigger.recurringId, trigger.briefingDate != null)
            trayIcon?.displayMessage(trigger.title, trigger.body, TrayIcon.MessageType.INFO)
        }
    }

    private fun front() {
        if ((window.extendedState and Frame.ICONIFIED) != 0) window.extendedState = window.extendedState and Frame.ICONIFIED.inv()
        window.isVisible = true
        window.toFront()
        window.requestFocus()
    }

    private fun updateMenu() {
        val icon = trayIcon ?: return
        fun item(label: String, action: () -> Unit) = MenuItem(label).apply { addActionListener { action() } }
        val menu = PopupMenu().apply {
            add(MenuItem("BudgetBuddy").apply { isEnabled = false })
            addSeparator()
        }
        for ((index, type) in QuickEntryType.entries.withIndex()) {
            val label = type.name.lowercase().replaceFirstChar(Char::uppercase)
            menu.add(item("New $label (Ctrl+${index + 1})") {
                front()
                inbox.route(AppRoute.New(type))
            })
        }
        menu.add(item("Paste Receipt") { front(); pasteReceipt(reportEmpty = true) })
        if (current.pinnedTemplates.isNotEmpty()) {
            menu.addSeparator()
            for (template in current.pinnedTemplates) {
                val id = template.id.toLongOrNull() ?: continue
                val name = template.name.replace('\n', ' ')
                val title = if (name.codePointCount(0, name.length) <= 36) name else {
                    name.substring(0, name.offsetByCodePoints(0, 35)).trimEnd() + "…"
                }
                val amount = template.amountLabel(current.privacyMaskEnabled)
                menu.add(item(if (amount.isBlank()) title else "$title · $amount") { front(); inbox.route(AppRoute.Template(id)) })
            }
        }
        menu.addSeparator()
        menu.add(item("Open BudgetBuddy", ::front))
        menu.add(item("Quit", quit))
        icon.popupMenu = menu
    }
}
