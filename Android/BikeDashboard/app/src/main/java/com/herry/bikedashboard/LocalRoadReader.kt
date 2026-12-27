package com.herry.bikedashboard

import android.os.SystemClock
import net.osmand.ResultMatcher
import net.osmand.binary.BinaryMapIndexReader
import net.osmand.binary.RouteDataObject
import net.osmand.plus.OsmandApplication
import net.osmand.util.MapUtils
import com.herry.bikedashboard.v3.LocalRoadGeometry
import com.herry.bikedashboard.v3.RouteGeometry
import com.herry.bikedashboard.v3.V3Protocol
import java.io.RandomAccessFile
import kotlin.math.*

/** Reads already-downloaded OBF files with an independent file handle, never
 * the routing engine's mutable reader. Called off the UI/GATT thread. No
 * networking and no route calculation. */
class LocalRoadReader(private val app:OsmandApplication) {
    data class Result(val segments:List<V3Protocol.Segment>,val status:String)
    fun read(center:RouteGeometry.Point,bearing:Int?=null):Result {
        if(!center.valid())return Result(emptyList(),"Map position unavailable")
        // Match existing route preview exactly: north-up, 6m/pixel, marker 64,31.
        val radiusX=430.0/(111320.0*cos(Math.toRadians(center.lat)))
        val radiusY=(if(bearing==null)130.0 else 430.0)/110574.0
        if(abs(center.lon)+radiusX>=180||abs(center.lat)+radiusY>=85)return Result(emptyList(),"Map edge unavailable")
        val l=MapUtils.get31TileNumberX(center.lon-radiusX)
        val r=MapUtils.get31TileNumberX(center.lon+radiusX)
        val t=MapUtils.get31TileNumberY(center.lat+radiusY)
        val b=MapUtils.get31TileNumberY(center.lat-radiusY)
        val start=SystemClock.elapsedRealtime()
        val builder=LocalRoadGeometry.Builder(center,bearing)
        var visited=0;var vertices=0;var files=0;var blocks=0
        val main= setOf("motorway","trunk","primary","secondary","tertiary")
        val allowed=main+setOf("motorway_link","trunk_link","primary_link","secondary_link","tertiary_link",
            "unclassified","residential","living_street","service","road","track")
        fun budget()=visited>=500||vertices>=5000||blocks>=20||SystemClock.elapsedRealtime()-start>1600
        // Shallow metadata only for matching files; never read route data with this handle.
        val candidates=app.getResourceManager().getFileReaders().mapNotNull { resource ->
            resource.getShallowReader()?.takeIf { !it.isBasemap()&&it.containsRouteData(l,t,r,b,16) }?.getFile()
        }.distinct().take(3)
        for(file in candidates) {
            if(budget())break
            RandomAccessFile(file,"r").use { raf ->
                val reader=BinaryMapIndexReader(raf,file)
                try{
                    files++
                    for(reg in reader.getRoutingIndexes()){
                        if(budget())break
                        val matcher=object:ResultMatcher<RouteDataObject> {
                            override fun publish(o:RouteDataObject):Boolean {
                                visited++
                                val type=o.getHighway()
                                if(type in allowed) {
                                    val len=o.getPointsLength()
                                    for(i in 1 until len) {
                                        if(vertices++>=5000||SystemClock.elapsedRealtime()-start>1600)break
                                        builder.add(MapUtils.get31LatitudeY(o.getPoint31YTile(i-1)),MapUtils.get31LongitudeX(o.getPoint31XTile(i-1)),
                                            MapUtils.get31LatitudeY(o.getPoint31YTile(i)),MapUtils.get31LongitudeX(o.getPoint31XTile(i)),type in main)
                                    }
                                }
                                return false
                            }
                            override fun isCancelled()=visited>=500||vertices>=5000||SystemClock.elapsedRealtime()-start>1600
                        }
                        val req=BinaryMapIndexReader.buildSearchRouteRequest(l,r,t,b,matcher)
                        val sub=reader.searchRouteIndexTree(req,reg.getSubregions())
                        for(block in sub.take((20-blocks).coerceAtLeast(0))) {
                            if(budget())break
                            blocks++
                            reader.loadRouteIndexData(arrayListOf(block),matcher)
                        }
                    }
                } finally { reader.close() }
            }
        }
        val roads=builder.roads()
        return Result(roads,if(files==0)"Download offline regional map" else if(roads.isEmpty())"No local roads found" else "OSM roads: ${roads.size} segments (${if(bearing==null)"north-up" else "course-up"})")
    }
}
