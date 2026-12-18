package dev.gamepulse

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import kotlin.math.abs

class Hud:Service() {
    companion object {
        var attached=false
            private set
    }
    private val windowContext by lazy {
        val manager=getSystemService(android.hardware.display.DisplayManager::class.java)!!
        val display=manager.getDisplay(Display.DEFAULT_DISPLAY)
        createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null)
    }
    private val wm by lazy { windowContext.getSystemService(WindowManager::class.java)!! }
    private val prefs by lazy { getSharedPreferences("edge",MODE_PRIVATE) }
    private val main=Handler(Looper.getMainLooper())
    private val worker=HandlerThread("Capacity")
    private val params=WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        PixelFormat.TRANSLUCENT)
    private lateinit var root:FrameLayout
    private val green=0xffb6fa50.toInt()
    private val white=0xfff1f5ff.toInt()
    private val muted=0xffa6b7cb.toInt()
    private val dark=0xff10161e.toInt()
    private val tile=0xff202c39.toInt()
    private val red=0xffff6879.toInt()
    private val gold=0xffffbc53.toInt()
    private val cyan=0xff62dbff.toInt()
    private val density get()=resources.displayMetrics.density
    private fun dp(n:Int)=(n*density).toInt()
    private var right=false
    private var position=.42f
    private var opened=false
    private var tab=0
    private var mode=Profile.NORMAL
    private var started:Long?=null
    private var saved=0L
    private var counter=0
    private val session=SystemClock.elapsedRealtime()
    private fun duration(ms:Long)="%02d:%02d".format(ms/60000,ms/1000%60)
    private fun elapsed()=saved+(started?.let {SystemClock.elapsedRealtime()-it}?:0L)
    private var clock:TextView?=null
    private var timer:TextView?=null
    private var board:Meter?=null
    private var detail:TextView?=null
    private var cpu:Int?=null
    private var gpu:Int?=null
    private var ram:Int?=null
    private var temp:Int?=null
    private var charge:Int?=null
    private var thermal=0
    private var rx:Long?=null
    private var lastTime=0L
    private var lastBytes=-1L
    private var generation=0
    private fun shape(color:Int,r:Int=12)=GradientDrawable().apply {
        setColor(color); cornerRadius=dp(r).toFloat()
    }
    private fun note(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun bounds():Pair<Int,Int> {
        val m=wm.currentWindowMetrics
        val i=m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return (m.bounds.width()-i.left-i.right).coerceAtLeast(dp(140)) to
                (m.bounds.height()-i.top-i.bottom).coerceAtLeast(dp(100))
    }
    private fun place() {
        val (w,h)=bounds()
        params.gravity=Gravity.TOP or (if(right)Gravity.RIGHT else Gravity.LEFT)
        params.width=if(opened) maxOf(w/2,minOf(dp(338),w-dp(12))) else dp(24)
        params.height=if(opened) h-dp(12) else dp(78)
        params.x=if(opened)dp(6) else dp(3)
        params.y=if(opened)dp(6) else ((h-params.height)*position).toInt()
        if(root.isAttachedToWindow) wm.updateViewLayout(root,params)
    }
    private fun handle():View {
        val edge=FrameLayout(windowContext)
        val line=View(this).apply {
            background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(green,0xff64eccc.toInt())).apply {cornerRadius=dp(6).toFloat();setStroke(dp(1),dark)}
        }
        edge.addView(line,FrameLayout.LayoutParams(dp(7),dp(66),Gravity.CENTER))
        edge.contentDescription="Pull inward to show GamePulse. Drag vertically to move."
        var x=0f;var y=0f;var start=0f;var moving=false
        edge.setOnTouchListener { v,e ->
            val dx=(e.rawX-x)/density
            val dy=(e.rawY-y)/density
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x=e.rawX; y=e.rawY; start=position; moving=false }
                MotionEvent.ACTION_MOVE -> {
                    if(abs(dy)>8 && abs(dy)>abs(dx)) moving=true
                    if(moving) {
                        position=(start+(e.rawY-y)/maxOf(1,bounds().second-params.height)).coerceIn(0f,1f)
                        place()
                    } else line.scaleY=if(pull(dx,dy,right))1.15f else 1f
                }
                MotionEvent.ACTION_UP -> {
                    line.scaleY=1f
                    if(moving) prefs.edit().putFloat("position",position).apply()
                    else if(pull(dx,dy,right)) v.post { if(attached && !opened) render(true) }
                }
                MotionEvent.ACTION_CANCEL -> line.scaleY=1f
            }
            true
        }
        edge.addOnLayoutChangeListener { v,_,_,_,_,_,_,_,_ ->
            v.systemGestureExclusionRects=listOf(Rect(0,0,v.width,v.height))
        }
        return edge
    }
    private fun LinearLayout.row(height:Int)=LinearLayout(this@Hud).also {
        it.gravity=Gravity.CENTER_VERTICAL
        addView(it,-1,dp(height))
    }
    private fun LinearLayout.cell(s:String,size:Float=12f,weight:Float=1f,fg:Int=white,
                                   bg:Int=tile,action:((TextView)->Unit)?=null):TextView {
        val item=TextView(this@Hud).apply {
            text=s; textSize=size;setTextColor(fg);gravity=Gravity.CENTER
            typeface=Typeface.DEFAULT_BOLD
            background=shape(bg,10)
            if(action!=null) setOnClickListener { action(this) }
        }
        addView(item,LinearLayout.LayoutParams(0,-1,weight).apply {setMargins(dp(2),dp(2),dp(2),dp(2))})
        return item
    }
    private fun render(show:Boolean) {
        cpu=null;gpu=null;lastBytes=-1L
        val animate=show && !opened && mode==Profile.NORMAL
        opened=show
        generation++
        main.removeCallbacksAndMessages(null)
        root.removeAllViews()
        timer=null; clock=null; board=null; detail=null
        root.background=null
        place()
        if(!show) {
            root.addView(handle(),-1,-1)
            return
        }
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(9),dp(6),dp(9),dp(6))
            background=GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xfc172532.toInt(),0xfc0a1017.toInt())).apply {
                cornerRadius=dp(20).toFloat()
                setStroke(dp(1),0xff405162.toInt())
            }
        }
        root.addView(panel,-1,-1)
        if(animate) {
            panel.translationX=params.width*(if(right)1f else -1f)
            panel.animate().translationX(0f).setDuration(180).start()
        }
        val header=panel.row(38)
        header.cell("◢  GAMEPULSE",15f,1.55f,green,0)
        timer=header.cell("00:00",12f,1f,muted,0)
        header.cell(if(right)"Hide  ›" else "‹  Hide",12f,.85f){render(false)}
        val tabs=panel.row(37)
        listOf("Monitor","Tools","Settings").forEachIndexed { i,title ->
            tabs.cell(title,12f,1f,if(tab==i)dark else muted,if(tab==i)green else tile) {
                tab=i;render(true)
            }
        }
        val scroll=ScrollView(this)
        val content=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL}
        scroll.addView(content)
        panel.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        when(tab) {
            0 -> {
                board=Meter().also {content.addView(it,-1,dp(94))}
                detail=content.row(43).cell("",11f,1f,muted,0)
                val modes=content.row(41)
                Profile.values().forEach { profile ->
                    modes.cell(profile.title,11f,1f,if(profile==mode)dark else white,
                        if(profile==mode)cyan else tile) {
                        mode=profile
                        prefs.edit().putString("profile",mode.name).apply()
                        render(true)
                    }
                }
                content.row(31).cell(mode.detail,11f,1f,cyan,0)
                content.row(48).cell("CPU & GPU show spare capacity where supported.\nGame FPS unavailable  •  Modes affect this HUD only.",11f,1f,muted,0)
            }
            1 -> {
                val watch=content.row(48)
                clock=watch.cell("",14f,1.7f,green) {
                    if(started==null) started=SystemClock.elapsedRealtime()
                    else {saved=elapsed();started=null}
                    tickLabels()
                }
                watch.cell("Reset timer") {saved=0; started=null; tickLabels()}
                val count=content.row(48)
                val value=count.cell("Count   $counter   +",14f,1.7f,cyan) {it.text="Count   ${++counter}   +"}
                count.cell("Clear count") { counter=0;value.text="Count   0   +" }
                val audio=content.row(48)
                audio.cell("Volume  −") {volume(-1)}
                audio.cell("Volume  +") {volume(1)}
                audio.cell("Voice FX  ↗") {
                    jump(Intent(this,MainActivity::class.java).putExtra("voice",true))
                }
                val quick=content.row(48)
                quick.cell("Display  ↗"){jump(Intent(Settings.ACTION_DISPLAY_SETTINGS))}
                quick.cell("DND  ↗"){jump(Intent("android.settings.ZEN_MODE_SETTINGS"))}
                quick.cell("Network  ↗"){jump(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))}
            }
            else -> {
                val edgeRow=content.row(48)
                edgeRow.cell("Left edge",12f,1f,if(!right)green else white){side(false)}
                edgeRow.cell("Right edge",12f,1f,if(right)green else white){side(true)}
                val system=content.row(48)
                system.cell("System battery  ↗"){jump(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))}
                system.cell("Audio  ↗"){jump(Intent(Settings.ACTION_SOUND_SETTINGS))}
                content.row(48).cell("Center handle"){ position=.5f; prefs.edit().putFloat("position",position).apply();render(false) }
                content.row(48).cell("Stop GamePulse HUD",13f,1f,red){stopSelf()}
                content.row(48).cell("Drag the handle vertically to reposition.\nSwipe inward to open. Tap outside to hide.",11f,1f,muted,0)
            }
        }
        tick.run()
        if(tab==0) sample(generation)
    }
    private fun side(value:Boolean) {
        right=value; prefs.edit().putBoolean("right",right).apply();render(false)
    }
    private fun jump(intent:Intent) {
        render(false)
        runCatching {startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
            .onFailure {note("Shortcut unavailable on this phone")}
    }
    private fun volume(direction:Int) {
        runCatching {getSystemService(AudioManager::class.java)!!.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,direction,AudioManager.FLAG_SHOW_UI)}
            .onFailure {note("Volume unavailable")}
    }
    private fun tickLabels() {
        timer?.text=duration(SystemClock.elapsedRealtime()-session)
        clock?.text=duration(elapsed())+if(started==null)"   Start" else "   Pause"
    }
    private val tick=object:Runnable {
        override fun run() {
            if(!opened) return
            tickLabels()
            main.postDelayed(this,1000)
        }
    }
    private fun sample(token:Int) {
        if(token!=generation || !opened) return
        if(!Settings.canDrawOverlays(this)) { stopSelf();return }
        val info=ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java)!!.getMemoryInfo(info)
        ram=(100-info.availMem*100/info.totalMem).toInt()
        temp=registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE)
            ?.takeUnless{it==Int.MIN_VALUE}?.div(10)
        charge=getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        thermal=getSystemService(PowerManager::class.java)!!.currentThermalStatus
        val now=SystemClock.elapsedRealtime()
        val bytes=android.net.TrafficStats.getTotalRxBytes()
        rx=if(lastBytes>=0 && bytes>=lastBytes && now>lastTime) (bytes-lastBytes)*1000/(now-lastTime)/1024 else null
        lastTime=now; lastBytes=bytes
        val hz=root.display?.refreshRate?.toInt()
        val severity=listOf("Normal","Light","Moderate","Severe","Critical","Emergency","Shutdown").getOrNull(thermal)
        detail?.text="Battery  ${charge?:"—"}%    •    Thermal  ${severity?:"—"}\nDisplay  ${hz?:"—"} Hz    •    RX  ${rx?:"—"} KiB/s"
        detail?.setTextColor(if(thermal>=3)red else if(thermal==2)gold else muted)
        board?.invalidate()
        Handler(worker.looper).post {
            val a=capacity(this,true)
            val b=capacity(this,false)
            main.post {
                if(token==generation && opened) {
                    cpu=a;gpu=b
                    board?.invalidate()
                    main.postDelayed({ sample(token) },mode.interval)
                }
            }
        }
    }
    private inner class Meter:View(this@Hud) {
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface=Typeface.DEFAULT_BOLD
            textAlign=Paint.Align.CENTER
            strokeCap=Paint.Cap.ROUND
        }
        override fun onDraw(c:Canvas) {
            c.scale(density,density)
            val cell=width/density/4
            val radius=minOf(28f,cell*.38f)
            for((i,n) in listOf(cpu,gpu,ram,temp).withIndex()) {
                val x=(i+.5f)*cell
                val state=when(i) {
                    2->status(n,75,90)
                    3->status(n,40,45)
                    else->status(n,25,10,true)
                }
                val tint=listOf(muted,if(i<2)cyan else green,gold,red)[state]
                val area=RectF(x-radius,39-radius,x+radius,39+radius)
                paint.style=Paint.Style.STROKE
                paint.strokeWidth=4f
                paint.color=0xff344353.toInt()
                c.drawArc(area,135f,270f,false,paint)
                paint.color=tint
                if(n!=null) c.drawArc(area,135f,270f*(n/(if(i==3)60f else 100f)).coerceIn(0f,1f),false,paint)
                paint.style=Paint.Style.FILL
                paint.textSize=14f
                c.drawText(if(n==null)"N/A" else "$n"+if(i==3)"°C" else "%",x,44f,paint)
                paint.textSize=10f
                paint.color=white
                c.drawText(listOf("CPU SPARE","GPU SPARE","RAM USED","BATTERY")[i],x,80f,paint)
            }
        }
    }
    override fun onBind(intent:Intent?)=null
    override fun onConfigurationChanged(config:Configuration) {
        super.onConfigurationChanged(config)
        if(::root.isInitialized && attached) render(false)
    }
    override fun onStartCommand(intent:Intent?,flags:Int,id:Int):Int {
        if(intent?.action=="stop" || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if(::root.isInitialized) {render(false);return START_NOT_STICKY}
        val channel="monitor"
        getSystemService(NotificationManager::class.java)!!.createNotificationChannel(
            NotificationChannel(channel,"Gaming HUD",NotificationManager.IMPORTANCE_LOW))
        val stop=PendingIntent.getService(this,0,Intent(this,Hud::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE)
        startForeground(1,Notification.Builder(this,channel).setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("GamePulse edge active").setContentText("Tap to stop").setContentIntent(stop)
            .setOngoing(true).build())
        right=prefs.getBoolean("right",false)
        position=prefs.getFloat("position",.42f)
        mode=Profile.values().firstOrNull {it.name==prefs.getString("profile",null)}?:Profile.NORMAL
        worker.start()
        root=object:FrameLayout(windowContext) {
            override fun dispatchTouchEvent(event:MotionEvent):Boolean {
                if(event.actionMasked==MotionEvent.ACTION_OUTSIDE && opened) {
                    post {if(attached && opened) render(false)}
                    return true
                }
                return super.dispatchTouchEvent(event)
            }
        }
        root.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v:View){attached=true}
            override fun onViewDetachedFromWindow(v:View){attached=false}
        })
        render(false)
        runCatching {wm.addView(root,params)}.onFailure {note("Could not add edge handle");stopSelf()}
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        generation++
        opened=false
        attached=false
        main.removeCallbacksAndMessages(null)
        if(worker.isAlive) worker.quitSafely()
        if(::root.isInitialized && root.isAttachedToWindow) wm.removeView(root)
        super.onDestroy()
    }
}
