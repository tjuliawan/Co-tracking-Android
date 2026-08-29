package com.example.coatracking.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.example.coatracking.R
import kotlin.math.max
import kotlin.math.min

/**
 * Slide-to-confirm button.
 *
 *   ┌─────────────────────────────────────────────┐
 *   │ ●──────►   Geser untuk konfirmasi           │
 *   └─────────────────────────────────────────────┘
 *
 * - Onclick tap di-disable. User harus drag thumb dari kiri ke kanan.
 * - Threshold default 80% lebar. Lewat threshold → fire [onConfirmed], thumb
 *   tetap di kanan (locked). Tidak lewat → animasi balik.
 * - Panggil [reset] untuk mengaktifkan kembali (mis. setelah API gagal).
 * - Panggil [setEnabledSlide] (false) untuk lock total (mis. saat status final).
 *
 * XML attrs:
 *   - app:scbTrackColor       (default #1f2937)
 *   - app:scbThumbColor       (default #f97316)
 *   - app:scbTextColor        (default #ffffff)
 *   - app:scbText             (default "Geser untuk konfirmasi")
 */
class SwipeConfirmButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private var trackColor = 0xFF1F2937.toInt()
    private var thumbColor = 0xFFF97316.toInt()
    private var textColor  = Color.WHITE
    private var labelText  = "Geser untuk konfirmasi"

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint  = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val trackRect = RectF()
    private val thumbRect = RectF()

    /** Progress 0f..1f. */
    private var progress = 0f
    private var dragging = false
    private var lockedConfirmed = false
    private var slideEnabled = true

    private var thumbDiameter = 0f
    private val thresholdRatio = 0.8f

    private var onConfirmed: (() -> Unit)? = null

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.SwipeConfirmButton, 0, 0)
        try {
            trackColor = a.getColor(R.styleable.SwipeConfirmButton_scbTrackColor, trackColor)
            thumbColor = a.getColor(R.styleable.SwipeConfirmButton_scbThumbColor, thumbColor)
            textColor  = a.getColor(R.styleable.SwipeConfirmButton_scbTextColor, textColor)
            a.getString(R.styleable.SwipeConfirmButton_scbText)?.let { labelText = it }
        } finally {
            a.recycle()
        }

        trackPaint.color = trackColor
        thumbPaint.color = thumbColor
        textPaint.color = textColor
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 44f
        // typeface biarkan default (Typeface.DEFAULT_BOLD set di bawah).
        textPaint.typeface = android.graphics.Typeface.DEFAULT_BOLD
        arrowPaint.color = textColor
        arrowPaint.strokeWidth = 6f
        arrowPaint.style = Paint.Style.STROKE
        arrowPaint.strokeCap = Paint.Cap.ROUND
    }

    fun setOnConfirmedListener(block: () -> Unit) {
        onConfirmed = block
    }

    fun setText(text: String) {
        labelText = text
        invalidate()
    }

    fun setEnabledSlide(enabled: Boolean) {
        slideEnabled = enabled
        invalidate()
    }

    fun reset() {
        lockedConfirmed = false
        animateTo(0f)
    }

    fun confirmProgrammatic() {
        lockedConfirmed = true
        animateTo(1f)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        thumbDiameter = h.toFloat() - paddingTop - paddingBottom
        trackRect.set(0f, 0f, w.toFloat(), h.toFloat())
        textPaint.textSize = h * 0.32f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = trackRect.height() / 2f
        // Track
        canvas.drawRoundRect(trackRect, r, r, trackPaint)
        // Label (fade out as progress increases)
        val alpha = ((1f - progress) * 255).toInt().coerceIn(0, 255)
        textPaint.alpha = alpha
        val cy = trackRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText(labelText, trackRect.centerX() + thumbDiameter / 2f, cy, textPaint)

        // Thumb
        val maxX = trackRect.width() - thumbDiameter - paddingLeft - paddingRight
        val thumbCx = paddingLeft + thumbDiameter / 2f + progress * maxX
        thumbRect.set(
            thumbCx - thumbDiameter / 2f,
            paddingTop.toFloat(),
            thumbCx + thumbDiameter / 2f,
            paddingTop + thumbDiameter
        )
        canvas.drawRoundRect(thumbRect, r, r, thumbPaint)
        drawArrow(canvas, thumbCx, trackRect.centerY())
    }

    private fun drawArrow(canvas: Canvas, cx: Float, cy: Float) {
        val s = thumbDiameter * 0.18f
        arrowPaint.alpha = 255
        // Two chevrons ">>"
        for (offset in floatArrayOf(-s * 0.7f, s * 0.2f)) {
            canvas.drawLine(cx + offset - s, cy - s, cx + offset, cy, arrowPaint)
            canvas.drawLine(cx + offset, cy, cx + offset - s, cy + s, arrowPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!slideEnabled || lockedConfirmed) return false
        val maxX = width - thumbDiameter - paddingLeft - paddingRight
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                // Terima sentuhan di MANA SAJA di sepanjang track, bukan cuma
                // persis di thumb — bug lama: kalau user pertama nyentuh di
                // area teks/tengah/kanan bar (sangat wajar buat gestur
                // "geser"), ACTION_DOWN return false, dan Android TIDAK
                // PERNAH kirim event lanjutan (MOVE/UP) ke view ini untuk
                // gestur itu — makanya kelihatan "gabisa digeser, ga ada
                // reaksi apa-apa sama sekali", padahal kodenya sendiri baik-
                // baik saja. Langsung loncatkan progress ke titik sentuh
                // biar terasa responsif dari sentuhan pertama.
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                val x = event.x - paddingLeft - thumbDiameter / 2f
                progress = min(1f, max(0f, x / maxX))
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                val x = event.x - paddingLeft - thumbDiameter / 2f
                progress = min(1f, max(0f, x / maxX))
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                if (progress >= thresholdRatio) {
                    lockedConfirmed = true
                    animateTo(1f) { onConfirmed?.invoke() }
                } else {
                    animateTo(0f)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun animateTo(target: Float, onEnd: (() -> Unit)? = null) {
        ValueAnimator.ofFloat(progress, target).apply {
            duration = 180L
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    onEnd?.invoke()
                }
            })
            start()
        }
    }
}
