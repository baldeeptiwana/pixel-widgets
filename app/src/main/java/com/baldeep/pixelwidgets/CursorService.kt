package com.baldeep.pixelwidgets

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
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
import android.graphics.RectF
import android.graphics.Typeface
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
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
    private val tick = Runnable {
        if (hand?.time(SystemClock.uptimeMillis()) == true) { if (hand?.held == true) buzz(); show() } else plan()
        hand?.push()?.let(::carryOut)
    }
    /** When the cursor last opened the panel at the top. Android doesn't say whether it is still open. */
    private var opened = 0L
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
        // Exported, as the unlocking is told by the system's screen app and not by the system itself. Only they can send these three
        registerReceiver(lock, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }, RECEIVER_EXPORTED)
        CursorStyle.prefs(this).edit().putBoolean(RAN, true).apply()
        getSystemService(NotificationManager::class.java).cancel(NOTE)
        match()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (live == this) {
            live = null
            CursorStyle.prefs(this).unregisterOnSharedPreferenceChangeListener(this)
            unregisterReceiver(lock)
            clear()
            if (CursorStyle.load(this).on && !listed(this)) tell()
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
        style = CursorStyle.load(this)
        val awake = getSystemService(android.os.PowerManager::class.java).isInteractive
        if (!style.on || !awake) return
        // Android may still call it locked for a moment after the unlocking, so it looks again while the screen is on
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) { clock.postDelayed(::match, AGAIN); return }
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
    }

    /** Says that Android has taken the permission away, as the handle would just be gone. */
    private fun tell() {
        val m = getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(CHANNEL, "One-handed cursor", NotificationManager.IMPORTANCE_LOW).apply { description = "Tells you when Android has turned the cursor off. It makes no sound." })
        m.notify(
            NOTE,
            Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_cursor).setContentTitle("The one-handed cursor is off")
                .setContentText("It was turned off in Android's settings. Tap to turn it on again.").setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, CursorActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build(),
        )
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

    private fun color() = CursorPen.color(this, style.circleColor)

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
        (deed ?: hand.push())?.let(::carryOut)
    }

    private fun onPad(e: MotionEvent) {
        val hand = hand ?: return
        val deed = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { hand.circleDown(e.rawX, e.rawY, e.eventTime); null }
            MotionEvent.ACTION_MOVE -> { hand.circleMove(e.rawX, e.rawY, e.eventTime); null }
            MotionEvent.ACTION_UP -> hand.circleUp(e.eventTime)
            MotionEvent.ACTION_CANCEL -> { hand.hide(); null }
            // A touch elsewhere is for the app that it lands on, and the cursor makes way
            MotionEvent.ACTION_OUTSIDE -> if (busy > 0 || SystemClock.uptimeMillis() < quietUntil) return else { hand.hide(); opened = 0; null }
            else -> return
        }
        show()
        (deed ?: hand.push())?.let(::carryOut)
    }

    private fun buzz() { if (style.buzz) (handles.firstOrNull() ?: float ?: picture)?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }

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
        val view = picture ?: CursorView(this, style).also {
            picture = it
            windows.addView(it, params(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { flags = flags or LayoutParams.FLAG_NOT_TOUCHABLE })
        }
        view.set(hand)
        // The window stays while the thumb is on it, and follows when it lifts
        if (pad == null) {
            pad = PadView(this, ::onPad).also { windows.addView(it, params(size(), size()).apply { flags = flags or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH; toCircle(hand) }) }
        } else if (!hand.touched) (pad!!.layoutParams as LayoutParams).let { p ->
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
        if (deed is Deed.Tap || deed is Deed.Hold || deed == Deed.Back) opened = 0
        when (deed) {
            Deed.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
            Deed.Top -> {
                val now = SystemClock.uptimeMillis()
                buzz()
                performGlobalAction(if (opened > 0 && now - opened < OPEN) GLOBAL_ACTION_QUICK_SETTINGS else GLOBAL_ACTION_NOTIFICATIONS)
                opened = now
            }
            is Deed.Push -> act(deed.pad)
            is Deed.Tap -> { picture?.press(); touch(listOf(deed.at)) { play(stroke(listOf(deed.at), TAP)) } }
            is Deed.Through -> touch(listOf(deed.at)) { play(stroke(listOf(deed.at), TAP)) }
            is Deed.Hold -> { picture?.press(); touch(listOf(deed.at)) { play(stroke(listOf(deed.at), long())) } }
            is Deed.Drag -> {
                // Quick, as a touch of the person would end it
                val before = if (deed.pick) long() else 0
                val go = if (deed.pick) deed.ms.coerceIn(300, 1000) else deed.ms.coerceIn(120, 500)
                val after = if (deed.pick) 150L else 0
                touch(deed.path) {
                    picture?.follow(deed.path, before, go, after)
                    play(StrokeDescription(way(deed.path, before, go, after), 0, before + go + after)) {
                        picture?.follow(emptyList(), 0, 0, 0)
                        Toast.makeText(this, "A touch stopped the drag. Keep your thumb off until it is done.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun act(pad: PushPad) {
        if (pad.act == PadAct.SCREENSHOT) return shoot()
        buzz()
        val sound = getSystemService(AudioManager::class.java)
        fun key(code: Int) = listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { sound.dispatchMediaKeyEvent(KeyEvent(it, code)) }
        when (pad.act) {
            PadAct.SCREENSHOT -> {}
            PadAct.NOTIFICATIONS -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            PadAct.QUICK -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            PadAct.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            PadAct.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            PadAct.RECENT -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            PadAct.SPLIT -> performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            PadAct.ALL_APPS -> performGlobalAction(GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS)
            PadAct.LOCK -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            PadAct.POWER -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            PadAct.LIGHT -> light()
            PadAct.PLAY -> key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            PadAct.NEXT -> key(KeyEvent.KEYCODE_MEDIA_NEXT)
            PadAct.VOLUME -> sound.adjustSuggestedStreamVolume(AudioManager.ADJUST_SAME, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI)
            PadAct.APP -> {
                val open = pad.app?.let(packageManager::getLaunchIntentForPackage)
                if (open != null) startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else say("This pad has no app to open. Choose one in Pixel Widgets.")
            }
        }
    }

    /** Turns the flashlight on or off. Android tells how it stands right after it is asked. */
    private fun light() {
        val cameras = getSystemService(CameraManager::class.java)
        try {
            val lamp = cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return say("This phone has no flashlight")
            cameras.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, on: Boolean) {
                    if (id != lamp) return
                    cameras.unregisterTorchCallback(this)
                    try { cameras.setTorchMode(id, !on) } catch (e: CameraAccessException) { say("The flashlight is in use") }
                }

                override fun onTorchModeUnavailable(id: String) {
                    if (id != lamp) return
                    cameras.unregisterTorchCallback(this)
                    say("The camera is using the flashlight")
                }
            }, clock)
        } catch (e: CameraAccessException) {
            say("The flashlight is in use")
        }
    }

    private fun say(what: String) = Toast.makeText(this, what, Toast.LENGTH_LONG).show()

    /** Takes a picture of the screen with nothing of the cursor on it. */
    private fun shoot() {
        buzz()
        hand?.hide()
        show()
        val mine = handles + listOfNotNull(float)
        mine.forEach { it.visibility = View.GONE }
        clock.postDelayed({ performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }, 200)
        clock.postDelayed({ mine.forEach { it.visibility = View.VISIBLE } }, 1500)
    }

    private fun long() = ViewConfiguration.getLongPressTimeout() + 100L

    /** A lone spot needs a line to itself. */
    private fun line(spots: List<Spot>) = Path().apply {
        moveTo(spots[0].x, spots[0].y)
        if (spots.size == 1) lineTo(spots[0].x, spots[0].y) else spots.drop(1).forEach { lineTo(it.x, it.y) }
    }

    private fun stroke(spots: List<Spot>, ms: Long) = StrokeDescription(line(spots), 0, ms)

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

    /** A touch of the person ends it early, which calls [stopped]. */
    private fun play(stroke: StrokeDescription, stopped: () -> Unit = {}) {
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
        val sent = dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) = over()
            override fun onCancelled(g: GestureDescription?) { if (hand === whose) stopped(); over() }
        }, clock)
        if (!sent) over()
    }

    companion object {
        /** In dp. */
        const val FLOAT = 48
        private const val TAP = 40L
        /** For so long, the panel at the top is taken to be still open. */
        private const val OPEN = 15_000L

        /**
         * The way of a drag, with a stay of [before] at its start and of [after] at its end. Android goes along a path at one
         * speed, so a stay is a tremble of one pixel that is as long as it needs to be.
         */
        fun way(spots: List<Spot>, before: Long, go: Long, after: Long) = Path().apply {
            val speed = spots.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }.sum() / go
            fun stay(at: Spot, ms: Long) {
                val x = if (at.x >= 1) at.x - 1 else at.x + 1
                repeat((speed * ms / 2).roundToInt()) { lineTo(x, at.y); lineTo(at.x, at.y) }
            }
            moveTo(spots[0].x, spots[0].y)
            stay(spots[0], before)
            spots.drop(1).forEach { lineTo(it.x, it.y) }
            stay(spots.last(), after)
        }

        private const val AGAIN = 500L
        private const val RAN = "ran"
        private const val CHANNEL = "cursor-off"
        private const val NOTE = 71

        private var live: CursorService? = null

        /** Whether Android's settings have it on, even if it doesn't run. */
        private fun listed(ctx: Context) = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it) == ComponentName(ctx, CursorService::class.java) }

        /** Whether it once ran here, so that a missing permission was taken away and is not still to come. */
        fun ran(ctx: Context) = CursorStyle.prefs(ctx).getBoolean(RAN, false)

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
        fun giveUp() {
            live?.let { CursorStyle.prefs(it).edit().remove(RAN).apply(); it.disableSelf() }
        }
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
    private val arrow = CursorPen.arrow(.62f * dp)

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
class CursorView(ctx: Context, private val style: CursorStyle) : View(ctx) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val pen = CursorPen(dp)
    private val color = CursorPen.color(ctx, style.color)
    private val round = CursorPen.color(ctx, style.circleColor)
    private val warm = CursorPen.held(round)
    private var cursor = Spot(0f, 0f)
    private var circle = Spot(0f, 0f)
    private var held = false
    private var trail = emptyList<Spot>()
    private var pad: PushPad? = null
    private var full = 0f
    private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 15 * dp; typeface = Typeface.create(Typeface.DEFAULT, 500, false) }
    private var pressed = false
    private var picks = false
    /** A drag that is under way, and when it began. */
    private var run = emptyList<Spot>()
    private var since = 0L
    private var stay = 0L
    private var go = 0L
    private var end = 0L

    /** Goes along with a drag while Android carries it out. */
    fun follow(path: List<Spot>, before: Long, ms: Long, after: Long) {
        run = path
        since = SystemClock.uptimeMillis()
        stay = before
        go = ms
        end = before + ms + after
        invalidate()
    }

    /** Where the drag is now, and null once it is done. */
    private fun now(): Spot? {
        val t = SystemClock.uptimeMillis() - since
        if (run.size < 2 || t > end) { run = emptyList(); return null }
        val steps = run.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }
        var left = ((t - stay).toFloat() / go).coerceIn(0f, 1f) * steps.sum()
        steps.forEachIndexed { i, l ->
            if (left <= l) return if (l == 0f) run[i] else Spot(run[i].x + (run[i + 1].x - run[i].x) * left / l, run[i].y + (run[i + 1].y - run[i].y) * left / l)
            left -= l
        }
        return run.last()
    }

    fun set(hand: CursorHand) {
        cursor = hand.cursor
        circle = hand.circle
        held = hand.held
        picks = hand.picks
        trail = hand.path.toList()
        pad = hand.pad
        full = hand.full
        invalidate()
    }

    /** Makes the cursor small for a moment, as a sign of the tap. */
    fun press() {
        pressed = true
        invalidate()
        postDelayed({ pressed = false; invalidate() }, 130)
    }

    override fun onDraw(c: Canvas) {
        val moving = now()
        if (moving != null) postInvalidateOnAnimation()
        pen.circle(c, circle.x, circle.y, (style.circle / 2f - 3) * dp, style.look, if (held) warm else round, style.clear)
        // Once it would pick up, a full spot in the middle says so
        if (held && picks) {
            paint.style = Paint.Style.FILL
            paint.color = warm
            c.drawCircle(circle.x, circle.y, 12 * dp, paint)
        }
        val line = if (moving != null) run else trail
        if (line.size > 1) {
            paint.style = Paint.Style.STROKE
            paint.color = warm
            paint.strokeWidth = 5 * dp
            line.zipWithNext { a, b -> c.drawLine(a.x, a.y, b.x, b.y, paint) }
        }
        val at = moving ?: cursor
        // Those it is pushed into, or is close to, say what they do
        style.pads.forEach { p -> strip(c, p, if (p == pad) full else 0f) }
        (pad ?: style.pads.firstOrNull { p -> gap(p, at) < 70 * dp && !held })?.let { tell(c, it, at, if (it == pad) full else 0f) }
        pen.cursor(c, at.x, at.y, style.shape, color, style.size / 100f * if (pressed) .7f else 1f)
    }

    /** How far the cursor is from a pad. */
    private fun gap(p: PushPad, s: Spot): Float {
        val span = p.span(width.toFloat(), height.toFloat(), dp)
        val along = if (p.edge.tall) s.y else s.x
        val across = when (p.edge) { PadEdge.LEFT -> s.x; PadEdge.RIGHT -> width - s.x; PadEdge.TOP -> s.y; PadEdge.BOTTOM -> height - s.y }
        return hypot(across, along - along.coerceIn(span.start, span.endInclusive))
    }

    /** A pad gets thicker as it fills. */
    private fun strip(c: Canvas, p: PushPad, full: Float) {
        val span = p.span(width.toFloat(), height.toFloat(), dp)
        val thick = (5 + 15 * full) * dp
        val gap = 2 * dp
        val r = when (p.edge) {
            PadEdge.LEFT -> RectF(gap, span.start, gap + thick, span.endInclusive)
            PadEdge.RIGHT -> RectF(width - gap - thick, span.start, width - gap, span.endInclusive)
            PadEdge.TOP -> RectF(span.start, gap, span.endInclusive, gap + thick)
            PadEdge.BOTTOM -> RectF(span.start, height - gap - thick, span.endInclusive, height - gap)
        }
        paint.style = Paint.Style.FILL
        paint.color = 0x66000000
        c.drawRoundRect(r.left - dp, r.top - dp, r.right + dp, r.bottom + dp, thick / 2 + dp, thick / 2 + dp, paint)
        paint.color = if (full > 0) warm else round
        paint.alpha = if (full > 0) 255 else 190
        c.drawRoundRect(r, thick / 2, thick / 2, paint)
        paint.alpha = 255
    }

    /** What the pad does, beside the cursor, over a line that grows with the push. */
    private fun tell(c: Canvas, p: PushPad, at: Spot, full: Float) {
        val what = names.getOrPut(p) { if (p.act == PadAct.APP) p.app?.let { Tap.label(context, it) } ?: p.act.label else p.act.label }
        val long = word.measureText(what) + 28 * dp
        val high = 38 * dp
        val side = 28 * dp
        val x = when (p.edge) { PadEdge.LEFT -> side; PadEdge.RIGHT -> width - side - long; else -> at.x - long / 2 }.coerceIn(8 * dp, maxOf(8 * dp, width - long - 8 * dp))
        val y = if (p.edge == PadEdge.TOP) at.y.coerceAtLeast(30 * dp) + 44 * dp else at.y - 24 * dp - high
        val top = y.coerceIn(30 * dp, height - high - 30 * dp)
        paint.style = Paint.Style.FILL
        paint.color = 0xE6111318.toInt()
        c.drawRoundRect(x, top, x + long, top + high, high / 2, high / 2, paint)
        c.drawText(what, x + 14 * dp, top + 23 * dp, word)
        paint.color = 0x55FFFFFF
        val line = long - 28 * dp
        c.drawRoundRect(x + 14 * dp, top + 29 * dp, x + 14 * dp + line, top + 32 * dp, 2 * dp, 2 * dp, paint)
        paint.color = warm
        if (full > 0) c.drawRoundRect(x + 14 * dp, top + 29 * dp, x + 14 * dp + line * full, top + 32 * dp, 2 * dp, 2 * dp, paint)
    }
    private val names = mutableMapOf<PushPad, String>()
}
