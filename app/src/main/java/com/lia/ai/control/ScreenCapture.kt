package com.lia.ai.control

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

/**
 * One-shot screenshots through MediaProjection. The system shows its own consent dialog every time
 * (Android requires it) and a visible notification is shown while capturing.
 */
class ScreenCaptureService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("code", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra("data")
        startForegroundCompat()

        if (resultCode != Activity.RESULT_OK || data == null) {
            ScreenCapture.deliver(null)
            stopSelf()
            return START_NOT_STICKY
        }
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = mpm.getMediaProjection(resultCode, data)
        // Give LIA time to step aside so the screenshot shows the other app, not LIA.
        Handler(Looper.getMainLooper()).postDelayed({ capture(projection) }, 2500)
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("lia_capture", "Screen capture", NotificationManager.IMPORTANCE_LOW))
        }
        val n: Notification = NotificationCompat.Builder(this, "lia_capture")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("LIA AI is looking at your screen")
            .setContentText("Taking a single screenshot you approved.")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(77, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(77, n)
        }
    }

    private fun capture(projection: MediaProjection) {
        val m = resources.displayMetrics
        val w = m.widthPixels
        val h = m.heightPixels
        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        val handler = Handler(Looper.getMainLooper())
        var display: VirtualDisplay? = null
        var done = false

        fun finish(result: String?) {
            if (done) return
            done = true
            display?.release()
            reader.close()
            projection.stop()
            ScreenCapture.deliver(result)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                finish(null)
            }
        }, handler)

        display = projection.createVirtualDisplay(
            "lia-capture", w, h, m.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, handler
        )

        reader.setOnImageAvailableListener({ r ->
            val image = try { r.acquireLatestImage() } catch (e: Exception) { null } ?: return@setOnImageAvailableListener
            try {
                val plane = image.planes[0]
                val rowPadding = plane.rowStride - plane.pixelStride * w
                val bmp = Bitmap.createBitmap(w + rowPadding / plane.pixelStride, h, Bitmap.Config.ARGB_8888)
                bmp.copyPixelsFromBuffer(plane.buffer)
                val cropped = Bitmap.createBitmap(bmp, 0, 0, w, h)
                val scaled = Bitmap.createScaledBitmap(cropped, w / 2, h / 2, true)
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
                finish(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
            } catch (e: Exception) {
                finish(null)
            } finally {
                image.close()
            }
        }, handler)

        handler.postDelayed({ finish(null) }, 6000)
    }
}

object ScreenCapture {
    private var pending: CompletableDeferred<String?>? = null

    fun createConsentIntent(context: Context): Intent =
        (context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).createScreenCaptureIntent()

    /** Call after the user approves the system dialog. Returns a base64 JPEG, or null if it failed. */
    suspend fun capture(context: Context, resultCode: Int, data: Intent?): String? {
        val d = CompletableDeferred<String?>()
        pending = d
        val i = Intent(context, ScreenCaptureService::class.java).putExtra("code", resultCode).putExtra("data", data)
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        return withTimeoutOrNull(12000) { d.await() }.also { pending = null }
    }

    internal fun deliver(result: String?) {
        pending?.complete(result)
    }
}
