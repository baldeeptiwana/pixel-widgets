package com.baldeep.pixelwidgets

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The one-handed cursor over all apps. Android runs this only after the person allows it under Accessibility. It asks for
 * touches alone: its settings in xml/cursor_service.xml leave out the content of the screen and all events.
 *
 * It has three windows: the handle at the edge, a clear one on the circle that takes the thumb's touches, and one over the
 * whole screen that only shows things and lets each touch through.
 */
class CursorService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val clock = Handler(Looper.getMainLooper())
    private val tick = Runnable { if (hand?.time(SystemClock.uptimeMillis()) == true) { if (hand?.held == true) buzz(); show() } else plan() }
    private lateinit var windows: WindowManager
    private var style = CursorStyle()
    private var hand: CursorHand? = null
    private var handles = emptyList<HandleView>()
    private var float: FloatView? = null
    private var pad: View? = null
    private var picture: CursorView? = null
    private var dp = 1f
    /** A touch of our own is under way, so what the windows hear of it is not the person's. */
    private var busy = 0
    private var quietUntil = 0L

    private val lock = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) = match()
    }

    override fun onServiceConnected() {
        windows = getSystemService(WindowManager::class.java)
        live = this
        CursorStyle.prefs(this).registerOnSharedPreferenceChangeListener(this)
        registerReceiver(lock, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }, RECEIVER_NOT_EXPORTED)
        match()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (live == this) {
            live = null
            CursorStyle.prefs(this).unregisterOnSharedPreferenceChangeListener(this)
            unregisterReceiver(lock)
            clear()
        }
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) { if (CursorStyle.load(this) != style) match() }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); if (live == this) match() }

    /** Puts up the handle as the settings say, or takes everything down. Nothing shows on the lock screen. */
    private fun match() {
        clear()
        val before = style
        style = CursorStyle.load(this)
        val awake = getSystemService(android.os.PowerManager::class.java).isInteractive
        if (!style.on || !awake || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        dp = resources.displayMetrics.density
        val all = windows.maximumWindowMetrics
        val (w, h) = screen()
        val bar = all.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
        hand = CursorHand(style, w.toFloat(), h.toFloat(), dp, maxOf(bar.toFloat(), 24 * dp))
        val tall = minOf(style.tall * dp, h * .6f)
        val y = (h * style.place / 100f - tall / 2).coerceAtMost(h - tall).coerceAtLeast(bar.toFloat())
        handles = listOf(false, true).filter { if (it) style.edge.right else style.edge.left }.map { right ->
            HandleView(this, right, color()) { onHandle(it, right) }.also {
                windows.addView(it, params((style.wide * dp).roundToInt(), tall.roundToInt()).apply {
                    x = if (right) w - width else 0
                    this.y = y.roundToInt()
                })
            }
        }
        if (style.float) float = FloatView(this, color(), ::onFloat).also {
            val size = (FLOAT * dp).roundToInt()
            windows.addView(it, params(size, size).apply {
                x = (w * style.floatX / 1000f - size / 2f).roundToInt().coerceIn(0, w - size)
                this.y = (h * style.floatY / 1000f - size / 2f).roundToInt().coerceIn(0, h - size)
            })
        }
        // Shows the new size while it is being chosen
        if (before.on && before.circle != style.circle) call()
    }

    /** Brings the cursor from anything but the handle. */
    private fun call(at: Spot? = null) {
        val hand = hand ?: return
        hand.summon(SystemClock.uptimeMillis(), at)
        buzz()
        show()
    }

    /** A tap on the floating button calls the cursor, and a slide moves the button. */
    private fun onFloat(e: MotionEvent) {
        val view = float ?: return
        val p = view.layoutParams as LayoutParams
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { grip = Spot(e.rawX - p.x, e.rawY - p.y); from = Spot(e.rawX, e.rawY); moved = false }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && hypot(e.rawX - from.x, e.rawY - from.y) < 8 * dp) return
                moved = true
                val (w, h) = screen()
                p.x = (e.rawX - grip.x).roundToInt().coerceIn(0, w - p.width)
                p.y = (e.rawY - grip.y).roundToInt().coerceIn(0, h - p.height)
                windows.updateViewLayout(view, p)
            }
            MotionEvent.ACTION_UP -> {
                val at = Spot(p.x + p.width / 2f, p.y + p.height / 2f)
                if (!moved) return call(at)
                val (w, h) = screen()
                style = style.copy(floatX = (at.x * 1000 / w).roundToInt(), floatY = (at.y * 1000 / h).roundToInt())
                CursorStyle.save(this, style)
            }
        }
    }
    private var grip = Spot(0f, 0f)
    private var from = grip
    private var moved = false

    private fun screen(): Pair<Int, Int> = windows.maximumWindowMetrics.bounds.let { b ->
        if (b.isEmpty) resources.displayMetrics.let { it.widthPixels to it.heightPixels } else b.width() to b.height()
    }

    private fun clear() {
        clock.removeCallbacksAndMessages(null)
        busy = 0
        hand = null
        (handles + listOf(float, pad, picture)).forEach { if (it != null) windows.removeView(it) }
        handles = emptyList()
        float = null
        pad = null
        picture = null
    }

    private fun color() = getColor(android.R.color.system_accent1_200)

    private fun params(w: Int, h: Int) = LayoutParams(
        w, h, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        fitInsetsTypes = 0
        layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        title = "One-handed cursor"
    }

    // --- The thumb

    private fun onHandle(e: MotionEvent, right: Boolean) {
        val hand = hand ?: return
        val before = hand.shown
        val deed = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { hand.handleDown(e.rawX, e.rawY, e.eventTime, right); null }
            MotionEvent.ACTION_MOVE -> { hand.handleMove(e.rawX, e.rawY, e.eventTime); null }
            MotionEvent.ACTION_UP -> hand.handleUp(e.rawX, e.rawY, e.eventTime)
            MotionEvent.ACTION_CANCEL -> { hand.hide(); null }
            else -> return
        }
        if (hand.shown && !before) buzz()
        show()
        deed?.let(::carryOut)
    }

    private fun onPad(e: MotionEvent) {
        val hand = hand ?: return
        val deed = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { hand.circleDown(e.rawX, e.rawY, e.eventTime); null }
            MotionEvent.ACTION_MOVE -> { hand.circleMove(e.rawX, e.rawY); null }
            MotionEvent.ACTION_UP -> hand.circleUp(e.eventTime)
            MotionEvent.ACTION_CANCEL -> { hand.hide(); null }
            // A touch elsewhere is for the app that it lands on, and the cursor makes way
            MotionEvent.ACTION_OUTSIDE -> if (busy > 0 || SystemClock.uptimeMillis() < quietUntil) return else { hand.hide(); null }
            else -> return
        }
        show()
        deed?.let(::carryOut)
    }

    private fun buzz() { (handles.firstOrNull() ?: float ?: picture)?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }

    private fun plan() {
        clock.removeCallbacks(tick)
        hand?.wake?.let { clock.postAtTime(tick, it) }
    }

    /** Brings the windows in line with the hand. */
    private fun show() {
        plan()
        val hand = hand ?: return
        // The floating button makes way for the circle
        float?.visibility = if (hand.shown) View.GONE else View.VISIBLE
        if (!hand.shown) {
            pad?.let(windows::removeView)
            picture?.let(windows::removeView)
            pad = null
            picture = null
            return
        }
        val view = picture ?: CursorView(this, color(), style.circle).also {
            picture = it
            windows.addView(it, params(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { flags = flags or LayoutParams.FLAG_NOT_TOUCHABLE })
        }
        view.set(hand)
        // The window stays while the thumb is on it, and follows when it lifts
        if (pad == null) {
            pad = PadView(this, ::onPad).also { windows.addView(it, params(size(), size()).apply { flags = flags or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH; toCircle(hand) }) }
        } else if (hand.wake != null && !hand.held) (pad!!.layoutParams as LayoutParams).let { p ->
            val (x, y) = p.x to p.y
            p.toCircle(hand)
            if (p.x != x || p.y != y) windows.updateViewLayout(pad, p)
        }
    }

    private fun size() = (style.circle * dp).roundToInt()
    private fun LayoutParams.toCircle(hand: CursorHand) {
        x = (hand.circle.x - width / 2f).roundToInt()
        y = (hand.circle.y - height / 2f).roundToInt()
    }

    // --- What it does

    private fun carryOut(deed: Deed) {
        when (deed) {
            Deed.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
            Deed.Notifications -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            is Deed.Tap -> { picture?.press(); touch(listOf(deed.at)) { play(stroke(listOf(deed.at), TAP)) } }
            is Deed.Through -> touch(listOf(deed.at)) { play(stroke(listOf(deed.at), TAP)) }
            is Deed.Hold -> { picture?.press(); touch(listOf(deed.at)) { play(stroke(listOf(deed.at), long())) } }
            is Deed.Drag -> touch(deed.path) {
                if (style.slide == CursorSlide.SWIPE) play(stroke(deed.path, deed.ms.coerceIn(150, 600)))
                else {
                    // Press, go, and stay a moment, so that what is dropped finds its place
                    val press = stroke(deed.path.take(1), long(), more = true)
                    val go = press.continueStroke(line(deed.path), 0, deed.ms.coerceIn(400, 1500), true)
                    play(press, go, go.continueStroke(line(deed.path.takeLast(1)), 0, 300, false))
                }
            }
        }
    }

    private fun long() = ViewConfiguration.getLongPressTimeout() + 200L

    /** Whole pixels, as Android compares where a stroke ends with where the next one starts. A lone spot needs a line to itself. */
    private fun line(spots: List<Spot>) = Path().apply {
        fun x(s: Spot) = s.x.roundToInt().toFloat()
        fun y(s: Spot) = s.y.roundToInt().toFloat()
        moveTo(x(spots[0]), y(spots[0]))
        if (spots.size == 1) lineTo(x(spots[0]), y(spots[0])) else spots.drop(1).forEach { lineTo(x(it), y(it)) }
    }

    private fun stroke(spots: List<Spot>, ms: Long, more: Boolean = false) = StrokeDescription(line(spots), 0, ms, more)

    /** Runs [act], first letting touches through our own windows if they are in the way. */
    private fun touch(path: List<Spot>, act: () -> Unit) {
        busy++
        val hand = hand ?: return
        val under = pad != null && meets(path, hand.circle, style.circle * dp / 2) || handles.any { v ->
            val p = v.layoutParams as LayoutParams
            path.any { it.x >= p.x && it.x <= p.x + p.width && it.y >= p.y && it.y <= p.y + p.height }
        }
        if (!under) return act()
        solid(false)
        clock.postDelayed(act, 60)
    }

    private fun solid(yes: Boolean) = (handles + pad).forEach { v ->
        val p = v?.layoutParams as? LayoutParams ?: return@forEach
        val now = if (yes) p.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags or LayoutParams.FLAG_NOT_TOUCHABLE
        if (now != p.flags) { p.flags = now; windows.updateViewLayout(v, p) }
    }

    /** One stroke after the other. A touch of the person ends them early. */
    private fun play(vararg strokes: StrokeDescription) {
        val whose = hand
        fun over() {
            // The windows may have been made anew since
            if (hand !== whose) return
            busy = (busy - 1).coerceAtLeast(0)
            quietUntil = SystemClock.uptimeMillis() + 100
            if (busy == 0) solid(true)
            hand?.rest(SystemClock.uptimeMillis())
            plan()
        }
        val sent = dispatchGesture(GestureDescription.Builder().addStroke(strokes[0]).build(), object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) = if (strokes.size > 1 && hand === whose) play(*strokes.drop(1).toTypedArray()) else over()
            override fun onCancelled(g: GestureDescription?) = over()
        }, clock)
        if (!sent) over()
    }

    companion object {
        /** In dp. */
        const val FLOAT = 48
        private const val TAP = 40L

        private var live: CursorService? = null

        /** Whether the person has allowed it in Android's settings. */
        fun allowed(ctx: Context): Boolean = live != null || ctx.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo?.serviceInfo?.let { s -> s.packageName == ctx.packageName && s.name == CursorService::class.java.name } == true }

        /** For the ways to call the cursor that come from outside. False if it is off, not allowed, or the phone is locked. */
        fun call(): Boolean = live?.takeIf { it.hand != null }?.call() != null

        /** The same from the Quick Settings, which lie over everything until they close. */
        fun callFromTile(): Boolean {
            val s = live?.takeIf { it.hand != null } ?: return false
            s.performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            s.clock.postDelayed({ s.call() }, 350)
            return true
        }

        /** Gives the permission back to Android. */
        fun giveUp() { live?.disableSelf() }
    }
}

