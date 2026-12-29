package com.herry.bikedashboard
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import net.osmand.plus.OsmandApplication
import net.osmand.plus.activities.MapActivity
import net.osmand.plus.settings.backend.ApplicationMode
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import com.herry.bikedashboard.v3.V3Protocol.State

class MainActivity : ComponentActivity() {
    // User-selected destination stays transient. Never route on receipt of a share.
    private var destinationText by mutableStateOf("")
    private var destinationStatus by mutableStateOf("")
    private var destinationResolving by mutableStateOf(false)
    private var resolvedDestination by mutableStateOf<DestinationInput.Result?>(null)
    private val destinationScope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var destinationJob:Job?=null
    private var destinationPage:android.app.Dialog?=null
    private var destinationGeneration=0L
    private var cloudEndpoint by mutableStateOf("")
    private var cloudToken by mutableStateOf("")
    private val cloudConfigured:Boolean
        get()=CloudLinkResolver.validEndpoint(cloudEndpoint)&&CloudLinkResolver.validToken(cloudToken)

    private fun saveCloudSettings(endpoint:String,token:String) {
        cancelDestinationResolution()
        cloudEndpoint=endpoint;cloudToken=token
        getSharedPreferences("rideit_private_resolver",MODE_PRIVATE).edit()
            .putString("endpoint",endpoint).putString("token",token).apply()
        destinationStatus=if(cloudConfigured)"Private cloud resolver enabled for short links." else "Private cloud resolver disabled."
    }

