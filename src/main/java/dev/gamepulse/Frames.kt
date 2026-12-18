package dev.gamepulse

import android.content.*
import android.os.*
import rikka.shizuku.Shizuku
import kotlin.math.roundToInt

internal data class FrameSample(val fps:Int,val low:Int,val ms:Double,val timestamp:Long)
internal fun frames(times:LongArray, now:Long):FrameSample? {
    val stamps=times.filter{it>0 && it<=now && it>=now-2_000_000_000L}.distinct().sorted()
    if(stamps.size<4 || now-stamps.last()>750_000_000L)return null
    val delta=stamps.zipWithNext {a,b->b-a}.sortedDescending()
    val mean=delta.average()
    if(mean<1_000_000)return null
    val worst=delta.take((delta.size+99)/100).average()
    return FrameSample((1e9/mean).roundToInt(),(1e9/worst).roundToInt(),
        (mean/100000).roundToInt()/10.0,stamps.last())
}
internal fun presentationTimes(lines:List<String>):LongArray =
    lines.mapNotNull{line->
        val row=line.trim().split(Regex("\\s+"))
        if(row.size==3)row[1].toLongOrNull()?.takeIf{it>0 && it!=Long.MAX_VALUE} else null
    }.toLongArray()

// Read-only Shizuku user service. Accepts a package name, never a command or layer argument.
class FrameReader:Binder() {
    private fun dump(vararg args:String):List<String> {
        val p=ProcessBuilder(listOf("/system/bin/dumpsys","-t","2","SurfaceFlinger")+args)
            .redirectErrorStream(true).start()
        return try { p.inputStream.bufferedReader().useLines{it.take(4096).toList()} }
        finally {p.destroy()}
    }
    private var cached:String?=null
    private fun collect(pkg:String):LongArray {
        if(!pkg.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")))return longArrayOf()
        fun eligible(s:String)=s.contains(pkg+"/") && s.contains("SurfaceView") && !s.contains("Background")
        fun read(s:String)=presentationTimes(dump("--latency",s))
        cached?.takeIf(::eligible)?.let{ val t=read(it);if(frames(t,System.nanoTime())!=null)return t }
        cached=null
        val layers=dump("--list").filter(::eligible).sortedByDescending{it.contains("BLAST")}.take(4)
        for(s in layers){
            val t=read(s)
            if(frames(t,System.nanoTime())!=null){cached=s;return t}
        }
        return longArrayOf()
    }
    override fun onTransact(code:Int,data:Parcel,reply:Parcel?,flags:Int):Boolean {
        if(code==16777115) kotlin.system.exitProcess(0)
        if(code!=1 || reply==null)return super.onTransact(code,data,reply,flags)
        data.enforceInterface("dev.gamepulse.frames")
        val times=runCatching{collect(data.readString().orEmpty())}.getOrDefault(longArrayOf())
        reply.writeNoException()
        reply.writeLongArray(times)
        return true
    }
}
internal class FrameLink(private val context:Context):ServiceConnection {
    private val args=Shizuku.UserServiceArgs(ComponentName(context,FrameReader::class.java))
        .processNameSuffix("meter").daemon(false).version(6)
    @Volatile private var reader:IBinder?=null
    private var bound=false
    private var requestedAt=0L
    var enabled=false
    var message="Tap to connect FPS"
    fun connect() {
        if(!enabled)return
        runCatching {
            if(!Shizuku.pingBinder()){message="Shizuku is not running";reader=null;bound=false;return}
            if(Shizuku.checkSelfPermission()!=0){message="Shizuku approval needed";return}
            if(reader?.isBinderAlive==true)return
            if(bound && SystemClock.elapsedRealtime()-requestedAt<10000)return
            message="Connecting…"
            requestedAt=SystemClock.elapsedRealtime()
            Shizuku.bindUserService(args,this)
            bound=true
        }.onFailure{message="FPS service unavailable"}
    }
    fun request() {
        enabled=true
        runCatching {
            if(Shizuku.pingBinder() && Shizuku.checkSelfPermission()!=0)Shizuku.requestPermission(61)
            connect()
        }.onFailure{message="Permission unavailable"}
    }
    override fun onServiceConnected(name:ComponentName,binder:IBinder){reader=binder}
    override fun onServiceDisconnected(name:ComponentName){reader=null;bound=false}
    fun sample(pkg:String):FrameSample? {
        val service=reader?:return null
        val data=Parcel.obtain()
        val reply=Parcel.obtain()
        return try {
            data.writeInterfaceToken("dev.gamepulse.frames")
            data.writeString(pkg)
            service.transact(1,data,reply,0)
            reply.readException()
            frames(reply.createLongArray()?:longArrayOf(),System.nanoTime())
        }catch(_:Exception){null}finally{data.recycle();reply.recycle()}
    }
    fun connected()=reader?.isBinderAlive==true
    fun close(){
        enabled=false
        if(bound)runCatching{Shizuku.unbindUserService(args,this,true)}
        reader=null;bound=false;message="Tap to connect FPS"
    }
}