/** The bar at the edge. Android's own Back swipe leaves this strip to it. */
class HandleView(ctx: Context, private val right: Boolean, color: Int, private val onTouch: (MotionEvent) -> Unit) : View(ctx) {
    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; alpha = 190 }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0x59000000 }

    init { contentDescription = "Handle of the one-handed cursor" }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { systemGestureExclusionRects = listOf(Rect(0, 0, width, height)) }

    override fun onDraw(c: Canvas) {
        // The bar is slim, but grows a little with the strip around it
        val thick = width / 5f
        val x = if (right) width - thick - 3 * dp else 3 * dp
        c.drawRoundRect(x - dp, 0f, x + thick + dp, height.toFloat(), thick, thick, rim)
        c.drawRoundRect(x, dp, x + thick, height - dp, thick / 2, thick / 2, fill)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean { onTouch(e); return true }
}

/** The button that floats over all apps. */
class FloatView(ctx: Context, color: Int, private val onTouch: (MotionEvent) -> Unit) : View(ctx) {
    private val dp = resources.displayMetrics.density
    private val back = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0xB0111318.toInt() }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; alpha = 190; style = Paint.Style.STROKE; strokeWidth = 2 * dp }
    private val front = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val arrow = CursorView.arrow(.62f * dp)

    init { contentDescription = "Show the one-handed cursor" }

    override fun onDraw(c: Canvas) {
        c.drawCircle(width / 2f, height / 2f, width / 2f - dp, back)
        c.drawCircle(width / 2f, height / 2f, width / 2f - 2 * dp, rim)
        c.translate(width / 2f - 7 * dp, height / 2f - 8 * dp)
        c.drawPath(arrow, front)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean { onTouch(e); return true }
}

