package com.herry.bikedashboard

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.TextView
import com.herry.bikedashboard.v3.GoogleMapsFeed
import com.herry.bikedashboard.v3.StationaryHold
import com.herry.bikedashboard.v3.LastInstruction
import com.herry.bikedashboard.v3.GoogleApproach
import com.herry.bikedashboard.v3.GoogleJourneyClock
import com.herry.bikedashboard.v3.V3Protocol
import com.herry.bikedashboard.v3.V3Protocol.State

/** One source at a time. No map link resolver or own GPS gate for Google Maps.
 * All calls on main looper; only Google Maps navigation notifications and
 * matching, visible Google Maps cards are considered. */
object GoogleMapsSource {
    const val MAPS = "com.google.android.apps.maps"
    private data class Publication(val key:String,val stamp:Long,val received:Long,
        val fields:GoogleMapsFeed.Fields,val cards:List<List<String>>,val signature:List<Any>,val sourceWall:Long)
    private var publication:Publication?=null
    private var listenerReady=false
    private var screenCards:List<List<String>> = emptyList()
    private var screenSeen=0L
    private var screenChange=0L
    private var screenMissing=false
    private var lastMatchedScreenDistance:Int?=null
    private var screenReady=false
    private var anchor:android.location.Location?=null
    private var anchorStamp:Long?=null
    private var lastReport=""
    private val approach=GoogleApproach()
    private val stop=StationaryHold()
    private val last=LastInstruction()
    fun connection(ready:Boolean) {
        listenerReady=ready
        if(!ready) clear()
        NavDiagnostics.log("GOOGLE_NOTIFICATION connected=$ready")
    }
    fun screenConnection(ready:Boolean) {
        screenReady=ready;clearScreen()
        NavDiagnostics.log("GOOGLE_VISIBLE_ACCESS connected=$ready")
    }
    fun clearScreen(){screenCards=emptyList();screenSeen=0;screenMissing=false;lastMatchedScreenDistance=null}
    fun screen(groups:List<List<String>>) {
        if(DashboardState.provider.value!="GOOGLE"||publication==null||!screenReady){clearScreen();return}
        val now=SystemClock.elapsedRealtime()
        val p=publication ?: return
        val current=GoogleMapsFeed.parse(p.fields,p.cards,emptyList()).instruction
        val dist=GoogleMapsFeed.matchingCardDistance(current,groups)
        if(dist!=null){
            if(dist!=lastMatchedScreenDistance){lastMatchedScreenDistance=dist;screenChange=now}
            screenMissing=false
        }else if(GoogleMapsFeed.matchingCardPresent(current,groups)){
            if(lastMatchedScreenDistance!=null){lastMatchedScreenDistance=null;screenChange=now;screenMissing=true}
        }else {screenMissing=false;lastMatchedScreenDistance=null}
        screenCards=groups;screenSeen=now
    }
    fun hasRoute()=publication!=null
    fun clear() {last.reset();stop.reset();approach.reset();publication=null;clearScreen();screenChange=0;lastMatchedScreenDistance=null;anchor=null;anchorStamp=null}
    fun publish(key:String,wall:Long,fields:GoogleMapsFeed.Fields,cards:List<List<String>>) {
        val old=publication
        // Polling the notification must not make an old instruction fresh.
        val signature=listOf(fields.title,fields.text,fields.critical,fields.sub,fields.summary,fields.expanded.toList(),cards)
        if(old!=null&&old.key==key&&old.stamp==wall&&old.signature==signature)return
        if(old!=null&&wall<old.stamp)return
        if(old?.key!=key){last.reset();stop.reset();anchor=null;anchorStamp=null;approach.reset()}
        val now=SystemClock.elapsedRealtime()
        val wallNow=System.currentTimeMillis()
        // Same postTime can be reused by a live notification. Actual content
        // change is evidence; ordinary unchanged polling is not.
        val changedSameStamp=old!=null&&old.key==key&&old.stamp==wall&&old.signature!=signature
        val age=if(changedSameStamp)0L else (wallNow-wall).coerceAtLeast(0L)
        publication=Publication(key,wall,now-age,fields,cards,signature,wallNow-age)
        clearScreen();screenChange=0;lastMatchedScreenDistance=null
        NavDiagnostics.log("GOOGLE_POST ageMs=$age cardGroups=${cards.size} criticalKind=${GoogleMapsFeed.criticalKind(fields.critical)} expanded=${fields.expanded.size} titlePresent=${fields.title.isNotBlank()} subPresent=${fields.sub.isNotBlank()} summaryPresent=${fields.summary.isNotBlank()}")
    }
    fun read(gps:GpsTracker):EngineReading {
        fun inactive(state:State,reason:String,inProgress:Boolean=false)=EngineReading(
            V3Protocol.Snapshot.status(state,false),reason,revision="google:${state.name}",routeInProgress=inProgress)
        if(!listenerReady)return inactive(State.SOURCE,"Enable Google Maps notification access")
        val p=publication ?: return inactive(State.IDLE,"Open Google Maps and start a real route")
        val now=SystemClock.elapsedRealtime()
        val cards=if(screenSeen>0&&now-screenSeen<=2500L)screenCards else emptyList()
        val parsed=GoogleMapsFeed.parse(p.fields,p.cards,cards)
        val raw=parsed.snapshot
        val sample=gps.routeFix().location // optional motion guard, NOT required for Maps instructions
        if(sample==null)stop.reset()
        else stop.observe(now,sample.elapsedRealtimeNanos/1_000_000L,sample.latitude,sample.longitude,
            if(sample.hasSpeed())sample.speed else Float.NaN,
            if(sample.hasAccuracy())sample.accuracy else Float.NaN,
            if(android.os.Build.VERSION.SDK_INT>=26&&sample.hasSpeedAccuracy())sample.speedAccuracyMetersPerSecond else -1f)
        val sampleTime=if((parsed.source=="visible matching card"||(raw.turnMeters==null&&screenMissing&&cards.isNotEmpty()))&&screenChange>p.received)screenChange else p.received
        val age=now-sampleTime
        if(anchorStamp!=sampleTime){anchorStamp=sampleTime;anchor=sample?.takeIf { age in 0L..6000L }?.let { android.location.Location(it) }}
        val traveled=anchor?.let { a->sample?.distanceTo(a) }
        val meters=raw.turnMeters
        val beyond=meters!=null&&traveled!=null&&traveled>meters+maxOf(30f,meters*0.2f)&&age>=5000
        val expired=GoogleMapsFeed.expired(raw,age,false)
        val moving=sample?.let { it.hasSpeed()&&it.speed.isFinite()&&it.speed>=2f }==true
        val gap=raw.state==State.WAIT&&(parsed.reason=="Maps navigation notification has no supported maneuver"||parsed.reason=="Unsupported Maps maneuver")
        if(raw.state!=State.ACTIVE&&!gap){last.reset();approach.reset()}
        if(beyond||parsed.distanceConflict||((expired||gap)&&moving))last.reset()
        if(raw.state==State.ACTIVE&&!expired&&!beyond&&!parsed.distanceConflict)last.remember(p.key,raw,sampleTime,now)
        val previous=if((raw.state==State.ACTIVE&&expired)||gap)last.fallback(p.key,now,stop.confirmed(now),moving,beyond,parsed.distanceConflict) else null
        val held=previous!=null
        val reason=when {
            beyond->"Phone has moved beyond the last reported turn distance"
            expired&&!held->"Maps instruction expired; waiting for a new publication"
            else->null
        }
        if(reason!=null||held)approach.reset()
        val snap=previous ?: if(reason==null)GoogleApproachResult(p.key,parsed,raw,sampleTime,now,p.sourceWall) else raw
        val tag="${snap.state}/${snap.maneuver}/${snap.roundShape}/${snap.exit}/${snap.turnMeters}/${snap.immediate}/${snap.approaching}/${snap.held}/${snap.etaMinute}/${snap.remainingMeters}/${snap.remainingSeconds}/${snap.road!=null}/${parsed.source}/$reason"
        if(tag!=lastReport){NavDiagnostics.log("GOOGLE_READ state=${snap.state} maneuver=${snap.maneuver} distance=${snap.turnMeters} immediate=${snap.immediate} near=${snap.approaching} held=${snap.held} stopConfirmed=${stop.confirmed(now)} moving=$moving gpsAvailable=${sample!=null} remaining=${snap.remainingMeters} seconds=${snap.remainingSeconds} eta=${snap.etaMinute} roundShape=${snap.roundShape} exit=${snap.exit} roadPresent=${snap.road!=null} source=${parsed.source} ageMs=$age reason=${reason ?: parsed.reason} screenGroups=${cards.size}");lastReport=tag}
        if(reason!=null)return inactive(State.STALE,reason,true)
        return EngineReading(snap,"Google Maps: ${if(snap.held)"LAST instruction — waiting for Maps update; verify phone" else if(snap.approaching)"Near turn (last confirmed ≤50m)" else parsed.reason} (${parsed.source})",if(snap.held)snap.maneuver.name else parsed.instruction,
            null,if(snap.held)snap.road else parsed.targetRoad,snap.lane,"Google Maps",
            "google:${snap.state}:${snap.maneuver}:${p.key.hashCode()}:${parsed.instruction.hashCode()}:${snap.held}",true)
    }
    private fun GoogleApproachResult(key:String,parsed:GoogleMapsFeed.Reading,raw:V3Protocol.Snapshot,evidence:Long,now:Long,wall:Long):V3Protocol.Snapshot {
        val withHint=approach.apply(key,parsed.instruction,raw,evidence,now,parsed.distanceConflict)
        return GoogleJourneyClock.complete(withHint,wall,System.currentTimeMillis())
    }
}

