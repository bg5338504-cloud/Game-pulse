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

private val lime=0xffff5361.toInt()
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
    private var battery:Int?=null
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
        b.setTextColor(if(title.startsWith("▶"))base else Color.WHITE)
        b.background=GradientDrawable().apply { setColor(if(title.startsWith("▶")) lime else panel); cornerRadius=dp(12).toFloat() }
        b.setPadding(dp(14),0,dp(14),0)
        b.setOnClickListener { action(b) }
        addView(b,LinearLayout.LayoutParams(-2,dp(44)).apply {
            setMargins(dp(3),dp(3),dp(3),dp(3))
        })
    }
    private val launchHandler=Handler(Looper.getMainLooper())
    private var pending:String?=null
    private var awaiting=false
    private var opening=false
    private lateinit var indicator:TextView
    private fun updateIndicator() {
        indicator.text=when {
            Hud.attached -> "●  HUD ACTIVE"
            opening -> "OPENING HUD"
            !Settings.canDrawOverlays(this) -> "HUD PERMISSION"
            else -> "○  HUD READY"
        }
        indicator.setTextColor(if(Hud.attached) lime else muted)
    }
    override fun onResume() {
        super.onResume()
        updateIndicator()
        if(awaiting) {
            awaiting=false
            val pkg=pending
            pending=null
            if(Settings.canDrawOverlays(this)) launch(pkg)
            else if(pkg!=null) withoutHud(pkg)
            else note("Overlay permission is off")
        }
    }
    override fun onPause() {
        launchHandler.removeCallbacksAndMessages(null)
        opening=false
        super.onPause()
    }
    private fun play(pkg:String) {
        packageManager.getLaunchIntentForPackage(pkg)?.let { open(it) } ?: note("Game unavailable")
    }
    private fun withoutHud(pkg:String) {
        AlertDialog.Builder(this).setTitle("HUD unavailable")
            .setMessage("GamePulse couldn't attach the overlay. Open the game without it?")
            .setNegativeButton("Cancel",null).setPositiveButton("Open game") { _,_->play(pkg) }.show()
    }
    private fun launch(pkg:String?) {
        if(opening) return
        if(!Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this).setTitle("Show GamePulse over games?")
                .setMessage("Select GamePulse in Display over other apps and allow access. Return here to continue. Pull the red edge inward to open. It stays active until stopped.")
                .setPositiveButton("Open settings") { _,_ ->
                    pending=pkg
                    awaiting=true
                    runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
                        .onFailure { awaiting=false; note("Open Display over other apps in Settings") }
                }.setNegativeButton("Cancel",null).apply {
                    if(pkg!=null) setNeutralButton("Play without HUD") { _,_->play(pkg) }
                }.show()
            return
        }
        opening=true
        updateIndicator()
        fun check(remaining:Int) {
            if(!opening) return
            if(!Hud.attached && remaining>0) {
                launchHandler.postDelayed({check(remaining-1)},100)
                return
            }
            opening=false
            updateIndicator()
            if(Hud.attached) { if(pkg!=null) play(pkg) }
            else if(pkg!=null) withoutHud(pkg)
            else note("HUD did not attach. Check overlay access.")
        }
        runCatching { startForegroundService(Intent(this,Hud::class.java).putExtra("game",pkg)) }
            .onSuccess { launchHandler.postDelayed({ check(30) },150) }
            .onFailure { check(0) }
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
        window.setDecorFitsSystemWindows(false)
        scroll.setOnApplyWindowInsetsListener { v, ins ->
            val bars=ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom)
            ins
        }
        setContentView(scroll)
        scroll.requestApplyInsets()
        val bar=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        body.addView(bar)
        fun badge(title:String,size:Float,tint:Int)=TextView(this).apply {
            text=title; textSize=size; setTextColor(tint)
            setTypeface(Typeface.DEFAULT_BOLD,Typeface.BOLD_ITALIC)
            setPadding(dp(9),dp(4),dp(9),dp(4))
        }
        val heading=badge("◢  GAMEPULSE",21f,lime)
        bar.addView(heading,LinearLayout.LayoutParams(0,-2,1f))
        indicator=badge("",11f,muted)
        bar.addView(indicator)
        bar.addView(badge("V 06",11f,Color.WHITE))
        board=Board()
        body.addView(board,-1,dp(116))
        val controls=row()
        controls.apply {
            key("▶  Enable edge") { launch(null) }
            key("Stop HUD") {
                opening=false
                stopService(Intent(this@MainActivity,Hud::class.java))
            }
            key("Toolbox  ↓") { scroll.smoothScrollTo(0,body.height) }
            key("Test gauges") {
                demo=!demo
                it.text=if(demo)"Exit demo" else "Test gauges"
                heading.text=if(demo)"◢  SIMULATED" else "◢  GAMEPULSE"
                heading.setTextColor(if(demo)gold else lime)
                history.clear()
                handler.removeCallbacksAndMessages(null)
                sample()
            }
        }
        label("01    /    PLAY WITH HUD",12f,lime).letterSpacing=0.14f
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
                for((index,entry) in apps.withIndex()) {
                    val (name,pkg)=entry
                    val card=LinearLayout(this).apply {
                        gravity=Gravity.CENTER_VERTICAL
                        setPadding(dp(10),0,dp(8),0)
                        background=GradientDrawable(GradientDrawable.Orientation.TL_BR,
                            intArrayOf(listOf(0xff28453a,0xff30325a,0xff443144,0xff214252)[index%4].toInt(),panel))
                            .apply { cornerRadius=dp(14).toFloat();setStroke(dp(1),0x304f7280) }
                        setOnClickListener { launch(pkg) }
                        setOnLongClickListener { play(pkg); true }
                    }
                    val icon=ImageView(this)
                    runCatching { icon.setImageDrawable(packageManager.getApplicationIcon(pkg)) }
                    card.addView(icon,dp(43),dp(43))
                    val text=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
                    text.addView(badge(name,14f,Color.WHITE).apply { isSingleLine=true; ellipsize=android.text.TextUtils.TruncateAt.END })
                    text.addView(badge("PLAY   ›",10f,lime))
                    card.addView(text,LinearLayout.LayoutParams(0,-2,1f))
                    games.addView(card,LinearLayout.LayoutParams(dp(190),dp(72)).apply { setMargins(dp(4),0,dp(4),0) })
                }
            }
        }.start()
        label("Tap to play with HUD  •  Hold to launch without it  •  Swipe the red edge inward for tools")
        label("02    /    QUICK SETTINGS",12f,lime).letterSpacing=0.14f
        row().apply {
            key("Display") { open(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
            key("Audio") { open(Intent(Settings.ACTION_SOUND_SETTINGS)) }
            key("Network") { open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) }
            key("DND") { open(Intent("android.settings.ZEN_MODE_SETTINGS")) }
            key("↑  Home") { scroll.smoothScrollTo(0,0) }
        }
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
        if(intent.getBooleanExtra("voice",false)) { pitch=intent.getFloatExtra("pitch",1f);scroll.post { scroll.scrollTo(0,body.height) } }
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
        updateIndicator()
        battery=getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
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
            val d=resources.displayMetrics.density
            val w=width/d
            c.scale(d,d)
            val hero=w*.45f
            ink.shader=LinearGradient(0f,0f,hero,116f,0xff233849.toInt(),0xff122228.toInt(),Shader.TileMode.CLAMP)
            ink.style=Paint.Style.FILL
            c.drawRoundRect(4f,3f,hero-3,111f,14f,14f,ink)
            ink.shader=null
            fun text(s:String,x:Float,y:Float,size:Float,color:Int,center:Boolean=false) {
                ink.style=Paint.Style.FILL
                ink.color=color
                ink.textSize=size
                ink.typeface=Typeface.DEFAULT_BOLD
                ink.textAlign=if(center) Paint.Align.CENTER else Paint.Align.LEFT
                c.drawText(s,x,y,ink)
            }
            for(i in 0..4) {
                ink.strokeWidth=5f
                ink.color=0x253fedb4
                c.drawLine(hero-66+i*11,37f,hero-49+i*11,10f,ink)
            }
            text(if(demo)"DEMO   /   RAM" else "DEVICE   /   RAM",18f,22f,10f,muted)
            val ram=history.lastOrNull()
            val colors=listOf(muted,lime,gold,red)
            val tint=colors[status(ram,75,90)]
            text("${ram ?: "—"}%",17f,57f,31f,tint)
            text("↓  ${traffic ?: "—"} KiB/s",99f,54f,11f,muted)
            for(i in 0..2) {
                ink.strokeWidth=1f
                ink.color=0x2254b5dd
                c.drawLine(18f,69f+i*15,hero-18,69f+i*15,ink)
            }
            ink.strokeWidth=2f
            ink.color=tint
            for(i in 1 until history.size) {
                val step=(hero-36)/maxOf(1,history.size-1)
                c.drawLine(18+(i-1)*step,100-history[i-1]*.34f,18+i*step,100-history[i]*.34f,ink)
            }
            val cell=(w-hero)/3
            val values=if(demo) listOf(96,24,98) else listOf(temperature,battery,thermal)
            val names=if(demo) listOf("CPU","FPS","GPU") else listOf("BATTERY °C","CHARGE","THERMAL")
            for(i in values.indices) {
                val n=values[i]
                val x=hero+(i+.5f)*cell
                val level=if(demo) status(n,listOf(70,50,80)[i],listOf(90,30,95)[i],i==1)
                    else when(i) { 0->status(n,40,45);1->status(n,25,10,true);else->status(n,2,3) }
                val max=if(demo) listOf(100,120,100)[i] else listOf(60,100,6)[i]
                val r=minOf(cell*.38f,33f)
                ink.style=Paint.Style.FILL
                ink.color=panel
                c.drawRoundRect(x-cell/2+3,3f,x+cell/2-3,111f,14f,14f,ink)
                ink.style=Paint.Style.STROKE
                ink.strokeWidth=4f
                ink.strokeCap=Paint.Cap.ROUND
                val rect=RectF(x-r,62-r,x+r,62+r)
                ink.color=0xff323b46.toInt()
                c.drawArc(rect,135f,270f,false,ink)
                ink.color=colors[level]
                if(n!=null) c.drawArc(rect,135f,270f*(n.toFloat()/max).coerceIn(0f,1f),false,ink)
                text(names[i],x,19f,10f,muted,true)
                val suffix=if(demo) listOf("%","","%")[i] else listOf("°","%","/6")[i]
                text(if(n==null)"—" else "$n$suffix",x,68f,17f,colors[level],true)
                val desc=when {
                    !demo && i==2 -> listOf("Normal","Light","Moderate","Severe","Critical","Emergency","Shutdown").getOrElse(thermal){"N/A"}
                    i==1 && level==3 -> "Low"
                    else -> listOf("N/A","Normal","Watch","High")[level]
                }
                text(desc,x,101f,10f,colors[level],true)
            }
        }
    }
}
