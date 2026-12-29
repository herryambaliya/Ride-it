package com.herry.bikedashboard
import android.app.*
import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.*
import android.os.*
import android.util.Log
import net.osmand.plus.OsmandApplication
import kotlinx.coroutines.*
import com.herry.bikedashboard.v3.V3Protocol
import com.herry.bikedashboard.v3.V31Transport
import com.herry.bikedashboard.v3.BenchSequence
import com.herry.bikedashboard.v3.LocalRoadGeometry
import com.herry.bikedashboard.v3.RouteGeometry

class DashboardService : Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private lateinit var ble: BleManager
    private lateinit var gps: GpsTracker
    private lateinit var compass: PhoneCompass
    private lateinit var reader: OsmAndRouteReader
    private lateinit var valhalla: ValhallaController
    private lateinit var history: RideHistory
    private var recording: SavedRide? = null
    private var lastHistorySave=0L
    private var lastRealRide=RideReading()
    private var lastPayload: ByteArray? = null
    private var lastRevision: String? = null
    private var lastCompass=0L
    private var lastGps=0L
    private var lastGpsRegistrationCheck=0L
    private var lastTrip=0L
    private var lastConfig=0L
    private var lastTest: Boolean?=null
    private var config=DisplaySettings()
    private var latestConfig: DisplaySettings?=null
    private var simulationStarted: Long? = null
    private var sequence=0
    private var lastProvider=""
    private lateinit var localRoadReader:LocalRoadReader
    private var mapSequence=0
    private var mapAttempt=0L
    private var mapEpoch=0L
    private var mapMode=""
    private var mapRevision=""
    private var mapBusy=false
    private var lastMapStatus=""
    private var lastMapStatusAt=0L
    private fun mapStatus(value:String,now:Long) {
        DashboardState.localMapStatus.value=value
        if(value!=lastMapStatus||now-lastMapStatusAt>=10000L){
            NavDiagnostics.log("LOCAL_MAP_STATUS $value")
            val code=when {
                value=="Local map off"->"OFF"
                value.startsWith("GPS unavailable")->"GPS"
                value=="Download offline regional map"->"REGION"
                value=="No local roads found"->"ROADS"
                value.startsWith("Map read:")||value.startsWith("Map SDK")||value=="Map edge unavailable"->"READ"
                value.startsWith("OSM roads:")->"READY"
                else->"UPDATE"
            }
            if(::ble.isInitialized&&DashboardState.connected.value)ble.send("MSTAT|$code")
            lastMapStatus=value;lastMapStatusAt=now
        }
    }
    private var lastMapBearing:Int?=null
    private var lastMapBearingAt=0L
    private var lastMapBearingFix:android.location.Location?=null
    private fun reliableCourse(fix:android.location.Location,now:Long):Int?{
        if(fix.hasBearing()&&fix.bearing.isFinite()&&fix.hasSpeed()&&fix.speed>=2f&&
            !(fix.hasBearingAccuracy()&&fix.bearingAccuracyDegrees>45f)){
            val b=((fix.bearing.toInt()%360)+360)%360
            val rounded=((b+5)/10*10)%360
            lastMapBearing=rounded;lastMapBearingAt=now;lastMapBearingFix=android.location.Location(fix)
            return rounded
        }
        // Keep last valid travel direction briefly when stopped, not the
        // phone's physical compass orientation. Otherwise label north-up.
        return lastMapBearing?.takeIf { now-lastMapBearingAt<=10000L&&lastMapBearingFix?.distanceTo(fix)?.let { d->d<30f }==true }
    }
    private fun clearLocalMap(){
        mapEpoch++;mapAttempt=0
        ble.sendLocalMap(LocalRoadGeometry.frames(0,emptyList(),emptyList(),mapSequence++),true)
    }
    private fun tickLocalMap(live:EngineReading,testing:Boolean,now:Long) {
        val enabled=DashboardState.localMapEnabled.value
        val provider=DashboardState.provider.value
        val active=live.snapshot.state==V3Protocol.State.ACTIVE&&!live.snapshot.held
        // Standalone streets follow real phone GPS, not navigation state.
        val checked=gps.routeFix()
        val fix=checked.location
        val candidateRoute=fix!=null&&fix.hasAccuracy()&&fix.accuracy<=35f&&active&&(provider=="OSMAND"||provider=="VALHALLA")&&
            !live.snapshot.preview?.segments.isNullOrEmpty()&&live.mapAnchor!=null
        val mode=if(!enabled||testing)"" else if(candidateRoute)"ROUTE:$provider" else "STREET:$provider"
        val revisionKey=if(mode.startsWith("ROUTE:"))live.revision else ""
        if(mode!=mapMode||revisionKey!=mapRevision){
            mapMode=mode;mapRevision=revisionKey;lastMapBearing=null;lastMapBearingAt=0;lastMapBearingFix=null;clearLocalMap()
        }
        if(mode.isEmpty()){
            mapStatus(if(!enabled)"Local map off" else "Local map paused during bench test",now)
            return
        }
        if(fix==null||!fix.hasAccuracy()){
            mapStatus("GPS unavailable: "+checked.reason,now)
            if(mapAttempt!=0L){clearLocalMap()}
            return
        }
        val actualRoute=candidateRoute
        val route=if(actualRoute)live.snapshot.preview?.segments else null
        val anchor=if(actualRoute)live.mapAnchor else RouteGeometry.Point(fix.latitude,fix.longitude)
        if(anchor==null||(actualRoute&&route.isNullOrEmpty())){
            mapStatus("Waiting for authoritative route geometry",now)
            if(mapAttempt!=0L)clearLocalMap()
            return
        }
        if(mapBusy||(mapAttempt!=0L&&now-mapAttempt<3000L))return
        mapAttempt=now;mapBusy=true
        val epoch=mapEpoch
        val bearing=if(!actualRoute)reliableCourse(fix,now) else live.mapBearing
        val kind=if(actualRoute)2 else if(bearing!=null)3 else 1
        scope.launch {
            try {
                val result=withContext(Dispatchers.IO) {
                    try { localRoadReader.read(anchor,bearing) }
                    catch(e:Exception){LocalRoadReader.Result(emptyList(),"Map read: ${e.javaClass.simpleName}")}
                    catch(e:LinkageError){LocalRoadReader.Result(emptyList(),"Map SDK incompatible: ${e.javaClass.simpleName}")}
                }
                if(epoch!=mapEpoch||!DashboardState.connected.value||!DashboardState.localMapEnabled.value||DashboardState.provider.value!=provider)return@launch
                val current=DashboardState.engine.value
                val latest=gps.routeFix().location
                val validState=!current.snapshot.synthetic&&(!actualRoute||
                    (current.snapshot.state==V3Protocol.State.ACTIVE&&!current.snapshot.held))
                if(!validState||latest==null||!latest.hasAccuracy()||(actualRoute&&latest.accuracy>35f)||
                    latest.distanceTo(fix)>25f||SystemClock.elapsedRealtime()-now>5000L){
                    mapStatus("Refreshing map position",SystemClock.elapsedRealtime())
                    return@launch
                }
                if(actualRoute&&(current.revision!=live.revision||current.mapBearing!=live.mapBearing))return@launch
                if(!actualRoute&&bearing!=null&&latest.hasBearing()&&latest.hasSpeed()&&latest.speed>=2f){
                    val difference=kotlin.math.abs(((latest.bearing-bearing+540f)%360f)-180f)
                    if(difference>45f){mapStatus("Updating map direction",SystemClock.elapsedRealtime());return@launch}
                }
                mapStatus(result.status,SystemClock.elapsedRealtime())
                if(result.segments.isEmpty())ble.sendLocalMap(LocalRoadGeometry.frames(0,emptyList(),emptyList(),mapSequence++),true)
                else {
                    val mapFrames=LocalRoadGeometry.frames(kind,result.segments,route.orEmpty().take(LocalRoadGeometry.MAX_ROUTE),mapSequence++)
                    ble.sendLocalMap(mapFrames)
                    NavDiagnostics.log("LOCAL_MAP QUEUE frames=${mapFrames.size} kind=$kind")
                }
                NavDiagnostics.log("LOCAL_MAP source=$mode roads=${result.segments.size} status=${result.status}")
            } finally {mapBusy=false}
        }
    }
    private fun readActive():EngineReading {
        if(DashboardState.provider.value=="VALHALLA") {
            return try { valhalla.read() } catch(e:Exception) {
                NavDiagnostics.log("VALHALLA READ_FAILED ${e.javaClass.simpleName}")
                EngineReading(V3Protocol.Snapshot.status(V3Protocol.State.SOURCE,false),
                    "Valhalla unavailable — stop and retry",revision="valhalla:source-error",routeInProgress=true)
            }
        }
        if(DashboardState.provider.value=="GOOGLE") {
            if(DashboardState.googleMuted.value)return EngineReading(message="Google dashboard guidance paused; resume in app")
            return try { GoogleMapsSource.read(gps) } catch (e:Exception) {
                EngineReading(V3Protocol.Snapshot.status(V3Protocol.State.SOURCE,false),
                    "Google Maps feed error: ${e.javaClass.simpleName}",revision="google:source-error",
                    routeInProgress=GoogleMapsSource.hasRoute())
            }
        }
        return reader.read()
    }
    private fun cancelSimulation(reason:String="Stopped") {
        val hadTest=simulationStarted!=null
        simulationStarted = null
        DashboardState.simulation.value = ""
        DashboardState.benchStatus.value="Bench test: $reason"
        if(hadTest) NavDiagnostics.log("BENCH STOP: $reason")
    }
    private var lastRouteSent=0L
    private var lastEngineStatus=""
    private var lastEngineLog=0L
    private var lastTime=0L
    private var lastBattery=0L
    private var lastPing=0L
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        DashboardState.localMapEnabled.value=getSharedPreferences("rideit_map",MODE_PRIVATE).getBoolean("enabled",true)
        gps=GpsTracker(this)
        compass=PhoneCompass(this)
        config=DisplaySettings.load(this)
        reader=OsmAndRouteReader(application as OsmandApplication, gps)
        valhalla=ValhallaController(gps,scope)
        localRoadReader=LocalRoadReader(application as OsmandApplication)
        history=RideHistory(this)
        if(!history.recover())DashboardState.historyStatus.value="Unable to recover last ride"
        DashboardState.history.value=history.all()
        DashboardState.recording.value=false
        ble=BleManager(this,{ DashboardState.status.value=it },{ connected ->
            DashboardState.connected.value=connected
            mapEpoch++;mapAttempt=0;mapMode="";lastMapStatus=""
            if (!connected) {
                DashboardState.lastNavigationWrite.value="--"
                // Never resume bench data after a disconnect.
                if(simulationStarted != null) cancelSimulation("BLE disconnected")
            }
            lastGps=0; lastCompass=0; lastTrip=0; lastConfig=0; lastTest=null; latestConfig=null
            lastPayload=null; lastRevision=null; lastRouteSent=0; sequence=0; lastTime=0; lastBattery=0; lastPing=0
            if(connected) tick(true)
        },{
            DashboardState.lastPacket.value=it
            if(it.startsWith("V301 frame")) {
                DashboardState.lastNavigationWrite.value=it
                NavDiagnostics.log("BLE ACK: $it (GATT only, not display confirmation)")
            }
        })
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if(intent?.action=="STOP") { stopSelf(); return START_NOT_STICKY }
        if(!DashboardState.running.value) {
            val precise=checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
            try {
                if(Build.VERSION.SDK_INT>=29) {
                    val types=ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                        (if(precise) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
                    startForeground(22,notification(),types)
                } else startForeground(22,notification())
            } catch(e:Exception) {
                DashboardState.status.value="Cannot start dashboard service: ${e.message}"
                stopSelf()
                return START_NOT_STICKY
            }
            DashboardState.running.value=true
            DashboardState.gpsEnabled.value=precise
            gps.start()
            compass.start()
            NavDiagnostics.log("SERVICE START V3.3: Google / OsmAnd / Valhalla pilot; V301 ASCII transport")
            ble.start()
            scope.launch { while(isActive) { tick(); delay(1000) } }
        }
        when(intent?.action) {
            "CONFIG" -> { config=DisplaySettings.load(this); tick() }
            "RESET_TRIP" -> {
                if(recording==null && simulationStarted==null && !DashboardState.engine.value.snapshot.synthetic) {
                    gps.reset(); lastTrip=0; lastGps=0; tick()
                }
            }
            "RECORD_START" -> {
                val e=readActive()
                if(recording==null && simulationStarted==null && !e.snapshot.synthetic
                    && DashboardState.gpsEnabled.value) {
                    val started=history.begin(System.currentTimeMillis())
                    if(started!=null) {
                        gps.reset(); lastRealRide=gps.reading(); recording=started
                        DashboardState.recording.value=true; DashboardState.historyStatus.value="Recording real ride"
                        lastHistorySave=0;lastTrip=0;tick()
                    } else DashboardState.historyStatus.value="Could not start ride history"
                }
            }
            "RECORD_END" -> { finishRide("Finished by rider",lastRealRide); tick() }
            "HISTORY_CLEAR" -> {
                if(recording==null) {
                    DashboardState.historyStatus.value=if(history.clear())"Ride history cleared" else "Unable to clear history"
                    DashboardState.history.value=history.all()
                }
            }
            "SIMULATE" -> {
                val e=readActive()
                if(DashboardState.connected.value && !e.routeInProgress && !e.snapshot.synthetic && recording==null && !(DashboardState.provider.value=="GOOGLE"&&GoogleMapsSource.hasRoute())) {
                    simulationStarted=SystemClock.elapsedRealtime()
                    DashboardState.benchStatus.value="Bench test running (75 seconds)"
                    NavDiagnostics.log("BENCH START")
                    lastPayload=null;lastRevision=null;tick()
                } else {
                    DashboardState.benchStatus.value="Bench not started: connect ESP32, stop navigation and ride recording first"
                    NavDiagnostics.log("BENCH BLOCKED: connected=${DashboardState.connected.value} route=${e.routeInProgress} simulated=${e.snapshot.synthetic} recording=${recording!=null}")
                }
            }
            "STOP_TEST" -> {
                cancelSimulation("Stopped by user")
                ble.clearPending()
                lastPayload=null;lastRevision=null;tick(true)
            }
            "PROVIDER" -> { tick(true) }
            "VALHALLA_PLAN" -> {
                if(DashboardState.provider.value=="VALHALLA") {
                    val app=application as OsmandApplication
                    // Do not mix the separately computed Valhalla route with embedded OsmAnd.
                    val blocked=runCatching {
                        if(app.isApplicationInitializing()) true else {
                            val h=app.getRoutingHelper()
                            h.isFollowingMode()||h.isPauseNavigation()||h.isRoutePlanningMode()||
                                app.getLocationProvider().getLocationSimulation().isRouteAnimating()||simulationStarted!=null
                        }
                    }.getOrDefault(true)
                    if(blocked) {
                        valhalla.notice("Wait for map initialization, or stop OsmAnd navigation/preview and bench tests first.")
                    } else if(intent?.getBooleanExtra("networkConsent",false)!=true) {
                        valhalla.notice("Route request requires explicit network consent.")
                    } else valhalla.plan(intent?.getStringExtra("direction"),intent?.getBooleanExtra("allowReroute",false)==true)
                    tick(true)
                }
            }
            "VALHALLA_SELECT" -> {
                if(DashboardState.provider.value=="VALHALLA"){
                    intent?.getStringExtra("direction")?.toIntOrNull()?.let{valhalla.select(it)}
                    tick(true)
                }
            }
            "VALHALLA_START" -> { if(DashboardState.provider.value=="VALHALLA"){valhalla.start();tick(true)} }
            "VALHALLA_RETRY" -> { if(DashboardState.provider.value=="VALHALLA"){valhalla.retry();tick(true)} }
            "LOCAL_MAP" -> { tick() }
            "IDLE" -> {
                cancelSimulation("Navigation stopped")
                ble.clearPending()
                // Explicit stop command, never an inferred cancel from missing data.
                if(DashboardState.provider.value=="GOOGLE") DashboardState.googleMuted.value=true
                else if(DashboardState.provider.value=="VALHALLA")valhalla.stop()
                else runCatching { (application as OsmandApplication).stopNavigation() }
                    .onFailure { NavDiagnostics.log("OsmAnd stop failed: ${it.javaClass.simpleName}") }
                lastPayload=null;lastRevision=null;tick()
            }
        }
        return START_NOT_STICKY
    }
    private fun simulatedSpeed(sec:Int):Int?=when {
        sec<8 -> 0; sec<23 -> 12; sec<28 -> 25; sec<63 -> 44; sec<78 -> 20; sec<83 -> 32
        sec<93 -> null; sec<98 -> 18; else -> 0
    }
    private fun finishRide(reason:String,r:RideReading) {
        val active=recording ?: return
        if(history.finish(active,r,System.currentTimeMillis(),reason)){
            recording=null;DashboardState.recording.value=false
            DashboardState.history.value=history.all();DashboardState.historyStatus.value="Ride saved: $reason"
        } else DashboardState.historyStatus.value="Unable to save ride; retry finish"
    }

    private fun tick(force: Boolean=false) {
        val now=SystemClock.elapsedRealtime()
        // If the initial registration failed, try again while our explicitly
        // location-enabled foreground service is running. Never request
        // background location permission or silently upgrade a BLE-only service.
        if(DashboardState.gpsEnabled.value && (lastGpsRegistrationCheck==0L || now-lastGpsRegistrationCheck>=10000L)) {
            lastGpsRegistrationCheck=now
            gps.start()
        }
        val selected=DashboardState.provider.value
        if(lastProvider!=selected){
            if(selected!="VALHALLA")valhalla.stop()
            lastProvider=selected
            cancelSimulation("Navigation provider changed")
            ble.clearPending();lastPayload=null;lastRevision=null;lastRouteSent=0
            NavDiagnostics.log("PROVIDER_SELECTED $selected")
        }
        val live=readActive()
        val engineStatus="${live.snapshot.state}: ${live.message}"
        if(engineStatus!=lastEngineStatus || now-lastEngineLog>=10000L) {
            NavDiagnostics.log("NAV_STATUS $engineStatus")
            lastEngineStatus=engineStatus;lastEngineLog=now
        }
        val sim=simulationStarted
        val simElapsed=if(sim!=null) now-sim else 0L
        if(sim!=null && (simElapsed>=BenchSequence.LENGTH_SECONDS*1000L || live.routeInProgress || live.snapshot.synthetic))
            cancelSimulation(if(simElapsed>=BenchSequence.LENGTH_SECONDS*1000L) "Completed" else "Navigation started")
        val step=simulationStarted?.let { ((now-it)/1000).toInt() } ?: -1
        val snapshot=if(step>=0)BenchSequence.at(step) else live.snapshot
        val testing=snapshot.synthetic
        DashboardState.engine.value=live
        DashboardState.simulation.value=if(step>=0)
            "TEST: ${snapshot.state} ${snapshot.maneuver} ${snapshot.turnMeters?.let { "$it m" } ?: "--"}"
            else if(live.snapshot.synthetic) "TEST: OsmAnd SDK simulation" else ""
        val real=gps.reading()
        if(!testing)lastRealRide=real
        if(testing && recording!=null)finishRide("Stopped before test",lastRealRide)
        if(!testing && recording!=null && (lastHistorySave==0L || now-lastHistorySave>=10000L)){
            val active=recording
            if(active!=null&&!history.checkpoint(active,real,System.currentTimeMillis()))
                DashboardState.historyStatus.value="Ride checkpoint failed"
            lastHistorySave=now
        }
        val cr=if(step>=0) CompassReading(90,"T") else if(testing)CompassReading() else compass.reading(gps.declination())
        DashboardState.compass.value=cr
        val r=if(step>=0) {
            val sec=step
            val speed=simulatedSpeed(sec)
            val distance=(0 until sec).sumOf { (simulatedSpeed(it) ?: 0)/3.6 }.toInt()
            val max=(0..sec).mapNotNull { simulatedSpeed(it) }.maxOrNull()
            RideReading(speed,if(speed!=null && speed>=7) (sec*9)%360 else null,
                distance,sec,if(sec>0) (distance*3.6/sec).toInt() else null,max,"BENCH TEST: synthetic GPS")
        } else if(testing) RideReading(status="TEST: SDK simulated route; real ride statistics hidden")
        else real
        DashboardState.ride.value=r
        if(!DashboardState.connected.value) {
            mapStatus(if(DashboardState.localMapEnabled.value)"Connect ESP32 for street view" else "Local map off",now)
            return
        }
        if(force || testing!=lastTest) {
            // Drop older queued values before switching mode; any in-flight write finishes first.
            ble.clearPending()
            ble.send(PacketProtocol.test(testing))
            lastTest=testing; lastPayload=null; lastRevision=null; lastGps=0; lastCompass=0; lastTrip=0
            latestConfig=null; lastTime=0; lastBattery=0; lastPing=0
        }
        if(force || config!=latestConfig || now-lastConfig>=60000) {
            ble.send(config.packet()); latestConfig=config; lastConfig=now
        }
        if(force || now-lastGps>=2000 || lastGps==0L) {
            ble.send(PacketProtocol.gps(r)); lastGps=now
        }
        if(force || lastCompass==0L || now-lastCompass>=2000) { ble.send(cr.packet()); lastCompass=now }
        if(force || now-lastTrip>=5000 || lastTrip==0L) {
            ble.send(PacketProtocol.trip(r)); ble.send(PacketProtocol.stats(r)); lastTrip=now
        }
        if(force || lastTime==0L || now-lastTime>=60000) { ble.send(PacketProtocol.time()); lastTime=now }
        if(force || lastBattery==0L || now-lastBattery>=15000) {
            val b=registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level=b?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1) ?: -1
            val scale=b?.getIntExtra(BatteryManager.EXTRA_SCALE,-1) ?: -1
            val status=b?.getIntExtra(BatteryManager.EXTRA_STATUS,-1)
            if(level>=0 && scale>0) { val percent=(level*100/scale).coerceIn(0,100); val charging=status==BatteryManager.BATTERY_STATUS_CHARGING || status==BatteryManager.BATTERY_STATUS_FULL && (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED,0) ?: 0)>0; DashboardState.battery.value="$percent%${if(charging) " (charging)" else ""}"; ble.send(PacketProtocol.battery(percent,charging)) }
            lastBattery=now
        }
        if(force || lastPing==0L || now-lastPing>=5000) { ble.send("PING"); lastPing=now }
        val payload=V3Protocol.payload(snapshot)
        val revision=if(step>=0) "bench:${step/5}" else if(DashboardState.provider.value=="VALHALLA")
            "${live.revision}:hint:${snapshot.approaching}:${snapshot.immediate}" else live.revision
        // The hint transition is urgent only for the BLE nav snapshot.
        // Do not change the underlying engine/map revision or route tracker.
        val changed=lastPayload?.contentEquals(payload)!=true
        val urgent=revision!=lastRevision
        // A 7-fragment route every second can starve the separate road-map
        // channel. Only pace far-away Valhalla changes when that layer is on.
        // All state/maneuver transitions, near turns and keepalives remain urgent.
        val farMap=DashboardState.provider.value=="VALHALLA"&&DashboardState.localMapEnabled.value&&
            snapshot.state==V3Protocol.State.ACTIVE&&!snapshot.synthetic&&!snapshot.held&&
            (snapshot.turnMeters?:0)>120
        val sendChanged=changed&&(!farMap||now-lastRouteSent>=1800L)
        if(force || urgent || sendChanged || now-lastRouteSent>=3000) {
            val frames=V31Transport.frames(snapshot,sequence++)
            NavDiagnostics.log("V301 QUEUE: state=${snapshot.state} maneuver=${snapshot.maneuver} distance=${snapshot.turnMeters} remaining=${snapshot.remainingMeters} fragments=${frames.size}")
            ble.sendSnapshot(frames,urgent)
            lastPayload=payload;lastRevision=revision;lastRouteSent=now
        }
        tickLocalMap(live,testing,now)
    }
    private fun notification(): Notification {
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("dashboard","Bike dashboard connection",NotificationManager.IMPORTANCE_LOW))
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop=PendingIntent.getService(this,1,Intent(this,DashboardService::class.java).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this,"dashboard").setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("Bike Dashboard V3").setContentText("Bluetooth and optional phone GPS active").setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Disconnect",stop).build()).build()
    }
    override fun onDestroy() { valhalla.stop();scope.cancel(); finishRide("Dashboard service stopped",lastRealRide); cancelSimulation(); gps.stop(); compass.stop(); DashboardState.compass.value=CompassReading(); ble.stop(); DashboardState.ride.value=RideReading(); DashboardState.gpsEnabled.value=false; DashboardState.running.value=false; DashboardState.connected.value=false; DashboardState.battery.value="--"; DashboardState.engine.value=EngineReading(); DashboardState.recording.value=false; stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy() }
}
