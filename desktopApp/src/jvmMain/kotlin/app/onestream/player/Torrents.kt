package app.onestream.player

import app.onestream.AppPaths
import com.frostwire.jlibtorrent.Priority
import com.frostwire.jlibtorrent.SessionManager
import com.frostwire.jlibtorrent.TorrentFlags
import com.frostwire.jlibtorrent.TorrentHandle
import com.frostwire.jlibtorrent.AnnounceEntry
import com.frostwire.jlibtorrent.TorrentInfo
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.SecureRandom

/**
 * Plays a magnet link: libtorrent fetches the largest video file in order, and a loopback-only HTTP server with a random
 * path hands it to the player, holding each read until the pieces it needs have arrived. One torrent at a time.
 */
object Torrents {
    private val dir get() = File(AppPaths.root, "torrent")
    private var session: SessionManager? = null
    private var handle: TorrentHandle? = null
    private var server: HttpServer? = null

    private val VIDEO = setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "ts", "wmv")
    private const val HEAD_PIECES = 4
    private const val LOOKAHEAD = 12

    /** The engine's native library sits inside its jar; it has to be a file on disk before the first engine class loads. */
    fun prepareNative() {
        val name = "jlibtorrent-1.2.0.18.dll"
        val bytes = Torrents::class.java.getResourceAsStream("/lib/x86_64/$name")?.use { it.readBytes() } ?: error("Torrent engine not bundled")
        val out = File(AppPaths.root, "native/$name")
        if (!out.isFile || out.length() != bytes.size.toLong()) { out.parentFile.mkdirs(); out.writeBytes(bytes) }
        System.setProperty("jlibtorrent.jni.path", out.absolutePath)
    }

    fun isMagnet(url: String) = url.startsWith("magnet:?", true)

    /** Removes what an earlier run left behind. */
    fun clean() { runCatching { dir.deleteRecursively() } }

    fun stop() = synchronized(this) {
        server?.stop(0); server = null
        handle?.let { h -> runCatching { session?.remove(h) } }; handle = null
        clean()
    }

    /** Blocks until the start of the video is ready; returns its local address. Call off the UI thread. */
    fun open(magnet: String, status: (String) -> Unit): String = synchronized(this) {
        stop()
        val sm = session ?: run { prepareNative(); SessionManager() }.also { it.start(); session = it }
        status("Finding peers…")
        val meta = sm.fetchMagnet(magnet, 60) ?: error("No peers answered for this torrent")
        val ti = TorrentInfo.bdecode(meta)
        val fs = ti.files()
        val picked = Regex("""[?&]so=(\d+)""").find(magnet)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it < fs.numFiles() }
        val idx = picked ?: (0 until fs.numFiles()).filter { fs.filePath(it).substringAfterLast('.').lowercase() in VIDEO }
            .maxByOrNull { fs.fileSize(it) } ?: error("No video file in this torrent")
        dir.mkdirs()
        status("Connecting to peers…")
        // The peers the DHT knows are handed over, as the torrent added from metadata starts with none
        val peers = runCatching { sm.dhtGetPeers(ti.infoHash(), 20) }.getOrNull()
        sm.download(ti, dir, null, Array(fs.numFiles()) { if (it == idx) Priority.NORMAL else Priority.IGNORE }, peers)
        val th = (1..50).firstNotNullOfOrNull { sm.find(ti.infoHash()) ?: run { Thread.sleep(100); null } } ?: error("Could not start the download")
        th.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
        handle = th
        Regex("[?&]tr=([^&]+)").findAll(magnet).forEach { runCatching { th.addTracker(AnnounceEntry(java.net.URLDecoder.decode(it.groupValues[1], "UTF-8"))) } }
        th.forceReannounce(); th.forceDHTAnnounce()

        val pieceLen = ti.pieceLength().toLong()
        val first = (fs.fileOffset(idx) / pieceLen).toInt()
        val size = fs.fileSize(idx)
        val file = File(dir, fs.filePath(idx))
        fun need(from: Long, to: Long) { // pieces covering bytes [from, to] of the file, in priority order
            val a = ((fs.fileOffset(idx) + from) / pieceLen).toInt()
            val b = ((fs.fileOffset(idx) + to) / pieceLen).toInt().coerceAtMost(ti.numPieces() - 1)
            for (p in a..minOf(b + LOOKAHEAD, ti.numPieces() - 1)) if (!th.havePiece(p)) th.setPieceDeadline(p, ((p - a) * 50).coerceAtLeast(0))
            val end = System.currentTimeMillis() + 120_000
            for (p in a..b) while (!th.havePiece(p)) {
                check(System.currentTimeMillis() < end && handle === th) { "Torrent stalled" }
                Thread.sleep(150)
            }
        }

        val token = ByteArray(12).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        val ext = file.extension.ifEmpty { "mp4" }
        val srv = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        srv.createContext("/$token/video.$ext") { serve(it, file, size, ::need) }
        srv.executor = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
        srv.start(); server = srv

        // Buffer the first pieces so playback starts without stalling
        val deadline = System.currentTimeMillis() + 120_000
        for (p in first until minOf(first + HEAD_PIECES, ti.numPieces())) th.setPieceDeadline(p, (p - first) * 50)
        while ((first until minOf(first + HEAD_PIECES, ti.numPieces())).any { !th.havePiece(it) }) {
            check(System.currentTimeMillis() < deadline) { "Too few peers to start this torrent" }
            val st = th.status()
            status("Buffering… ${st.numPeers()} peers, ${sm.downloadRate() / 1024} KB/s")
            Thread.sleep(500)
        }
        "http://127.0.0.1:${srv.address.port}/$token/video.$ext"
    }

    private fun serve(ex: HttpExchange, file: File, size: Long, need: (Long, Long) -> Unit) = ex.use {
        runCatching {
            val range = Regex("bytes=(\\d*)-(\\d*)").find(ex.requestHeaders.getFirst("Range").orEmpty())
            val start = range?.groupValues?.get(1)?.toLongOrNull() ?: if (range != null) (size - (range.groupValues[2].toLongOrNull() ?: 0)).coerceAtLeast(0) else 0
            val end = if (range != null && range.groupValues[1].isNotEmpty()) range.groupValues[2].toLongOrNull()?.coerceAtMost(size - 1) ?: (size - 1) else size - 1
            if (start > end || start >= size) { ex.sendResponseHeaders(416, -1); return@runCatching }
            ex.responseHeaders.add("Accept-Ranges", "bytes")
            if (range != null) ex.responseHeaders.add("Content-Range", "bytes $start-$end/$size")
            ex.sendResponseHeaders(if (range != null) 206 else 200, end - start + 1)
            RandomAccessFile(file, "r").use { f ->
                val buf = ByteArray(256 * 1024)
                var pos = start
                while (pos <= end) {
                    val n = minOf(buf.size.toLong(), end - pos + 1).toInt()
                    need(pos, pos + n - 1)
                    f.seek(pos); f.readFully(buf, 0, n)
                    ex.responseBody.write(buf, 0, n)
                    pos += n
                }
            }
        }
    }
}
