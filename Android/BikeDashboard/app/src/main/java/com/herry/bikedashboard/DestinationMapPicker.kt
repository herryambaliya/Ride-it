package com.herry.bikedashboard

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.AlertDialog
import android.content.Intent
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Toast
import net.osmand.plus.OsmandApplication
import net.osmand.plus.activities.MapActivity
import java.util.Locale

/** Select a real context-menu point, not a map-camera centre. No automatic route. */
internal class DestinationMapPicker : Application.ActivityLifecycleCallbacks {
    companion object {
        const val EXTRA_PICK="rideit.pick_exact_destination"
        const val EXTRA_SEARCH="rideit.search_exact_destination"
        @Suppress("MissingPermission", "DEPRECATION")
        fun freshFix(context:Context):Location? {
            if(context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return null
            return runCatching {
                val lm=context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                if(!lm.isProviderEnabled(LocationManager.GPS_PROVIDER))return@runCatching null
                val l=lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?:return@runCatching null
                val age=SystemClock.elapsedRealtimeNanos()-l.elapsedRealtimeNanos
                val mock=if(Build.VERSION.SDK_INT>=31)l.isMock else l.isFromMockProvider
                l.takeIf{!mock&&age in 0L..30_000_000_000L&&it.hasAccuracy()&&it.accuracy<=100f&&
                    it.latitude in -90.0..90.0&&it.longitude in -180.0..180.0}
            }.getOrNull()
        }
    }
    private val sessions=mutableMapOf<MapActivity,Button>()
    override fun onActivityResumed(activity:Activity) {
        if(activity !is MapActivity)return
        val intent=activity.intent?:return
        val pick=intent.getBooleanExtra(EXTRA_PICK,false)
        val search=intent.getBooleanExtra(EXTRA_SEARCH,false)
        if(!pick&&!search)return
        intent.removeExtra(EXTRA_PICK)
        intent.removeExtra(EXTRA_SEARCH)
        activity.window.decorView.post {
            if(activity.isFinishing||activity.isDestroyed)return@post
            try {
                val app=activity.application as OsmandApplication
                activity.getContextMenu().close()
                val fix=freshFix(activity)
                // Do not silently treat the last map camera as the user's location.
                if(fix!=null){
                    activity.getMapViewTrackingUtilities().setMapLinkedToLocation(false)
                    activity.getMapView().setLatLon(fix.latitude,fix.longitude)
                    activity.getMapView().setIntZoom(17)
                    activity.refreshMap()
                }
                val readers=app.getResourceManager().getFileReaders()
                val searchable=readers.count { resource ->
                    val r=resource.getShallowReader()
                    r!=null&&!r.isBasemap()&&(r.containsPoiData()||r.containsAddressData())
                }
                NavDiagnostics.log("DEST_MAP_MODE mode=${if(search)"SEARCH" else "PIN"} freshGPS=${fix!=null} searchableFiles=$searchable")
                if(searchable==0)Toast.makeText(activity,"No searchable offline region. Download your local map with addresses and POIs.",Toast.LENGTH_LONG).show()
                attachPinButton(activity)
                if(search){
                    if(fix!=null) activity.getFragmentsHelper().showQuickSearch(fix.latitude,fix.longitude)
                    else activity.getFragmentsHelper().showQuickSearch("")
                    Toast.makeText(activity,"Select a search result. On its map pin, tap Use this pin or Share to Ride-it.",Toast.LENGTH_LONG).show()
                }else{
                    Toast.makeText(activity,if(fix==null)"GPS not ready. Pan to the destination and long-press the exact spot." else
                        "Long-press the exact destination. Then tap Use this pin.",Toast.LENGTH_LONG).show()
                }
            }catch(e:Exception){
                NavDiagnostics.log("DEST_PICK_FAILED ${e.javaClass.simpleName}")
                Toast.makeText(activity,"Long-press destination, then Share to Ride-it.",Toast.LENGTH_LONG).show()
            }catch(e:LinkageError){
                NavDiagnostics.log("DEST_PICK_SDK ${e.javaClass.simpleName}")
                Toast.makeText(activity,"Use the map's pin Share option.",Toast.LENGTH_LONG).show()
            }
        }
    }
    private fun attachPinButton(map:MapActivity) {
        remove(map)
        val root=map.findViewById<ViewGroup>(android.R.id.content) as? FrameLayout?:return
        val dp=map.resources.displayMetrics.density
        val button=Button(map).apply {
            text="Use this pin"
            visibility=View.GONE
            setAllCaps(false)
            setOnClickListener {
                // Read the exact currently visible selected pin, never map centre.
                val menu=map.getContextMenu()
                val point=menu.getLatLon()
                if(!menu.isActive()||!menu.isVisible()||point==null){
                    Toast.makeText(map,"Long-press the intended point first.",Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val coordinates=String.format(Locale.US,"%.7f,%.7f",point.latitude,point.longitude)
                val pin=DestinationInput.parse(coordinates)?.takeIf{it.coordinates}?:return@setOnClickListener
                AlertDialog.Builder(map).setTitle("Use selected destination?")
                    .setMessage("Selected map pin:\n"+coordinates+"\nConfirm it is the intended point.")
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Use pin"){ _,_->
                        try {
                            val result=Intent(map,MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT,pin.query)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            map.startActivity(result)
                        }catch(e:Exception){Toast.makeText(map,"Share the selected pin to Ride-it instead.",Toast.LENGTH_LONG).show()}
                    }.show()
            }
        }
        val params=FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT,Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        params.topMargin=(68*dp).toInt()
        root.addView(button,params)
        sessions[map]=button
        // Only show control when an actual context-menu point is selected.
        val poll=object:Runnable{
            override fun run(){
                if(sessions[map]!==button||map.isDestroyed||map.isFinishing)return
                try {
                    val menu=map.getContextMenu()
                    button.visibility=if(menu.isActive()&&menu.isVisible()&&menu.getLatLon()!=null)View.VISIBLE else View.GONE
                }catch(_:Exception){button.visibility=View.GONE}
                catch(_:LinkageError){button.visibility=View.GONE}
                button.postDelayed(this,400)
            }
        }
        button.post(poll)
    }
    private fun remove(map:MapActivity){
        val b=sessions.remove(map)?:return
        (b.parent as? ViewGroup)?.removeView(b)
    }
    override fun onActivityPaused(activity:Activity){if(activity is MapActivity)remove(activity)}
    override fun onActivityDestroyed(activity:Activity){if(activity is MapActivity)remove(activity)}
    override fun onActivityCreated(activity:Activity,savedInstanceState:Bundle?){}
    override fun onActivityStarted(activity:Activity){}
    override fun onActivityStopped(activity:Activity){}
    override fun onActivitySaveInstanceState(activity:Activity,outState:Bundle){}
}
