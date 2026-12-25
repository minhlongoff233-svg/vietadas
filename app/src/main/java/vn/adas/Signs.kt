package vn.adas

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import java.nio.FloatBuffer

/** Nhận diện 82 lớp biển báo / đèn Việt Nam (mô hình YOLO11s, ONNX). */
class Signs(path: String) {
    private val env = OrtEnvironment.getEnvironment()
    private val session = env.createSession(path, OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) })
    private val input = session.inputNames.first()
    private val size = 640
    private val canvas640 = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(size * size)
    private val data = FloatArray(3 * size * size)
    private val seen = HashMap<Int, Int>()
    private val spoken = HashMap<Int, Long>()

    /** Trả về các lớp thấy 2 lần liên tiếp và chưa đọc trong 30 giây gần đây */
    fun detect(bmp: Bitmap): List<Int> {
        val s = minOf(size.toFloat() / bmp.width, size.toFloat() / bmp.height)
        val w = bmp.width * s
        val h = bmp.height * s
        Canvas(canvas640).apply {
            drawColor(Color.rgb(114, 114, 114))
            drawBitmap(bmp, null, RectF((size - w) / 2, (size - h) / 2, (size + w) / 2, (size + h) / 2), null)
        }
        canvas640.getPixels(pixels, 0, size, 0, 0, size, size)
        val n = size * size
        for (i in 0 until n) {
            val p = pixels[i]
            data[i] = Color.red(p) / 255f
            data[n + i] = Color.green(p) / 255f
            data[2 * n + i] = Color.blue(p) / 255f
        }
        val found = HashSet<Int>()
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), longArrayOf(1, 3, size.toLong(), size.toLong())).use { t ->
            session.run(mapOf(input to t)).use { res ->
                val out = res[0] as OnnxTensor
                val dim = out.info.shape
                val buf = out.floatBuffer
                if (dim[2] == 6L) { // đã có NMS: x1,y1,x2,y2,điểm,lớp
                    for (i in 0 until dim[1].toInt())
                        if (buf.get(i * 6 + 4) > 0.55f) found.add(buf.get(i * 6 + 5).toInt())
                } else {            // thô: [1, 4 + số lớp, số ô]
                    val anchors = dim[2].toInt()
                    for (c in 4 until dim[1].toInt())
                        for (i in 0 until anchors)
                            if (buf.get(c * anchors + i) > 0.55f) { found.add(c - 4); break }
                }
            }
        }
        seen.keys.retainAll(found)
        val now = SystemClock.elapsedRealtime()
        return found.filter { id ->
            val count = (seen[id] ?: 0) + 1
            seen[id] = count
            val ok = id in NAMES.indices && count >= 2 && now - (spoken[id] ?: -30000L) >= 30000
            if (ok) spoken[id] = now
            ok
        }
    }

    fun close() = session.close()

    companion object {
        val NAMES = """Cấm đi ngược chiều|Chỉ được rẽ phải|Tốc độ tối đa 40|Cấm ô tô tải và ô tô khách|Cấm ô tô tải|Hạn chế chiều cao gầm cầu|Cấm ô tô|Nguy hiểm|Đi chậm|Nhiều chỗ ngoặt liên tiếp, đầu tiên bên phải|Có chướng ngại vật|Đường có camera giám sát|Tốc độ tối đa 60|Cấm xe máy|Phân làn đường|Hạn chế chiều cao|Cấm bóp còi|Cấm rẽ trái|Cấm rẽ phải|Cấm quay đầu|Cấm quay đầu và rẽ trái|Cấm quay đầu và rẽ phải|Phía trước có đèn tín hiệu|Cấm dừng và đỗ xe|Cấm đỗ xe|Cấm đi thẳng và rẽ phải|Cấm rẽ trái và rẽ phải|Chỗ ngoặt nguy hiểm bên trái|Chỗ ngoặt nguy hiểm bên phải|Giao với đường không ưu tiên|Giao với đường đồng cấp|Cấm xe máy rẽ trái|Giao với đường ưu tiên|Đường người đi bộ|Đường hẹp bên trái|Đường hẹp bên phải|Đường hẹp hai bên|Cấm xe hai và ba bánh|Có gờ giảm tốc|Tốc độ tối đa 50|Tốc độ tối đa 70|Tốc độ tối đa 80|Giao với đường sắt có rào chắn|Cấm ô tô quay đầu|Cấm ô tô khách|Cấm vượt|Chú ý trẻ em|Phía trước có người đi bộ sang đường|Hết tất cả lệnh cấm|Đi về bên trái|Phía trước đang thi công|Đường một chiều|Rẽ trái|Rẽ phải|Đèn xanh|Đèn đỏ|Vòng xuyến|Tốc độ tối đa 10|Tốc độ tối đa 100|Tốc độ tối đa 110|Tốc độ tối đa 120|Tốc độ tối đa 20|Tốc độ tối đa 30|Tốc độ tối đa 90|Dừng lại|Chỗ quay đầu xe|Cấm đỗ xe ngày lẻ|Cấm đỗ xe ngày chẵn|Nơi đỗ xe|Trạm xe buýt|Bệnh viện|Cấm ô tô quay đầu và rẽ trái|Đoạn đường hay xảy ra tai nạn|Đường đôi|Cấm ô tô rẽ trái|Dốc lên nguy hiểm|Cầu hẹp|Đường không bằng phẳng|Hết tốc độ tối đa 50|Bắt đầu khu đông dân cư|Hết khu đông dân cư|Đường trơn""".split("|")
        val LIMITS = mapOf(57 to 10, 61 to 20, 62 to 30, 2 to 40, 39 to 50, 12 to 60, 40 to 70, 41 to 80, 63 to 90, 58 to 100, 59 to 110, 60 to 120)
    }
}
