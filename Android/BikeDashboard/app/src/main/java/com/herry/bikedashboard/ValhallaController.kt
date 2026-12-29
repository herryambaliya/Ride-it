package com.herry.bikedashboard

import android.location.Location
import android.os.SystemClock
import com.herry.bikedashboard.v3.RouteGeometry
import com.herry.bikedashboard.v3.RouteGeometry.Point
import com.herry.bikedashboard.v3.ValhallaRoute
import com.herry.bikedashboard.v3.ReroutePolicy
import com.herry.bikedashboard.v3.RouteChoices
import com.herry.bikedashboard.v3.V3Protocol.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Calendar
import kotlin.math.roundToInt

internal enum class ValhallaPhase { IDLE, CALCULATING, PREVIEW, GUIDING, REROUTING, FAILED, ARRIVED }
internal data class ValhallaUi(
    val phase:ValhallaPhase=ValhallaPhase.IDLE,
    val message:String="Enter destination coordinates and calculate a route.",
    val route:ValhallaRoute?=null,
    val anchor:Point?=null,
    val automaticLeft:Int=0,
    val choices:List<ValhallaRoute> = emptyList(),
    val selectedIndex:Int=0,
    val cooldownSeconds:Long=0,
    val requestInFlight:Boolean=false
)
internal object ValhallaUiState { val state=MutableStateFlow(ValhallaUi()) }
internal fun interface RouteCalculator { fun calculate(start:Point,end:Point,alternates:Boolean):List<ValhallaRoute> }

/** Owned solely by DashboardService on its main looper. All requests run off
 * main. Generation guards prevent late results resurrecting stopped routes. */
