package com.baldeep.pixelwidgets

import android.accessibilityservice.AccessibilityService
import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.time.Duration

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h923dp-night-420dpi")
class CursorTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun host() = shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java)).let { }

    // --- The hand, on a screen of 400 by 900 with one pixel to a dp

    private fun hand(s: CursorStyle = CursorStyle()) = CursorHand(s, 400f, 900f, 1f, 30f)

    /** Swipes in slowly and lifts, which leaves a circle at 320, 500 and a cursor at 250, 350. */
    private fun called(s: CursorStyle = CursorStyle()) = hand(s).apply {
        handleDown(395f, 500f, 0)
        handleMove(320f, 500f, 250)
        assertNull(handleUp(320f, 500f, 300))
        assertTrue(shown)
        assertEquals(Spot(320f, 500f), circle)
        assertEquals(Spot(250f, 350f), cursor)
    }

    @Test
    fun aQuickFlickIsBackAndASlowSwipeCallsTheCursor() {
        val h = hand()
        h.handleDown(395f, 500f, 0)
        h.handleMove(320f, 505f, 60)
        assertFalse(h.shown)
        assertEquals(Deed.Back, h.handleUp(300f, 505f, 90))
        assertFalse(h.shown)
        assertNull(h.wake)
        called()
    }

    @Test
    fun aThumbThatWaitsAfterItsSwipeCallsItToo() {
        val h = hand()
        h.handleDown(395f, 500f, 0)
        h.handleMove(340f, 500f, 60)
        assertFalse(h.time(100))
        assertTrue(h.time(CursorHand.CALL))
        assertTrue(h.shown)
        // The same swipe goes on to steer
        h.handleMove(330f, 500f, 260)
        assertEquals(Spot(270f - 26f, 350f), h.cursor)
    }

    @Test
    fun withoutTheFlickItComesAtOnce() {
        val h = hand(CursorStyle(flick = false))
        h.handleDown(395f, 500f, 0)
        h.handleMove(360f, 500f, 30)
        assertTrue(h.shown)
        assertNull(h.handleUp(360f, 500f, 40))
    }

    @Test
    fun theHandleLetsATapThroughAndIgnoresTheWrongWay() {
        val h = hand()
        h.handleDown(395f, 500f, 0)
        assertEquals(Deed.Through(Spot(395f, 500f)), h.handleUp(396f, 502f, 50))
        h.handleDown(395f, 500f, 0)
        assertNull(h.handleUp(395f, 560f, 90))
        val left = hand(CursorStyle(edge = CursorEdge.LEFT))
        left.handleDown(5f, 500f, 0)
        assertEquals(Deed.Back, left.handleUp(80f, 500f, 90))
    }

    @Test
    fun theCursorGoesFartherAndReachesEveryCorner() {
        val h = called(CursorStyle(pace = 30))
        h.circleDown(320f, 500f, 1000)
        h.circleMove(310f, 500f)
        assertEquals("what it takes to tell a slide moves nothing", Spot(250f, 350f), h.cursor)
        h.circleMove(300f, 490f)
        assertEquals(Spot(220f, 320f), h.cursor)
        h.circleMove(200f, 300f)
        assertEquals(Spot(0f, 0f), h.cursor)
        h.circleMove(399f, 700f)
        assertEquals(Spot(399f, 899f), h.cursor)
        assertNull("a slide taps nothing", h.circleUp(1200))
        assertTrue(h.shown)
    }

    @Test
    fun aTapIsWhereTheCursorPointsAndAtTheTopItOpensNotifications() {
        val h = called()
        h.circleDown(330f, 510f, 1000)
        h.circleMove(333f, 512f)
        assertEquals(Deed.Tap(Spot(250f, 350f)), h.circleUp(1100))
        h.circleDown(320f, 500f, 2000)
        h.circleMove(320f, 480f)
        h.circleMove(320f, 300f)
        h.circleUp(2200)
        h.circleDown(320f, 320f, 2300)
        assertEquals(Deed.Top, h.circleUp(2350))
    }

    @Test
    fun aHoldIsALongPressOrADrag() {
        val h = called()
        h.circleDown(320f, 500f, 1000)
        assertTrue(h.time(1000 + CursorHand.HOLD))
        assertTrue(h.held)
        assertEquals(Deed.Hold(Spot(250f, 350f)), h.circleUp(1600))

        h.circleDown(320f, 500f, 2000)
        h.time(2400)
        h.circleMove(311f, 500f, 2500)
        h.circleMove(301f, 500f, 2600)
        h.circleMove(301f, 510f, 2700)
        assertEquals(Deed.Drag(listOf(Spot(250f, 350f), Spot(224f, 350f), Spot(224f, 376f)), 500, false), h.circleUp(3000))
        assertTrue("the path is gone", h.path.isEmpty())
    }

    @Test
    fun itGoesAwayByItselfButNotUnderTheThumb() {
        val h = called()
        assertEquals(4300L, h.wake)
        h.circleDown(320f, 500f, 4000)
        h.circleMove(300f, 500f)
        assertNull(h.wake)
        h.circleUp(20_000)
        assertFalse(h.time(23_000))
        assertTrue(h.time(24_000))
        assertFalse(h.shown)
    }

    /** Lets go after a hold of a second, having slid 20 to the left if [slide]. */
    private fun CursorHand.holds(slide: Boolean): Deed? {
        circleDown(320f, 500f, 1000)
        time(1450)
        if (slide) { circleMove(311f, 500f); circleMove(300f, 500f) }
        return circleUp(2000)
    }

    @Test
    fun eachFeatureCanBeTurnedOff() {
        val at = Spot(250f, 350f)
        assertEquals(Deed.Tap(at), called(CursorStyle(press = false)).holds(false))
        assertTrue(called(CursorStyle(press = false)).holds(true) is Deed.Drag)
        assertEquals(Deed.Hold(at), called(CursorStyle(move = false)).holds(false))
        val h = called(CursorStyle(move = false))
        assertNull(h.holds(true))
        assertTrue("it steers instead", h.cursor.x < 250f)
        val none = called(CursorStyle(press = false, move = false))
        none.circleDown(320f, 500f, 1000)
        assertFalse(none.time(1500))
        assertFalse(none.held)
        assertEquals(Deed.Tap(at), none.circleUp(2000))

        val top = hand(CursorStyle(shade = false)).apply { summon(0, Spot(320f, 100f)) }
        top.circleDown(320f, 100f, 100)
        assertEquals(Deed.Tap(Spot(250f, 0f)), top.circleUp(150))
        assertNull("it stays", called(CursorStyle(leaves = false)).wake)
    }

    @Test
    fun aPathMeetsTheCircleAlsoBetweenItsPoints() {
        val c = Spot(100f, 100f)
        assertTrue(meets(listOf(Spot(120f, 90f)), c, 52f))
        assertFalse(meets(listOf(Spot(160f, 90f)), c, 52f))
        assertTrue(meets(listOf(Spot(0f, 100f), Spot(400f, 100f)), c, 52f))
        assertFalse(meets(listOf(Spot(0f, 200f), Spot(400f, 200f)), c, 52f))
    }

    @Test
    fun withoutASwipeItComesWhereTheThumbIs() {
        val h = hand()
        h.summon(1000)
        assertEquals(Spot(320f, 558f), h.circle)
        assertEquals(5000L, h.wake)
        h.summon(1000, Spot(50f, 600f))
        assertEquals("on the left it points inward, too", Spot(120f, 450f), h.cursor)
    }

    // --- The service, with Android's windows

    private fun service(s: CursorStyle = CursorStyle(on = true)): ServiceController<CursorService> {
        CursorStyle.save(ctx, s)
        return Robolectric.buildService(CursorService::class.java).create().also {
            AccessibilityService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(it.get())
        }
    }

    private fun windows(s: CursorService) = Shadow.extract<ShadowWindowManagerImpl>(s.getSystemService(WindowManager::class.java)).views
    private inline fun <reified T : View> one(s: CursorService) = windows(s).filterIsInstance<T>().singleOrNull()
    private val dp get() = ctx.resources.displayMetrics.density

    private fun View.send(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(now, now, action, x * dp, y * dp, 0)
        dispatchTouchEvent(e)
        e.recycle()
    }
    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun call(s: CursorService) = one<HandleView>(s)!!.apply {
        send(MotionEvent.ACTION_DOWN, 405f, 480f)
        send(MotionEvent.ACTION_MOVE, 340f, 480f)
        later(250)
        send(MotionEvent.ACTION_UP, 340f, 480f)
    }

    @Test
    fun theHandleShowsOnlyWhileItIsOn() {
        val c = service(CursorStyle())
        assertEquals(0, windows(c.get()).size)
        CursorStyle.save(ctx, CursorStyle(on = true))
        later(10)
        val p = one<HandleView>(c.get())!!.layoutParams as LayoutParams
        assertEquals(LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, p.type)
        assertTrue(p.flags and LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertEquals(411f, (p.x + p.width) / dp, 1f)
        CursorStyle.save(ctx, CursorStyle(on = true, edge = CursorEdge.LEFT))
        later(10)
        assertEquals(0, (one<HandleView>(c.get())!!.layoutParams as LayoutParams).x)
        CursorStyle.save(ctx, CursorStyle())
        later(10)
        assertEquals(0, windows(c.get()).size)
        c.get().onUnbind(null)
        assertFalse(CursorService.allowed(ctx))
    }

    @Test
    fun theHandleComesBackAfterEveryUnlocking() {
        val lock = shadowOf(ctx.getSystemService(android.app.KeyguardManager::class.java))
        val s = service().get()
        // The system's screen app tells of the unlocking, and Android lets only an exported receiver hear that
        val ear = shadowOf(ctx).registeredReceivers.single { it.intentFilter.hasAction(android.content.Intent.ACTION_USER_PRESENT) }
        assertTrue(ear.flags and android.content.Context.RECEIVER_EXPORTED != 0)
        lock.setKeyguardLocked(true)
        ctx.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_SCREEN_ON))
        later(10)
        assertNull(one<HandleView>(s))
        // Nothing tells of the unlocking, or too early
        lock.setKeyguardLocked(false)
        later(600)
        assertTrue(one<HandleView>(s) != null)
        s.onUnbind(null)
    }

    @Test
    fun itSaysSoWhenAndroidTurnsItOff() {
        val notes = shadowOf(ctx.getSystemService(android.app.NotificationManager::class.java))
        val on = ComponentName(ctx, CursorService::class.java).flattenToShortString()
        fun listed(v: String) = android.provider.Settings.Secure.putString(ctx.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, v)
        assertFalse(CursorService.ran(ctx))
        listed("a.b/.C:$on")
        service().get().onUnbind(null)
        assertEquals(0, notes.size())
        listed("a.b/.C")
        service().get().onUnbind(null)
        assertEquals(1, notes.size())
        assertTrue(CursorService.ran(ctx))
        // Back on, there is nothing to say
        val s = service().get()
        assertEquals(0, notes.size())
        // Turned off in the app, it is no surprise
        CursorStyle.save(ctx, CursorStyle())
        s.onUnbind(null)
        assertEquals(0, notes.size())
    }

    @Test
    fun aTapReachesTheScreenAndTheCursorStays() {
        val s = service().get()
        call(s)
        assertTrue("only shows things", (one<CursorView>(s)!!.layoutParams as LayoutParams).flags and LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        val pad = one<PadView>(s)!!
        val p = pad.layoutParams as LayoutParams
        assertEquals(340f, (p.x + p.width / 2f) / dp, 1f)
        pad.send(MotionEvent.ACTION_DOWN, 340f, 480f)
        pad.send(MotionEvent.ACTION_UP, 340f, 480f)
        // Android tells the circle's window of our own tap, too
        pad.send(MotionEvent.ACTION_OUTSIDE, 0f, 0f)
        val sent = shadowOf(s).gesturesDispatched
        assertEquals(1, sent.size)
        assertEquals(40L, sent[0].description().getStroke(0).duration)
        sent[0].callback().onCompleted(sent[0].description())
        assertTrue(one<PadView>(s) != null)
        later(200)
        pad.send(MotionEvent.ACTION_OUTSIDE, 0f, 0f)
        later(10)
        assertNull(one<PadView>(s))
        assertNull(one<CursorView>(s))
        s.onUnbind(null)
    }

    /** Where Android would touch, by its own reckoning, as time and place. */
    private fun steps(g: android.accessibilityservice.GestureDescription): List<Pair<Long, Spot>> {
        val made = Class.forName("android.accessibilityservice.GestureDescription\$MotionEventGenerator")
            .getMethod("getGestureStepsFromGestureDescription", g.javaClass, Int::class.java).invoke(null, g, 8) as List<*>
        return made.map { s ->
            val p = (s!!.javaClass.getField("touchPoints").get(s) as Array<*>)[0]!!
            s.javaClass.getField("timeSinceGestureStart").getLong(s) to Spot(p.javaClass.getField("mX").getFloat(p), p.javaClass.getField("mY").getFloat(p))
        }
    }

    private fun drags(s: CursorService, hold: Long): android.accessibilityservice.GestureDescription {
        call(s)
        val pad = one<PadView>(s)!!
        pad.send(MotionEvent.ACTION_DOWN, 340f, 480f)
        // A thumb is never quite still
        pad.send(MotionEvent.ACTION_MOVE, 345f, 488f)
        later(hold)
        listOf(325f, 310f, 290f).forEach { later(20); pad.send(MotionEvent.ACTION_MOVE, it, 488f) }
        assertEquals("nothing while the thumb is down", 0, shadowOf(s).gesturesDispatched.size)
        pad.send(MotionEvent.ACTION_UP, 290f, 488f)
        return shadowOf(s).gesturesDispatched.single().description()
    }

    @Test
    fun afterALongHoldASlidePicksUpAndDrops() {
        val s = service().get()
        val all = steps(drags(s, 950))
        val (from, to) = all.first().second to all.last().second
        assertTrue("goes somewhere", from.x - to.x > 60 * dp)
        val press = android.view.ViewConfiguration.getLongPressTimeout()
        all.filter { it.first <= press + 80 }.forEach { assertEquals("stays until it is picked up, at ${it.first}", from.x, it.second.x, 2f) }
        all.filter { it.first >= all.last().first - 130 }.forEach { assertEquals("stays to be dropped", to.x, it.second.x, 2f) }
        s.onUnbind(null)
    }

    @Test
    fun afterAShortHoldASlideScrolls() {
        val s = service().get()
        val all = steps(drags(s, 450))
        assertTrue("at once", all.first { it.first >= 40 }.second.x < all.first().second.x - 10 * dp)
        assertTrue(all.last().first <= 500)
        s.onUnbind(null)
    }

    @Test
    fun theOtherChoicesNeedNoSecondBuzz() {
        val drag = called(CursorStyle(slide = CursorSlide.DRAG)).holds(true) as Deed.Drag
        assertTrue(drag.pick)
        val swipe = called(CursorStyle(slide = CursorSlide.SWIPE))
        swipe.circleDown(320f, 500f, 1000)
        assertTrue(swipe.time(1400))
        assertFalse(swipe.time(5000))
        assertFalse(swipe.picks)
    }

    @Test
    fun aPushAgainstTheTopIsNotJustAVisit() {
        val h = called()
        h.circleDown(320f, 500f, 1000)
        h.circleMove(320f, 480f, 1010)
        h.circleMove(320f, 345f, 1020)
        assertEquals(0f, h.cursor.y)
        assertNull("it only got there", h.push())
        h.circleMove(320f, 335f, 1030)
        assertEquals(Deed.Top, h.push())
        h.circleMove(320f, 300f, 1040)
        assertNull("once", h.push())
        h.circleMove(320f, 330f, 1050)
        h.circleMove(320f, 290f, 1060)
        assertEquals("and again after it left", Deed.Top, h.push())
        val off = called(CursorStyle(shade = false))
        off.circleDown(320f, 500f, 1000)
        off.circleMove(320f, 480f, 1010)
        off.circleMove(320f, 200f, 1020)
        assertNull(off.push())
    }

    /** The cursor of [called] with the thumb on the circle, so that a move of 10 takes it by 26. */
    private fun steering(s: CursorStyle) = called(s).apply { circleDown(320f, 500f, 1000); circleMove(320f, 520f, 1010) }

    @Test
    fun aPadDoesItsDeedOnceItIsFull() {
        val h = steering(CursorStyle(pads = listOf(PushPad(place = 50))))
        h.circleMove(320f, 550f, 1020) // to 250, 428
        h.circleMove(220f, 550f, 1030) // to the edge, and 10 beyond
        assertEquals(0f, h.cursor.x)
        assertTrue(h.pad != null && h.full in .05f..0.2f)
        assertNull(h.push())
        // A small step back is no farewell
        h.circleMove(222f, 550f, 1040)
        assertTrue(h.full > 0)
        h.circleMove(200f, 550f, 1050)
        assertNull(h.push())
        h.circleMove(180f, 550f, 1060)
        assertEquals(Deed.Push(PushPad(place = 50)), h.push())
        // Only once, until the cursor has been away
        h.circleMove(100f, 550f, 1070)
        assertNull(h.push())
        h.circleMove(130f, 550f, 1080)
        h.circleMove(60f, 550f, 1090)
        assertEquals(Deed.Push(PushPad(place = 50)), h.push())
    }

    @Test
    fun aPadLeavesARestOfTheEdgeAlone() {
        // The cursor is at 350 of 900, and the pad from 595 to 755
        val h = steering(CursorStyle(pads = listOf(PushPad(place = 75))))
        h.circleMove(100f, 520f, 1030)
        assertEquals(0f, h.cursor.x)
        assertNull(h.pad)
        assertNull(h.push())
        // Leaving it empties it
        h.circleMove(100f, 620f, 1040)
        h.circleMove(90f, 620f, 1050)
        assertTrue(h.full > 0)
        h.circleMove(100f, 620f, 1060)
        assertEquals(0f, h.full)
    }

    @Test
    fun aPadAtTheTopTakesThePlaceOfTheNotifications() {
        val top = PushPad(PadEdge.TOP, 60, 100, PadAct.HOME)
        val h = steering(CursorStyle(pads = listOf(top)))
        h.circleMove(320f, 340f, 1030)
        assertEquals(Deed.Push(top), h.push())
        val other = steering(CursorStyle(pads = listOf(top.copy(place = 10))))
        other.circleMove(320f, 340f, 1030)
        assertEquals(Deed.Top, other.push())
    }

    @Test
    fun aPadNextToTheThumbNeedsLessOfAPush() {
        val h = steering(CursorStyle(shove = 240, pads = listOf(PushPad(PadEdge.RIGHT, 40, 320))))
        h.circleMove(378f, 520f, 1030)
        assertTrue(h.full > 0)
        h.circleMove(399f, 520f, 1040)
        assertTrue(h.push() is Deed.Push)
    }

    @Test
    fun padsFindTheirPlace() {
        assertEquals(PadEdge.LEFT to 50, PushPad.near(3f, 100f, 100f, 200f))
        assertEquals(PadEdge.BOTTOM to 40, PushPad.near(40f, 210f, 100f, 200f))
        assertEquals(0f..160f, PushPad(place = 0).span(400f, 900f, 1f))
        var all = emptyList<PushPad>()
        repeat(PushPad.MOST) { all = all + PushPad.next(all, 411f, 923f) }
        assertEquals(PushPad(), all[0])
        assertEquals(PushPad.MOST, all.map { it.act }.toSet().size)
        all.forEachIndexed { i, a -> all.drop(i + 1).forEach { assertFalse(PushPad.meet(a, it, 411f, 923f)) } }
    }

    @Test
    fun eachPadDoesWhatWasChosen() {
        fun done(act: PadAct, app: String? = null): CursorService {
            val s = service(CursorStyle(on = true, pads = listOf(PushPad(place = 40, length = 320, act = act, app = app)))).get()
            call(s)
            val pad = one<PadView>(s)!!
            pad.send(MotionEvent.ACTION_DOWN, 340f, 480f)
            pad.send(MotionEvent.ACTION_MOVE, 320f, 480f)
            pad.send(MotionEvent.ACTION_MOVE, 160f, 480f)
            later(10)
            return s
        }
        mapOf(
            PadAct.HOME to AccessibilityService.GLOBAL_ACTION_HOME, PadAct.LOCK to AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, PadAct.QUICK to AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS,
            PadAct.RECENT to AccessibilityService.GLOBAL_ACTION_RECENTS, PadAct.POWER to AccessibilityService.GLOBAL_ACTION_POWER_DIALOG,
        ).forEach { (act, code) -> done(act).let { assertEquals(listOf(code), shadowOf(it).globalActionsPerformed); it.onUnbind(null) } }
        // None of the others may fail, whatever the phone has
        PadAct.entries.forEach { done(it).onUnbind(null) }
        done(PadAct.APP, ctx.packageName).onUnbind(null)
        done(PadAct.APP, "not.there").onUnbind(null)
    }

    @Test
    fun theTopOpensNotificationsThenQuickSettings() {
        val s = service().get()
        call(s)
        val pad = one<PadView>(s)!!
        pad.send(MotionEvent.ACTION_DOWN, 340f, 480f)
        pad.send(MotionEvent.ACTION_MOVE, 340f, 460f)
        pad.send(MotionEvent.ACTION_MOVE, 340f, 300f)
        pad.send(MotionEvent.ACTION_MOVE, 340f, 330f)
        pad.send(MotionEvent.ACTION_MOVE, 340f, 280f)
        assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS), shadowOf(s).globalActionsPerformed)
        s.onUnbind(null)
    }

    @Test
    fun aScreenshotShowsNothingOfTheCursor() {
        val s = service(CursorStyle(on = true, float = true, pads = listOf(PushPad(place = 40, length = 320)))).get()
        call(s)
        val pad = one<PadView>(s)!!
        pad.send(MotionEvent.ACTION_DOWN, 340f, 480f)
        pad.send(MotionEvent.ACTION_MOVE, 320f, 480f)
        pad.send(MotionEvent.ACTION_MOVE, 160f, 480f)
        assertNull(one<CursorView>(s))
        assertTrue(windows(s).none { it.visibility == View.VISIBLE })
        assertEquals(0, shadowOf(s).globalActionsPerformed.size)
        later(250)
        assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT), shadowOf(s).globalActionsPerformed)
        later(1500)
        assertTrue(windows(s).all { it.visibility == View.VISIBLE })
        s.onUnbind(null)
    }

    /** With the cursor over the circle, the tap must fall through it. */
    @Test
    fun aTapUnderTheCircleGoesThroughIt() {
        val s = service().get()
        call(s)
        val pad = one<PadView>(s)!!
        pad.send(MotionEvent.ACTION_DOWN, 340f, 480f)
        pad.send(MotionEvent.ACTION_MOVE, 340f, 490f)
        pad.send(MotionEvent.ACTION_MOVE, 366f, 570f)
        pad.send(MotionEvent.ACTION_UP, 366f, 570f)
        pad.send(MotionEvent.ACTION_DOWN, 366f, 570f)
        pad.send(MotionEvent.ACTION_UP, 366f, 570f)
        fun through() = (pad.layoutParams as LayoutParams).flags and LayoutParams.FLAG_NOT_TOUCHABLE != 0
        assertTrue(through())
        assertEquals(0, shadowOf(s).gesturesDispatched.size)
        later(100)
        val g = shadowOf(s).gesturesDispatched.single()
        g.callback().onCompleted(g.description())
        assertFalse(through())
        s.onUnbind(null)
    }

    @Test
    fun aFlickGoesBack() {
        val s = service().get()
        one<HandleView>(s)!!.apply {
            send(MotionEvent.ACTION_DOWN, 405f, 480f)
            send(MotionEvent.ACTION_UP, 340f, 480f)
        }
        assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), shadowOf(s).globalActionsPerformed)
        s.onUnbind(null)
    }

    @Test
    fun bothEdgesAndTheSizesThatWereChosen() {
        val s = service(CursorStyle(on = true, edge = CursorEdge.BOTH, tall = 90, wide = 32)).get()
        val all = windows(s).filterIsInstance<HandleView>().map { it.layoutParams as LayoutParams }
        assertEquals(2, all.size)
        all.forEach { assertEquals(90f, it.height / dp, 1f); assertEquals(32f, it.width / dp, 1f) }
        CursorStyle.save(ctx, CursorStyle(on = true, edge = CursorEdge.NONE, circle = 150))
        later(10)
        assertNull(one<HandleView>(s))
        assertTrue(CursorService.call())
        assertEquals(150f, one<PadView>(s)!!.layoutParams.width / dp, 1f)
        s.onUnbind(null)
    }

    @Test
    fun theFloatingButtonMovesAndCalls() {
        val s = service(CursorStyle(on = true, edge = CursorEdge.NONE, float = true)).get()
        val b = one<FloatView>(s)!!
        fun middle() = (b.layoutParams as LayoutParams).let { Spot((it.x + it.width / 2f) / dp, (it.y + it.height / 2f) / dp) }
        val at = middle()
        b.send(MotionEvent.ACTION_DOWN, at.x, at.y)
        b.send(MotionEvent.ACTION_MOVE, at.x - 100, at.y - 200)
        b.send(MotionEvent.ACTION_UP, at.x - 100, at.y - 200)
        assertNull(one<CursorView>(s))
        assertEquals(at.x - 100, middle().x, 1f)
        assertEquals((at.x - 100) * 1000 / 411, CursorStyle.load(ctx).floatX.toFloat(), 3f)
        later(10)
        assertTrue("it is not made anew", one<FloatView>(s) === b)
        val now = middle()
        b.send(MotionEvent.ACTION_DOWN, now.x, now.y)
        b.send(MotionEvent.ACTION_UP, now.x, now.y)
        assertTrue(one<CursorView>(s) != null)
        assertEquals(View.GONE, b.visibility)
        later(5000)
        assertNull(one<CursorView>(s))
        assertEquals(View.VISIBLE, b.visibility)
        s.onUnbind(null)
    }

    @Test
    fun theTileAndTheShortcutCallIt() {
        assertFalse(CursorService.call())
        Robolectric.buildActivity(CursorCallActivity::class.java).create()
        assertEquals("off, it opens the options", CursorActivity::class.java.name, shadowOf(ctx).nextStartedActivity.component?.className)
        val s = service().get()
        assertTrue(CursorService.callFromTile())
        assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE), shadowOf(s).globalActionsPerformed)
        assertNull(one<CursorView>(s))
        later(400)
        assertTrue(one<CursorView>(s) != null)
        later(5000)
        Robolectric.buildActivity(CursorCallActivity::class.java).create()
        assertTrue(one<CursorView>(s) != null)
        assertNull(shadowOf(ctx).nextStartedActivity)
        s.onUnbind(null)
    }

    // --- The rest

    @Test
    fun whileItHoldsTheCircleLooksDifferent() {
        assertEquals(0xFFFFB69C.toInt(), CursorPen.held(0xFFB4C5FF.toInt()))
        assertTrue(CursorPen.held(0xFFFFB69C.toInt()) != 0xFFFFB69C.toInt())
        assertTrue(CursorPen.held(0xFFFFA080.toInt()) != 0xFFFFB69C.toInt())
    }

    @Test
    fun everyLook() {
        val b = Bitmap.createBitmap((500 * dp).toInt(), (330 * dp).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val pen = CursorPen(dp)
        listOf(0xFF14303A.toInt(), 0xFFE8E6EF.toInt()).forEachIndexed { row, back ->
            c.save(); c.translate(0f, row * 165 * dp); c.clipRect(0f, 0f, 500 * dp, 165 * dp); c.drawColor(back)
            CircleLook.entries.forEachIndexed { i, look -> pen.circle(c, (50 + i * 100) * dp, 50 * dp, 40 * dp, look, 0xFFB4C5FF.toInt(), if (row == 0) 100 else 60) }
            CursorShape.entries.forEachIndexed { i, shape -> listOf(-1, 0xFF000000.toInt()).forEachIndexed { k, color -> pen.cursor(c, (25 + i * 100 + k * 45) * dp, 120 * dp, shape, color, 1f) } }
            c.restore()
        }
        java.io.File("build/pictures/cursor-looks-all.png").apply { parentFile?.mkdirs() }.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aBackupKeepsTheOptionsAndNotTheSwitch() {
        val mine = CursorStyle(true, CursorEdge.BOTH, 40, 35, CursorSlide.SWIPE, false, 90, 30, 140, true, 100, 200, CursorShape.RING, 150, CursorPen.PHONE, CircleLook.DOTS, 40, 0xFF336699.toInt(), false, false, false, false, false, listOf(PushPad(PadEdge.TOP, 20, 90, PadAct.APP, "a.b"), PushPad(PadEdge.RIGHT, act = PadAct.LIGHT)), 200)
        CursorStyle.save(ctx, mine)
        val file = Backup.make(ctx).toJson()
        CursorStyle.save(ctx, CursorStyle())
        Backup.read(file)!!.restore(ctx)
        assertEquals(mine.copy(on = false), CursorStyle.load(ctx))
    }

    @Test
    @Config(qualifiers = "w411dp-h2900dp-night-420dpi")
    fun pictures() {
        fun screen(name: String, s: CursorStyle, allowed: Boolean) = captureRoboImage("build/pictures/cursor-$name.png") { AppTheme { Scene(calm = true) { CursorScreen(s, allowed, {}, {}, {}, {}) {} } } }
        screen("options", CursorStyle(on = true), true)
        screen("pads", CursorStyle(on = true, pads = listOf(PushPad(), PushPad(PadEdge.RIGHT, 20, 120, PadAct.LIGHT), PushPad(PadEdge.BOTTOM, 50, 180, PadAct.HOME))), true)
        screen("looks", CursorStyle(on = true, shape = CursorShape.CLASSIC, size = 160, color = 0xFFFFD84A.toInt(), look = CircleLook.GLOW, circle = 150, circleColor = 0xFF8A4FC0.toInt()), true)
        screen("waiting", CursorStyle(on = true), false)
        captureRoboImage("build/pictures/cursor-stopped.png") { AppTheme { Scene(calm = true) { CursorScreen(CursorStyle(on = true), false, {}, {}, {}, {}, ran = true) {} } } }
        screen("off", CursorStyle(edge = CursorEdge.LEFT, slide = CursorSlide.SWIPE), true)
        val (w, h) = (411 * dp).toInt() to (923 * dp).toInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { drawColor(0xFF7A5F86.toInt()) }
        val hand = CursorHand(CursorStyle(), w.toFloat(), h.toFloat(), dp, 30 * dp)
        hand.handleDown(405 * dp, 480 * dp, 0); hand.handleMove(330 * dp, 480 * dp, 300); hand.handleUp(330 * dp, 480 * dp, 310)
        hand.circleDown(330 * dp, 480 * dp, 400); hand.time(900)
        for (i in 0..12) hand.circleMove((315 - i * 4) * dp, (480 - i * i * .6f) * dp)
        CursorView(ctx, CursorStyle()).apply { set(hand); layout(0, 0, w, h); draw(c) }
        c.translate(w - 20 * dp, 400 * dp)
        HandleView(ctx, true, 0xFFB4C5FF.toInt()) {}.apply { layout(0, 0, (20 * dp).toInt(), (166 * dp).toInt()); draw(c) }
        c.translate(-60 * dp, 250 * dp)
        FloatView(ctx, 0xFFB4C5FF.toInt()) {}.apply { layout(0, 0, (48 * dp).toInt(), (48 * dp).toInt()); draw(c) }
        java.io.File("build/pictures/cursor-overlay.png").apply { parentFile?.mkdirs() }.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Pushed halfway into a pad
        val b2 = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c2 = Canvas(b2).apply { drawColor(0xFF7A5F86.toInt()) }
        val look = CursorStyle(pads = listOf(PushPad(place = 40), PushPad(PadEdge.BOTTOM, 50, 160, PadAct.HOME)))
        val push = CursorHand(look, w.toFloat(), h.toFloat(), dp, 30 * dp)
        push.handleDown(405 * dp, 480 * dp, 0); push.handleMove(330 * dp, 480 * dp, 300); push.handleUp(330 * dp, 480 * dp, 310)
        push.circleDown(330 * dp, 480 * dp, 400); push.circleMove(315 * dp, 480 * dp, 410); push.circleMove(196 * dp, 490 * dp, 420)
        CursorView(ctx, look).apply { set(push); layout(0, 0, w, h); draw(c2) }
        java.io.File("build/pictures/cursor-push.png").outputStream().use { b2.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
