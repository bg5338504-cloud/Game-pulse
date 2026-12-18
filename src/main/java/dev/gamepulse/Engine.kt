package dev.gamepulse

import android.content.Context
import android.os.Build
import android.os.health.SystemHealthManager
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class Profile(val title:String,val interval:Long,val detail:String) {
    PERFORMANCE("Performance",2000,"Reduced HUD work  •  2 s samples, no animation"),
    NORMAL("Normal",1000,"Live dashboard  •  1 s samples"),
    SAVER("Battery Saver",5000,"Low power HUD  •  5 s samples, no animation")
}
internal fun pull(dx:Float,dy:Float,right:Boolean):Boolean =
    (if(right) -dx else dx)>=30f && abs(dx)>abs(dy)*1.25f

// Public API 36 methods only. Compile against API 35 and keep older devices usable.
internal fun capacity(context:Context, cpu:Boolean):Int? {
    if(Build.VERSION.SDK_INT<36) return null
    return runCatching {
        val target=context.getSystemService(SystemHealthManager::class.java) ?: return null
        val name=if(cpu) "getCpuHeadroom" else "getGpuHeadroom"
        val fn=SystemHealthManager::class.java.methods.first { it.name==name && it.parameterCount==1 }
        (fn.invoke(target,*arrayOfNulls<Any>(1)) as Float).takeIf { it in 0f..100f }?.roundToInt()
    }.getOrNull()
}
