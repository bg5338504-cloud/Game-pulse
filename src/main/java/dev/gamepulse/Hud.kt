package dev.gamepulse

import android.app.*
import android.content.*
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import kotlin.math.abs

class Hud : Service() {
    private val wm by lazy { getSystemService(WindowManager::class.java)!! }
    private val handler = Handler(Looper.getMainLooper())
    private val params = WindowManager.LayoutParams(-2,-2,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        y = 50
    }
    private lateinit var root: LinearLayout
    private lateinit var handle: TextView
    private lateinit var clock: Button
    private var accumulated = 0L
    private var started: Long? = null
    private var count = 0
    private val green = 0xffb5f54b.toInt()
    private fun dp(n:Int) = (resources.displayMetrics.density*n).toInt()
    private fun elapsed() = accumulated + (started?.let { SystemClock.elapsedRealtime()-it } ?: 0L)
    private fun refresh() {
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        val info = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java)!!.getMemoryInfo(info)
        val ram = 100-info.availMem*100/info.totalMem
        val t = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE)
            ?.takeUnless { it==Int.MIN_VALUE }?.div(10)
        handle.text = "GP   •   RAM $ram%    ${t ?: "—"}°C   ≡"
        handle.setTextColor(when {
            ram>=90 || (t?:0)>=45 -> 0xffff6269.toInt()
            ram>=75 || (t?:0)>=40 -> 0xffffc257.toInt()
            else -> green
        })
        val seconds = elapsed()/1000
        clock.text = "%02d:%02d  %s".format(seconds/60,seconds%60,if(started==null)"Start" else "Pause")
        handler.postDelayed({ refresh() },1000)
    }
    override fun onBind(intent:Intent?) = null
    override fun onStartCommand(intent: Intent?, flags:Int, id:Int):Int {
        if (intent?.action=="stop" || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (::root.isInitialized) return START_NOT_STICKY
        val channel = "monitor"
        getSystemService(NotificationManager::class.java)!!.createNotificationChannel(
            NotificationChannel(channel,"Gaming HUD",NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this,0,Intent(this,Hud::class.java).setAction("stop"),
            PendingIntent.FLAG_IMMUTABLE)
        startForeground(1,Notification.Builder(this,channel)
            .setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle("GamePulse HUD")
            .setContentText("Tap to stop monitoring").setContentIntent(stop).setOngoing(true).build())
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xf0131920.toInt()); cornerRadius=dp(16).toFloat() }
            setPadding(dp(6),0,dp(6),dp(4))
        }
        handle = TextView(this).apply {
            textSize=14f
            gravity=Gravity.CENTER
            minHeight=dp(42)
            minWidth=dp(200)
        }
        root.addView(handle)
        val tools = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; visibility=View.GONE }
        root.addView(tools)
        fun row() = LinearLayout(this).also { tools.addView(it) }
        fun LinearLayout.key(label:String, act:(Button)->Unit) = Button(this@Hud).also { b ->
            b.text=label
            b.isAllCaps=false
            b.textSize=13f
            b.setOnClickListener { act(b) }
            addView(b,LinearLayout.LayoutParams(0,dp(48),1f))
        }
        clock = row().key("00:00  Start") {
            if(started==null) started=SystemClock.elapsedRealtime()
            else { accumulated=elapsed(); started=null }
            handler.removeCallbacksAndMessages(null)
            refresh()
        }
        val counters=row()
        val counter=counters.key("+  0") { it.text="+  ${++count}" }
        counters.key("Reset all") { accumulated=0; started=null; count=0; counter.text="+  0" }
        val audio=row()
        fun volume(direction:Int) {
            runCatching { getSystemService(AudioManager::class.java)!!
                .adjustStreamVolume(AudioManager.STREAM_MUSIC,direction,AudioManager.FLAG_SHOW_UI) }
                .onFailure { Toast.makeText(this,"Media volume unavailable",Toast.LENGTH_SHORT).show() }
        }
        audio.key("Vol −") { volume(-1) }
        audio.key("Vol +") { volume(1) }
        row().key("Stop HUD") { stopSelf() }
        handle.setOnClickListener {
            tools.visibility=if(tools.visibility==View.VISIBLE) View.GONE else View.VISIBLE
        }
        var x=0f; var y=0f; var left=0; var top=0; var dragged=false
        handle.setOnTouchListener { view,event ->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x=event.rawX; y=event.rawY; left=params.x; top=params.y; dragged=false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx=event.rawX-x; val dy=event.rawY-y
                    if(abs(dx)+abs(dy)>dp(6)) dragged=true
                    if(dragged && root.isAttachedToWindow) {
                        val bounds=wm.currentWindowMetrics.bounds
                        params.x=(left+dx.toInt()).coerceIn(0,maxOf(0,bounds.width()-root.width))
                        params.y=(top+dy.toInt()).coerceIn(0,maxOf(0,bounds.height()-root.height))
                        wm.updateViewLayout(root,params)
                    }
                }
                MotionEvent.ACTION_UP -> if(!dragged) view.performClick()
            }
            true
        }
        runCatching { wm.addView(root,params) }.onSuccess { refresh() }.onFailure {
            Toast.makeText(this,"Could not open HUD",Toast.LENGTH_SHORT).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if(::root.isInitialized && root.isAttachedToWindow) wm.removeView(root)
        super.onDestroy()
    }
}
