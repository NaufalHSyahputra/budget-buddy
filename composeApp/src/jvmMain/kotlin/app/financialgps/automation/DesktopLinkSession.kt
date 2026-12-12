package app.financialgps.automation

import java.awt.Desktop
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.concurrent.thread

private const val maxLinkLength = 12_288

internal class DesktopLinkSession private constructor(
    private val lock: FileLock,
    private val channel: FileChannel,
    private val server: ServerSocket,
    private val endpoint: Path,
) : Closeable {
    override fun close() {
        server.close()
        Files.deleteIfExists(endpoint)
        lock.release()
        channel.close()
    }

    companion object {
        fun open(directory: Path, initialLink: String?, deliver: (String) -> Unit): DesktopLinkSession? {
            val home = directory.resolve("automation")
            Files.createDirectories(home)
            runCatching { Files.setPosixFilePermissions(home, PosixFilePermissions.fromString("rwx------")) }
            val endpoint = home.resolve("endpoint")
            val channel = FileChannel.open(home.resolve("instance.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            val lock = channel.tryLock()
            if (lock == null) {
                channel.close()
                if (initialLink != null) forward(endpoint, initialLink)
                return null
            }
            try {
                val server = ServerSocket().apply { bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0)) }
                try {
                    val token = ByteArray(32).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
                    Files.writeString(endpoint, "${server.localPort}\n$token")
                    runCatching { Files.setPosixFilePermissions(endpoint, PosixFilePermissions.fromString("rw-------")) }
                    thread(name = "BudgetBuddy local links", isDaemon = true) {
                        while (!server.isClosed) runCatching {
                            server.accept().use { socket ->
                                socket.soTimeout = 500
                                val input = DataInputStream(socket.getInputStream())
                                val supplied = input.readUTF()
                                if (MessageDigest.isEqual(token.toByteArray(), supplied.toByteArray())) {
                                    val link = input.readUTF()
                                    if (isBudgetBuddyLink(link)) {
                                        deliver(link)
                                        DataOutputStream(socket.getOutputStream()).writeBoolean(true)
                                    }
                                }
                            }
                        }
                    }
                    initialLink?.takeIf(::isBudgetBuddyLink)?.let(deliver)
                    return DesktopLinkSession(lock, channel, server, endpoint)
                } catch (error: Exception) {
                    server.close()
                    throw error
                }
            } catch (error: Exception) {
                lock.release()
                channel.close()
                throw error
            }
        }

        private fun forward(endpoint: Path, link: String) {
            if (!isBudgetBuddyLink(link)) return
            repeat(20) {
                if (runCatching {
                        val (port, token) = Files.readAllLines(endpoint)
                        Socket().use { socket ->
                            socket.connect(InetSocketAddress("127.0.0.1", port.toInt()), 250)
                            socket.soTimeout = 750
                            DataOutputStream(socket.getOutputStream()).apply {
                                writeUTF(token)
                                writeUTF(link)
                                flush()
                            }
                            DataInputStream(socket.getInputStream()).readBoolean()
                        }
                    }.getOrDefault(false)) return
                Thread.sleep(50)
            }
            System.err.println("BudgetBuddy could not deliver this link to the running instance.")
        }
    }
}

private fun isBudgetBuddyLink(link: String) = link.length <= maxLinkLength && link.startsWith("budgetbuddy://", true)

internal fun attachDesktopUriHandler(deliver: (String) -> Unit) {
    if (!Desktop.isDesktopSupported()) return
    val desktop = Desktop.getDesktop()
    if (desktop.isSupported(Desktop.Action.APP_OPEN_URI)) desktop.setOpenURIHandler { deliver(it.uri.toString()) }
}

internal fun registerDesktopUriScheme() {
    val launcher = sequenceOf(System.getenv("APPIMAGE"), System.getProperty("jpackage.app-path"))
        .filterNotNull().map(::File).firstOrNull(File::isFile)?.absolutePath ?: return
    val platform = System.getProperty("os.name")
    when {
        platform.startsWith("Linux") -> {
            if (launcher.any { it in setOf('\n', '\r', '"', '\\', '$', '`', '%') }) return
            val apps = File(System.getenv("XDG_DATA_HOME") ?: File(System.getProperty("user.home"), ".local/share").path, "applications")
            if (!apps.isDirectory && !apps.mkdirs()) return
            File(apps, "app.financialgps.desktop").writeText(
                "[Desktop Entry]\nType=Application\nName=BudgetBuddy\nExec=\"$launcher\" %u\n" +
                    "MimeType=x-scheme-handler/budgetbuddy;\nNoDisplay=true\nTerminal=false\n",
            )
            ProcessBuilder("xdg-mime", "default", "app.financialgps.desktop", "x-scheme-handler/budgetbuddy")
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor()
        }
        platform.startsWith("Windows") -> {
            val key = "HKCU\\Software\\Classes\\budgetbuddy"
            fun add(path: String, property: String, value: String) {
                val selector = if (property.isEmpty()) listOf("/ve") else listOf("/v", property)
                ProcessBuilder(listOf("reg.exe", "add", path) + selector + listOf("/d", value, "/f"))
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor()
            }
            add(key, "", "URL:BudgetBuddy")
            add(key, "URL Protocol", "")
            add("$key\\shell\\open\\command", "", "\"$launcher\" \"%1\"")
        }
    }
}