internal class ValhallaController(private val gps:GpsTracker,private val scope:CoroutineScope,
    private val calculator:RouteCalculator=RouteCalculator { start,end,alternates -> ValhallaClient.fetch(start,end,alternates) }) {
    private var route:ValhallaRoute?=null
    private var tracker:ValhallaRoute.Tracker?=null
    private var destination:Point?=null
    private var phase=ValhallaPhase.IDLE
    private var message="Enter destination coordinates and calculate a route."
    private var anchor:Point?=null
    private var job:Job?=null
    private var generation=0L
    private var revision=0L
    private var lastRequestAt=0L
    private val gate=ReroutePolicy()
    private var choices:List<ValhallaRoute> = emptyList()
    private var selectedIndex=0
    private var requestFailure:String?=null
    private var arrivedAt=0L
    private var lastMatchLog=-10000L
    private var lastMatchKind:ValhallaRoute.Match.Kind?=null
    private var lastGuidanceKey=""
    private var lastGuidanceLog=-10000L

    fun notice(text:String){message=text;publish()}
    private fun cooldownSeconds(now:Long=SystemClock.elapsedRealtime()):Long {
        val ms=gate.waitMillis(now)
        return ms/1000L+if(ms%1000L>0)1L else 0L
    }
    private fun publish(){
        ValhallaUiState.state.value=ValhallaUi(phase,message,route,anchor,gate.remaining(),
            choices,selectedIndex,cooldownSeconds(),job!=null)
    }
    private fun status(state:State,detail:String=message,progress:Boolean=phase!=ValhallaPhase.IDLE&&phase!=ValhallaPhase.ARRIVED):EngineReading {
        message=detail;anchor=null;publish()
        return EngineReading(Snapshot.status(state,false),detail,profile="Valhalla motorcycle (pilot)",
            revision="valhalla:$revision:${state.name}",routeInProgress=progress)
    }
    private fun fix():Location?=gps.routeFix().location?.takeIf { it.hasAccuracy()&&it.accuracy.isFinite()&&it.accuracy in 0f..30f }
    private fun point(l:Location)=Point(l.latitude,l.longitude)
    fun stop(){
        generation++;job?.cancel();route=null;tracker=null;destination=null
        choices=emptyList();selectedIndex=0;requestFailure=null
        anchor=null;phase=ValhallaPhase.IDLE;gate.newTrip(false);revision++
        message="Valhalla stopped. Enter destination coordinates.";publish()
    }
    fun plan(input:String?,automatic:Boolean){
        if(phase in setOf(ValhallaPhase.CALCULATING,ValhallaPhase.GUIDING,ValhallaPhase.REROUTING)){
            message="Stop current Valhalla navigation before planning another route.";publish();return
        }
        val parsed=DestinationInput.parse(input)
        if(parsed==null||!parsed.coordinates){
            message="Enter exact decimal latitude, longitude (not a Google short link).";publish();return
        }
        val dest=Point(parsed.latitude,parsed.longitude)
        if(!dest.valid()){message="Invalid coordinates.";publish();return}
        val f=fix()
        if(f==null){message="Waiting for fresh precise phone GPS. Go outdoors and try again.";publish();return}
        val gap=ValhallaRoute.distance(point(f),dest)
        if(gap<15||gap>500000){message="Choose a destination 15 m to 500 km away for this pilot.";publish();return}
        if(!canRequest()){message=requestWait();publish();return}
        destination=dest;gate.newTrip(automatic)
        request(f,dest,false,false)
    }
    private fun canRequest(automatic:Boolean=false)=job==null&&gate.canStart(SystemClock.elapsedRealtime(),automatic)
    private fun requestWait():String = if(job!=null)"Previous route request is finishing." else "Route request cooldown: ${cooldownSeconds()} s."
    fun select(index:Int){
        if(phase!=ValhallaPhase.PREVIEW||job!=null)return
        val chosen=RouteChoices.select(choices,index) ?: return
        selectedIndex=index;route=chosen;anchor=null;revision++
        message="Route ${index+1} selected. Verify destination and shape, then Start.";publish()
        NavDiagnostics.log("VALHALLA ROUTE_SELECTED index=$index total=${choices.size}")
    }
    fun start(){
        val r=route
        if(phase!=ValhallaPhase.PREVIEW||r==null)return
        val f=fix()
        if(f==null){message="Waiting for precise GPS; press Start again when ready.";publish();return}
        if(ValhallaRoute.distance(point(f),r.points[0])>65){
            message="Moved away from route start. Recalculate from the current location.";publish();return
        }
        tracker=ValhallaRoute.Tracker(r);phase=ValhallaPhase.GUIDING;revision++
        choices=emptyList();selectedIndex=0;requestFailure=null
        message="Route started. Waiting for first reliable route match.";publish()
        NavDiagnostics.log("VALHALLA START route points=${r.points.size} maneuvers=${r.steps.size}")
    }
    fun retry(){
        if(phase !in setOf(ValhallaPhase.GUIDING,ValhallaPhase.FAILED,ValhallaPhase.PREVIEW))return
        val dest=destination?:return
        val f=fix()
        if(f==null){message="No precise GPS for recalculation.";publish();return}
        if(!canRequest()){message=requestWait();publish();return}
        if(ValhallaRoute.distance(point(f),dest)<15){
            message="Destination is very close; confirm it on the phone rather than requesting another route.";publish();return
        }
        // A manual retry from a preview still requires an explicit Start.
        request(f,dest,phase==ValhallaPhase.GUIDING,false)
    }
    private fun request(f:Location,end:Point,activate:Boolean,automatic:Boolean) {
        val now=SystemClock.elapsedRealtime()
        if(job!=null||!gate.begin(now,automatic))return
        val start=point(f)
        val token=++generation
        lastRequestAt=now
        // Keep old tracker privately only for recovery if an active request fails.
        // Do not publish the old navigation arrows during rerouting.
        val previousRoute=if(activate)route else null
        val previousTracker=if(activate)tracker else null
        route=null;tracker=null;anchor=null;choices=emptyList();selectedIndex=0;revision++
        requestFailure=null
        phase=if(activate)ValhallaPhase.REROUTING else ValhallaPhase.CALCULATING
        message=if(activate)"Recalculating route — follow the phone/road signs." else "Calculating motorcycle route options…"
        NavDiagnostics.log("VALHALLA REQUEST reroute=$activate automatic=$automatic remaining=${gate.remaining()}")
        val pending=scope.launch(start=CoroutineStart.LAZY) {
            try {
                val result=withContext(Dispatchers.IO){calculator.calculate(start,end,!activate)}
                if(token!=generation||DashboardState.provider.value!="VALHALLA")return@launch
                val valid=RouteChoices.validated(result)
                val primary=valid.first()
                route=primary;revision++
                if(activate){
                    // A rider may travel hundreds of metres while the server answers.
                    // Match a bounded prefix using fresh GPS before issuing ANY guidance.
                    val elapsed=SystemClock.elapsedRealtime()-lastRequestAt
                    tracker=ValhallaRoute.Tracker(primary,ReroutePolicy.initialMatchWindow(elapsed))
                    phase=ValhallaPhase.GUIDING
                    message="Corrected route ready — matching your current GPS."
                } else {
                    choices=valid;selectedIndex=0;phase=ValhallaPhase.PREVIEW
                    message=if(valid.size>1)"Choose a route, verify the destination, then press Start."
                        else "One suitable route returned. Verify destination and press Start."
                }
                lastMatchKind=null;lastGuidanceKey=""
                NavDiagnostics.log("VALHALLA ROUTE_OK elapsedMs=${SystemClock.elapsedRealtime()-lastRequestAt} options=${valid.size} points=${primary.points.size} maneuvers=${primary.steps.size} endpointSnap=${primary.endSnap.roundToInt()}")
            } catch(e:CancellationException){throw e}
            catch(e:Exception){
                if(token!=generation)return@launch
                val failure=e as? ValhallaClient.Failure
                gate.failed(SystemClock.elapsedRealtime(),failure?.httpStatus==429,failure?.retryAfterMs ?: 0L)
                val detail=failure?.reason ?: "Route request failed: ${e.javaClass.simpleName}"
                requestFailure=detail
                if(activate&&previousRoute!=null&&previousTracker!=null){
                    // Resume matching only; no stale maneuver is force-displayed.
                    route=previousRoute;tracker=previousTracker;phase=ValhallaPhase.GUIDING
                    message="$detail. Reroute cooldown ${cooldownSeconds()} s."
                } else {
                    phase=ValhallaPhase.FAILED;route=null;tracker=null
                    message="$detail. Retry after the cooldown."
                }
                NavDiagnostics.log("VALHALLA REQUEST_FAILED elapsedMs=${SystemClock.elapsedRealtime()-lastRequestAt} ${e.javaClass.simpleName} cooldownSec=${cooldownSeconds()}")
            } finally {
                // Stop cancels the coroutine, but the blocking HTTP worker must
                // actually finish before another request starts.
                job=null
                publish()
            }
        }
        job=pending
        publish()
        pending.start()
    }
    fun read():EngineReading {
        return when(phase){
            ValhallaPhase.IDLE->status(State.IDLE,progress=false)
            ValhallaPhase.CALCULATING->status(State.WAIT)
            ValhallaPhase.PREVIEW->status(State.WAIT)
            ValhallaPhase.REROUTING->status(State.REROUTE)
            ValhallaPhase.FAILED->status(State.SOURCE)
            ValhallaPhase.ARRIVED->if(SystemClock.elapsedRealtime()-arrivedAt<15000L)status(State.ARRIVED,progress=false) else { stop();status(State.IDLE,progress=false) }
            ValhallaPhase.GUIDING->readGuiding()
        }
    }
    private fun readGuiding():EngineReading{
        val r=route?:return status(State.SOURCE,"Missing active route")
        val t=tracker?:return status(State.SOURCE,"Missing active route tracker")
        val f=fix()?:return status(State.GPS,"Waiting for reliable GPS — no current guidance")
        val speed=f.speed.toDouble().takeIf { f.hasSpeed()&&it.isFinite()&&it>=0&&it<=70&&(!f.hasSpeedAccuracy()||f.speedAccuracyMetersPerSecond<=2.5f) }
        val heading=f.bearing.toDouble().takeIf { f.hasBearing()&&it.isFinite()&&it in 0.0..359.999&&(!f.hasBearingAccuracy()||f.bearingAccuracyDegrees<=45f) }
        val m=t.update(point(f),f.accuracy.toDouble(),speed,heading,f.elapsedRealtimeNanos/1000000L,SystemClock.elapsedRealtime())
        val now=SystemClock.elapsedRealtime()
        if(m.kind!=lastMatchKind||now-lastMatchLog>=5000L){
            lastMatchKind=m.kind;lastMatchLog=now
            NavDiagnostics.log("VALHALLA MATCH kind=${m.kind} progress=${m.progress.roundToInt()} accuracy=${f.accuracy.roundToInt()} fixAgeMs=${now-m.fixMs} cooldownMs=${gate.waitMillis(now)} autoLeft=${gate.remaining()}")
        }
        when(m.kind){
            ValhallaRoute.Match.Kind.GPS->return status(State.GPS,"GPS position is stale or inaccurate")
            ValhallaRoute.Match.Kind.UNCERTAIN->return status(State.WAIT,"Route position uncertain — check road and phone")
            ValhallaRoute.Match.Kind.OFF_ROUTE->{
                val dest=destination
                if(gate.remaining()>0&&dest!=null&&ValhallaRoute.distance(point(f),dest)>=15&&canRequest(true)){
                    request(f,dest,true,true)
                    return status(State.REROUTE,"Off route — calculating corrected route")
                }
                val cooldown=cooldownSeconds(now)
                val reason=when {
                    dest==null -> "No destination — stop safely and select again"
                    ValhallaRoute.distance(point(f),dest)<15 -> "Near destination — verify the entrance"
                    gate.remaining()==0 -> "Automatic reroutes disabled or used up — stop safely and recalculate"
                    job!=null -> "Off route — previous request finishing"
                    else -> "Off route — reroute cooldown ${cooldown}s"
                }
                return status(State.REROUTE,requestFailure?.let{"$it • $reason"} ?: reason)
            }
            ValhallaRoute.Match.Kind.ARRIVED->{
                phase=ValhallaPhase.ARRIVED;message="Destination reached";arrivedAt=SystemClock.elapsedRealtime()
                NavDiagnostics.log("VALHALLA ARRIVED")
                return status(State.ARRIVED,progress=false)
            }
            ValhallaRoute.Match.Kind.MATCHED->Unit
        }
        val g=r.guidance(m.progress)?:return status(State.WAIT,"No verified upcoming maneuver")
        if(g.maneuver==Maneuver.UNKNOWN)return status(State.WAIT,"Unsupported maneuver — see phone instruction")
        val meters=(g.targetMeters-m.progress).coerceAtLeast(0.0)
        // Never issue NOW from an approximate or ambiguous position.
        val hint=ValhallaRoute.turnHint(meters,f.accuracy.toDouble(),g.maneuver)
        val immediate=hint.immediate
        val turn=hint.meters
        val key="${g.step.begin}:${g.insideRoundabout}:${g.exit}:${hint.approaching}:${hint.immediate}"
        if(key!=lastGuidanceKey||now-lastGuidanceLog>=(if(meters<=60)2000L else 10000L)){
            lastGuidanceKey=key;lastGuidanceLog=now
            NavDiagnostics.log("VALHALLA GUIDANCE type=${g.step.type} maneuver=${g.maneuver} exit=${g.exit} shape=${g.roundShape} inside=${g.insideRoundabout} targetMeters=${meters.roundToInt()} hint=${if(hint.immediate)"NOW" else if(hint.approaching)"NEAR" else "DIST"}")
        }
        val remaining=(r.meters-m.progress).roundToInt().coerceAtLeast(0)
        val seconds=r.remainingSeconds(m.progress).roundToInt().coerceAtLeast(0)
        val eta=Calendar.getInstance().apply{timeInMillis+=seconds.toLong()*1000}.let{it.get(Calendar.HOUR_OF_DAY)*60+it.get(Calendar.MINUTE)}
        val ahead=r.ahead(m)
        val bearing=RouteGeometry.routeBearing(m.point,ahead)
        val preview=RouteGeometry.preview(m.point,ahead,bearing)
        val instruction=if(g.insideRoundabout&&g.exit!=null) "Roundabout — take exit ${g.exit}" else g.step.instruction
        val snapshot=Snapshot(State.ACTIVE,g.maneuver,turn,remaining,seconds,eta,g.exit,g.step.road,g.next,null,
            if(g.maneuver==Maneuver.RB)g.roundShape else Maneuver.UNKNOWN,Circulation.UNKNOWN,Heading.UNKNOWN,
            immediate,false,preview,hint.approaching)
        anchor=m.point
        requestFailure=null
        message="Live Valhalla route • estimated GPS-matched progress";publish()
        return EngineReading(snapshot,message,instruction,null,g.step.road,null,"Valhalla motorcycle (pilot)",
            "valhalla:$revision:${g.step.begin}:${g.insideRoundabout}",true,if(preview!=null)m.point else null,if(preview!=null)bearing else null)
    }
}
