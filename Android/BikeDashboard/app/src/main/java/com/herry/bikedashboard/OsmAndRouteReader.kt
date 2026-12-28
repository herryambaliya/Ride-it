package com.herry.bikedashboard

import android.os.SystemClock
import net.osmand.Location
import net.osmand.plus.OsmandApplication
import net.osmand.plus.OsmAndLocationProvider
import net.osmand.plus.routing.NextDirectionInfo
import net.osmand.plus.routing.RouteDirectionInfo
import net.osmand.plus.routing.RouteCalculationResult
import net.osmand.plus.simulation.SimulationProvider
import com.herry.bikedashboard.v3.FixFreshness
import com.herry.bikedashboard.v3.NavigationFixPolicy
import com.herry.bikedashboard.v3.OsmAndFields
import com.herry.bikedashboard.v3.RouteGeometry
import com.herry.bikedashboard.v3.V3Protocol
import com.herry.bikedashboard.v3.V3Protocol.*
import java.util.Calendar

data class EngineReading(
    val snapshot: Snapshot = Snapshot.status(State.IDLE,false),
    val message: String = "Open the map to start navigation",
    val instruction: String? = null,
    val currentRoad: String? = null,
    val nextRoad: String? = null,
    val fullLanes: String? = null,
    val profile: String? = null,
    val revision: String = "idle",
    val routeInProgress: Boolean = false,
    val mapAnchor: RouteGeometry.Point? = null,
    val mapBearing: Int? = null
)

/** Reads the in-process OsmAnd SDK, using the same next-turn calls as its
 * NextTurnWidget and SecondNextTurnWidget. All calls run on the main looper.
 * A real position is required before displaying live guidance. */
class OsmAndRouteReader(private val app: OsmandApplication, private val gps: GpsTracker) {
    private val freshness = FixFreshness(NavigationFixPolicy.MAX_AGE_MS)
    private var lastBridgedNanos=0L
    private var lastSourceKey=""
    private var lastSourceLog=0L

    private fun fixReason(fix:Location?, precise:Boolean, enabled:Boolean): String {
        val now=System.currentTimeMillis()
        val age=if(fix!=null && fix.getTime()>0 && now>=fix.getTime()) now-fix.getTime() else -1L
        val reason=NavigationFixPolicy.rejection(precise,enabled,fix!=null,
            fix?.getProvider(), !SimulationProvider.isNotSimulatedLocation(fix),
            false,fix?.hasAccuracy()==true,fix?.getAccuracy() ?: Float.NaN,age)
        if(reason=="OK" && fix!=null && !freshness.observe(fix.getTime(),now,SystemClock.elapsedRealtime()))
            return "STALE_CLOCK"
        return reason
    }

    private fun logSource(reason:String, fix:Location?, raw:GpsTracker.RouteFix, profile:String?) {
        val now=SystemClock.elapsedRealtime()
        val key="$reason/${fix?.getProvider()}/${raw.reason}"
        if(key!=lastSourceKey || now-lastSourceLog>=10000L) {
            val age=fix?.let { System.currentTimeMillis()-it.getTime() }
            val accuracy=fix?.takeIf { it.hasAccuracy() }?.getAccuracy()
            NavDiagnostics.log("NAV_SOURCE engine=$reason provider=${fix?.getProvider() ?: "-"} accuracy=${accuracy ?: "-"} ageMs=${age ?: "-"} profile=$profile sdkSource=${app.getSettings().LOCATION_SOURCE.get()} phone={${raw.detail}}")
            lastSourceKey=key;lastSourceLog=now
        }
    }
    private var priorSimulated = false
    private var lastGeometryReport=""
    private var arrivedAt:Long?=null
    private var lastException: String? = null

    private fun status(state: State, message: String, synthetic: Boolean = false,
                       inProgress: Boolean = false, profile: String? = null) =
        EngineReading(Snapshot.status(state,synthetic),message,profile=profile,
            revision=state.name,routeInProgress=inProgress)

