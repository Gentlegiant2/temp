package com.gentlegiant2.temp

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** A bell in shades while the app is on duty; eyes shut while it is off. */
class Mascot(context: Context) : View(context) {
    var awake = true
        set(value) {
            if (field != value) wiggle()
            field = value
            invalidate()
        }
    private var swing = 0f
    private var ringing: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bell = Path().apply {
        moveTo(50f, 18f)
        cubicTo(30f, 18f, 23f, 33f, 23f, 49f)
        cubicTo(23f, 64f, 19f, 70f, 14f, 74f)
        cubicTo(11f, 77f, 13f, 82f, 18f, 82f)
        lineTo(82f, 82f)
        cubicTo(87f, 82f, 89f, 77f, 86f, 74f)
        cubicTo(81f, 70f, 77f, 64f, 77f, 49f)
        cubicTo(77f, 33f, 70f, 18f, 50f, 18f)
        close()
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            wiggle()
        }
    }

    fun wiggle() {
        ringing?.cancel()
        ringing = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 700
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                swing = (sin(t * PI * 6) * 14 * (1 - t)).toFloat()
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val scale = min(width, height) / 100f
        canvas.translate((width - 100 * scale) / 2, (height - 100 * scale) / 2)
        canvas.scale(scale, scale)
        canvas.save()
        canvas.rotate(swing, 50f, 16f)

        paint.style = Paint.Style.FILL
        paint.color = if (awake) Palette.LILAC else Palette.LINE
        canvas.drawCircle(50f, 14f, 7f, paint)
        canvas.drawPath(bell, paint)
        paint.color = if (awake) Palette.MINT else Palette.MUTED
        canvas.drawArc(RectF(40f, 76f, 60f, 94f), 0f, 180f, true, paint)

        if (awake) {
            paint.color = Palette.INK
            canvas.drawRoundRect(RectF(27f, 40f, 47f, 55f), 7f, 7f, paint)
            canvas.drawRoundRect(RectF(53f, 40f, 73f, 55f), 7f, 7f, paint)
            canvas.drawRect(45f, 42f, 55f, 45f, paint)
            paint.color = Palette.TEXT
            paint.strokeWidth = 2.5f
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(32f, 50f, 37f, 44f, paint)
            canvas.drawLine(58f, 50f, 63f, 44f, paint)
        }
        paint.style = Paint.Style.STROKE
        paint.color = if (awake) Palette.INK else Palette.TEXT
        paint.strokeWidth = 3f
        paint.strokeCap = Paint.Cap.ROUND
        if (awake) {
            canvas.drawArc(RectF(41f, 57f, 59f, 68f), 25f, 110f, false, paint) // half a smile
        } else {
            canvas.drawArc(RectF(32f, 43f, 44f, 53f), 20f, 140f, false, paint)
            canvas.drawArc(RectF(56f, 43f, 68f, 53f), 20f, 140f, false, paint)
            canvas.drawLine(46f, 65f, 54f, 65f, paint)
        }
        canvas.restore()

        paint.color = if (awake) Palette.MINT else Palette.MUTED
        paint.strokeWidth = 3.5f
        if (awake) {
            canvas.drawArc(RectF(4f, 22f, 32f, 58f), 150f, 55f, false, paint)
            canvas.drawArc(RectF(68f, 22f, 96f, 58f), -25f, 55f, false, paint)
        } else {
            paint.style = Paint.Style.FILL
            paint.typeface = context.font(800)
            paint.textSize = 18f
            canvas.drawText("z", 77f, 30f, paint)
            paint.textSize = 12f
            canvas.drawText("z", 89f, 17f, paint)
        }
    }
}

/** An on/off switch. */
class Toggle(context: Context, checked: Boolean, private val changed: (Boolean) -> Unit) : View(context) {
    var checked = checked
        private set
    private var at = if (checked) 1f else 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            this.checked = !this.checked
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            ValueAnimator.ofFloat(at, if (this.checked) 1f else 0f).apply {
                duration = 220
                interpolator = OvershootInterpolator()
                addUpdateListener { at = it.animatedValue as Float; invalidate() }
                start()
            }
            changed(this.checked)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(context.px(60), context.px(48))

