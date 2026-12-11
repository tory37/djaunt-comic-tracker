package com.djaunt.comictracker.reading

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import com.djaunt.comictracker.ComicTrackerApp
import com.djaunt.comictracker.ui.DcInfinite
import com.djaunt.comictracker.ui.theme.Comic
import kotlin.math.abs

/**
 * Side buttons while reading on DC Universe Infinite: a small tab on the right edge of the screen
 * goes on to the next issue (like the notification's "Done, next"), one on the left goes back an
 * issue. Each can be turned on or off and dragged up or down. They're drawn over other apps (with
 * Android's "Display over other apps" leave) while an "Up next" issue is being read, and with
 * usage access only while the DC app is the one on screen.
 */
object EdgeButtons {

    enum class Side(val key: String) { NEXT("next"), BACK("back") }

    private const val PREFS = "edge_buttons"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isOn(context: Context, side: Side): Boolean = prefs(context).getBoolean("on_${side.key}", false)

    fun setOn(context: Context, side: Side, on: Boolean) {
        prefs(context).edit().putBoolean("on_${side.key}", on).apply()
        sync(context)
    }

    /** Where the button sits, from 0 (top of the screen) to 1 (bottom). */
    fun position(context: Context, side: Side): Float = prefs(context).getFloat("y_${side.key}", 0.5f)

    fun setPosition(context: Context, side: Side, y: Float) =
        prefs(context).edit().putFloat("y_${side.key}", y.coerceIn(0f, 1f)).apply()

    /** A colour the buttons can be. */
    data class Swatch(val name: String, val argb: Int)

    /** The colours to pick from, besides the colour of the era being read. */
    val swatches = listOf(
        Swatch("Blue", 0xFF0476F2.toInt()),
        Swatch("Red", 0xFFE4002B.toInt()),
        Swatch("Gold", 0xFFF5B700.toInt()),
        Swatch("Orange", 0xFFFF7A00.toInt()),
        Swatch("Purple", 0xFF7C4DFF.toInt()),
        Swatch("Teal", 0xFF00B3A4.toInt()),
        Swatch("Pink", 0xFFD4007A.toInt()),
        Swatch("Grey", 0xFF5B6475.toInt()),
        Swatch("Black", 0xFF0A1020.toInt()),
    )

    /** The buttons' colour, or null for the colour of the era being read (the default). */
    fun color(context: Context): Int? =
        prefs(context).takeIf { it.contains("color") }?.getInt("color", 0)

    fun setColor(context: Context, argb: Int?) {
        val edit = prefs(context).edit()
        if (argb == null) edit.remove("color") else edit.putInt("color", argb)
        edit.apply()
        sync(context)
    }

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** Whether this app may see which app is on screen, so the buttons show only over the DC app. */
    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun overlaySettings(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    fun usageAccessSettings(context: Context): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

    fun appSettings(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    /** Whether the buttons should be up now: something's being read, one is on, and they may be drawn. */
    fun wanted(context: Context): Boolean =
        Reading.current(context) != null &&
            (isOn(context, Side.NEXT) || isOn(context, Side.BACK)) &&
            canDrawOverlays(context)

    /** Starts or stops the buttons to match [wanted], and has them pick up any change. */
    fun sync(context: Context) {
        val intent = Intent(context, EdgeService::class.java)
        if (wanted(context)) {
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Android doesn't let a service start from the background; it starts next time an issue is opened.
            }
        } else if (EdgeService.running) {
            context.stopService(intent)
        }
    }
}

/** Keeps the side buttons on screen while reading. Its notification is the "Up next" one. */
class EdgeService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val shown = mutableMapOf<EdgeButtons.Side, View>()
    private var foreground: String? = null
    private var lastQuery = 0L
    private var lastTap = 0L

    private val poll = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, POLL_MILLIS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = Reading.notification(this)
        if (notification == null || !EdgeButtons.wanted(this)) {
            // Android wants a service started this way to show itself before it stops.
            startAsForeground(notification ?: Reading.placeholder(this))
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground(notification)
        running = true
        // Settings may have changed: put the buttons up afresh.
        hideAll()
        handler.removeCallbacks(poll)
        handler.post(poll)
        return START_NOT_STICKY
    }