    fun read(): EngineReading {
        try {
            val r = readChecked()
            lastException=null
            return r
        } catch(e: Exception) {
            val msg=e.javaClass.simpleName
            if(lastException!=msg)NavDiagnostics.log("OSMAND SOURCE ERROR: $msg: ${e.message}")
            lastException=msg
            return status(State.SOURCE,"Routing engine unavailable: $msg",inProgress=true)
        } catch(e: LinkageError) {
            val msg=e.javaClass.simpleName
            if(lastException!=msg)NavDiagnostics.log("OSMAND SDK ERROR: $msg: ${e.message}")
            lastException=msg
            return status(State.SOURCE,"Incompatible OsmAnd SDK binary: $msg",inProgress=true)
        }
    }

    private fun readChecked(): EngineReading {
        if(app.isApplicationInitializing())return status(State.IDLE,"Initializing offline map engine")
        val helper=app.getRoutingHelper()
        val profile=helper.getAppMode()?.getStringKey()
        val sdkSim=app.getLocationProvider().getLocationSimulation().isRouteAnimating()
        if(sdkSim!=priorSimulated){freshness.reset();priorSimulated=sdkSim}
        if(helper.isRouteWasFinished() && !helper.isFollowingMode() && !helper.isRoutePlanningMode()) {
            freshness.reset()
            val now=SystemClock.elapsedRealtime()
            val since=arrivedAt ?: now.also { arrivedAt=it }
            return if(now-since<=15000L) status(State.ARRIVED,"Destination reached",sdkSim,profile=profile)
                else status(State.IDLE,"Destination reached — start a new route",profile=profile)
        }
        arrivedAt=null
        if(helper.isPauseNavigation()) {
            freshness.reset()
            return status(State.WAIT,"Navigation paused",sdkSim,true,profile)
        }
        if(!helper.isFollowingMode() && !sdkSim) {
            freshness.reset()
            return status(State.IDLE,if(helper.isRoutePlanningMode()) "Route preview — press Start in the map" else "Start navigation in the map",inProgress=helper.isRoutePlanningMode(),profile=profile)
        }
        val precise=OsmAndLocationProvider.hasFineLocationPermission(app)
        val enabled=app.getLocationProvider().isGPSEnabled()
        var fix=helper.getLastFixedLocation()
        if(!sdkSim) {
            val raw=gps.routeFix()
            var reason=if(raw.reason=="NOT_REAL") "NOT_REAL" else fixReason(fix,precise,enabled)
            val candidate=raw.location
            if(candidate!=null && candidate.time in (System.currentTimeMillis()-NavigationFixPolicy.MAX_AGE_MS)..System.currentTimeMillis() && NavigationFixPolicy.shouldBridge(helper.isFollowingMode(),
                    helper.isPauseNavigation(),sdkSim,reason=="OK",raw.reason=="OK",
                    candidate.time,fix?.getTime() ?: 0L,candidate.elapsedRealtimeNanos,lastBridgedNanos)
                && !helper.isRouteBeingCalculated()) {
                // Same RoutingHelper entry point the SDK uses for following mode.
                // Only update from a genuinely new real phone fix; don't inject into SDK
                // simulation or log the position a second time via the tracking service.
                lastBridgedNanos=candidate.elapsedRealtimeNanos
                try {
                    val converted=OsmAndLocationProvider.convertLocation(candidate,app)
                    if(converted!=null) {
                        helper.setCurrentLocation(converted,app.getSettings().SNAP_TO_ROAD.get())
                        fix=helper.getLastFixedLocation()
                        val after=fixReason(fix,precise,enabled)
                        NavDiagnostics.log("NAV_BRIDGE before=$reason after=$after")
                        reason=after
                    }
                } catch(e:Exception) {
                    NavDiagnostics.log("NAV_BRIDGE failed: ${e.javaClass.simpleName}")
                }
            }
            logSource(reason,fix,raw,profile)
            if(reason!="OK") {
                val why=when(reason) {
                    "PERMISSION"->"Allow precise location; reconnect dashboard"
                    "LOCATION_OFF"->"Enable phone location/GPS"
                    "NO_FIX"->"OsmAnd has no route position"
                    "NOT_REAL"->"Waiting for real GPS (not tunnel simulation)"
                    "PROVIDER"->"OsmAnd location source not GPS/fused"
                    "ACCURACY"->"GPS accuracy insufficient (need under 50 m)"
                    else->"OsmAnd position is stale"
                }
                return status(State.GPS,"$why | phone GPS: ${raw.reason}",false,true,profile)
            }
        } else {
            // Only deliberate SDK route simulations use synthetic samples.
            if(fix==null || !freshness.observe(fix.getTime(),System.currentTimeMillis(),SystemClock.elapsedRealtime()))
                return status(State.GPS,"Simulation waiting for a fresh fix",true,true,profile)
        }
        if(!helper.isFollowingMode() && !sdkSim)
            return status(State.IDLE,"Route ended or changed; waiting for next status",profile=profile)
        if(helper.isRouteBeingCalculated() || helper.isDeviatedFromRoute())
            return status(State.REROUTE,if(helper.isDeviatedFromRoute()) "Off route; waiting for corrected route" else "Calculating route",sdkSim,true,profile)
        val route=helper.getRoute()
        if(!helper.isRouteCalculated() || route.isEmpty()) {
            return status(State.WAIT,if(route.hasMissingMaps()) "Download the required offline maps" else "Waiting for a calculated route",sdkSim,true,profile)
        }
        val now=System.currentTimeMillis()

        // Use exactly the next-turn selection used by OsmAnd's primary display widget.
        // toSpeak=true skips minor non-announced bookkeeping turns.
        val next=helper.getNextRouteDirectionInfo(NextDirectionInfo(),true)
        val info=next?.directionInfo
        if(next==null||info==null||info.getTurnType()==null)
            return status(State.WAIT,"Engine has no next maneuver yet",sdkSim,true,profile)
        val type=info.getTurnType()
        val original=OsmAndFields.turn(type.getValue())
        if(original==Maneuver.UNKNOWN)
            return status(if(type.getValue()==12)State.REROUTE else State.WAIT,
                "Engine maneuver not available (type ${type.getValue()})",sdkSim,true,profile)
        val nodes=route.getImmutableAllLocations()
        val destination=original==Maneuver.S&&!next.intermediatePoint&&info.routePointOffset==nodes.lastIndex
        var exit=OsmAndFields.exit(type.getValue(),type.getExitOut(),info.getExitInfo()?.getRef())
        val m=if(destination) Maneuver.D else OsmAndFields.withExit(original,exit)
        if(m !in setOf(Maneuver.RB,Maneuver.EL,Maneuver.ER,Maneuver.EX))exit=null
        val distance=OsmAndFields.distance(next.distanceTo)
        val remaining=OsmAndFields.distance(helper.getLeftDistance())?.takeUnless { it==0 && (distance ?: 0)>0 }
        val seconds=OsmAndFields.seconds(helper.getLeftTime())?.takeUnless { it==0 && (remaining ?: 0)>0 }
        val eta=seconds?.let {
            Calendar.getInstance().apply { timeInMillis=now+it.toLong()*1000 }
                .let { it.get(Calendar.HOUR_OF_DAY)*60+it.get(Calendar.MINUTE) }
        }
        val following=helper.getNextRouteDirectionInfoAfter(next,NextDirectionInfo(),true)?.directionInfo
        val nextM=following?.getTurnType()?.let { t ->
            val mt=OsmAndFields.turn(t.getValue())
            if(mt==Maneuver.S&&following?.routePointOffset==nodes.lastIndex)Maneuver.D
            else OsmAndFields.withExit(mt,OsmAndFields.exit(t.getValue(),t.getExitOut(),following?.getExitInfo()?.getRef()))
        } ?: Maneuver.UNKNOWN
        val road=helper.getCurrentSegmentResult()?.getObject()?.getName()?.takeIf { it.isNotBlank() }
        val nextRoad=info.getStreetName()?.takeIf { it.isNotBlank() } ?: info.getRef()?.takeIf { it.isNotBlank() }
        val laneType=helper.getNextRouteDirectionInfo(NextDirectionInfo(),false)?.directionInfo
            ?.takeIf { it.routePointOffset==info.routePointOffset }?.getTurnType() ?: type
        val lanes=OsmAndFields.lanes(laneType.getLanes())
        val shape=if(m==Maneuver.RB&&(!type.isExitAngleUnknown()||info.routeEndPointOffset>info.routePointOffset))roundShape(nodes,info) else Maneuver.UNKNOWN
        val circulation=if(m==Maneuver.RB)OsmAndFields.circulation(type.getValue()) else Circulation.UNKNOWN
        val projection=helper.getLastProjection()
        val index=route.getCurrentRoute()
        val endpoint=if(index==0)1 else index
        val anchor=if(endpoint in 1 until nodes.size) {
            val a=point(nodes[endpoint-1]);val b=point(nodes[endpoint])
            val projected=projection?.let(::point)?.takeIf { index>0&&RouteGeometry.onSegment(it,a,b) }
            projected ?: fix?.let { RouteGeometry.projectOnSegment(point(it),a,b,15.0) }
        } else null
        val ahead=if(anchor!=null)nodes.subList(endpoint,minOf(nodes.size,endpoint+220)).map(::point) else emptyList()
        val mapBearing=if(anchor!=null)RouteGeometry.routeBearing(anchor,ahead) else null
        val preview=if(anchor!=null)RouteGeometry.preview(anchor,ahead,mapBearing) else null
        val geometryStatus="index=$index nodes=${nodes.size} matched=${anchor!=null} segments=${preview?.segments?.size ?: 0}"
        if(geometryStatus!=lastGeometryReport){NavDiagnostics.log("OSMAND_GEOMETRY $geometryStatus");lastGeometryReport=geometryStatus}
        if(helper.getRoute() !== route || helper.isRouteBeingCalculated() || helper.isDeviatedFromRoute())
            return status(State.REROUTE,"Route changed during sample",sdkSim,true,profile)
        val immediate=distance==0 && next.imminent==0
        val snapshot=Snapshot(State.ACTIVE,m,distance,remaining,seconds,eta,exit,
            road ?: nextRoad?.let { "To $it" },nextM,lanes,shape,circulation,Heading.UNKNOWN,immediate,sdkSim,preview)
        return EngineReading(snapshot,if(sdkSim)"TEST — OsmAnd route simulation" else "Live OsmAnd route",
            OsmAndFields.label(m),road,nextRoad,lanes,profile,
            "${System.identityHashCode(route)}:${info.routePointOffset}:${info.routeEndPointOffset}:${m.name}:${exit ?: "-"}",true,
            if(preview!=null)anchor else null, if(preview!=null)mapBearing else null)
    }
    private fun point(l: Location)=RouteGeometry.Point(l.getLatitude(),l.getLongitude())
    private fun roundShape(nodes:List<Location>,i:RouteDirectionInfo): Maneuver {
        val start=i.routePointOffset
        // Mini-roundabouts may have no end offset: use the single junction point.
        val end=if(i.routeEndPointOffset>=start)i.routeEndPointOffset else start
        if(start<=0||end>=nodes.lastIndex||end-start>400)return Maneuver.UNKNOWN
        val lo=maxOf(0,start-70);val hi=minOf(nodes.size,end+71)
        return RouteGeometry.roundShape(nodes.subList(lo,hi).map(::point),start-lo,end-lo)
    }
}