/** Takes the touches on the circle, which [CursorView] draws. */
class PadView(ctx: Context, private val onTouch: (MotionEvent) -> Unit) : View(ctx) {
    override fun onTouchEvent(e: MotionEvent): Boolean { onTouch(e); return true }
}

/** The cursor, the circle, and the way that a drag will take. */
class CursorView(ctx: Context, private val color: Int, private val wide: Int = CursorStyle().circle) : View(ctx) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val arrow = arrow(dp)
    private var cursor = Spot(0f, 0f)
    private var circle = Spot(0f, 0f)
    private var held = false
    private var trail = emptyList<Spot>()
    private var pressed = false

    fun set(hand: CursorHand) {
        cursor = hand.cursor
        circle = hand.circle
        held = hand.held
        trail = hand.path.toList()
        invalidate()
    }

    /** Makes the cursor small for a moment, as a sign of the tap. */
    fun press() {
        pressed = true
        invalidate()
        postDelayed({ pressed = false; invalidate() }, 130)
    }

    override fun onDraw(c: Canvas) {
        val r = (wide / 2f - 2) * dp
        val tint = if (held) WARM else color
        paint.style = Paint.Style.FILL
        paint.color = tint and 0xFFFFFF or 0x55000000
        c.drawCircle(circle.x, circle.y, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5 * dp
        paint.color = 0x59000000
        c.drawCircle(circle.x, circle.y, r, paint)
        paint.strokeWidth = 3 * dp
        paint.color = tint
        c.drawCircle(circle.x, circle.y, r, paint)
        if (trail.size > 1) {
            paint.color = WARM
            paint.strokeWidth = 5 * dp
            trail.zipWithNext { a, b -> c.drawLine(a.x, a.y, b.x, b.y, paint) }
        }
        c.save()
        c.translate(cursor.x, cursor.y)
        if (pressed) c.scale(.7f, .7f)
        paint.style = Paint.Style.FILL
        paint.color = -1
        c.drawPath(arrow, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * dp
        paint.color = 0xFF111318.toInt()
        c.drawPath(arrow, paint)
        c.restore()
    }

    companion object {
        private const val WARM = 0xFFFFB69C.toInt()

        /** Its tip is at zero. */
        fun arrow(dp: Float) = Path().apply {
            moveTo(0f, 0f)
            lineTo(25 * dp, 13 * dp)
            lineTo(13 * dp, 16 * dp)
            lineTo(8 * dp, 27 * dp)
            close()
        }
    }
}