class GoogleNavigationListener:NotificationListenerService() {
    private val handler=Handler(Looper.getMainLooper())
    private var ready=false
    private var lastKey:String?=null
    private var lastStamp:Long=Long.MIN_VALUE
    private var lastFields:List<Any>?=null
    private var removedKey:String?=null
    private var removedStamp:Long=Long.MIN_VALUE
    private val pulse=object:Runnable {override fun run(){if(ready){scan();handler.postDelayed(this,2000)}}}
    private fun relevant(s:StatusBarNotification)=s.packageName==GoogleMapsSource.MAPS &&
        s.notification.category==Notification.CATEGORY_NAVIGATION &&
        (s.notification.flags and Notification.FLAG_GROUP_SUMMARY)==0
    override fun onListenerConnected(){super.onListenerConnected();ready=true;GoogleMapsSource.connection(true);handler.removeCallbacks(pulse);pulse.run()}
    override fun onListenerDisconnected(){shutdown();super.onListenerDisconnected()}
    override fun onDestroy(){shutdown();super.onDestroy()}
    private fun shutdown(){ready=false;handler.removeCallbacks(pulse);lastKey=null;lastStamp=Long.MIN_VALUE;GoogleMapsSource.connection(false)}
    override fun onNotificationPosted(s:StatusBarNotification){if(ready&&s.packageName==GoogleMapsSource.MAPS)scan(true)}
    override fun onNotificationRemoved(s:StatusBarNotification){if(ready&&s.packageName==GoogleMapsSource.MAPS){if(s.key==lastKey&&s.postTime>=lastStamp){removedKey=s.key;removedStamp=s.postTime;lastKey=null;lastStamp=Long.MIN_VALUE;GoogleMapsSource.clear()};scan()}}
    private fun scan(posted:Boolean=false){
        try { scanActive(posted) } catch(e:Exception) {
            GoogleMapsSource.clear();lastKey=null;lastStamp=Long.MIN_VALUE
            NavDiagnostics.log("GOOGLE_SCAN error=${e.javaClass.simpleName}")
        }
    }
    private fun scanActive(posted:Boolean){
        if(DashboardState.provider.value!="GOOGLE"){GoogleMapsSource.clear();lastKey=null;lastStamp=Long.MIN_VALUE;return}
        val list=runCatching{activeNotifications}.getOrNull()
        if(list==null){GoogleMapsSource.clear();lastKey=null;lastStamp=Long.MIN_VALUE;return}
        val n=list.filter{relevant(it)&&!(it.key==removedKey&&it.postTime<=removedStamp)&&it.postTime>=removedStamp}.maxByOrNull { it.postTime }
        if(n==null){GoogleMapsSource.clear();lastKey=null;lastStamp=Long.MIN_VALUE;return}
        val note=n.notification
        val e=note.extras
        fun field(k:String)=runCatching{e.getCharSequence(k)?.toString().orEmpty()}.getOrDefault("")
        val expanded=(listOf(field(Notification.EXTRA_TITLE_BIG))+field(Notification.EXTRA_BIG_TEXT).lines()+
            runCatching{e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }.orEmpty()}.getOrDefault(emptyList())).take(20)
        val f=GoogleMapsFeed.Fields(field(Notification.EXTRA_TITLE),field(Notification.EXTRA_TEXT),field("android.shortCriticalText"),
            field(Notification.EXTRA_SUB_TEXT),field(Notification.EXTRA_SUMMARY_TEXT),expanded)
        val sig=listOf(f.title,f.text,f.critical,f.sub,f.summary,f.expanded.toList())
        if(!posted&&n.key==lastKey&&n.postTime==lastStamp&&sig==lastFields)return
        lastFields=sig
        val baseline=GoogleMapsFeed.parse(f,emptyList(),emptyList())
        val cards=if(baseline.snapshot.state==State.ACTIVE&&(baseline.snapshot.turnMeters==null||baseline.snapshot.remainingMeters==null||baseline.snapshot.remainingSeconds==null||baseline.snapshot.etaMinute==null||baseline.snapshot.road==null||(baseline.snapshot.maneuver==V3Protocol.Maneuver.RB&&(baseline.snapshot.exit==null||baseline.snapshot.roundShape==V3Protocol.Maneuver.UNKNOWN))))
            readRemoteCards(note) else emptyList()
        if(n.postTime>removedStamp){removedKey=null;removedStamp=Long.MIN_VALUE};lastKey=n.key;lastStamp=n.postTime;GoogleMapsSource.publish(n.key,n.postTime,f,cards)
    }
    /** Read only Maps' own custom navigation notification views. Inflation
     * may be unsupported; fail closed and retain ordinary notification data. */
    @Suppress("DEPRECATION")
    private fun readRemoteCards(n:Notification):List<List<String>> {
        val result=mutableListOf<List<String>>()
        for(rv in listOfNotNull(n.contentView,n.bigContentView,n.headsUpContentView)) {
            runCatching{
                val v=rv.apply(this,FrameLayout(this));var visited=0
                fun visit(view:View,depth:Int):List<String>{
                    if(depth>10||visited++>=100||view.visibility==View.GONE)return emptyList()
                    val values=mutableListOf<String>()
                    if(view is TextView) values.add(view.text?.toString().orEmpty())
                    view.contentDescription?.toString()?.let { values.add(it) }
                    if(view is ViewGroup) for(i in 0 until view.childCount)values.addAll(visit(view.getChildAt(i),depth+1))
                    val distinct=values.map(GoogleMapsFeed::norm).filter{it.isNotEmpty()}.distinct()
                    if(distinct.size in 1..6&&result.size<40)result.add(distinct)
                    return if(distinct.size<=6)distinct else List(7){"__oversized__"+it}
                }
                visit(v,0)
            }.onFailure{NavDiagnostics.log("GOOGLE_CARD unsupported=${it.javaClass.simpleName}")}
        }
        return result.distinct()
    }
}

