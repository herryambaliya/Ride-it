package com.herry.bikedashboard

import com.herry.bikedashboard.v3.RouteGeometry.Point
import com.herry.bikedashboard.v3.ValhallaRoute
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Private, opt-in public-demo pilot. Route requests only; no GPS streaming,
 * no account, no API key, no automatic retries, no location logs. */
internal object ValhallaClient {
    private const val ENDPOINT="https://valhalla1.openstreetmap.de/route"
    private const val MAX_BYTES=8*1024*1024
    class Failure(val reason:String):Exception(reason)
    fun fetch(start:Point,end:Point):ValhallaRoute {
        val locations=JSONArray().put(JSONObject().put("lat",start.lat).put("lon",start.lon).put("type","break"))
            .put(JSONObject().put("lat",end.lat).put("lon",end.lon).put("type","break"))
        val payload=JSONObject().put("locations",locations).put("costing","motorcycle")
            .put("units","kilometers").put("language","en-US").put("format","json")
        val url=URL(ENDPOINT+"?json="+URLEncoder.encode(payload.toString(),"UTF-8"))
        val c=url.openConnection() as HttpURLConnection
        try {
            c.connectTimeout=12000
            c.readTimeout=35000
            c.instanceFollowRedirects=false
            c.useCaches=false
            c.requestMethod="GET"
            c.setRequestProperty("Accept","application/json")
            c.setRequestProperty("X-Client-Id","Ride-it-PrivatePilot")
            c.setRequestProperty("User-Agent","Ride-it-PrivatePilot/3.3")
            val status=c.responseCode
            if(status!=200)throw Failure(when(status){
                429->"HTTP 429 — rate limited; wait before retrying"
                400,422->"HTTP $status — no suitable route or invalid request"
                else->"HTTP $status — route request failed"
            })
            val bytes=c.inputStream.use { stream ->
                val o=ByteArrayOutputStream()
                val buffer=ByteArray(8192)
                while(true){
                    val n=stream.read(buffer)
                    if(n<0)break
                    if(o.size()+n>MAX_BYTES)throw Failure("Route response too large")
                    o.write(buffer,0,n)
                }
                o.toByteArray()
            }
            return try{parse(String(bytes,StandardCharsets.UTF_8),start,end)}
            catch(e:Failure){throw e}
            catch(e:Exception){throw Failure("Invalid or unsupported engine response")}
        } finally {c.disconnect()}
    }

    internal fun parse(data:String,start:Point,end:Point):ValhallaRoute {
        val root=JSONObject(data)
        val trip=root.getJSONObject("trip")
        if(trip.getInt("status")!=0 || trip.getString("units")!="kilometers")throw Failure("Engine did not return a successful metric route")
        val summary=trip.getJSONObject("summary")
        val legs=trip.getJSONArray("legs")
        if(legs.length()!=1)throw Failure("Expected one route leg")
        val leg=legs.getJSONObject(0)
        val shape=ValhallaRoute.decode(leg.getString("shape"))
        val raw=leg.getJSONArray("maneuvers")
        if(raw.length() !in 2..20000)throw Failure("Missing or oversized maneuver list")
        val steps=ArrayList<ValhallaRoute.Step>(raw.length())
        for(i in 0 until raw.length()) {
            val m=raw.getJSONObject(i)
            val type=m.getInt("type")
            val names=m.optJSONArray("street_names")
            val road=names?.let { array -> (0 until array.length()).mapNotNull { array.optString(it).takeIf { name->name.isNotBlank() } }
                .joinToString(" / ").takeIf { it.isNotBlank() } }
            var exit:String?=null
            if(type==26||type==27){
                exit=m.optInt("roundabout_exit_count",0).takeIf{it in 1..999}?.toString()
            } else if(type in 17..21) {
                val signs=m.optJSONObject("sign")?.optJSONArray("exit_number_elements")
                exit=signs?.optJSONObject(0)?.optString("text")?.trim()?.uppercase(Locale.ROOT)
                    ?.takeIf{it.matches(Regex("[1-9][0-9]{0,2}[A-Z]?"))}
            }
            steps.add(ValhallaRoute.Step(type,m.getInt("begin_shape_index"),m.getInt("end_shape_index"),
                m.getDouble("time"),m.optString("instruction"),road,exit))
        }
        return try { ValhallaRoute(shape,steps,summary.getDouble("length")*1000,summary.getDouble("time"),start,end) }
        catch(e:IllegalArgumentException){throw Failure(e.message ?: "Route failed validation")}
    }
}
