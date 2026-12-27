package com.herry.bikedashboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SavedRide(
    val id:String, val started:Long, val ended:Long, val meters:Int,
    val seconds:Int, val average:Int?, val maximum:Int?, val reason:String
)

/** Local summary history, not a route/location database.
 * A pending recording is periodically checkpointed; process death recovers
 * only the last persisted sample, marked interrupted. No test records. */
class RideHistory(context:Context) {
    private val prefs=context.getSharedPreferences("v3_ride_history",Context.MODE_PRIVATE)
    private fun encode(r:SavedRide)=JSONObject().apply {
        put("id",r.id);put("start",r.started);put("end",r.ended)
        put("m",r.meters);put("s",r.seconds)
        put("avg",r.average ?: JSONObject.NULL);put("max",r.maximum ?: JSONObject.NULL)
        put("reason",r.reason)
    }
    private fun decode(o:JSONObject)=SavedRide(o.getString("id"),o.getLong("start"),
        o.getLong("end"),o.getInt("m"),o.getInt("s"),if(o.isNull("avg"))null else o.getInt("avg"),
        if(o.isNull("max"))null else o.getInt("max"),o.getString("reason"))
    fun all():List<SavedRide> {
        val a=runCatching { JSONArray(prefs.getString("history","[]")) }.getOrElse { JSONArray() }
        return (0 until a.length()).mapNotNull { i -> runCatching{decode(a.getJSONObject(i))}.getOrNull() }
    }
    private fun pending():SavedRide?=prefs.getString("pending",null)?.let { runCatching { decode(JSONObject(it)) }.getOrNull() }
    fun begin(now:Long):SavedRide? {
        if(pending()!=null)return null
        val r=SavedRide(UUID.randomUUID().toString(),now,now,0,0,null,null,"Recording")
        return if(prefs.edit().putString("pending",encode(r).toString()).commit())r else null
    }
    private fun updated(original:SavedRide,reading:RideReading,now:Long,reason:String)=original.copy(
        ended=maxOf(original.started,now), meters=reading.meters, seconds=reading.seconds,
        average=reading.average, maximum=reading.maximum, reason=reason)
    fun checkpoint(original:SavedRide,reading:RideReading,now:Long):Boolean {
        if(pending()?.id!=original.id||reading.status.startsWith("TEST",true)||reading.status.startsWith("BENCH",true))return false
        return prefs.edit().putString("pending",encode(updated(original,reading,now,"Recording")).toString()).commit()
    }
    private fun append(r:SavedRide):Boolean {
        val records=(listOf(r)+all().filter { it.id!=r.id }).take(100)
        val a=JSONArray();records.forEach { a.put(encode(it)) }
        return prefs.edit().putString("history",a.toString()).remove("pending").commit()
    }
    fun finish(original:SavedRide,reading:RideReading,now:Long,reason:String):Boolean {
        if(pending()?.id!=original.id||reading.status.startsWith("TEST",true)||reading.status.startsWith("BENCH",true))return false
        return append(updated(original,reading,now,reason))
    }
    fun recover():Boolean {
        val r=pending() ?: return true
        return append(r.copy(reason="Interrupted — last checkpoint"))
    }
    fun clear():Boolean=pending()==null&&prefs.edit().remove("history").commit()
}
