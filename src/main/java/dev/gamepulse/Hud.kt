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
    companion object {
        var attached=false
            private set
    }
    private lateinit var tools:LinearLayout
    private var expanded=false
    private var summary=""
    private fun expand(show:Boolean) {
        expanded=show
        tools.visibility=if(show) View.VISIBLE else View.GONE
        handle.minWidth=dp(if(show) 224 else 44)
        handle.text=if(show) summary else "GP ›"
        if(show) {
            tools.alpha=0f
            tools.translationX=-dp(10).toFloat()
            tools.animate().alpha(1f).translationX(0f).setDuration(160).start()
        }
    }
    private fun reveal() {
        params.x=dp(12)
        params.y=dp(52)
        expand(true)
        if(root.isAttachedToWindow) wm.updateViewLayout(root,params)
    }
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
        summary = "GP   •   RAM $ram%    ${t ?: "—"}°C   ≡"
        handle.text=if(expanded) summary else "GP ›"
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
        if (::root.isInitialized) { reveal(); return START_NOT_STICKY }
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
            background = GradientDrawable().apply { setColor(0xf8111721.toInt()); cornerRadius=dp(16).toFloat(); setStroke(dp(1),green) }
            setPadding(dp(6),0,dp(6),dp(4))
        }
        handle = TextView(this).apply {
            textSize=14f
            gravity=Gravity.CENTER
            minHeight=dp(42)
            minWidth=dp(200)
        }
        root.addView(handle)
        tools = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; visibility=View.GONE }
        root.addView(tools)
        fun row() = LinearLayout(this).also { tools.addView(it) }
        fun LinearLayout.key(label:String, act:(Button)->Unit) = Button(this@Hud).also { b ->
            b.text=label
            b.setTextColor(if(label=="Stop HUD") 0xffff8888.toInt() else green)
            b.setPadding(0,0,0,0)
            b.background=GradientDrawable().apply { setColor(0xff242e3b.toInt()); cornerRadius=dp(10).toFloat() }
            b.isAllCaps=false
            b.textSize=13f
            b.setOnClickListener { act(b) }
            addView(b,LinearLayout.LayoutParams(0,dp(42),1f).apply {setMargins(dp(2),dp(2),dp(2),dp(2))})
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
        val end=row()
        end.key("Minimize") { expand(false) }
        end.key("Stop HUD") { stopSelf() }
        handle.setOnClickListener {
            expand(!expanded)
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
                MotionEvent.ACTION_UP -> {
                    if(!dragged) view.performClick()
                    else if(!expanded && event.rawX-x>dp(50) && abs(event.rawY-y)<dp(25)) {
                        params.x=left
                        wm.updateViewLayout(root,params)
                        expand(true)
                    }
                }
            }
            true
        }
        root.addOnAttachStateChangeListener(object: View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v:View) { attached=true }
            override fun onViewDetachedFromWindow(v:View) { attached=false }
        })
        reveal()
        runCatching { wm.addView(root,params) }.onSuccess { refresh() }.onFailure {
            Toast.makeText(this,"Could not open HUD",Toast.LENGTH_SHORT).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        attached=false
        handler.removeCallbacksAndMessages(null)
        if(::root.isInitialized && root.isAttachedToWindow) wm.removeView(root)
        super.onDestroy()
    }
}
