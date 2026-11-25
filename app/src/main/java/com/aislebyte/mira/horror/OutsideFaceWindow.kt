package com.aislebyte.mira.horror

import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.Context
import android.graphics.*
import androidx.core.view.doOnPreDraw
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.*
import android.widget.ImageView
import com.aislebyte.mira.R
import com.aislebyte.mira.avatar.AvatarImage
import kotlin.math.roundToInt

/** Main-thread, session-only window. Android removes it with the process. */
internal class OutsideFaceWindow(private val context: Context) {
    private val handler = Handler.createAsync(Looper.getMainLooper())
    private var manager: WindowManager? = null
    private var face: FaceView? = null
    private val finish = Runnable { hide() }
    internal val visible get() = face?.isAttachedToWindow == true

    private fun allowed() = Settings.canDrawOverlays(context) && ValueAnimator.areAnimatorsEnabled() &&
        context.getSystemService(PowerManager::class.java).isInteractive &&
        !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    fun show(original: AvatarImage?, expression: AvatarImage?): Boolean {
        hide()
        if (!allowed()) return false
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return false
        val windowContext = context.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val wm = windowContext.getSystemService(WindowManager::class.java)
        val view = FaceView(windowContext)
        val portrait = expression?.let(::decode) ?: original?.let(::decode)
        if (portrait != null) view.setImageBitmap(portrait)
        else if (original != null) return false
        else view.setImageResource(R.drawable.outside_face_glitch)

        val metrics = wm.currentWindowMetrics
        val bars = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(bars)
        val width = metrics.bounds.width() - insets.left - insets.right
        val height = metrics.bounds.height() - insets.top - insets.bottom
        val params = WindowManager.LayoutParams((width * .96f).roundToInt(), (height * .96f).roundToInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_SECURE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.CENTER
            windowAnimations = 0
            alpha = minOf(0.76f, context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch)
            title = "MIRA outside face"
        }
        try {
            wm.addView(view, params)
        } catch (_: WindowManager.BadTokenException) { return false }
        catch (_: WindowManager.InvalidDisplayException) { return false }
        catch (_: SecurityException) { return false }
        manager = wm
        face = view
        // Retire the window even when Android never draws it over a protected app.
        handler.postDelayed(finish, 1_500)
        view.doOnPreDraw {
            if (face === view) {
                handler.removeCallbacks(finish)
                if (allowed()) handler.postDelayed(finish, 1_000) else handler.post(finish)
            }
        }
        return true
    }

    fun hide() {
        handler.removeCallbacks(finish)
        val previous = face
        face = null
        try { if (previous != null) manager?.removeViewImmediate(previous) }
        catch (_: IllegalArgumentException) { /* Already detached by Android. */ }
        manager = null
    }

    private fun decode(image: AvatarImage) = BitmapFactory.decodeByteArray(image.png, 0, image.png.size,
        BitmapFactory.Options().apply { inSampleSize = 2 })

    // The system overlay uses a standalone window context with no AppCompat theme or tint.
    @android.annotation.SuppressLint("AppCompatCustomView")
    private class FaceView(context: Context) : ImageView(context) {
        init {
            scaleType = ScaleType.CENTER_CROP
            setBackgroundColor(Color.BLACK)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val save = canvas.save()
            canvas.clipRect(0f, height * .38f, width.toFloat(), height * .49f)
            canvas.translate(width * .12f, 0f)
            super.onDraw(canvas)
            canvas.restoreToCount(save)
        }
    }
}
