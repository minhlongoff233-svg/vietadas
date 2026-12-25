package vn.adas

import android.graphics.RectF
import android.os.SystemClock

class Obj(val label: String, val box: RectF) // toạ độ chuẩn hoá 0..1

/** Luật cảnh báo. Ước lượng từ một camera nên chỉ mang tính tham khảo. */
class Brain(@Volatile var limit: Int, private val say: (String, Boolean) -> Unit) {
    private val vehicles = setOf("car", "truck", "bus", "motorcycle", "bicycle")
    private val last = HashMap<String, Long>()
    private var prev: RectF? = null
    private var prevT = 0L
    private var growth = 0f
    private var danger = 0
    private var stopSince = 0L
    private var refH = 0f
    /** Nút bật/tắt từng tính năng; mặc định bật hết. */
    @Volatile var on: (String) -> Boolean = { true }

    private fun once(key: String, gapMs: Long, text: String, urgent: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (now - (last[key] ?: -gapMs) >= gapMs) { last[key] = now; say(text, urgent) }
    }

    /** speed: km/h, âm nghĩa là chưa có GPS */
    fun update(objs: List<Obj>, speed: Float) {
        val now = SystemClock.elapsedRealtime()
        if (on("speed") && speed > limit) once("speed", 20000, "Bạn đang chạy quá tốc độ")

        // Vật nằm trong làn của mình: tâm ở giữa khung hình
        val lead = objs.filter { (it.label in vehicles || it.label == "person") && it.box.centerX() in 0.32f..0.68f && it.box.bottom > 0.45f }
            .maxByOrNull { it.box.height() }

        val p = prev
        if (lead != null && p != null && now - prevT < 1000 && RectF.intersects(p, lead.box) && p.height() > 0f) {
            val dt = (now - prevT) / 1000f
            val rate = (lead.box.height() - p.height()) / p.height() / dt // 1/giây
            growth = growth * 0.6f + rate * 0.4f
        } else growth = 0f
        prev = lead?.box; prevT = now

        val moving = speed < 0 || speed > 8
        if (lead != null && moving) {
            val h = lead.box.height()
            val ttc = if (growth > 0.05f) 1f / growth else 99f
            danger = if (ttc < 2.5f && h > 0.12f) danger + 1 else 0
            val who = if (lead.label == "person") "người" else "xe"
            if (danger >= 2) { if (on("fcw")) once("fcw", 4000, "Nguy hiểm, phanh", true) }
            else if (h > 0.45f && speed > 25) { if (on("fcw")) once("close", 10000, "Giữ khoảng cách với $who phía trước") }
            else if (lead.label == "person" && h > 0.2f) { if (on("person")) once("person", 8000, "Chú ý người đi bộ") }
        } else danger = 0

        // Đèn đỏ / kẹt xe: xe trước đã đi
        if (speed in 0f..3f) {
            if (stopSince == 0L) stopSince = now
            val h = lead?.box?.height() ?: 0f
            if (now - stopSince < 3000) refH = h
            else if (refH > 0.15f && h < refH * 0.7f) { if (on("go")) once("go", 15000, "Xe phía trước đã di chuyển"); refH = 0f }
        } else { stopSince = 0L; refH = 0f }

        if (on("light") && objs.any { it.label == "traffic light" && it.box.centerX() in 0.2f..0.8f && it.box.height() > 0.04f })
            once("light", 30000, "Phía trước có đèn giao thông")
        if (on("light") && objs.any { it.label == "stop sign" }) once("stop", 30000, "Phía trước có biển dừng")
    }
}
