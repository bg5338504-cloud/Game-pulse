package dev.gamepulse

import android.app.*
import android.webkit.*
import android.annotation.SuppressLint
import org.json.*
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
        params.alpha=if(opened) .45f+.0055f*pref("opacity") else 1f
        params.gravity=Gravity.TOP or (if(right)Gravity.RIGHT else Gravity.LEFT)
        params.width=if(opened) minOf(w-dp(12),((h-dp(12))*760/462)) else dp(24)
        params.height=if(opened) h-dp(12) else dp(50+pref("size")/2)
        params.x=if(opened)dp(6) else dp(3)
        params.y=if(opened)dp(6) else ((h-params.height)*position).toInt()
        if(root.isAttachedToWindow) wm.updateViewLayout(root,params)
    }
    private fun handle():View {
        val edge=FrameLayout(windowContext)
        val line=View(this).apply {
            background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(listOf(0xffff3b4a.toInt(),cyan,green)[pref("color").coerceIn(0,2)],listOf(0xffff7984.toInt(),cyan,green)[pref("color").coerceIn(0,2)])).apply {cornerRadius=dp(6).toFloat();setStroke(dp(1),dark)}
        }
        edge.addView(line,FrameLayout.LayoutParams(dp(8),dp(40+pref("size")/2),Gravity.CENTER))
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
    private var pill:TextView?=null
    private val framesLink by lazy {FrameLink(this)}
    private var target=""
    private var sampleFrame:FrameSample?=null
    private val samples=mutableListOf<Int>()
    private var inFlight=false
    private var lastStamp=0L
    private var notice=""
    
    private fun meterMessage()=when {
        target.isBlank()->"Choose a game in Library"
        !framesLink.connected()->framesLink.message
        sampleFrame==null->"Waiting for game frames"
        else->"Presented FPS"
    }
    private val polling=Handler(Looper.getMainLooper())
    private val poll=object:Runnable {
        override fun run(){
            if(!framesLink.enabled)return
            framesLink.connect()
            if(!inFlight && framesLink.connected() && target.isNotBlank()){
                inFlight=true
                val game=target
                Handler(worker.looper).post{
                    val f=framesLink.sample(game)
                    polling.post{
                        inFlight=false
                        if(framesLink.enabled && target==game){
                            sampleFrame=f
                            if(f!=null && f.timestamp!=lastStamp){
                                samples.add(f.fps)
                                lastStamp=f.timestamp
                                if(samples.size>45)samples.removeAt(0)
                            }
                            sync()
                        }
                    }
                }
            }
            if(!framesLink.connected() || (sampleFrame?.let{System.nanoTime()-it.timestamp>2500000000L}==true)){
                sampleFrame=null
                sync()
            }
            polling.postDelayed(this,1000)
        }
    }
    private fun choose(pkg:String) {
        target=pkg
        samples.clear()
        sampleFrame=null
        lastStamp=0
    }
    private val notification by lazy {getSystemService(NotificationManager::class.java)!!}
    private fun dndGranted()=notification.isNotificationPolicyAccessGranted
    private fun toggleDnd(){
        if(!dndGranted()){notice="DND requires Android policy access. No settings opened.";return}
        val filter=if(prefs.getBoolean("quiet",false))NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY
        runCatching { notification.setInterruptionFilter(filter);prefs.edit().putBoolean("quiet",filter!=NotificationManager.INTERRUPTION_FILTER_ALL).apply() }.onFailure{notice="Android denied DND access"}
    }
    private fun toggleRotation(){
        if(!Settings.System.canWrite(this)){notice="Rotation requires Android write-settings access.";return}
        val k=Settings.System.ACCELEROMETER_ROTATION
        runCatching { Settings.System.putInt(contentResolver,k,1-Settings.System.getInt(contentResolver,k,1)) }.onFailure{notice="Rotation unavailable"}
    }

    private fun removePill(){
        pill?.let { runCatching{wm.removeView(it)} }
        pill=null
    }
    private fun showPill(){
        removePill()
        if((!opened && !framesLink.enabled) || !prefs.getBoolean("pill",true) || bounds().first-params.width<dp(155))return
        val chip=TextView(windowContext).apply{
            setTextColor(white)
            typeface=Typeface.DEFAULT_BOLD
            textSize=13f
            setPadding(dp(12),dp(5),dp(12),dp(5))
            background=shape(0xee0e0e12.toInt(),24).apply {setStroke(dp(1),0xff2a2a33.toInt())}
        }
        val lp=WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT).apply {
                alpha=.78f
                gravity=Gravity.TOP or if(this@Hud.right)Gravity.LEFT else Gravity.RIGHT
                x=dp(12)
                y=dp(15)
            }
        runCatching{wm.addView(chip,lp)}.onSuccess{pill=chip}
        updatePill()
    }
    private fun updatePill(){
        val f=sampleFrame
        val s="<b>${f?.fps?:"—"}</b> FPS　<b>${f?.ms?:"—"}</b> ms"
        pill?.text=android.text.Html.fromHtml(s.replace("<b>","<font color='#FF3B4A'>").replace("</b>","</font>"),0)
    }
    private var web:WebView?=null
    private var ready=false
    private var peak=0
    private var voltage=0
    private var deadline=0L
    private var down=600000L
    private val alarm=Handler(Looper.getMainLooper())
    private val audio by lazy {getSystemService(AudioManager::class.java)!!}
    private val games=mutableListOf<Pair<String,String>>()
    private val html by lazy { assets.open("hub.html").bufferedReader().use { it.readText() } }
    private fun pref(k:String)=prefs.getInt(k,when(k) {
        "size"->50; "opacity"->100; "warn"->42; "anim"->1; else->0
    })
    private fun list():JSONArray {
        val arr=JSONArray()
        games.forEachIndexed { i,(title,pkg)->
            arr.put(JSONObject().put("title",title).put("pkg",pkg).put("index",i)
                .put("last",prefs.getLong("last$pkg",0L)).put("star",prefs.getBoolean("star$pkg",false)))
        }
        return arr
    }
    private fun state():JSONObject {
        val now=SystemClock.elapsedRealtime()
        val amp=getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val watts=amp?.takeIf{it!=Int.MIN_VALUE && it!=0 && voltage>0}?.let{
            kotlin.math.round(abs(it.toDouble())*voltage/1e8)/10
        }
        val brightness=Settings.System.getInt(contentResolver,Settings.System.SCREEN_BRIGHTNESS,-1)
        val o=JSONObject().put("mode",mode.ordinal).put("profile",mode.title).put("interval",mode.interval/1000)
            .put("ram",ram).put("temp",temp).put("battery",charge).put("thermal",thermal)
            .put("hz",root.display?.refreshRate?.toInt()).put("cpu",cpu).put("gpu",gpu)
            .put("rx",rx).put("peak",peak).put("watts",watts).put("right",right)
            .put("watch",duration(elapsed())).put("time",duration(now-session))
            .put("down",duration(if(deadline==0L)down else maxOf(0L,deadline-now+999)))
            .put("count",counter).put("alerts",prefs.getBoolean("alerts",true))
            .put("brightness",brightness.takeIf{it in 0..255}?.let{it*100/255})
            .put("vol",audio.getStreamVolume(3)*100/maxOf(1,audio.getStreamMaxVolume(3)))
        for(k in listOf("size","color","opacity","theme","anim","warn"))o.put(k,pref(k))
        val f=sampleFrame
        o.put("fps",f?.fps).put("low",f?.low).put("ms",f?.ms).put("trace",JSONArray(samples))
            .put("meter",meterMessage()).put("enabled",framesLink.enabled).put("target",target)
            .put("sound",audio.getStreamVolume(3)).put("maxSound",audio.getStreamMaxVolume(3))
            .put("quiet",prefs.getBoolean("quiet",false)).put("canDnd",dndGranted())
            .put("canWrite",Settings.System.canWrite(this))
            .put("rotation",Settings.System.getInt(contentResolver,Settings.System.ACCELEROMETER_ROTATION,1)==0)
            .put("text",prefs.getInt("text",1))
        return o.put("pill",prefs.getBoolean("pill",true))
    }
    private fun sync(full:Boolean=false) {
        updatePill()
        if(ready && opened) web?.evaluateJavascript(if(full)"change(${state()},${list()})" else "update(${state()})",null)
    }
    private fun command(s:String) {
        val now=SystemClock.elapsedRealtime()
        val n=s.takeLastWhile{it.isDigit()}.toIntOrNull()?:0
        when(s) {
            "fps"->{
                if(framesLink.enabled){
                    framesLink.close()
                    polling.removeCallbacks(poll)
                    choose(target)
                } else {
                    framesLink.request()
                    poll.run()
                }
            }
            "dnd"->toggleDnd()
            "rotate"->toggleRotation()
            "minus","plus"->runCatching{audio.adjustStreamVolume(3,if(s=="plus")1 else -1,0)}.onFailure{notice="Volume unavailable"}

            "pill"->{prefs.edit().putBoolean("pill",!prefs.getBoolean("pill",true)).apply();showPill()}
            "hide" -> return render(false)
            "stop" -> return stopSelf()
            "watch"->if(started==null)started=now else {saved=elapsed();started=null}
            "count"->counter++
            "reset0"->{started=null;saved=0}
            "reset1"->{alarm.removeCallbacksAndMessages(null);deadline=0;down=600000}
            "reset2"->counter=0
            "down"->{
                alarm.removeCallbacksAndMessages(null)
                if(deadline!=0L){down=maxOf(0L,deadline-now);deadline=0}
                else {
                    if(down==0L)down=600000
                    deadline=now+down
                    alarm.postDelayed({down=0;deadline=0;note("GamePulse countdown finished")},down)
                }
            }
            "alerts"->prefs.edit().putBoolean("alerts",!prefs.getBoolean("alerts",true)).apply()
            "side0","side1"->{right=n==1;prefs.edit().putBoolean("right",right).apply();return render(false)}
            "mode0","mode1","mode2"->{mode=Profile.values()[n];prefs.edit().putString("profile",mode.name).apply()}
            else -> {
                val k=s.takeWhile { it.isLetter() }
                when(k){
                    "tab"->{tab=n.coerceIn(0,7);return}
                    "game","star"->{
                        val pkg=games.getOrNull(n)?.second?:return
                        if(k=="star")prefs.edit().putBoolean("star$pkg",!prefs.getBoolean("star$pkg",false)).apply()
                        else {
                            choose(pkg)
                            prefs.edit().putLong("last$pkg",System.currentTimeMillis()).apply()
                            notice="FPS target selected"
                        }
                    }
                    "vol"->runCatching{audio.setStreamVolume(3,n.coerceIn(0,audio.getStreamMaxVolume(3)),0)}.onFailure{notice="Volume unavailable"}
                    "light"->{
                        if(Settings.System.canWrite(this)) runCatching {
                            Settings.System.putInt(contentResolver,Settings.System.SCREEN_BRIGHTNESS,n.coerceIn(10,255))
                        }.onFailure{notice="Brightness unavailable"}
                        else notice="Brightness requires Android write-settings access."
                    }
                    "text"->prefs.edit().putInt("text",n.coerceIn(0,2)).apply()
                    "size","opacity","color","anim","theme","warn"->{
                        prefs.edit().putInt(k,n.coerceIn(0,100)).apply()
                        if(k=="opacity")place()
                    }
                }
            }
        }
        sync(true)
        if(notice.isNotEmpty()){
            web?.evaluateJavascript("hint(${JSONObject.quote(notice)})",null)
            notice=""
        }
    }
    @SuppressLint("SetJavaScriptEnabled")
    private fun render(show:Boolean) {
        opened=show
        generation++
        main.removeCallbacksAndMessages(null)

        removePill()
        root.removeAllViews()
        ready=false
        web?.destroy()
        web=null
        place()
        if(!show){root.addView(handle(),-1,-1);showPill();return}
        cpu=null;gpu=null;lastBytes=-1L
        val view=runCatching{WebView(windowContext)}.getOrElse {
            note("Android System WebView unavailable")
            return render(false)
        }
        web=view
        view.apply {
            setBackgroundColor(Color.TRANSPARENT)
            settings.apply {
                javaScriptEnabled=true
                allowFileAccess=false
                allowContentAccess=false
                blockNetworkLoads=true
                textZoom=100
            }
            isVerticalScrollBarEnabled=false
            isHorizontalScrollBarEnabled=false
            addJavascriptInterface(object {
                @JavascriptInterface fun send(cmd:String) {
                    if(cmd.matches(Regex("[a-z]{2,14}[0-9]{0,4}"))) main.post {
                        if(web===view && ready) runCatching{command(cmd)}.onFailure{note("Control unavailable")}
                    }
                }
            },"Pulse")
            webViewClient=object:WebViewClient(){
                override fun shouldOverrideUrlLoading(v:WebView,r:WebResourceRequest)=true
                override fun onPageFinished(v:WebView,url:String){
                    if(web!==v)return
                    ready=true
                    v.evaluateJavascript("ready(${state()},${list()},$tab)",null)
                    if(pref("anim")!=0 && mode==Profile.NORMAL) {
                        v.translationX=params.width*(if(this@Hud.right)1f else -1f)
                        v.animate().translationX(0f).setDuration(if(pref("anim")==2)105L else 180L).start()
                    }
                }
            }
        }
        root.addView(view,-1,-1)
        showPill()
        view.loadDataWithBaseURL("https://gamepulse.invalid/",html,"text/html","utf-8",null)
        sample(generation)
        tick.run()
    }
    private val tick=object:Runnable{
        override fun run(){
            if(!opened)return
            if(tab==2||tab==5)sync()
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
        voltage=registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_VOLTAGE,0)?:0
        if((temp?:0)>peak){
            peak=temp?:0
            if(peak>=pref("warn") && prefs.getBoolean("alerts",true))note("Battery temperature $peak°C")
        }
        sync()
        Handler(worker.looper).post {
            val a=capacity(this,true)
            val b=capacity(this,false)
            main.post {
                if(token==generation && opened) {
                    cpu=a;gpu=b
                    sync()
                    main.postDelayed({ sample(token) },mode.interval)
                }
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
        intent?.getStringExtra("game")?.let{choose(it)}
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
        Handler(worker.looper).post {
            val found=packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
                .filter{ it.activityInfo.applicationInfo.category==android.content.pm.ApplicationInfo.CATEGORY_GAME }
                .distinctBy{it.activityInfo.packageName}.map{it.loadLabel(packageManager).toString() to it.activityInfo.packageName}
            main.post { games.addAll(found);sync(true) }
        }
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
        framesLink.close()
        polling.removeCallbacksAndMessages(null)
        generation++
        opened=false
        attached=false
        main.removeCallbacksAndMessages(null)
        removePill()
        alarm.removeCallbacksAndMessages(null)
        if(::root.isInitialized)root.removeAllViews()
        web?.destroy()
        if(worker.isAlive) worker.quitSafely()
        if(::root.isInitialized && root.isAttachedToWindow) wm.removeView(root)
        super.onDestroy()
    }
}
