package com.galaxyswitchos.com

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.get
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.galaxyswitchos.com.ui.theme.GalaxySwitchOSTheme
import java.util.concurrent.Executors
import kotlinx.coroutines.CompletableDeferred

// region SERVICIO DE FUNDIDO SOBRE EL JUEGO
/** Optional service for fading from the launcher cover into the selected game's window. */
class GameLaunchOverlayService : AccessibilityService() {
    internal class Cover(
        val drawn: CompletableDeferred<Boolean>,
        val startWatching: () -> Unit,
        val cancel: () -> Unit,
    )

    private class Session(val view: ComposeView, val owner: PanelOwner, val targetPackage: String) {
        val drawn = CompletableDeferred<Boolean>()
        var startedAt = 0L
        var seenTarget = false
        var matchingFrames = 0
        var revealing = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private val frameWorker = Executors.newSingleThreadExecutor()
    private var session: Session? = null
    private val watch = Runnable { inspectTarget() }
    private val expire = Runnable { session?.let { reveal(it, "timeout") } }

    override fun onServiceConnected() {
        if (Build.VERSION.SDK_INT >= 34) instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = clear()

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        frameWorker.shutdown()
        super.onDestroy()
    }

    private fun disconnect() {
        clear()
        if (instance === this) instance = null
    }