    override fun onDraw(canvas: Canvas) {
        val h = context.px(34).toFloat()
        val top = (height - h) / 2
        paint.color = if (checked) Palette.MINT else Palette.LINE
        canvas.drawRoundRect(0f, top, width.toFloat(), top + h, h / 2, h / 2, paint)
        paint.color = if (checked) Palette.INK else Palette.MUTED
        val r = h / 2 - context.px(4)
        canvas.drawCircle(h / 2 + (width - h) * at, height / 2f, r, paint)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Switch"
        info.isCheckable = true
        @Suppress("DEPRECATION")
        info.isChecked = checked
    }
}

/**
 * Tap or hold to set a rhythm, which is drawn as it is made. [timings] is as Android wants it:
 * wait, buzz, wait, buzz.
 */
class TapPad(
    context: Context,
    private val timings: MutableList<Long>,
    private val down: () -> Unit,
    private val up: () -> Unit,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var downAt = 0L
    private var upAt = 0L
    private var held = false
    private var before = emptyList<Long>()
    private var beforeUpAt = 0L
    private var touchX = 0f
    private var touchY = 0f

    init {
        contentDescription = "Tap pad"
        isFocusable = true
    }

    fun clear() {
        timings.clear()
        upAt = 0L
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val now = SystemClock.elapsedRealtime()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                before = timings.toList()
                beforeUpAt = upAt
                // A new rhythm replaces the old one after a pause.
                if (upAt == 0L || now - upAt > 2500L) timings.clear()
                timings.add(if (timings.isEmpty()) 0L else now - upAt)
                downAt = now
                held = true
                touchX = event.x
                touchY = event.y
                down()
            }
            // The page took the touch over to scroll, so it was never a tap.
            MotionEvent.ACTION_CANCEL -> if (held) {
                held = false
                timings.clear()
                timings.addAll(before)
                upAt = beforeUpAt
                up()
            }
            MotionEvent.ACTION_UP -> if (held) {
                held = false
                upAt = now
                timings.add((now - downAt).coerceAtLeast(30L))
                up()
            }
        }
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val radius = context.px(20).toFloat()
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f, 0f, w, h, 0xFF3A2F6B.toInt(), 0xFF1F4A52.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
        paint.shader = null

        if (held) {
            // Rings spreading from the finger.
            val age = SystemClock.elapsedRealtime() - downAt
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = context.px(3).toFloat()
            paint.color = Palette.MINT
            canvas.save()
            canvas.clipRect(0f, 0f, w, h)
            for (i in 0..2) {
                val t = ((age + i * 220) % 660) / 660f
                paint.alpha = (255 * (1 - t)).toInt()
                canvas.drawCircle(touchX, touchY, context.px(24) + t * context.px(90), paint)
            }
            canvas.restore()
            paint.style = Paint.Style.FILL
            postInvalidateOnAnimation()
        }

        paint.alpha = 255
        paint.color = Palette.TEXT
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = context.font(800)
        paint.textSize = context.px(22).toFloat()
        canvas.drawText(if (timings.isEmpty()) "tap your rhythm" else "tap to redo", w / 2, h / 2, paint)

        // The rhythm so far: pills for buzzes, spaces for gaps.
        val total = timings.sum().coerceAtLeast(1500L)
        val left = context.px(20).toFloat()
        val span = w - 2 * left
        val y = h - context.px(26)
        var t = 0L
        timings.forEachIndexed { i, length ->
            if (i % 2 == 1) {
                val x = left + span * t / total
                val end = x + (span * length / total).coerceAtLeast(context.px(6).toFloat())
                paint.color = if (i % 4 == 1) Palette.MINT else Palette.LILAC
                canvas.drawRoundRect(x, y - context.px(5), end, y + context.px(5), 99f, 99f, paint)
            }
            t += length
        }
    }
}