    @Composable
    private fun CloudResolverSettings() {
        var editing by remember{mutableStateOf(false)}
        val enabled=cloudConfigured
        Card(Modifier.fillMaxWidth()){
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("Private Google link resolver",style=MaterialTheme.typography.titleMedium)
                Text(if(enabled)"Configured — used when you request short-link resolution." else "Not configured — direct Google resolution only.")
                OutlinedButton(onClick={editing=true},modifier=Modifier.fillMaxWidth()){Text(if(enabled)"Edit resolver settings" else "Configure my Apps Script")}
                if(enabled) TextButton(onClick={saveCloudSettings("","")}){Text("Disable and forget resolver")}
            }
        }
        if(editing){
            var endpoint by remember{mutableStateOf(cloudEndpoint)}
            var token by remember{mutableStateOf(cloudToken)}
            AlertDialog(onDismissRequest={editing=false},title={Text("Your Apps Script")},
                text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text("When you tap Resolve, only the Google short link and access token are sent to your own Google Apps Script. No ride GPS or ride history is sent. Use your private deployment and never share its token.")
                    OutlinedTextField(value=endpoint,onValueChange={endpoint=it.trim()},label={Text("Web app /exec URL")},singleLine=true)
                    OutlinedTextField(value=token,onValueChange={token=it.trim()},label={Text("Private token")},singleLine=true,visualTransformation=PasswordVisualTransformation())
                }},
                confirmButton={TextButton(enabled=CloudLinkResolver.validEndpoint(endpoint)&&CloudLinkResolver.validToken(token),
                    onClick={saveCloudSettings(endpoint,token);editing=false}){Text("Save & enable")}},
                dismissButton={TextButton(onClick={editing=false}){Text("Cancel")}})
        }
    }
    private fun cancelDestinationResolution() {
        destinationGeneration++
        destinationJob?.cancel()
        destinationJob=null
        val page=destinationPage
        destinationPage=null
        page?.dismiss()
        destinationResolving=false
    }
    private fun receiveDestination(incoming: Intent?) {
        if(incoming==null || incoming.action!=Intent.ACTION_SEND) return
        if(DashboardState.provider.value=="VALHALLA"&&ValhallaUiState.state.value.phase in setOf(ValhallaPhase.PREVIEW,ValhallaPhase.GUIDING,ValhallaPhase.CALCULATING,ValhallaPhase.REROUTING)){
            destinationStatus="Stop or cancel the current Valhalla route before importing another destination. Share again afterward."
            setIntent(Intent(this,MainActivity::class.java))
            return
        }
        cancelDestinationResolution()
        resolvedDestination=null
        val shared=runCatching { incoming.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }.getOrNull()
        val result=DestinationInput.parse(shared)
        if(result!=null) {
            destinationText=result.query
            if(result.coordinates) showResolvedDestination(result)
            else destinationStatus="Destination received. Tap Resolve destination."
        } else {
            destinationText=""
            destinationStatus="No exact pin or supported Google Maps link. Use the map picker, offline search, or exact coordinates."
        }
        // Do not consume this again when the Activity is resumed/recreated.
        setIntent(Intent(this,MainActivity::class.java))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        NavDiagnostics.log("DASHBOARD_ACTIVITY_REUSED task=$taskId share=${intent.action==Intent.ACTION_SEND}")
        setIntent(intent)
        receiveDestination(intent)
    }

    private fun openGoogleMaps(link:String?=null) {
        val uri=Uri.parse(link ?: "https://www.google.com/maps")
        val mapIntent=Intent(Intent.ACTION_VIEW,uri).setPackage("com.google.android.apps.maps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(mapIntent) }
        catch(e:Exception) {
            try { startActivity(Intent(Intent.ACTION_VIEW,uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch(fallback:Exception) { destinationStatus="Google Maps or a browser is unavailable" }
        }
    }

    private fun openLinkBrowser(link:String) {
        // Explicit user action only. No third-party redirect service.
        val intent=Intent(Intent.ACTION_VIEW,Uri.parse(link))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(Intent(intent).setPackage("com.android.chrome")) }
        catch(_:Exception) {
            try { startActivity(Intent.createChooser(intent,"Open Maps link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch(_:Exception) { destinationStatus="No browser available. Use offline search or exact coordinates." }
        }
    }

    private fun chooseOfflineDestination(search:Boolean) {
        if(DashboardState.simulation.value.isNotEmpty()||
            (DashboardState.provider.value=="VALHALLA"&&ValhallaUiState.state.value.phase in
                setOf(ValhallaPhase.PREVIEW,ValhallaPhase.GUIDING,ValhallaPhase.CALCULATING,ValhallaPhase.REROUTING))){
            destinationStatus="Stop the current route or test before selecting another destination."
            return
        }
        val app=application as OsmandApplication
        if(app.isApplicationInitializing()){
            destinationStatus="Offline map initializing. Try again shortly."
            return
        }
        try {
            val h=app.getRoutingHelper()
            if(h.isFollowingMode()||h.isRoutePlanningMode()){
                destinationStatus="Stop the current OsmAnd route or preview before choosing a destination."
                return
            }
            cancelDestinationResolution()
            destinationStatus=if(search)"Select a found place, then Use this pin (or Share → Ride-it)." else
                "Long-press the exact destination, then tap Use this pin. Never use the camera centre."
            val key=if(search)DestinationMapPicker.EXTRA_SEARCH else DestinationMapPicker.EXTRA_PICK
            startActivity(Intent(this,MapActivity::class.java).putExtra(key,true))
        }catch(e:Exception){
            destinationStatus="Offline map could not open: ${e.javaClass.simpleName}"
        }catch(e:LinkageError){
            destinationStatus="Map SDK feature unavailable. Use the map's long-press → Share option."
        }
    }

    // The cloud expander may return a place ID without coordinates. Load that
    // exact place in a visible browser and accept only a matching explicit pin.
    private fun openPlacePage(link:String,generation:Long):Boolean {
        if(PlacePagePin.startLink(link)==null || generation!=destinationGeneration ||
            isFinishing || isDestroyed) return false
        destinationText=link
        destinationResolving=true
        destinationStatus="Opening selected Maps place to resolve its exact pin…"
        try {
            destinationPage=PlacePageResolver.open(this,link,{ pin ->
                if(generation==destinationGeneration) {
                    destinationPage=null;destinationResolving=false
                    showResolvedDestination(pin)
                    NavDiagnostics.log("DEST_PLACE_PAGE_PIN_MATCH")
                }
            },{
                if(generation==destinationGeneration) {
                    destinationPage=null;destinationResolving=false
                    destinationStatus="Place lookup cancelled. Tap Resolve to retry."
                }
            },{
                if(generation==destinationGeneration) {
                    destinationPage=null;destinationResolving=false
                    destinationStatus="In Chrome, wait for the place to load, then copy its full address bar URL back here."
                    openLinkBrowser(link)
                }
            })
            return true
        } catch(e:Exception) {
            destinationResolving=false
            destinationStatus="In-app browser unavailable. Open link in Chrome; copy the loaded address bar URL."
            NavDiagnostics.log("DEST_PLACE_PAGE_FAILED "+e.javaClass.simpleName)
            return true
        } catch(e:LinkageError) {
            destinationResolving=false
            destinationStatus="System WebView unavailable. Open link in Chrome; copy the loaded address bar URL."
            return true
        }
    }

    private fun findImportedDestination(forceDirect:Boolean=false) {
        val dest=DestinationInput.parse(destinationText)
        if(dest==null) {
            destinationStatus="Paste one Google Maps HTTPS link or decimal latitude, longitude."
            return
        }
        cancelDestinationResolution()
        resolvedDestination=null
        if(dest.coordinates) {
            showResolvedDestination(dest)
            return
        }
        val generation=destinationGeneration
        if(openPlacePage(dest.query,generation)) return
        destinationResolving=true
        val useCloud=!forceDirect&&CloudLinkResolver.isShortLink(dest.query)&&cloudConfigured
        val endpoint=cloudEndpoint
        val token=cloudToken
        destinationStatus=if(useCloud)"Resolving through your Apps Script…" else "Resolving exact destination coordinates…"
        destinationJob=destinationScope.launch {
            try {
                if(useCloud){
                    NavDiagnostics.log("DEST_CLOUD_REQUEST")
                    val expanded=withContext(Dispatchers.IO){CloudLinkResolver.resolve(endpoint,token,dest.query)}
                    if(generation!=destinationGeneration)return@launch
                    val pin=expanded.destination
                    NavDiagnostics.log("DEST_CLOUD_RESULT exactPin=${pin!=null}")
                    if(pin!=null&&pin.coordinates)showResolvedDestination(pin)
                    else {
                        destinationText=expanded.url
                        if(!openPlacePage(expanded.url,generation))
                            destinationStatus="Link expanded, but no supported exact place pin is encoded. Open in Chrome and copy the loaded URL or exact coordinates."
                    }
                    return@launch
                }
                val result=withContext(Dispatchers.IO) { DestinationInput.resolveWithTrace(dest) { line -> NavDiagnostics.log(line) } }
                if(generation!=destinationGeneration) return@launch
                NavDiagnostics.log("DEST_RESOLVE: status="+result.status+" redirects="+result.redirects)
                val resolved=result.destination
                if(resolved!=null && resolved.coordinates) showResolvedDestination(resolved)
                else if(result.expandedUrl==null||!openPlacePage(result.expandedUrl,generation))
                    destinationStatus="Link not resolved: "+result.status+
                        ". Open the shared link in Google Maps, copy its exact destination coordinates, or paste an expanded Maps URL."

            } catch(e:CancellationException) {
                throw e
            } catch(e:Exception) {
                val kind = if(e is CloudLinkResolver.Failure) {
                    e.code
                } else if(e is DestinationInput.LinkTransportException) {
                    "${e.kind}: ${e.host} (${e.phase})"
                } else if(e is DestinationInput.HttpStatusException) {
                    "HTTP "+e.statusCode
                } else {
                    e.javaClass.simpleName
                }
                // Log the failure type, not the URL or private route coordinates.
                android.util.Log.e("BikeNavigation",
                    "Destination resolution failed: "+kind+
                        " | cause="+(e.cause?.javaClass?.simpleName ?: "none"))
                if(generation==destinationGeneration) {
                    NavDiagnostics.log("DEST_RESOLVE_FAILED $kind")
                    destinationStatus=if(useCloud)
                        "Private resolver failed ($kind). Check the web app deployment and token; or try Resolve directly / exact coordinates."
                    else if(e is DestinationInput.LinkTransportException)
                        "Google link host unreachable ($kind). Configure your private Apps Script resolver, open in browser, or choose the pin on the offline map."
                    else "Resolution failed: "+kind+". Use the browser, offline search or exact pin coordinates."
                }
            } finally {
                if(generation==destinationGeneration) {
                    // A foreground place dialog owns resolution until it closes.
                    if(destinationPage==null)destinationResolving=false
                    destinationJob=null
                }
            }
        }
    }

    private fun showResolvedDestination(dest:DestinationInput.Result) {
        if(!dest.coordinates) return
        resolvedDestination=dest
        if(DashboardState.provider.value=="VALHALLA") {
            destinationText=dest.query.removePrefix("geo:")
            destinationStatus="Exact coordinates ready. Verify the pin, then Calculate route."
        } else destinationStatus="Exact coordinates ready. Press Preview motorcycle route."
    }

    private fun previewDestinationRoute() {
        val dest=resolvedDestination ?: return
        if(isFinishing || isDestroyed) return
        val routeUri=DestinationInput.routePreviewUri(dest) ?: run {
            destinationStatus="Invalid destination coordinates."
            return
        }
        val app=application as OsmandApplication
        if(app.isApplicationInitializing()) {
            destinationStatus="Map engine initializing; wait, then try again."
            return
        }
        if(!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            destinationStatus="Allow precise location in app settings, then disconnect and reconnect the dashboard before calculating a route."
            return
        }
        try {
            val h=app.getRoutingHelper()
            if(h.isFollowingMode()||h.isPauseNavigation()||h.isRoutePlanningMode()||DashboardState.simulation.value.isNotBlank()||
                app.getLocationProvider().getLocationSimulation().isRouteAnimating()) {
                destinationStatus="Stop current navigation, route preview or bench test before starting a new route."
                return
            }
            val settings=app.getSettings()
            // Do not leave old pin/search handoffs pending; neither is used for a route preview.
            settings.getAndClearSearchRequestToShow()
            val oldPin=settings.getAndClearMapLocationToShow()
            settings.getAndClearMapLabelToShow(oldPin)
            settings.getAndClearObjectToShow()
            settings.getAndClearEditObjectToShow()
            settings.isRouteToPointNavigateAndClear()
            ApplicationMode.changeProfileAvailability(ApplicationMode.MOTORCYCLE,true,app)
            settings.setApplicationMode(ApplicationMode.MOTORCYCLE)
            // SDK IntentHelper recognizes this internal URI, calls navigateToPoint
            // and enterRoutePlanningModeGivenGpx. No context-menu pin, no browser,
            // no network lookup of the osmand.net URL, and no automatic Start.
            val routeIntent=Intent(this,MapActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse(routeUri))
            android.util.Log.i("BikeNavigation","DEST_PREVIEW: direct SDK route, connected="+DashboardState.connected.value)
            destinationStatus="Route preview requested. Verify the endpoint and press Start in OsmAnd."
            startActivity(routeIntent)
        } catch(e:Exception) {
            android.util.Log.e("BikeNavigation","DEST_PREVIEW_FAILED: "+e.javaClass.simpleName)
            destinationStatus="Could not open route preview: "+e.javaClass.simpleName
        } catch(e:LinkageError) {
            android.util.Log.e("BikeNavigation","DEST_PREVIEW_FAILED: "+e.javaClass.simpleName)
            destinationStatus="OsmAnd SDK route handoff is incompatible: "+e.javaClass.simpleName
        }
    }

    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if(required().all { granted(it) }) startDashboard() else DashboardState.status.value="Bluetooth/scanning permission denied"
    }
    private val notificationPermission=registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private fun granted(p:String)=checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED
    private fun required()=if(Build.VERSION.SDK_INT>=31) arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    private fun startDashboard() {
        command("START")
        if(Build.VERSION.SDK_INT>=33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    private fun connect() {
        val requested=(required().toList()+listOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION)).distinct()
        if(requested.all { granted(it) }) startDashboard() else permissions.launch(requested.toTypedArray())
    }
    private fun command(action:String, direction:String?=null,networkConsent:Boolean=false,allowReroute:Boolean=false) {
        val i=Intent(this,DashboardService::class.java).setAction(action).putExtra("direction",direction)
            .putExtra("networkConsent",networkConsent).putExtra("allowReroute",allowReroute)
        if(action=="STOP") stopService(i) else try { startForegroundService(i) } catch(e:Exception) { DashboardState.status.value="Cannot start service: ${e.message}" }
    }
    private fun openMap(download:Boolean=false) {
        val app=application as OsmandApplication
        if(app.isApplicationInitializing()) {
            DashboardState.status.value="Map engine initializing; try again in a moment"
            return
        }
        try {
            if(download) startActivity(Intent(this,app.getAppCustomization().getDownloadActivity()))
            else {
                val h=app.getRoutingHelper()
                if(!h.isFollowingMode()&&!h.isRoutePlanningMode()){
                    ApplicationMode.changeProfileAvailability(ApplicationMode.MOTORCYCLE,true,app)
                    app.getSettings().setApplicationMode(ApplicationMode.MOTORCYCLE)
                }
                startActivity(Intent(this,MapActivity::class.java))
            }
        } catch(e:Exception) { DashboardState.status.value="Map could not open: ${e.message}" }
    }
    private fun stopRoute() {
        if(DashboardState.provider.value=="GOOGLE") DashboardState.googleMuted.value=true
        if(DashboardState.running.value)command("IDLE")
        else if(DashboardState.provider.value=="GOOGLE"||DashboardState.provider.value=="VALHALLA") return
        else runCatching { (application as OsmandApplication).stopNavigation() }
            .onFailure { DashboardState.status.value="Unable to stop navigation: ${it.message}" }
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        NavDiagnostics.log("DASHBOARD_ACTIVITY_CREATED task=$taskId root=$isTaskRoot")
        val resolverPrefs=getSharedPreferences("rideit_private_resolver",MODE_PRIVATE)
        cloudEndpoint=resolverPrefs.getString("endpoint","").orEmpty()
        cloudToken=resolverPrefs.getString("token","").orEmpty()
        DashboardState.localMapEnabled.value=getSharedPreferences("rideit_map",MODE_PRIVATE).getBoolean("enabled",true)
        if(!DashboardState.running.value) DashboardState.localMapStatus.value=
            if(DashboardState.localMapEnabled.value)"Connect ESP32 for street view" else "Local map off"
        receiveDestination(intent)
        DashboardState.history.value=RideHistory(this).all()
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { Dashboard() } } }
    }
    override fun onStop() {
        if(destinationResolving) {
            cancelDestinationResolution()
            destinationStatus="Link resolution paused. Tap Resolve destination to retry."
        }
        super.onStop()
    }
    override fun onDestroy() {
        cancelDestinationResolution()
        destinationScope.cancel()
        super.onDestroy()
    }
    @Composable private fun Dashboard() {
        val running by DashboardState.running.collectAsState(); val connected by DashboardState.connected.collectAsState(); val status by DashboardState.status.collectAsState(); val packet by DashboardState.lastPacket.collectAsState(); val battery by DashboardState.battery.collectAsState()
        val navWrite by DashboardState.lastNavigationWrite.collectAsState()
        val simulation by DashboardState.simulation.collectAsState()
        val benchStatus by DashboardState.benchStatus.collectAsState()
        val ride by DashboardState.ride.collectAsState()
        val compass by DashboardState.compass.collectAsState()
        val gpsEnabled by DashboardState.gpsEnabled.collectAsState()
        val engine by DashboardState.engine.collectAsState()
        val provider by DashboardState.provider.collectAsState()
        val localMap by DashboardState.localMapEnabled.collectAsState()
        val mapStatus by DashboardState.localMapStatus.collectAsState()
        val googleMuted by DashboardState.googleMuted.collectAsState()
        fun selectProvider(value:String) {
            if(value==provider)return
            cancelDestinationResolution()
            DashboardState.provider.value=value
            DashboardState.googleMuted.value=false
            if(running)command("PROVIDER")
        }
        val recording by DashboardState.recording.collectAsState()
        val history by DashboardState.history.collectAsState()
        val historyStatus by DashboardState.historyStatus.collectAsState()
        var confirmClear by remember { mutableStateOf(false) }
        var config by remember { mutableStateOf(DisplaySettings.load(this@MainActivity)) }
        fun saveConfig(value:DisplaySettings) {
            config=value
            value.save(this@MainActivity)
            if(running) command("CONFIG")
        }
        Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Ride-it V3.3 Navigation",style=MaterialTheme.typography.headlineMedium)
            Text("Experimental Valhalla mode • verify before riding",style=MaterialTheme.typography.bodySmall)
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) { Text(if(connected) "Connected" else "Not connected",style=MaterialTheme.typography.titleLarge); Text(status); Text("Service: ${if(running) "Running" else "Stopped"}"); Text("Phone battery: $battery"); Text("Last BLE write: $packet"); Text("Last navigation BLE write: $navWrite") } }
            Button(onClick={connect()},enabled=!running,modifier=Modifier.fillMaxWidth()) { Text("Scan & Connect") }
            OutlinedButton(onClick={command("STOP")},enabled=running,modifier=Modifier.fillMaxWidth()) { Text("Disconnect & Stop Service") }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("Navigation source",style=MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected=provider=="GOOGLE",onClick={selectProvider("GOOGLE")},label={Text("Google turns")})
                        FilterChip(selected=provider=="OSMAND",onClick={selectProvider("OSMAND")},label={Text("Actual route")})
                    }
                    FilterChip(selected=provider=="VALHALLA",onClick={selectProvider("VALHALLA")},label={Text("Valhalla pilot")})
                    if(provider=="GOOGLE"){
                        Text("Google Maps: turn instructions only; exact route and total distance may be unavailable.")
                        Text("For the highlighted route and full journey distance, stop Google navigation and select Actual route.")
                        OutlinedButton(onClick={selectProvider("OSMAND");openMap()},modifier=Modifier.fillMaxWidth()){Text("Choose destination on offline route map")}
                        Button(onClick={
                            DashboardState.googleMuted.value=false
                            if(running)command("PROVIDER")
                            openGoogleMaps()
                        },modifier=Modifier.fillMaxWidth()){Text("Open Google Maps")}
                        DestinationInput.parse(destinationText)?.let { dest ->
                            OutlinedButton(onClick={
                                DashboardState.googleMuted.value=false
                                if(running)command("PROVIDER")
                                val uri=if(dest.coordinates) "https://www.google.com/maps/dir/?api=1&destination=${dest.latitude},${dest.longitude}&travelmode=two-wheeler" else dest.query
                                openGoogleMaps(uri)
                            },modifier=Modifier.fillMaxWidth()){Text("Open shared destination in Google Maps")}
                        }
                        OutlinedButton(onClick={startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))},modifier=Modifier.fillMaxWidth()){
                            Text("Enable navigation notification access")
                        }
                        Text("Optional: read the visible Google Maps navigation card only when its instruction matches the current Maps notification. No taps, screenshots or uploads. You may revoke this permission at any time.",style=MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick={startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))},modifier=Modifier.fillMaxWidth()){
                            Text("Optional: Enable Maps card access")
                        }
                        if(googleMuted)Button(onClick={DashboardState.googleMuted.value=false;if(running)command("PROVIDER")}){Text("Resume dashboard guidance")}
                        else OutlinedButton(onClick={stopRoute()}){Text("Pause dashboard guidance")}
                        Text("End real navigation in Google Maps itself. The dashboard does not control Maps. Keep the Maps app as your navigation authority.",style=MaterialTheme.typography.bodySmall)
                    } else if(provider=="OSMAND") {
                        Text("Actual route mode (OsmAnd): use this map as your navigation authority. No Google link needed.")
                        Button(onClick={openMap()},modifier=Modifier.fillMaxWidth()){Text("Open route map — select destination")}
                        OutlinedButton(onClick={openMap(true)},modifier=Modifier.fillMaxWidth()){Text("Download regional offline map")}
                    } else {
                        Text("Valhalla motorcycle routing pilot. Stop Google Maps navigation and OsmAnd navigation/preview before using it.")
                        Text("Route calculation uses the public online test service. Tracking of the calculated route is local; new routes and rerouting need internet.",style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if(provider=="VALHALLA"||provider=="OSMAND")CloudResolverSettings()
            if(provider=="VALHALLA") ValhallaPanel(
                running=running,gpsEnabled=gpsEnabled,destinationText=destinationText,
                onDestinationChange={cancelDestinationResolution();resolvedDestination=null;destinationText=it.take(4096);destinationStatus=""},
                openMaps={openGoogleMaps()},pickMap={chooseOfflineDestination(false)},searchMap={chooseOfflineDestination(true)},
                resolveDestination={findImportedDestination()},resolveDirect={findImportedDestination(true)},cloudConfigured=cloudConfigured,
                cancelResolution={cancelDestinationResolution();destinationStatus="Resolution cancelled."},
                resolving=destinationResolving,destinationStatus=destinationStatus,
                openLink={openGoogleMaps(it)},openBrowser={openLinkBrowser(it)},
                copyLink={link->
                    val clipboard=getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Maps link",link))
                    destinationStatus="Link copied. Open it in Chrome, then copy the expanded URL or exact pin coordinates."
                },
                plan={coords,automatic->command("VALHALLA_PLAN",coords,true,automatic)},
                selectRoute={index->command("VALHALLA_SELECT",index.toString())},
                start={command("VALHALLA_START")},retry={command("VALHALLA_RETRY")},stop={stopRoute()}
            )
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                Text("Real local road map",style=MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Switch(checked=localMap,onCheckedChange={
                        DashboardState.localMapEnabled.value=it
                        getSharedPreferences("rideit_map",MODE_PRIVATE).edit().putBoolean("enabled",it).apply()
                        if(running)command("LOCAL_MAP")
                        else DashboardState.localMapStatus.value=if(it)"Connect ESP32 for street view" else "Local map off"
                    })
                    Text(if(localMap)"Map layer enabled" else "Map layer off")
                }
                Text(mapStatus)
                Text("STREETS follows real phone GPS even without a destination or active route. Enabled by default. Download the local offline region, grant precise location, and connect ESP32. A stale or unavailable fix is never shown as a live position.",style=MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick={openMap(true)},modifier=Modifier.fillMaxWidth()){Text("Download offline regional map")}
            } }
            if(provider=="OSMAND") Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("Find destination",style=MaterialTheme.typography.titleLarge)
                    Text("Optional: import exact destination coordinates. Or select your destination directly on the offline route map above.")
                    OutlinedButton(onClick={chooseOfflineDestination(false)},modifier=Modifier.fillMaxWidth()) { Text("Choose destination on offline map") }
                    OutlinedButton(onClick={chooseOfflineDestination(true)},modifier=Modifier.fillMaxWidth()) { Text("Search offline places") }
                    Button(onClick={openGoogleMaps()},modifier=Modifier.fillMaxWidth()) { Text("Open Google Maps") }
                    OutlinedTextField(
                        value=destinationText,
                        onValueChange={cancelDestinationResolution();resolvedDestination=null;destinationText=it.take(4096);destinationStatus=""},
                        modifier=Modifier.fillMaxWidth(),
                        label={Text("Google Maps link or coordinates")},
                        placeholder={Text("Latitude, longitude")},
                        maxLines=3
                    )
                    Button(onClick={findImportedDestination()},
                        enabled=destinationText.isNotBlank()&&!destinationResolving,
                        modifier=Modifier.fillMaxWidth()) { Text(if(destinationResolving) "Resolving…" else "Resolve destination") }
                    if(cloudConfigured&&DestinationInput.parse(destinationText)?.let { !it.coordinates&&CloudLinkResolver.isShortLink(it.query) }==true)
                        OutlinedButton(onClick={findImportedDestination(true)},enabled=!destinationResolving,modifier=Modifier.fillMaxWidth()){Text("Resolve directly (without cloud)")}
                    if(destinationResolving) TextButton(onClick={cancelDestinationResolution();destinationStatus="Resolution cancelled."}) { Text("Cancel resolution") }
                    val link=DestinationInput.parse(destinationText)?.takeUnless { it.coordinates }?.query
                    if(link!=null) {
                        OutlinedButton(onClick={openGoogleMaps(link)},modifier=Modifier.fillMaxWidth()) { Text("Open shared link in Google Maps") }
                        OutlinedButton(onClick={openLinkBrowser(link)},modifier=Modifier.fillMaxWidth()) { Text("Open link in browser") }
                        OutlinedButton(onClick={
                            val clipboard=getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Maps link",link))
                            destinationStatus="Link copied. Paste it into Chrome's address bar; after it opens, copy the expanded URL back here."
                        },modifier=Modifier.fillMaxWidth()) { Text("Copy link for browser") }
                    }
                    if(destinationText.isNotEmpty()) TextButton(onClick={cancelDestinationResolution();resolvedDestination=null;destinationText="";destinationStatus=""}) { Text("Clear destination") }
                    if(destinationStatus.isNotBlank())Text(destinationStatus)
                    resolvedDestination?.let { resolved ->
                        Text("Destination: "+resolved.query.removePrefix("geo:"))
                        Button(onClick={previewDestinationRoute()},enabled=!destinationResolving,modifier=Modifier.fillMaxWidth()) {
                            Text("Preview motorcycle route")
                        }
                    }
                    Text("If a link cannot be resolved, open Google Maps, long-press the exact spot, then copy and paste its decimal latitude and longitude here. Verify the route endpoint before starting.",style=MaterialTheme.typography.bodySmall)
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("Current navigation",style=MaterialTheme.typography.titleLarge)
                    Text(when(provider){"GOOGLE"->"Google Maps • current active notification";"VALHALLA"->"Valhalla • motorcycle route (estimated guidance)";else->"OsmAnd • OpenStreetMap"},style=MaterialTheme.typography.bodySmall)
                    Text(engine.message)
                    val n=engine.snapshot
                    if(n.state==State.ACTIVE){
                        Text(engine.instruction ?: n.maneuver.name,fontSize=26.sp)
                        Text(if(n.held)"LAST — verify phone" else if(n.immediate)"NOW" else if(n.approaching)"NEAR" else n.turnMeters?.let { "$it m" } ?: "Distance not reported",fontSize=32.sp)
                        n.exit?.let { Text("Exit $it") }
                        if(n.roundShape.name!="UNKNOWN")Text("Roundabout exit direction: ${n.roundShape.name}")
                        Text("Remaining: "+(n.remainingMeters?.let { String.format(Locale.US,"%.2f km",it/1000.0) } ?: if(n.held)"Awaiting update" else if(provider=="GOOGLE")"Not supplied by Maps" else "Waiting for route"))
                        Text(if(n.preview!=null&&!n.synthetic&&!n.held) "OLED route page available (selected route geometry)" else "OLED route page hidden — no verified live route geometry")
                        if(n.held)Text("LAST instruction only — check phone for fresh guidance")
                        Text("Time: "+(n.remainingSeconds?.let { "${((it+59)/60)/60}h ${((it+59)/60)%60}m" } ?: "--"))
                        Text("ETA: "+(n.etaMinute?.let { String.format(Locale.US,"%02d:%02d",it/60,it%60) } ?: "--"))
                        if(provider=="GOOGLE")Text("Road to turn onto: "+(engine.nextRoad ?: "--")) else Text("Road: "+(engine.currentRoad ?: "--"))
                        if(provider!="GOOGLE")engine.nextRoad?.let { Text("Next road: $it") }
                        if(n.next.name!="UNKNOWN")Text("Next maneuver: ${n.next.name}")
                        engine.fullLanes?.let { Text("Recommended lanes (left to right): $it") }
                    }
                    engine.profile?.let { Text("Routing profile: $it",style=MaterialTheme.typography.bodySmall) }
                    if(provider=="OSMAND"){
                    Button(onClick={openMap()},modifier=Modifier.fillMaxWidth()) { Text("Open motorcycle map") }
                    OutlinedButton(onClick={openMap(true)},modifier=Modifier.fillMaxWidth()) { Text("Download offline maps") }
                    OutlinedButton(onClick={stopRoute()},modifier=Modifier.fillMaxWidth(),enabled=engine.routeInProgress||!running||simulation.isNotBlank()) { Text("Stop map navigation") }
                    Text("Check Ride information for GPS readiness. Select a destination and press Start in the map. Connect the ESP32 first for OLED updates.",style=MaterialTheme.typography.bodySmall)
                    } else if(provider=="GOOGLE") Text("A missing value is not guessed. Google Maps does not provide route geometry through this feed.",style=MaterialTheme.typography.bodySmall)
                    else Text("Valhalla progress is locally matched to the selected route. If GPS or the route match is uncertain, guidance is withheld.",style=MaterialTheme.typography.bodySmall)
                    if(simulation.isNotBlank()) Text(simulation)
                    Text("Phone compass: ${compass.label()}")
                    Text("Phone top edge reference; not bike orientation.",style=MaterialTheme.typography.bodySmall)
                }
            }
            Text("Ride information", style=MaterialTheme.typography.titleLarge)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text(ride.status)
                    Text("${ride.speed ?: "--"} km/h", fontSize=36.sp)
                    Text("Course: ${ride.heading?.let { "${it}°" } ?: "--"}")
                    Text("Estimated trip: ${String.format(java.util.Locale.US,"%.2f",ride.meters/1000.0)} km")
                    Text("Elapsed: ${ride.seconds/3600}h ${ride.seconds/60%60}m ${ride.seconds%60}s")
                    Text("Average: ${ride.average ?: "--"}   Max: ${ride.maximum ?: "--"} km/h")
                    Text("Trip estimates reset when the service stops. Time includes stops. Not a replacement for the bike speedometer.",style=MaterialTheme.typography.bodySmall)
                    if(running && !gpsEnabled) Text("Precise location not granted. Stop, reconnect and allow precise location to enable GPS.")
                    OutlinedButton(onClick={command("RESET_TRIP")}, enabled=running && simulation.isBlank() && !recording) { Text("Reset trip") }
                }
            }
            Text("Ride history",style=MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button(onClick={command("RECORD_START")},enabled=running&&gpsEnabled&&!recording&&simulation.isBlank(),modifier=Modifier.weight(1f)){ Text("Start ride") }
                OutlinedButton(onClick={command("RECORD_END")},enabled=recording,modifier=Modifier.weight(1f)){ Text("Finish & save") }
            }
            Text(if(recording) "Recording a real ride" else "No ride recording active")
            if(historyStatus.isNotBlank())Text(historyStatus)
            Text("Summaries are stored locally; no route coordinates are saved. Latest 100 rides retained.",style=MaterialTheme.typography.bodySmall)
            if(history.isEmpty())Text("No saved rides yet.")
            history.forEach { r ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(Date(r.started)),style=MaterialTheme.typography.titleMedium)
                        Text(String.format(Locale.US,"%.2f km",r.meters/1000.0)+" • ${r.seconds/3600}h ${r.seconds/60%60}m")
                        Text("Avg ${r.average ?: "--"} / Max ${r.maximum ?: "--"} km/h")
                        Text(r.reason,style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
            OutlinedButton(onClick={confirmClear=true},enabled=history.isNotEmpty()&&!recording){ Text("Clear saved rides") }
            if(confirmClear)AlertDialog(onDismissRequest={confirmClear=false},
                title={Text("Delete saved rides?")},text={Text("This removes locally saved ride summaries.")},
                confirmButton={TextButton(onClick={
                    confirmClear=false
                    if(running)command("HISTORY_CLEAR")
                    else { val h=RideHistory(this@MainActivity);DashboardState.historyStatus.value=if(h.clear())"Ride history cleared" else "Active recording must be recovered first";DashboardState.history.value=h.all() }
                }){Text("Delete")}},dismissButton={TextButton(onClick={confirmClear=false}){Text("Cancel")}})
            Text("Display settings",style=MaterialTheme.typography.titleLarge)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("OLED contrast: ${config.contrast}")
                    Slider(value=config.contrast.toFloat(),onValueChange={config=config.copy(contrast=it.toInt())},onValueChangeFinished={saveConfig(config)},valueRange=16f..127f)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        Text("Auto-open navigation"); Switch(checked=config.autoNav,onCheckedChange={saveConfig(config.copy(autoNav=it))})
                    }
                    Text("Home layout")
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected=config.theme==0,onClick={saveConfig(config.copy(theme=0))},label={Text("Clock")})
                        FilterChip(selected=config.theme==1,onClick={saveConfig(config.copy(theme=1))},label={Text("Ride")})
                    }
                    Text("Saved on phone and sent on connection.",style=MaterialTheme.typography.bodySmall)
                }
            }
            Text("Navigation diagnostics",style=MaterialTheme.typography.titleLarge)
            Text("Local session log includes engine state, distances and BLE events. Review before sharing.",style=MaterialTheme.typography.bodySmall)
            var diagnosticStatus by remember { mutableStateOf("") }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick={
                    val content=NavDiagnostics.text()
                    if(content.isBlank()) diagnosticStatus="No navigation events recorded yet"
                    else {
                        val clipboard=getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("BikeNavigation",content))
                        diagnosticStatus="Copied navigation logs"
                    }
                }) { Text("Copy logs") }
                OutlinedButton(onClick={NavDiagnostics.clear(); diagnosticStatus="Session log cleared"}) { Text("Clear logs") }
            }
            if(diagnosticStatus.isNotBlank())Text(diagnosticStatus)
            Text("Structured protocol bench",style=MaterialTheme.typography.titleLarge)
            Text("Stationary desk test only. All directions, map geometry and simulated ride readings are fictional.")
            Text(benchStatus)
            if(simulation.isNotBlank()) Text(simulation)
            Button(onClick={command("SIMULATE")},enabled=connected&&!engine.routeInProgress&&!recording&&simulation.isBlank(),modifier=Modifier.fillMaxWidth()) { Text("Run 75-second V3 simulation") }
            OutlinedButton(onClick={command("STOP_TEST")},enabled=running && simulation.isNotBlank() && !engine.snapshot.synthetic,modifier=Modifier.fillMaxWidth()) { Text("Stop bench test") }
        }
    }
}
