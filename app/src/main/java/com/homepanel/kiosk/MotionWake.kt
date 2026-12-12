package com.homepanel.kiosk

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.util.Size

/**
 * Réveil par mouvement : la caméra avant de la tablette regarde la pièce en très basse
 * résolution et signale un mouvement (quelqu'un passe devant) pour annuler la mise en veille.
 * Les images sont analysées en mémoire puis jetées : rien n'est enregistré ni envoyé.
 */
class MotionWake(private val ctx: Context, private val onMotion: () -> Unit) {
    companion object {
        private const val TAG = "TileHouse"
        private const val GRID = 8          // un pixel sur 8 dans chaque direction
        private const val PIXEL_DIFF = 28   // écart de luminance d'un point « changé »
        private const val CHANGED_RATIO = 0.04f // 4 % des points changés = mouvement
        private const val EVERY_MS = 400L

        fun hasFrontCamera(ctx: Context) = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
        fun hasPermission(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

        /**
         * Un capteur de présence choisi pour le réveil vient-il de voir quelqu'un arriver ? [seen] : le dernier état connu de chacun.
         * Un capteur qui répond de nouveau (redémarrage de Home Assistant, pile changée) n'annonce personne : on repart de zéro.
         */
        fun arrived(id: String, state: String?, seen: MutableMap<String, Boolean>): Boolean {
            if (state == null || isSilent(state)) { seen.remove(id); return false }
            val on = state == "on"
            return seen.put(id, on) == false && on
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var bg: Handler? = null
    // Lus et écrits par l'écran et par le fil de la caméra.
    @Volatile private var device: CameraDevice? = null
    @Volatile private var session: CameraCaptureSession? = null
    @Volatile private var reader: ImageReader? = null
    @Volatile private var stopped = true
    private val retry = Runnable { if (!stopped) { close(); open() } }
    private var previous: IntArray? = null
    private var lastFrame = 0L
    /** Ignore les images jusqu'à cet instant (ex. juste après un changement de luminosité de l'écran). */
    @Volatile private var muteUntil = 0L
    val running get() = device != null

    /** Les prochaines images servent de nouvelle référence (l'éclairage de l'écran vient de changer). */
    fun rebaseline(ms: Long = 2500) { muteUntil = SystemClock.uptimeMillis() + ms; previous = null }

    fun start() { stopped = false; open() }

    fun stop() { stopped = true; main.removeCallbacks(retry); close() }

    /** Caméra prise par une autre application ou en erreur : on réessaie plus tard, sinon le réveil par mouvement restait mort sans rien dire. */
    private fun retryLater() {
        if (stopped) return
        main.removeCallbacks(retry)
        main.postDelayed(retry, 30_000)
    }

    @SuppressLint("MissingPermission")
    private fun open() {
        if (device != null || !hasFrontCamera(ctx) || !hasPermission(ctx)) return
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = try {
            cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT }
        } catch (e: Exception) { null }
        val chars = try { id?.let { cm.getCameraCharacteristics(it) } } catch (e: Exception) { null }
        if (id == null || chars == null) { retryLater(); return }
        val sizes = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.YUV_420_888) ?: return
        // La plus petite taille d'au moins 160 px de large (moins de calcul et de mémoire).
        val size: Size = sizes.filter { it.width >= 160 }.minByOrNull { it.width * it.height } ?: sizes.minBy { it.width * it.height }
        val fps = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.minByOrNull { it.upper }
        val t = HandlerThread("motion").also { it.start() }
        thread = t
        val h = Handler(t.looper)
        bg = h
        val r = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
        reader = r
        r.setOnImageAvailableListener({ ir ->
            val img = try { ir.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
            try {
                val now = SystemClock.uptimeMillis()
                if (now - lastFrame < EVERY_MS || now < muteUntil) return@setOnImageAvailableListener
                lastFrame = now
                val plane = img.planes[0]
                val buf = plane.buffer
                val rowStride = plane.rowStride
                val w = img.width / GRID; val hh = img.height / GRID
                val cur = IntArray(w * hh)
                var k = 0
                for (y in 0 until hh) {
                    val row = y * GRID * rowStride
                    for (x in 0 until w) cur[k++] = buf.get(row + x * GRID).toInt() and 0xFF
                }
                val prev = previous
                previous = cur
                if (prev == null || prev.size != cur.size) return@setOnImageAvailableListener
                var changed = 0
                for (i in cur.indices) if (kotlin.math.abs(cur[i] - prev[i]) > PIXEL_DIFF) changed++
                if (changed > cur.size * CHANGED_RATIO) main.post(onMotion)
            } catch (_: Exception) {
            } finally { img.close() }
        }, h)
        fun lost(cam: CameraDevice) {
            cam.close()
            if (device === cam) device = null
            if (reader === r) retryLater()
        }
        try {
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(cam: CameraDevice) {
                    // Arrêtée pendant qu'elle s'ouvrait : personne d'autre ne la refermerait.
                    if (reader === r) device = cam
                    if (stopped || reader !== r) { cam.close(); return }
                    try {
                        val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(r.surface)
                            if (fps != null) set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(fps.lower, fps.upper))
                        }
                        @Suppress("DEPRECATION")
                        cam.createCaptureSession(listOf(r.surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) {
                                session = s
                                try { s.setRepeatingRequest(req.build(), null, h) } catch (e: Exception) { Log.w(TAG, "motion: $e"); lost(cam) }
                            }
                            override fun onConfigureFailed(s: CameraCaptureSession) { Log.w(TAG, "motion: session failed"); lost(cam) }
                        }, h)
                    } catch (e: Exception) { Log.w(TAG, "motion: $e"); lost(cam) }
                }
                override fun onDisconnected(cam: CameraDevice) { lost(cam) }
                override fun onError(cam: CameraDevice, error: Int) { Log.w(TAG, "motion: camera error $error"); lost(cam) }
            }, h)
            Log.i(TAG, "motion: front camera ${size.width}x${size.height}")
        } catch (e: Exception) { Log.w(TAG, "motion: $e"); close(); retryLater() }
    }

    private fun close() {
        try { session?.close() } catch (_: Exception) {}
        try { device?.close() } catch (_: Exception) {}
        // Fermé sur le fil qui lit les images : le fermer d'ici pouvait lui retirer celle qu'il est en train de lire.
        reader?.let { r -> bg?.post { try { r.close() } catch (_: Exception) {} } }
        session = null; device = null; reader = null; previous = null
        thread?.quitSafely(); thread = null; bg = null
    }
}
