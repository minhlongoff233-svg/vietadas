package vn.adas

import android.net.Network
import java.net.InetSocketAddress
import java.net.Socket

/** Dò xem camera mở cổng nào và đường dẫn video RTSP nào đang trả lời. Mọi bước đều ghi nhật ký. */
object Probe {
    private val RTSP_PORTS = intArrayOf(554, 8554, 5544, 7070, 8555)
    private val OTHER_PORTS = intArrayOf(80, 8080, 8192, 6666, 8000, 7001, 8899)
    private val PATHS = listOf(
        "", "/", "/live", "/live/ch0", "/live/ch00_0", "/live/main", "/live/0/main", "/live/1",
        "/ch0", "/ch1", "/ch0/main", "/stream0", "/stream1", "/stream", "/av0_0", "/av0_1",
        "/h264", "/11", "/12", "/1", "/0", "/video", "/video0", "/video1", "/livestream", "/livestream/12",
        "/unicast", "/rtsp", "/main", "/sub", "/mpeg4", "/camera", "/front", "/cam1/h264",
        "/cam/realmonitor?channel=1&subtype=0", "/Streaming/Channels/101", "/h264/ch1/main/av_stream",
        "/live.sdp", "/stream.sdp", "/0.sdp", "/1.sdp", "/xxx.mov", "/tcp/av0_0", "/mjpeg"
    )

    private fun open(net: Network?, host: String, port: Int, timeoutMs: Int): Socket? {
        return try {
            val s = if (net != null) net.socketFactory.createSocket() else Socket()
            try { s.connect(InetSocketAddress(host, port), timeoutMs) } catch (e: Exception) { s.close(); throw e }
            s
        } catch (_: Exception) { null }
    }

    /** Gửi một lệnh RTSP, trả về (mã trạng thái, dòng đầu). Mã -1 nghĩa là không có trả lời. */
    private fun ask(net: Network?, host: String, port: Int, method: String, path: String): Pair<Int, String> {
        val s = open(net, host, port, 1500) ?: return Pair(-1, "không nối được")
        return try {
            s.use {
                it.soTimeout = 2500
                val url = "rtsp://$host:$port$path"
                val extra = if (method == "DESCRIBE") "Accept: application/sdp\r\n" else ""
                it.getOutputStream().write("$method $url RTSP/1.0\r\nCSeq: 1\r\n${extra}User-Agent: VietADAS\r\n\r\n".toByteArray())
                it.getOutputStream().flush()
                val buf = ByteArray(2048)
                val n = it.getInputStream().read(buf)
                if (n <= 0) Pair(-1, "không trả lời")
                else {
                    val text = String(buf, 0, n)
                    val first = text.lineSequence().firstOrNull()?.trim() ?: ""
                    val code = Regex("""RTSP/\d\.\d\s+(\d{3})""").find(first)?.groupValues?.get(1)?.toIntOrNull() ?: -1
                    Pair(code, first)
                }
            }
        } catch (e: Exception) { Pair(-1, e.message ?: "lỗi") }
    }

    private fun httpFirstLine(net: Network?, host: String, path: String): String {
        val s = open(net, host, 80, 1500) ?: return "cổng 80 đóng"
        return try {
            s.use {
                it.soTimeout = 2500
                it.getOutputStream().write("GET $path HTTP/1.0\r\nHost: $host\r\n\r\n".toByteArray())
                it.getOutputStream().flush()
                val buf = ByteArray(600)
                val n = it.getInputStream().read(buf)
                if (n <= 0) "không trả lời" else String(buf, 0, n).replace("\r", "").replace("\n", " | ").take(220)
            }
        } catch (e: Exception) { e.message ?: "lỗi" }
    }

    /** Trả về địa chỉ RTSP dùng được, hoặc null nếu không dò ra. */
    fun find(net: Network?, host: String, log: (String) -> Unit): String? {
        val start = System.currentTimeMillis()
        log("Dò camera $host")

        val ports = ArrayList<Int>()
        for (p in RTSP_PORTS + OTHER_PORTS) open(net, host, p, 600)?.let { it.close(); ports.add(p) }
        log("Cổng mở: " + (if (ports.isEmpty()) "không có cổng nào" else ports.joinToString(", ")))
        if (ports.contains(80)) log("HTTP /app/enterrecorder: " + httpFirstLine(net, host, "/app/enterrecorder"))

        val rtspOpen = RTSP_PORTS.filter { ports.contains(it) }
        if (rtspOpen.isEmpty()) { log("Camera không mở cổng RTSP nào"); return null }

        for (port in rtspOpen) {
            val o = ask(net, host, port, "OPTIONS", "")
            log("Cổng $port, OPTIONS: ${o.second}")
        }
        var needAuth = false
        var tried = 0
        for (port in rtspOpen) {
            for (path in PATHS) {
                if (System.currentTimeMillis() - start > 60000) { log("Hết thời gian dò sau $tried đường dẫn"); return null }
                val r = ask(net, host, port, "DESCRIBE", path)
                tried++
                if (r.first == 200) {
                    val url = "rtsp://$host:$port$path"
                    log("TÌM THẤY: $url")
                    return url
                }
                if (r.first == 401 || r.first == 403) needAuth = true
                if (r.first != 404 && r.first != -1) log("rtsp://$host:$port$path -> ${r.second}")
            }
        }
        log("Đã thử $tried đường dẫn, không có đường nào trả hình" + if (needAuth) " (camera đòi mật khẩu RTSP)" else "")
        return null
    }
}
