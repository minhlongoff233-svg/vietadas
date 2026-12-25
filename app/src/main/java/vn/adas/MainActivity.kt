package vn.adas

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private val refresh = object : Runnable {
        override fun run() { status.text = AdasService.status; ui.postDelayed(this, 1000) }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val prefs = getSharedPreferences("adas", MODE_PRIVATE)
        val url = EditText(this).apply { setText(prefs.getString("url", "rtsp://192.168.169.1:554")) }
        val limit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.getInt("limit", 80).toString())
        }
        status = TextView(this).apply { textSize = 18f }
        val start = Button(this).apply {
            text = "BẬT CẢNH BÁO"
            setOnClickListener {
                prefs.edit().putString("url", url.text.toString().trim())
                    .putInt("limit", limit.text.toString().toIntOrNull() ?: 80).apply()
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) ask()
                else startForegroundService(Intent(this@MainActivity, AdasService::class.java))
            }
        }
        val stop = Button(this).apply {
            text = "TẮT"
            setOnClickListener { stopService(Intent(this@MainActivity, AdasService::class.java)) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
            addView(TextView(context).apply { text = "Địa chỉ luồng camera" }); addView(url)
            addView(TextView(context).apply { text = "Cảnh báo khi quá tốc độ (km/h)" }); addView(limit)
            addView(start); addView(stop); addView(status)
        })
        ask()
    }

    private fun ask() {
        val p = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(p.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this, "Cần quyền vị trí chính xác để đo tốc độ", Toast.LENGTH_LONG).show()
    }

    override fun onResume() { super.onResume(); ui.post(refresh) }
    override fun onPause() { ui.removeCallbacks(refresh); super.onPause() }
}
