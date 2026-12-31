package com.arox.jam.player

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.arox.jam.R
import com.arox.jam.ui.MainActivity
import kotlin.math.abs

/**
 * A small floating pill ("Jam · 3 als Nächstes") shown over YouTube while the jam runs.
 * Besides being handy, a visible overlay window is what lets Android 15+ start the next song in
 * the YouTube app from the background.
 */
class OverlayBubble(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private var label: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    val isShowing get() = root != null

    fun canShow() = Settings.canDrawOverlays(context)

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (root != null || !canShow()) return
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt() }

        val icon = ImageView(context).apply {
            setImageResource(R.drawable.fox_logo)
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        }
        val textView = TextView(context).apply {
            setTextColor(0xFFE8F0F8.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = runCatching { ResourcesCompat.getFont(context, R.font.figtree_semibold) }.getOrNull() ?: Typeface.DEFAULT_BOLD
            setPadding(dp(8), 0, dp(2), 0)
            text = "Jam"
        }
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bubble_bg)
            setPadding(dp(10), dp(8), dp(14), dp(8))
            elevation = dp(6).toFloat()
            addView(icon)
            addView(textView)
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(140)
        }

        // Drag vertically to move it out of the way; a tap opens the host screen.
        var downY = 0f
        var startY = 0
        var moved = false
        pill.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; startY = lp.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (e.rawY - downY).toInt()
                    if (abs(dy) > dp(6)) moved = true
                    if (moved) { lp.y = (startY + dy).coerceAtLeast(0); runCatching { wm.updateViewLayout(v, lp) } }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) context.startActivity(
                        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    )
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(pill, lp)
            root = pill
            label = textView
            params = lp
        } catch (e: Exception) {
            root = null
        }
    }

    fun update(queued: Int) {
        label?.text = if (queued == 0) "Jam" else "Jam · $queued als Nächstes"
    }

    // ── party mode: keep the screen on (and optionally dim it) on top of YouTube ──
    private var awake: View? = null
    private var awakeDim: Boolean? = null

    /**
     * A 1×1 invisible overlay window with FLAG_KEEP_SCREEN_ON. While it is on screen the phone
     * never locks, whichever app is in front, so the next song can always start.
     */
    fun setAwake(keep: Boolean, dim: Boolean) {
        if (!keep || !canShow()) { removeAwake(); return }
        if (awake != null && awakeDim == dim) return
        removeAwake()
        val v = View(context)
        val lp = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (dim) screenBrightness = 0.02f
        }
        try {
            wm.addView(v, lp)
            awake = v
            awakeDim = dim
        } catch (e: Exception) {
            awake = null
        }
    }

    private fun removeAwake() {
        awake?.let { v -> runCatching { wm.removeView(v) } }
        awake = null
        awakeDim = null
    }

    /** Removes the pill but leaves party mode on. */
    fun hideBubbleOnly() {
        root?.let { v -> runCatching { wm.removeView(v) } }
        root = null
        label = null
        params = null
    }

    fun hide() {
        removeAwake()
        root?.let { v -> runCatching { wm.removeView(v) } }
        root = null
        label = null
        params = null
    }
}
