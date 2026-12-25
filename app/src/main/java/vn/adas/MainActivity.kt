package vn.adas

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/** Lấy tên và mật khẩu Wi-Fi từ nội dung mã QR của camera. */
object Qr {
    fun parse(raw: String): Pair<String, String>? {
        val t = raw.trim()
        if (t.startsWith("WIFI:", ignoreCase = true)) {
            val body = t.substring(5)
            fun field(k: String): String {
                val m = Regex("(?:^|;)" + k + ":((?:\\\\.|[^;])*)").find(body) ?: return ""
                return m.groupValues[1].replace(Regex("\\\\(.)"), "$1")
            }
            val s = field("S")
            if (s.isNotEmpty()) return Pair(s, field("P"))
        }
        val ssid = Regex("CDR_[0-9A-Za-z]+").find(t)?.value
            ?: Regex("(?i)(?:ssid|wifi|ap)[\"'=:\\s]+([A-Za-z0-9_.\\-]{3,32})").find(t)?.groupValues?.get(1)
            ?: return null
        val pass = Regex("(?i)(?:pwd|pass(?:word)?|key|wpa2?)[\"'=:\\s]+([^\\s&;,\"']{8,63})").find(t)?.groupValues?.get(1) ?: ""
        return Pair(ssid, pass)
    }
}

class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var ssid: EditText
    private lateinit var pass: EditText

    private val refresh = object : Runnable {
        override fun run() {
            status.text = AdasService.status
            val t = AdasService.logText
            if (logView.text.toString() != t) logView.text = t
            ui.postDelayed(this, 1000)
        }
    }

    private fun head(t: String) = TextView(this).apply {
        text = t; textSize = 18f; setPadding(0, 48, 0, 8); setTypeface(typeface, Typeface.BOLD)
    }

    private fun label(t: String) = TextView(this).apply { text = t; textSize = 14f; setPadding(0, 24, 0, 4) }

    private fun button(t: String, go: () -> Unit) = Button(this).apply {
        text = t
        setOnClickListener { go() }
    }

    private fun toggle(key: String, t: String): Switch {
        val prefs = getSharedPreferences("adas", MODE_PRIVATE)
        return Switch(this).apply {
            text = t; textSize = 16f; setPadding(0, 20, 0, 20)
            isChecked = prefs.getBoolean(key, true)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key, on).apply() }
        }
    }

    private fun field(initial: String, save: (String) -> Unit): EditText = EditText(this).apply {
        setText(initial)
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { save(s.toString().trim()) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val prefs = getSharedPreferences("adas", MODE_PRIVATE)

        status = TextView(this).apply { textSize = 18f }
        logView = TextView(this).apply {
            textSize = 11f; typeface = Typeface.MONOSPACE; setTextIsSelectable(true)
            text = AdasService.logText
        }

        val start = button("BẬT CẢNH BÁO") {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) ask()
            else startForegroundService(Intent(this, AdasService::class.java))
        }
        val stop = button("TẮT") { stopService(Intent(this, AdasService::class.java)) }

        ssid = field(prefs.getString("ssid", "")!!) { prefs.edit().putString("ssid", it).apply() }
        ssid.hint = "ví dụ CDR_149569b04b38"
        pass = field(prefs.getString("pass", "12345678")!!) { prefs.edit().putString("pass", it).apply() }
        val url = field(prefs.getString("url", "rtsp://192.168.169.1:554")!!) { prefs.edit().putString("url", it).apply() }
        val limit = field(prefs.getInt("limit", 80).toString()) { prefs.edit().putInt("limit", it.toIntOrNull() ?: 80).apply() }
        limit.inputType = InputType.TYPE_CLASS_NUMBER

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 80, 40, 48)
            addView(status)
            addView(start); addView(stop)

            addView(head("Kết nối Wi-Fi camera"))
            addView(button("QUÉT MÃ QR TRÊN MÀN HÌNH CAMERA") { scanQr() })
            addView(label("Tên Wi-Fi camera (để trống nếu tự nối Wi-Fi bằng tay)")); addView(ssid)
            addView(label("Mật khẩu Wi-Fi")); addView(pass)
            addView(label("Đổi Wi-Fi hoặc địa chỉ: bấm TẮT rồi BẬT CẢNH BÁO lại. Lần đầu điện thoại sẽ hỏi cho phép nối, bấm Kết nối."))

            addView(head("Luồng video"))
            addView(toggle("autoprobe", "Tự dò đường dẫn video (khuyên dùng)"))
            addView(label("Địa chỉ luồng nhập tay (dùng khi không dò ra)")); addView(url)

            addView(head("Tính năng"))
            addView(label("Cảnh báo khi quá tốc độ (km/h)")); addView(limit)
            addView(toggle("signs", "Đọc biển báo, đổi mức tốc độ theo biển"))
            addView(toggle("speed", "Cảnh báo quá tốc độ"))
            addView(toggle("fcw", "Cảnh báo va chạm, giữ khoảng cách"))
            addView(toggle("person", "Cảnh báo người đi bộ"))
            addView(toggle("go", "Báo khi xe phía trước đã di chuyển"))
            addView(toggle("light", "Báo đèn giao thông, biển dừng"))
            addView(toggle("voice", "Đọc cảnh báo bằng giọng nói (tắt thì chỉ kêu bíp)"))

            addView(head("Nhật ký kết nối"))
            addView(button("SAO CHÉP NHẬT KÝ") {
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("VietADAS", AdasService.logText))
                Toast.makeText(this@MainActivity, "Đã sao chép nhật ký", Toast.LENGTH_SHORT).show()
            })
            addView(logView)
        }
        setContentView(ScrollView(this).apply { addView(root) })
        ask()
    }

    private fun scanQr() {
        try {
            val opts = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
            GmsBarcodeScanning.getClient(this, opts).startScan()
                .addOnSuccessListener { code -> onQr(code.rawValue ?: "", code.wifi?.ssid, code.wifi?.password) }
                .addOnFailureListener { e -> scanFailed(e.message) }
        } catch (e: Exception) { scanFailed(e.message) }
    }

    private fun scanFailed(why: String?) {
        AdasService.addLog("Không mở được máy quét QR: $why")
        Toast.makeText(this, "Không mở được máy quét QR. Hãy nhập tên Wi-Fi bằng tay (xem trên màn hình camera).", Toast.LENGTH_LONG).show()
    }

    private fun onQr(raw: String, wifiSsid: String?, wifiPass: String?) {
        AdasService.addLog("Đã quét QR: " + raw.take(160))
        val got = if (!wifiSsid.isNullOrBlank()) Pair(wifiSsid.trim(), wifiPass.orEmpty()) else Qr.parse(raw)
        if (got == null) {
            Toast.makeText(this, "Mã QR không có tên Wi-Fi. Hãy nhập tay theo dòng WIFI và WPA2 trên màn hình camera.", Toast.LENGTH_LONG).show()
            return
        }
        ssid.setText(got.first)
        if (got.second.isNotEmpty()) pass.setText(got.second)
        Toast.makeText(this, "Đã lấy Wi-Fi ${got.first}. Bấm TẮT rồi BẬT CẢNH BÁO để nối.", Toast.LENGTH_LONG).show()
    }

    private fun ask() {
        val p = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) {
            p.add(Manifest.permission.POST_NOTIFICATIONS)
            p.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        requestPermissions(p.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this, "Cần quyền vị trí chính xác để đo tốc độ", Toast.LENGTH_LONG).show()
    }

    override fun onResume() { super.onResume(); ui.post(refresh) }
    override fun onPause() { ui.removeCallbacks(refresh); super.onPause() }
}
