package com.herry.bikedashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.herry.bikedashboard.v3.ValhallaRoute
import com.herry.bikedashboard.v3.RouteGeometry.Point
import kotlin.math.cos
import kotlin.math.min
import java.util.Locale

@Composable
internal fun ValhallaPanel(
    running:Boolean,gpsEnabled:Boolean,destinationText:String,onDestinationChange:(String)->Unit,
    openMaps:()->Unit,resolveDestination:()->Unit,cancelResolution:()->Unit,
    resolving:Boolean,destinationStatus:String,openLink:(String)->Unit,copyLink:(String)->Unit,plan:(String,Boolean)->Unit,start:()->Unit,retry:()->Unit,stop:()->Unit
){
    val ui by ValhallaUiState.state.collectAsState()
    var automatic by remember{mutableStateOf(false)}
    var confirm by remember{mutableStateOf(false)}
    val busy=ui.phase in setOf(ValhallaPhase.CALCULATING,ValhallaPhase.REROUTING)
    val guiding=ui.phase==ValhallaPhase.GUIDING
    val input=DestinationInput.parse(destinationText)
    val parsed=input?.takeIf{it.coordinates}
    val link=input?.takeUnless{it.coordinates}?.query
    val canPlan=running&&gpsEnabled&&!busy&&!guiding&&!resolving&&parsed!=null
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Valhalla motorcycle navigation",style=MaterialTheme.typography.titleLarge)
            Text(ui.message)
            if(!running)Text("Scan & Connect first to start the location-enabled dashboard service.")
            else if(!gpsEnabled)Text("Reconnect with precise location permission enabled.")
            OutlinedTextField(value=destinationText,onValueChange=onDestinationChange,
                enabled=!busy&&!guiding&&!resolving&&ui.phase!=ValhallaPhase.PREVIEW,modifier=Modifier.fillMaxWidth(),
                label={Text("Google Maps link or coordinates")},maxLines=2)
            Text("Paste or share a Google Maps link, or exact destination coordinates. Resolve links before calculating. Current GPS supplies the start.",style=MaterialTheme.typography.bodySmall)
            if(link!=null || resolving){
                Button(onClick=resolveDestination,enabled=!busy&&!guiding&&!resolving&&ui.phase!=ValhallaPhase.PREVIEW,modifier=Modifier.fillMaxWidth()){Text(if(resolving)"Resolving link…" else "Resolve destination link")}
                if(resolving)TextButton(onClick=cancelResolution){Text("Cancel resolution")}
                if(link!=null){
                    OutlinedButton(onClick={openLink(link)},modifier=Modifier.fillMaxWidth()){Text("Open shared link in Google Maps")}
                    OutlinedButton(onClick={copyLink(link)},modifier=Modifier.fillMaxWidth()){Text("Copy link for browser")}
                }
            }
            if(destinationStatus.isNotBlank())Text(destinationStatus,style=MaterialTheme.typography.bodySmall)
            if(parsed==null&&destinationText.isNotBlank()&&link==null) Text("Use a single supported Maps link or latitude, longitude.")
            if(parsed!=null)Text(String.format(Locale.US,"Selected pin: %.6f, %.6f",parsed.latitude,parsed.longitude),style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick=openMaps,enabled=!busy&&!guiding,modifier=Modifier.fillMaxWidth()){Text("Find a pin in Google Maps")}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Checkbox(checked=automatic,onCheckedChange={automatic=it},enabled=!busy&&!guiding&&ui.phase!=ValhallaPhase.PREVIEW)
                Text("Allow up to two automatic reroutes per trip (online).",modifier=Modifier.padding(top=10.dp))
            }
            Button(onClick={confirm=true},enabled=canPlan,modifier=Modifier.fillMaxWidth()){Text("Calculate route")}
            if(confirm&&parsed!=null){
                AlertDialog(onDismissRequest={confirm=false},
                    title={Text("Send a test route request?")},
                    text={Text("Your current GPS coordinates and selected destination will be sent to the public Valhalla service. "+
                        if(automatic)"Up to two additional requests may be sent when a clear route deviation is detected. Use public test routes." else "No automatic route requests will be sent. Manual recalculation sends an additional request. Use public test routes.")},
                    confirmButton={TextButton(onClick={confirm=false;plan("${parsed.latitude},${parsed.longitude}",automatic)}){Text("Calculate")}},
                    dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
            }
            val route=ui.route
            if(route!=null){
                Text(String.format(Locale.US,"%.2f km • %.0f min • %d instructions",route.engineMeters/1000,route.engineSeconds/60,route.steps.size),style=MaterialTheme.typography.titleMedium)
                Text(String.format(Locale.US,"Destination: %.6f, %.6f",route.requestedEnd.lat,route.requestedEnd.lon),style=MaterialTheme.typography.bodySmall)
                Text(String.format(Locale.US,"Destination pin snap: %.0f m (verify entrance)",route.endSnap),style=MaterialTheme.typography.bodySmall)
                ValhallaShape(route,ui.anchor)
                Text("North-up route overview • green start, red destination, blue matched position. No background street map.",style=MaterialTheme.typography.bodySmall)
                if(ui.phase==ValhallaPhase.PREVIEW){
                    route.steps.take(5).forEach { step -> Text(step.instruction,style=MaterialTheme.typography.bodySmall) }
                    Button(onClick=start,enabled=running&&gpsEnabled,modifier=Modifier.fillMaxWidth()){Text("Start Valhalla navigation")}
                }
            }
            if(guiding)Text("Automatic reroutes remaining: ${ui.automaticLeft}",style=MaterialTheme.typography.bodySmall)
            if(ui.phase in setOf(ValhallaPhase.PREVIEW,ValhallaPhase.GUIDING,ValhallaPhase.FAILED)){
                OutlinedButton(onClick=retry,enabled=running&&gpsEnabled,modifier=Modifier.fillMaxWidth()){Text("Recalculate from phone GPS")}
            }
            if(ui.phase!=ValhallaPhase.IDLE)OutlinedButton(onClick=stop,enabled=running,modifier=Modifier.fillMaxWidth()){Text("Stop Valhalla / cancel")}
            Text("Private prototype • public demo has limits. One request per minute maximum; no GPS streaming. Route matching is experimental. Verify with road signs and never operate the app while riding.",style=MaterialTheme.typography.bodySmall)
            Text("Map data © OpenStreetMap contributors · Valhalla routing",style=MaterialTheme.typography.bodySmall)
        }
    }
}
@Composable
private fun ValhallaShape(route:ValhallaRoute,anchor:Point?){
    val line=MaterialTheme.colorScheme.primary
    val surface=MaterialTheme.colorScheme.surfaceVariant
    val points=route.points
    // Downsample only this overview image. Progress uses every original vertex.
    val overview=remember(route){
        val stride=maxOf(1,(points.size+1499)/1500)
        points.filterIndexed{ i,_->i%stride==0||i==points.lastIndex }
    }
    val lon0=points.first().lon
    val c=cos(Math.toRadians(points.first().lat))
    fun x(p:Point)=Math.IEEEremainder(p.lon-lon0,360.0)*c
    val minX=overview.minOf{ x(it) };val maxX=overview.maxOf{ x(it) }
    val minY=overview.minOf{it.lat};val maxY=overview.maxOf{it.lat}
    Canvas(Modifier.fillMaxWidth().height(180.dp)){
        drawRect(surface)
        val sx=(size.width-24.dp.toPx()).coerceAtLeast(1f)/maxOf(0.0000001,maxX-minX)
        val sy=(size.height-24.dp.toPx()).coerceAtLeast(1f)/maxOf(0.0000001,maxY-minY)
        val scale=min(sx,sy)
        fun pixel(p:Point)=Offset(
            (size.width/2+(x(p)-(minX+maxX)/2)*scale).toFloat(),
            (size.height/2-(p.lat-(minY+maxY)/2)*scale).toFloat())
        val path=Path()
        overview.forEachIndexed { i,p -> val q=pixel(p);if(i==0)path.moveTo(q.x,q.y)else path.lineTo(q.x,q.y) }
        drawPath(path,color=line,style=Stroke(width=3.dp.toPx()))
        drawCircle(androidx.compose.ui.graphics.Color(0xFF228B56),radius=5.dp.toPx(),center=pixel(points.first()))
        drawCircle(androidx.compose.ui.graphics.Color(0xFFCF4040),radius=5.dp.toPx(),center=pixel(points.last()))
        if(anchor!=null)drawCircle(androidx.compose.ui.graphics.Color(0xFF2878E0),radius=6.dp.toPx(),center=pixel(anchor))
    }
}
