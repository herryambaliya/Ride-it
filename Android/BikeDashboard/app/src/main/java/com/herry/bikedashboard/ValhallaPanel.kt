package com.herry.bikedashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.herry.bikedashboard.v3.ValhallaRoute
import com.herry.bikedashboard.v3.ReroutePolicy
import com.herry.bikedashboard.v3.RouteGeometry.Point
import kotlin.math.cos
import kotlin.math.min
import java.util.Locale

@Composable
internal fun ValhallaPanel(
    running:Boolean,gpsEnabled:Boolean,destinationText:String,onDestinationChange:(String)->Unit,
    openMaps:()->Unit,pickMap:()->Unit,searchMap:()->Unit,resolveDestination:()->Unit,resolveDirect:()->Unit,cloudConfigured:Boolean,cancelResolution:()->Unit,
    resolving:Boolean,destinationStatus:String,openLink:(String)->Unit,openBrowser:(String)->Unit,copyLink:(String)->Unit,plan:(String,Boolean)->Unit,selectRoute:(Int)->Unit,start:()->Unit,retry:()->Unit,stop:()->Unit
){
    val ui by ValhallaUiState.state.collectAsState()
    var automatic by rememberSaveable{mutableStateOf(true)}
    var confirm by remember{mutableStateOf(false)}
    val busy=ui.phase in setOf(ValhallaPhase.CALCULATING,ValhallaPhase.REROUTING)
    val guiding=ui.phase==ValhallaPhase.GUIDING
    val input=DestinationInput.parse(destinationText)
    val parsed=input?.takeIf{it.coordinates}
    val link=input?.takeUnless{it.coordinates}?.query
    val canRequest=running&&gpsEnabled&&!ui.requestInFlight&&ui.cooldownSeconds==0L
    val canPlan=canRequest&&!busy&&!guiding&&!resolving&&parsed!=null&&ui.phase!=ValhallaPhase.PREVIEW
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Valhalla motorcycle navigation",style=MaterialTheme.typography.titleLarge)
            Text(ui.message)
            if(ui.cooldownSeconds>0&&!busy)Text("Next route request available in ${ui.cooldownSeconds} s.")
            if(!running)Text("Scan & Connect first to start the location-enabled dashboard service.")
            else if(!gpsEnabled)Text("Reconnect with precise location permission enabled.")
            OutlinedTextField(value=destinationText,onValueChange=onDestinationChange,
                enabled=!busy&&!guiding&&!resolving&&ui.phase!=ValhallaPhase.PREVIEW,modifier=Modifier.fillMaxWidth(),
                label={Text("Google Maps link or coordinates")},maxLines=2)
            val choosing=!busy&&!guiding&&!resolving&&ui.phase!=ValhallaPhase.PREVIEW
            OutlinedButton(onClick=openMaps,enabled=choosing,modifier=Modifier.fillMaxWidth()){Text("Search in Google Maps and share destination")}
            OutlinedButton(onClick=pickMap,enabled=choosing,modifier=Modifier.fillMaxWidth()){Text("Choose destination on offline map")}
            OutlinedButton(onClick=searchMap,enabled=choosing,modifier=Modifier.fillMaxWidth()){Text("Search places in Ride-it (offline)")}
            Text("For a map pin, long-press the exact point and tap Use this pin. Offline search is limited to downloaded place data. For broader search, use Google Maps and Share to Ride-it.",style=MaterialTheme.typography.bodySmall)
            if(link!=null || resolving){
                Button(onClick=resolveDestination,enabled=!busy&&!guiding&&!resolving&&ui.phase!=ValhallaPhase.PREVIEW,modifier=Modifier.fillMaxWidth()){Text(if(resolving)"Resolving link…" else if(cloudConfigured&&link!=null&&CloudLinkResolver.isShortLink(link))"Resolve with my Apps Script" else "Resolve destination link")}
                if(cloudConfigured&&link!=null&&CloudLinkResolver.isShortLink(link))
                    OutlinedButton(onClick=resolveDirect,enabled=choosing,modifier=Modifier.fillMaxWidth()){Text("Resolve directly (without cloud)")}
                if(resolving)TextButton(onClick=cancelResolution){Text("Cancel resolution")}
                if(link!=null){
                    OutlinedButton(onClick={openLink(link)},modifier=Modifier.fillMaxWidth()){Text("Open shared link in Google Maps")}
                    OutlinedButton(onClick={openBrowser(link)},modifier=Modifier.fillMaxWidth()){Text("Open link in browser")}
                    OutlinedButton(onClick={copyLink(link)},modifier=Modifier.fillMaxWidth()){Text("Copy link for browser")}
                }
            }
            if(destinationStatus.isNotBlank())Text(destinationStatus,style=MaterialTheme.typography.bodySmall)
            if(link!=null&&!resolving)Text("If the short-link host times out, configure your own Apps Script above. Expanded URLs with exact pins and manual coordinates need no resolution request.",style=MaterialTheme.typography.bodySmall)
            if(parsed==null&&destinationText.isNotBlank()&&link==null) Text("Use a single supported Maps link or latitude, longitude.")
            if(parsed!=null)Text(String.format(Locale.US,"Selected pin: %.6f, %.6f",parsed.latitude,parsed.longitude),style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Checkbox(checked=automatic,onCheckedChange={automatic=it},enabled=!busy&&!guiding&&ui.phase!=ValhallaPhase.PREVIEW)
                Text("Automatic rerouting (up to ${ReroutePolicy.MAX_AUTOMATIC} requests per trip).",modifier=Modifier.padding(top=10.dp))
            }
            Button(onClick={confirm=true},enabled=canPlan,modifier=Modifier.fillMaxWidth()){Text("Calculate route")}
            if(confirm&&parsed!=null){
                AlertDialog(onDismissRequest={confirm=false},
                    title={Text("Send a test route request?")},
                    text={Text("Your current GPS coordinates and selected destination will be sent to the public Valhalla service. "+
                        if(automatic)"Up to ${ReroutePolicy.MAX_AUTOMATIC} additional requests may be sent when a clear route deviation is detected. Use public test routes." else "No automatic route requests will be sent. Manual recalculation sends an additional request. Use public test routes.")},
                    confirmButton={TextButton(enabled=canPlan,onClick={confirm=false;plan("${parsed.latitude},${parsed.longitude}",automatic)}){Text("Calculate")}},
                    dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
            }
            val route=ui.route
            if(route!=null){
                Text(String.format(Locale.US,"%.2f km • %.0f min • %d instructions",route.engineMeters/1000,route.engineSeconds/60,route.steps.size),style=MaterialTheme.typography.titleMedium)
                Text(String.format(Locale.US,"Destination: %.6f, %.6f",route.requestedEnd.lat,route.requestedEnd.lon),style=MaterialTheme.typography.bodySmall)
                Text(String.format(Locale.US,"Destination pin snap: %.0f m (verify entrance)",route.endSnap),style=MaterialTheme.typography.bodySmall)
                if(ui.phase==ValhallaPhase.PREVIEW){
                    Text("Choose route",style=MaterialTheme.typography.titleMedium)
                    if(ui.choices.size==1)Text("One valid route returned; no alternative available.",style=MaterialTheme.typography.bodySmall)
                    ui.choices.forEachIndexed { index,option ->
                        Row(modifier=Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            RadioButton(selected=index==ui.selectedIndex,onClick={selectRoute(index)},enabled=!ui.requestInFlight)
                            Column(Modifier.weight(1f).padding(top=8.dp)){
                                Text(if(index==0)"Route 1 · Engine choice" else "Route ${index+1}")
                                Text(String.format(Locale.US,"%.2f km • %.0f min",option.engineMeters/1000,option.engineSeconds/60),
                                    style=MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                ValhallaShape(route,ui.anchor,ui.choices)
                Text(if(ui.phase==ValhallaPhase.PREVIEW&&ui.choices.size>1)
                    "Bold line: selected route · thinner lines: alternatives · north-up overview."
                    else "North-up route overview • green start, red destination, blue matched position.",style=MaterialTheme.typography.bodySmall)
                if(ui.phase==ValhallaPhase.PREVIEW){
                    route.steps.take(5).forEach { step -> Text(step.instruction,style=MaterialTheme.typography.bodySmall) }
                    Button(onClick=start,enabled=running&&gpsEnabled&&!ui.requestInFlight,modifier=Modifier.fillMaxWidth()){Text("Start selected route")}
                }
            }
            if(guiding)Text("Automatic reroutes remaining: ${ui.automaticLeft}",style=MaterialTheme.typography.bodySmall)
            if(ui.phase in setOf(ValhallaPhase.PREVIEW,ValhallaPhase.GUIDING,ValhallaPhase.FAILED)){
                OutlinedButton(onClick=retry,enabled=canRequest,modifier=Modifier.fillMaxWidth()){Text("Recalculate from phone GPS")}
            }
            if(ui.phase!=ValhallaPhase.IDLE)OutlinedButton(onClick=stop,enabled=running,modifier=Modifier.fillMaxWidth()){Text("Stop Valhalla / cancel")}
            Text("Private prototype • at least 15 seconds between route requests, longer after network errors or rate limits. No GPS streaming. Verify guidance with road signs; stop safely before using the phone.",style=MaterialTheme.typography.bodySmall)
            Text("Map data © OpenStreetMap contributors · Valhalla routing",style=MaterialTheme.typography.bodySmall)
        }
    }
}
@Composable
private fun ValhallaShape(route:ValhallaRoute,anchor:Point?,choices:List<ValhallaRoute>){
    val line=MaterialTheme.colorScheme.primary
    val alternate=MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha=0.55f)
    val surface=MaterialTheme.colorScheme.surfaceVariant
    // Downsample only the phone overview; tracker and ESP32 use full selected geometry.
    val overview=remember(route,choices){
        (if(choices.isNotEmpty())choices else listOf(route)).map { candidate ->
            val points=candidate.points
            val stride=maxOf(1,(points.size+1499)/1500)
            candidate to points.filterIndexed{ i,_->i%stride==0||i==points.lastIndex }
        }
    }
    val lon0=route.points.first().lon
    val c=cos(Math.toRadians(route.points.first().lat))
    fun x(p:Point)=Math.IEEEremainder(p.lon-lon0,360.0)*c
    val all=overview.flatMap{it.second}
    val minX=all.minOf{ x(it) };val maxX=all.maxOf{ x(it) }
    val minY=all.minOf{it.lat};val maxY=all.maxOf{it.lat}
    Canvas(Modifier.fillMaxWidth().height(220.dp)){
        drawRect(surface)
        val sx=(size.width-24.dp.toPx()).coerceAtLeast(1f)/maxOf(0.0000001,maxX-minX)
        val sy=(size.height-24.dp.toPx()).coerceAtLeast(1f)/maxOf(0.0000001,maxY-minY)
        val scale=min(sx,sy)
        fun pixel(p:Point)=Offset(
            (size.width/2+(x(p)-(minX+maxX)/2)*scale).toFloat(),
            (size.height/2-(p.lat-(minY+maxY)/2)*scale).toFloat())
        // Draw selected last so shared portions remain visible as selected.
        overview.sortedBy{if(it.first===route)1 else 0}.forEach { (candidate,points) ->
            val path=Path()
            points.forEachIndexed { i,p -> val q=pixel(p);if(i==0)path.moveTo(q.x,q.y)else path.lineTo(q.x,q.y) }
            val selected=candidate===route
            drawPath(path,color=if(selected)line else alternate,style=Stroke(width=if(selected)4.dp.toPx() else 2.dp.toPx()))
        }
        drawCircle(androidx.compose.ui.graphics.Color(0xFF228B56),radius=5.dp.toPx(),center=pixel(route.points.first()))
        drawCircle(androidx.compose.ui.graphics.Color(0xFFCF4040),radius=5.dp.toPx(),center=pixel(route.points.last()))
        if(anchor!=null)drawCircle(androidx.compose.ui.graphics.Color(0xFF2878E0),radius=6.dp.toPx(),center=pixel(anchor))
    }
}
