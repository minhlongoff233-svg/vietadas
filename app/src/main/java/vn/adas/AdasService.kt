package vn.adas

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.YuvImage
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Image
import android.media.ImageReader
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.*
import android.speech.tts.TextToSpeech
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class AdasService : Service(), LocationListener {
    companion object { @Volatile var status = "Đang tắt" }

    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("ai").apply { start() }
    private lateinit var cm: ConnectivityManager
    private var player: ExoPlayer? = null
    private var reader: ImageReader? = null
    private var detector: ObjectDetector? = null
    private lateinit var brain: Brain
    @Volatile private var signs: Signs? = null
    private val signThread = Executors.newSingleThreadExecutor()
    private val signBusy = AtomicBoolean(false)
    private var defaultLimit = 80
    private var tts: TextToSpeech? = null
    private val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
    private var wake: PowerManager.WakeLock? = null
    private var url = ""
    @Volatile private var speed = -1f
    @Volatile private var lastFrame = 0L
    @Volatile private var lastGps = 0L
    private var frames = 0
    private var fpsStart = 0L
    private var started = false

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (started) return START_NOT_STICKY
        started = true
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("adas", "VietADAS", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, note("Đang khởi động"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "adas:run").apply { acquire(12 * 3600_000L) }

        val prefs = getSharedPreferences("adas", MODE_PRIVATE)
        url = prefs.getString("url", "rtsp://192.168.169.1:554")!!
        defaultLimit = prefs.getInt("limit", 80)
        brain = Brain(defaultLimit) { text, urgent -> main.post { say(text, urgent) } }
        signThread.execute {
            try { signs = Signs(asset("signs.onnx")) }
            catch (e: Exception) { main.post { show("Lỗi nạp mô hình biển báo: ${e.message}") } }
        }
        tts = TextToSpeech(this) { ok ->
            if (ok == TextToSpeech.SUCCESS) {
                tts?.language = Locale("vi", "VN")
                tts?.setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).build())
                say("Đã bật cảnh báo", false)
            }
        }
        try {
            detector = ObjectDetector.createFromOptions(this, ObjectDetector.ObjectDetectorOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("model.tflite").build())
                .setScoreThreshold(0.4f).setMaxResults(10).build())
        } catch (e: Exception) { show("Lỗi nạp AI: ${e.message}"); return START_NOT_STICKY }
        gps()
        cm = getSystemService(ConnectivityManager::class.java)
        // Wi-Fi camera không có Internet: ép app dùng Wi-Fi, 5G vẫn chạy cho app khác
        cm.requestNetwork(NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), net)
        main.postDelayed(watchdog, 10000)
        show("Đang chờ Wi-Fi camera")
        return START_NOT_STICKY
    }

    private val net = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) { cm.bindProcessToNetwork(n); main.post { connect() } }
        override fun onLost(n: Network) { cm.bindProcessToNetwork(null); main.post { release(); show("Mất Wi-Fi camera"); say("Mất kết nối camera", false) } }
    }

    private val watchdog = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (now - lastGps > 5000) speed = -1f
            if (player != null && now - lastFrame > 8000) { show("Không có hình, kết nối lại"); connect() }
            main.postDelayed(this, 4000)
        }
    }

    private fun release() {
        player?.release(); player = null
        reader?.close(); reader = null
    }

    private fun connect() {
        release()
        show("Đang kết nối camera")
        lastFrame = SystemClock.elapsedRealtime()
        val r = ImageReader.newInstance(1280, 720, ImageFormat.YUV_420_888, 3)
        r.setOnImageAvailableListener({ rd -> onFrame(rd) }, Handler(worker.looper))
        reader = r
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(500, 1500, 250, 500).build()
        val p = ExoPlayer.Builder(this).setLoadControl(load).build()
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
        p.setVideoSurface(r.surface)
        p.addListener(object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) { show("Lỗi video: ${e.errorCodeName}") }
        })
        player = p
        thread {
            // Lệnh bật xem trực tiếp của camera dùng app Viidure
            try {
                val c = URL("http://192.168.169.1/app/enterrecorder").openConnection() as HttpURLConnection
                c.connectTimeout = 3000; c.readTimeout = 3000
                c.inputStream.close()
            } catch (_: Exception) {}
            main.post {
                if (player === p) {
                    p.setMediaSource(RtspMediaSource.Factory().setForceUseRtpTcp(true).setTimeoutMs(5000)
                        .createMediaSource(MediaItem.fromUri(url)))
                    p.prepare(); p.play()
                }
            }
        }
    }

    private fun onFrame(r: ImageReader) {
        try {
            val img = r.acquireLatestImage() ?: return
            val bmp = img.use { toBitmap(it) }
            lastFrame = SystemClock.elapsedRealtime()
            val res = detector?.detect(BitmapImageBuilder(bmp).build()) ?: return
            val objs = res.detections().map { d ->
                val b = d.boundingBox()
                Obj(d.categories()[0].categoryName(),
                    RectF(b.left / bmp.width, b.top / bmp.height, b.right / bmp.width, b.bottom / bmp.height))
            }
            brain.update(objs, speed)
            readSigns(bmp)
            frames++
            if (lastFrame - fpsStart >= 2000) {
                val v = if (speed < 0) "chưa có GPS" else "${speed.toInt()} km/h"
                show("Đang chạy: ${frames * 1000 / (lastFrame - fpsStart)} khung/giây, $v")
                frames = 0; fpsStart = lastFrame
            }
        } catch (e: Exception) { status = "Lỗi xử lý hình: ${e.message}" }
    }

    private fun readSigns(bmp: Bitmap) {
        val s = signs ?: return
        if (!signBusy.compareAndSet(false, true)) return // đang bận thì bỏ khung này
        signThread.execute {
            try {
                for (id in s.detect(bmp)) {
                    Signs.LIMITS[id]?.let { brain.limit = it }
                    // hết lệnh cấm / đổi khu dân cư: quay về mức người lái đặt
                    if (id == 48 || id == 78 || id == 79 || id == 80) brain.limit = defaultLimit
                    main.post { say(Signs.NAMES[id], false) }
                }
            } catch (e: Exception) {
                status = "Lỗi đọc biển: ${e.message}"
            } finally { signBusy.set(false) }
        }
    }

    /** ONNX Runtime cần đường dẫn file nên chép mô hình ra bộ nhớ app */
    private fun asset(name: String): String {
        val f = File(filesDir, name)
        val size = assets.openFd(name).use { it.length }
        if (f.length() != size) assets.open(name).use { i -> f.outputStream().use { i.copyTo(it) } }
        return f.absolutePath
    }

    private fun toBitmap(img: Image): Bitmap {
        val c = img.cropRect
        val w = c.width() and 1.inv()
        val h = c.height() and 1.inv()
        val out = ByteArray(w * h * 3 / 2)
        val y = img.planes[0]
        for (row in 0 until h) {
            y.buffer.position((row + c.top) * y.rowStride + c.left)
            y.buffer.get(out, row * w, w)
        }
        val u = img.planes[1]
        val v = img.planes[2]
        var k = w * h
        for (row in 0 until h / 2) for (col in 0 until w / 2) {
            val i = (row + c.top / 2) * v.rowStride + (col + c.left / 2) * v.pixelStride
            out[k++] = v.buffer.get(i)
            out[k++] = u.buffer.get((row + c.top / 2) * u.rowStride + (col + c.left / 2) * u.pixelStride)
        }
        val jpg = ByteArrayOutputStream()
        YuvImage(out, ImageFormat.NV21, w, h, null).compressToJpeg(Rect(0, 0, w, h), 85, jpg)
        val bytes = jpg.toByteArray()
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    @SuppressLint("MissingPermission")
    private fun gps() {
        try {
            getSystemService(LocationManager::class.java)
                .requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, this, Looper.getMainLooper())
        } catch (_: Exception) {}
    }

    @Suppress("DEPRECATION")
    override fun onLocationChanged(l: Location) {
        if (l.isFromMockProvider || !l.hasSpeed()) return
        speed = l.speed * 3.6f
        lastGps = SystemClock.elapsedRealtime()
    }
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) { speed = -1f }

    private fun say(text: String, urgent: Boolean) {
        if (urgent) tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 400)
        tts?.speak(text, if (urgent) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, text)
    }

    private fun note(t: String) = Notification.Builder(this, "adas")
        .setSmallIcon(android.R.drawable.ic_menu_camera)
        .setContentTitle("VietADAS").setContentText(t).setOnlyAlertOnce(true)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .build()

    private fun show(t: String) {
        status = t
        getSystemService(NotificationManager::class.java).notify(1, note(t))
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (::cm.isInitialized) {
            try { cm.unregisterNetworkCallback(net) } catch (_: Exception) {}
            cm.bindProcessToNetwork(null)
        }
        getSystemService(LocationManager::class.java).removeUpdates(this)
        release()
        worker.quitSafely()
        try { worker.join(2000) } catch (_: InterruptedException) {}
        detector?.close()
        signThread.execute { signs?.close() }
        signThread.shutdown()
        tts?.shutdown()
        tone.release()
        if (wake?.isHeld == true) wake?.release()
        status = "Đang tắt"
        super.onDestroy()
    }
}