/** Optional read-only accessibility service. It is package scoped, is not
 * used for tapping, gestures, screenshots, or unrelated app content. Only
 * assists with the current Maps notification's exact matching maneuver. */
class MapsVisibleCardService:AccessibilityService(){
    private val handler=Handler(Looper.getMainLooper())
    private var ready=false
    private val pulse=object:Runnable{override fun run(){if(ready){capture();handler.postDelayed(this,1000)}}}
    override fun onServiceConnected(){super.onServiceConnected();ready=true;GoogleMapsSource.screenConnection(true);handler.removeCallbacks(pulse);pulse.run()}
    override fun onAccessibilityEvent(event:AccessibilityEvent?){/* bounded one-second poll avoids UI event storms */}
    override fun onInterrupt(){GoogleMapsSource.clearScreen()}
    override fun onDestroy(){ready=false;handler.removeCallbacks(pulse);GoogleMapsSource.screenConnection(false);super.onDestroy()}
    @Suppress("DEPRECATION")
    private fun capture(){
        if(DashboardState.provider.value!="GOOGLE"||!GoogleMapsSource.hasRoute()){GoogleMapsSource.clearScreen();return}
        val root=runCatching{rootInActiveWindow}.getOrNull()
        if(root==null){GoogleMapsSource.clearScreen();return}
        try {
            if(root.packageName?.toString()!=GoogleMapsSource.MAPS){GoogleMapsSource.clearScreen();return}
            val groups=mutableListOf<List<String>>(); var visited=0
            fun scan(n:AccessibilityNodeInfo,depth:Int):List<String>{
                if(depth>12||visited++>=160||!n.isVisibleToUser||n.packageName?.toString()!=GoogleMapsSource.MAPS)return emptyList()
                val values=mutableListOf<String>()
                n.text?.toString()?.let{values.add(it)}
                n.contentDescription?.toString()?.let{values.add(it)}
                for(i in 0 until n.childCount){
                    val ch=n.getChild(i)?:continue
                    try{values.addAll(scan(ch,depth+1))}finally{ch.recycle()}
                }
                val distinct=values.map(GoogleMapsFeed::norm).filter{it.isNotEmpty()}.distinct()
                if(distinct.size in 1..6&&groups.size<60)groups.add(distinct)
                return if(distinct.size<=6)distinct else List(7){"__oversized__"+it}
            }
            scan(root,0);GoogleMapsSource.screen(groups.distinct())
        }catch(e:Exception){GoogleMapsSource.clearScreen()}finally{root.recycle()}
    }
}
