package com.herry.bikedashboard

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.*

data class CompassReading(val degrees:Int?=null,val reference:String="-") {
    fun packet()="CMP|$reference|${degrees ?: "-"}"
    fun label():String {
        val d=degrees ?: return "Unavailable"
        val dirs=listOf("N","NE","E","SE","S","SW","W","NW")
        return "${dirs[((d+22)/45)%8]} ${d}° (${if(reference=="T") "true approx." else "magnetic"})"
    }
}

// The phone's physical TOP EDGE is the reference, NOT the motorcycle.
// A game rotation vector is deliberately never used (no magnetic north reference).
class PhoneCompass(context:Context):SensorEventListener {
    private val manager=context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var sensor:Sensor?=null
    private var accuracy=SensorManager.SENSOR_STATUS_UNRELIABLE
    private var magnetic:Double?=null
    private var last=0L
    private val matrix=FloatArray(9)
    fun start() {
        if(sensor!=null)return
        val s=manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: manager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR) ?: return
        if(manager.registerListener(this,s,SensorManager.SENSOR_DELAY_UI)) sensor=s
    }
    fun stop(){manager.unregisterListener(this);sensor=null;magnetic=null;last=0L;accuracy=SensorManager.SENSOR_STATUS_UNRELIABLE}
    override fun onAccuracyChanged(sensor:Sensor?,a:Int){accuracy=a;if(a<SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM)magnetic=null}
    override fun onSensorChanged(e:SensorEvent) {
        if(e.sensor!=sensor || e.values.size<3)return
        val a=e.accuracy
        if(a<SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM ||
            (e.values.size>=5 && e.values[4]>=0f && e.values[4]>PI.toFloat()/4f)) { magnetic=null;return }
        SensorManager.getRotationMatrixFromVector(matrix,e.values)
        // Device +Y (top edge) projected onto east/north. Reject near-vertical axis.
        val east=matrix[1].toDouble();val north=matrix[4].toDouble()
        if(!east.isFinite()||!north.isFinite()||hypot(east,north)<0.35){magnetic=null;return}
        magnetic=Math.toDegrees(atan2(east,north));last=SystemClock.elapsedRealtime()
    }
    fun reading(declination:Float?):CompassReading {
        val m=magnetic ?: return CompassReading()
        if(SystemClock.elapsedRealtime()-last>3000L)return CompassReading()
        val d=((m+(declination?:0f)).roundToInt()%360+360)%360
        return CompassReading(d,if(declination!=null) "T" else "M")
    }
}