    private fun show(
        targetPackage: String,
        title: String,
        hero: ImageBitmap?,
        logo: ImageBitmap?,
    ): Cover? {
        clear()
        val owner = PanelOwner()
        val view = ComposeView(this)
        val current = Session(view, owner, targetPackage)
        view.setViewTreeLifecycleOwner(owner)
        view.setViewTreeViewModelStoreOwner(owner)
        view.setViewTreeSavedStateRegistryOwner(owner)
        view.setContent {
            GalaxySwitchOSTheme(darkTheme = true) { GameLaunchCover(title, hero, logo) }
        }
        val drawListener =
            android.view.ViewTreeObserver.OnDrawListener { current.drawn.complete(true) }
        view.viewTreeObserver.addOnDrawListener(drawListener)
        val params =
            WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                )
                .apply {
                    gravity = Gravity.TOP or Gravity.START
                    setTitle("GalaxySwitchOS · Iniciando juego")
                    if (Build.VERSION.SDK_INT >= 30) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        setFitInsetsTypes(0)
                    }
                }
        session = current
        return runCatching {
            getSystemService(WindowManager::class.java).addView(view, params)
            owner.registry.currentState = Lifecycle.State.RESUMED
            handler.postDelayed(
                { if (session === current && current.startedAt == 0L) clear() },
                1_200,
            )
            Cover(
                current.drawn,
                startWatching = {
                    if (session === current) {
                        current.startedAt = SystemClock.elapsedRealtime()
                        handler.post(watch)
                        handler.postDelayed(expire, 90_000)
                    }
                },
                cancel = { if (session === current) clear() },
            )
        }
            .getOrElse {
                clear()
                null
            }
    }

    private fun inspectTarget() {
        val current = session ?: return
        if (current.startedAt == 0L || current.revealing) return
        val elapsed = SystemClock.elapsedRealtime() - current.startedAt
        val appWindows = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val window =
            appWindows.firstOrNull { it.isFocused } ?: appWindows.firstOrNull { it.isActive }
        val root = window?.root
        val packageName = root?.packageName?.toString()
        if (window == null || root == null || packageName != current.targetPackage) {
            if (packageName != null && (current.seenTarget || elapsed >= 3_500)) {
                clear()
                return
            }
            handler.postDelayed(watch, 160)
            return
        }
        current.seenTarget = true
        val eden = packageName == EDEN
        val loading =
            if (eden) {
                root.findAccessibilityNodeInfosByViewId("$EDEN:id/loading_indicator").any {
                    it.isVisibleToUser
                } ||
                    root.findAccessibilityNodeInfosByViewId("$EDEN:id/surface_emulation").none {
                        it.isVisibleToUser
                    }
            } else {
                root.findAccessibilityNodeInfosByViewId("android:id/splashscreen_icon_view").any {
                    it.isVisibleToUser
                }
            }
        if (loading) {
            current.matchingFrames = 0
            handler.postDelayed(watch, 160)
        } else if (Build.VERSION.SDK_INT >= 34) {
            checkFrame(current, window.id)
        }
    }

    @RequiresApi(34)
    private fun checkFrame(current: Session, windowId: Int) {
        val callback =
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val frame = runCatching { hasGamePicture(screenshot) }.getOrDefault(false)
                    handler.post {
                        if (session !== current) return@post
                        current.matchingFrames = if (frame) current.matchingFrames + 1 else 0
                        if (current.matchingFrames >= 2) reveal(current, "game image")
                        else handler.postDelayed(watch, FRAME_CHECK_INTERVAL)
                    }
                }

                override fun onFailure(errorCode: Int) {
                    handler.post {
                        if (session !== current) return@post
                        if (errorCode != ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT)
                            current.matchingFrames = 0
                        if (
                            errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW ||
                                errorCode == ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS
                        )
                            reveal(current, "window capture unavailable")
                        else handler.postDelayed(watch, FRAME_CHECK_INTERVAL)
                    }
                }
            }
        runCatching { takeScreenshotOfWindow(windowId, frameWorker, callback) }
            .onFailure { reveal(current, "window capture failed") }
    }

    @RequiresApi(34)
    private fun hasGamePicture(screenshot: ScreenshotResult): Boolean {
        return screenshot.hardwareBuffer.use { buffer ->
            val bitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace) ?: return false
            try {
                val scaled = bitmap.scale(24, 14, false)
                try {
                    val pixels = scaled.copy(Bitmap.Config.ARGB_8888, false) ?: return false
                    try {
                        val quadrants = IntArray(4)
                        var darkest = 255
                        var brightest = 0
                        // Ignore the screen edges and small centered marks such as the splash icon.
                        for (y in 2..11) for (x in 2..21) {
                            val pixel = pixels[x, y]
                            val light =
                                (android.graphics.Color.red(pixel) * 3 +
                                    android.graphics.Color.green(pixel) * 6 +
                                    android.graphics.Color.blue(pixel)) / 10
                            darkest = minOf(darkest, light)
                            brightest = maxOf(brightest, light)
                            if (light >= 30)
                                quadrants[(if (y >= 7) 2 else 0) + if (x >= 12) 1 else 0]++
                        }
                        quadrants.count { it >= 14 } >= 3 &&
                            quadrants.sum() >= 75 &&
                            brightest - darkest >= 25
                    } finally {
                        pixels.recycle()
                    }
                } finally {
                    if (scaled !== bitmap) scaled.recycle()
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun reveal(current: Session, reason: String) {
        if (session !== current || current.revealing) return
        current.revealing = true
        val elapsed = SystemClock.elapsedRealtime() - current.startedAt
        android.util.Log.d("GalaxyGameFade", "Reveal: $reason after $elapsed ms")
        current.view
            .animate()
            .alpha(0f)
            .setDuration(if (elapsed < 1_200) 150 else 360)
            .withEndAction {
                if (session === current) clear()
            }
            .start()
    }

    private fun clear() {
        handler.removeCallbacks(watch)
        handler.removeCallbacks(expire)
        val current = session ?: return
        session = null
        current.drawn.complete(false)
        current.view.animate().cancel()
        runCatching {
            getSystemService(WindowManager::class.java).removeViewImmediate(current.view)
        }
        current.view.disposeComposition()
        current.owner.registry.currentState = Lifecycle.State.DESTROYED
        current.owner.viewModelStore.clear()
    }

    companion object {
        private const val EDEN = "dev.eden.eden_emulator"
        private const val FRAME_CHECK_INTERVAL = 350L
        private var instance: GameLaunchOverlayService? = null

        private var launchVersion = 0L

        internal fun beginLaunch(): Long = ++launchVersion

        internal fun prepare(
            packageName: String?,
            title: String,
            hero: ImageBitmap?,
            logo: ImageBitmap?,
        ): Cover? =
            packageName?.takeIf { it.isNotBlank() }?.let { instance?.show(it, title, hero, logo) }

        internal fun afterChooser(
            version: Long,
            title: String,
            hero: ImageBitmap?,
            logo: ImageBitmap?,
        ): ((String) -> Unit)? {
            if (instance == null) return null
            return { packageName ->
                if (version == launchVersion)
                    prepare(packageName, title, hero, logo)?.startWatching?.invoke()
            }
        }
    }
}
// endregion