    private fun startAsForeground(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(Reading.NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Reading.NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(poll)
        hideAll()
        // Ending the service takes its notification; put "Up next" back if it's still being read.
        if (Reading.current(this) != null) Reading.refresh(this)
        super.onDestroy()
    }

    /** Shows the buttons over the DC app (or everywhere, without usage access), hides them elsewhere. */
    private fun update() {
        val c = Reading.current(this)
        if (c == null || !EdgeButtons.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val visible = !EdgeButtons.hasUsageAccess(this) || foregroundApp() == DcInfinite.PACKAGE
        for (side in EdgeButtons.Side.entries) {
            val want = visible && EdgeButtons.isOn(this, side)
            if (want && side !in shown) show(side)
            if (!want) shown.remove(side)?.let { runCatching { windows.removeView(it) } }
        }
    }

    /** The app last brought on screen, from Android's usage events. */
    private fun foregroundApp(): String? {
        val power = getSystemService(PowerManager::class.java)
        if (power?.isInteractive == false) return foreground
        val usage = getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val from = if (lastQuery == 0L) now - LOOK_BACK_MILLIS else lastQuery - 1_000
        lastQuery = now
        val events = usage.queryEvents(from, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            @Suppress("DEPRECATION")
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) foreground = e.packageName
        }
        return foreground
    }

    private fun hideAll() {
        shown.values.forEach { runCatching { windows.removeView(it) } }
        shown.clear()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show(side: EdgeButtons.Side) {
        val density = resources.displayMetrics.density
        val height = resources.displayMetrics.heightPixels
        val c = Reading.current(this)
        val era = c?.let { (application as ComicTrackerApp).repository.find(it.listId)?.builtIn }
        val color = EdgeButtons.color(this) ?: Comic.eraColor(era)?.toArgb() ?: 0xFF0476F2.toInt()
        val view = Nub(this, side, color)
        val w = (NUB_WIDTH_DP * density).toInt()
        val h = (NUB_HEIGHT_DP * density).toInt()
        val params = WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or (if (side == EdgeButtons.Side.NEXT) Gravity.END else Gravity.START)
            x = 0
            y = (EdgeButtons.position(this@EdgeService, side) * (height - h)).toInt()
        }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downY = 0f
        var startY = 0
        var dragging = false
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = e.rawY; startY = params.y; dragging = false
                    v.isPressed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && abs(e.rawY - downY) > slop) dragging = true
                    if (dragging) {
                        params.y = (startY + (e.rawY - downY)).toInt().coerceIn(0, height - h)
                        runCatching { windows.updateViewLayout(v, params) }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    if (dragging) {
                        EdgeButtons.setPosition(this, side, params.y.toFloat() / (height - h).coerceAtLeast(1))
                    } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                        tap(v, side)
                    }
                }
            }
            true
        }
        runCatching { windows.addView(view, params) }.onSuccess { shown[side] = view }
    }

    private fun tap(view: View, side: EdgeButtons.Side) {
        val now = System.currentTimeMillis()
        // One issue per tap: a quick second tap while the first is still opening is ignored.
        if (now - lastTap < TAP_GAP_MILLIS) return
        lastTap = now
        val c = Reading.current(this) ?: return
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        val action = if (side == EdgeButtons.Side.NEXT) ReadingActivity.DONE else ReadingActivity.BACK
        runCatching { startActivity(ReadingActivity.start(this, action, c)) }
    }

    /** A tab on the screen's edge with an arrow: › for next on the right, ‹ for back on the left. */
    private class Nub(context: Context, private val side: EdgeButtons.Side, color: Int) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; alpha = 0xD0 }
        private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0xFFFFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.5f * context.resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val rect = RectF()
        private val path = Path()

        init {
            contentDescription = if (side == EdgeButtons.Side.NEXT) "Done, next issue" else "Back an issue"
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val r = w
            // Round on the screen side only: the flat side sits against the edge.
            if (side == EdgeButtons.Side.NEXT) rect.set(0f, 0f, w + r, h) else rect.set(-r, 0f, w, h)
            fill.alpha = if (isPressed) 0xFF else 0xD0
            canvas.drawRoundRect(rect, r, r, fill)
            val cx = w / 2
            val cy = h / 2
            val a = w * 0.22f
            path.reset()
            if (side == EdgeButtons.Side.NEXT) {
                path.moveTo(cx - a / 2, cy - a); path.lineTo(cx + a / 2, cy); path.lineTo(cx - a / 2, cy + a)
            } else {
                path.moveTo(cx + a / 2, cy - a); path.lineTo(cx - a / 2, cy); path.lineTo(cx + a / 2, cy + a)
            }
            canvas.drawPath(path, arrow)
        }

        override fun setPressed(pressed: Boolean) {
            super.setPressed(pressed)
            invalidate()
        }
    }

    companion object {
        @Volatile
        var running = false
            private set

        private const val POLL_MILLIS = 800L
        private const val LOOK_BACK_MILLIS = 60L * 60 * 1000
        private const val TAP_GAP_MILLIS = 1_500L
        private const val NUB_WIDTH_DP = 22
        private const val NUB_HEIGHT_DP = 64
    }
}
