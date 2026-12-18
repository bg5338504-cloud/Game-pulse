package dev.gamepulse

import android.app.*
import android.content.*
import android.content.pm.ApplicationInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*

private val lime=0xffb5f54b.toInt()
private val red=0xffff6269.toInt()
private val gold=0xffffc257.toInt()
private val muted=0xffadb7c4.toInt()
private val panel=0xff181e25.toInt()
private val base=0xff0b1015.toInt()

internal fun status(value:Int?, warn:Int, high:Int, reverse:Boolean=false):Int {
    if(value==null) return 0
    if(reverse) return if(value<high) 3 else if(value<warn) 2 else 1
    return if(value>=high) 3 else if(value>=warn) 2 else 1
}

class MainActivity:Activity() {
    private val handler=Handler(Looper.getMainLooper())
    private var demo=false
    private val history=mutableListOf<Int>()
    private var temperature:Int?=null
    private var thermal=0
    private var traffic:Long?=null
    private var lastBytes=-1L
    private var lastTime=0L
    private lateinit var board:Board
    private lateinit var body:LinearLayout
    private var player:MediaPlayer?=null
    private var pitch=1f
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun note(text:String)=Toast.makeText(this,text,Toast.LENGTH_SHORT).show()
    private fun open(intent:Intent) {
        runCatching { startActivity(intent) }.onFailure { note("Unavailable on this device") }
    }
    private fun label(text:String,size:Float=13f,color:Int=muted)=TextView(this).apply {
        this.text=text; textSize=size; setTextColor(color)
        setPadding(dp(8),dp(6),dp(8),dp(6))
    }.also { body.addView(it) }
    private fun row():LinearLayout {
        val scroll=HorizontalScrollView(this)
        val line=LinearLayout(this)
        scroll.addView(line)
        body.addView(scroll)
        return line
    }
    private fun LinearLayout.key(title:String,action:(Button)->Unit) {
        val b=Button(this@MainActivity)
        b.text=title; b.textSize=13f; b.isAllCaps=false
        b.setTextColor(lime)
        b.background=GradientDrawable().apply { setColor(panel); cornerRadius=dp(12).toFloat() }
        b.setPadding(dp(14),0,dp(14),0)
        b.setOnClickListener { action(b) }
        addView(b,LinearLayout.LayoutParams(-2,dp(44)).apply {
            setMargins(dp(3),dp(3),dp(3),dp(3))
        })
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val scroll=ScrollView(this)
        scroll.setBackgroundColor(base)
        body=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(10),dp(4),dp(10),dp(24))
        }
        scroll.addView(body)
        setContentView(scroll)
        val heading=label("GAMEPULSE    /    DEVICE",17f,lime)
        heading.letterSpacing=0.12f
        heading.setTypeface(Typeface.DEFAULT_BOLD)
        board=Board()
        body.addView(board,-1,dp(196))
        val hud=Intent(this,Hud::class.java)
        row().apply {
            key("Start HUD") {
                if(!Settings.canDrawOverlays(this@MainActivity)) {
                    note("Allow display over other apps, then tap Start HUD again")
                    open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))
                } else runCatching { startForegroundService(hud) }.onFailure { note("HUD unavailable") }
            }
            key("Stop HUD") { stopService(hud) }
            key("Test high load") {
                demo=!demo
                it.text=if(demo)"Exit demo" else "Test high load"
                heading.text=if(demo)"GAMEPULSE    /    SIMULATED DATA" else "GAMEPULSE    /    DEVICE"
                heading.setTextColor(if(demo)gold else lime)
                history.clear()
                handler.removeCallbacksAndMessages(null)
                sample()
            }
            key("Display") { open(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
            key("Audio") { open(Intent(Settings.ACTION_SOUND_SETTINGS)) }
            key("Network") { open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) }
            key("DND") { open(Intent("android.settings.ZEN_MODE_SETTINGS")) }
        }
        label("Tap the HUD for timer, counter and volume • Drag to move • N/A means no sensor data")
        label("GAME LIBRARY",14f,lime)
        val games=row()
        Thread {
            val apps=packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER),0)
                .filter { it.activityInfo.applicationInfo.category==ApplicationInfo.CATEGORY_GAME }
                .distinctBy { it.activityInfo.packageName }
                .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }.sortedBy { it.first }
            runOnUiThread {
                if(isDestroyed) return@runOnUiThread
                if(apps.isEmpty()) games.addView(TextView(this).apply {
                    text="No apps identified as games by Android"; setTextColor(muted)
                })
                for((name,pkg) in apps) games.key(name) {
                    packageManager.getLaunchIntentForPackage(pkg)?.let { open(it) } ?: note("Game unavailable")
                }
            }
        }.start()
        label("VOICE FX    /    LOCAL AUDIO ONLY",14f,lime)
        row().apply {
            key("Choose audio") {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*")
                    .addCategory(Intent.CATEGORY_OPENABLE),42)
            }
            for((name,value) in listOf("Deep" to 0.75f,"Original" to 1f,"High" to 1.35f)) key(name) {
                pitch=value
                if(player==null) note("Choose a recording first")
                else runCatching { player?.let { p -> p.playbackParams=p.playbackParams.setPitch(pitch) } }
                    .onFailure { note("Pitch unavailable") }
            }
            key("Stop") { releaseAudio() }
        }
        label("Plays your selected clip locally. Does not replace a game's microphone.")
    }
    private fun releaseAudio() { player?.release(); player=null }
    override fun onActivityResult(code:Int,result:Int,data:Intent?) {
        super.onActivityResult(code,result,data)
        if(code!=42 || result!=RESULT_OK) return
        val uri=data?.data ?: return
        releaseAudio()
        runCatching {
            val p=MediaPlayer()
            player=p
            p.setOnErrorListener { _,_,_ -> releaseAudio(); note("Unsupported audio"); true }
            p.setOnCompletionListener { releaseAudio() }
            p.setOnPreparedListener {
                if(player===it) runCatching {
                    it.playbackParams=it.playbackParams.setPitch(pitch)
                    it.start()
                }.onFailure { releaseAudio(); note("Playback unavailable") }
            }
            p.setDataSource(this,uri)
            p.prepareAsync()
        }.onFailure { releaseAudio(); note("Cannot open clip") }
    }
    override fun onStart() { super.onStart(); sample() }
    override fun onStop() {
        handler.removeCallbacksAndMessages(null)
        lastBytes=-1L
        releaseAudio()
        super.onStop()
    }
    private fun sample() {
        val mem=ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java)!!.getMemoryInfo(mem)
        history.add(if(demo)(90..98).random() else (100-mem.availMem*100/mem.totalMem).toInt())
        if(history.size>60) history.removeAt(0)
        temperature=if(demo)46 else registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE)?.takeUnless { it==Int.MIN_VALUE }?.div(10)
        thermal=getSystemService(PowerManager::class.java)!!.currentThermalStatus
        val bytes=android.net.TrafficStats.getTotalRxBytes()
        val now=SystemClock.elapsedRealtime()
        traffic=if(lastBytes>=0 && bytes>=lastBytes && now>lastTime) (bytes-lastBytes)*1000/(now-lastTime)/1024 else null
        lastBytes=bytes; lastTime=now
        board.invalidate()
        handler.postDelayed({sample()},1000)
    }
    private inner class Board:View(this@MainActivity) {
        val ink=Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c:Canvas) {
            val w=width.toFloat()
            val cell=w/5
            val d=resources.displayMetrics.density
            fun text(s:String,x:Float,y:Float,size:Float,color:Int) {
                ink.style=Paint.Style.FILL
                ink.color=color
                ink.textSize=size*d
                ink.textAlign=Paint.Align.CENTER
                c.drawText(s,x,y*d,ink)
            }
            val values=listOf(if(demo)96 else null,if(demo)24 else null,if(demo)98 else null,history.lastOrNull(),temperature)
            val names=listOf("CPU","FPS","GPU","RAM","BATTERY")
            val colors=listOf(muted,lime,gold,red)
            val levels=listOf("N/A","Normal","Elevated","High")
            for(i in values.indices) {
                val n=values[i]
                val level=status(n,listOf(70,50,80,75,40)[i],listOf(90,30,95,90,45)[i],i==1)
                val x=(i+0.5f)*cell
                val r=minOf(cell*0.36f,39*d)
                ink.color=panel
                ink.style=Paint.Style.FILL
                c.drawRoundRect(i*cell+3*d,0f,(i+1)*cell-3*d,118*d,12*d,12*d,ink)
                ink.style=Paint.Style.STROKE
                ink.strokeWidth=5*d
                ink.strokeCap=Paint.Cap.ROUND
                val rect=RectF(x-r,65*d-r,x+r,65*d+r)
                ink.color=0xff323b46.toInt()
                c.drawArc(rect,135f,270f,false,ink)
                ink.color=colors[level]
                if(n!=null) c.drawArc(rect,135f,270f*(n.toFloat()/listOf(100,120,100,100,60)[i]).coerceIn(0f,1f),false,ink)
                text(names[i],x,17f,11f,muted)
                text(if(n==null)"—" else "$n"+listOf("%","","%","%","°C")[i],x,71f,18f,colors[level])
                text(if(i==1 && level==3)"Low" else levels[level],x,108f,11f,colors[level])
            }
            text("RAM   /   60 samples",w*0.17f,139f,11f,muted)
            text("Thermal   "+listOf("Normal","Light","Moderate","Severe","Critical","Emergency","Shutdown").getOrElse(thermal){"N/A"},
                w*0.5f,139f,11f,if(thermal>=3)red else muted)
            text("RX   ${traffic ?: "—"} KiB/s",w*0.82f,139f,11f,muted)
            ink.strokeWidth=2*d
            for(i in 1 until history.size) {
                ink.color=colors[status(history[i],75,90)]
                c.drawLine(w*(59-history.size+i)/59,(194-history[i-1]*0.47f)*d,
                    w*(60-history.size+i)/59,(194-history[i]*0.47f)*d,ink)
            }
        }
    }
}
