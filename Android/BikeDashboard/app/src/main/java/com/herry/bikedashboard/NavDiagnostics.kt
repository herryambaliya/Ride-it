package com.herry.bikedashboard

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Local in-memory diagnostic buffer; only routing and BLE events and transmitted
// navigation packets. Nothing is uploaded automatically.
object NavDiagnostics {
    private val lines=java.util.ArrayDeque<String>()
    @Synchronized fun log(message:String) {
        val line=message.take(1600)
        Log.d("BikeNavigation",line)
        lines.addLast(SimpleDateFormat("HH:mm:ss.SSS",Locale.US).format(Date())+" "+line)
        while(lines.size>300) lines.removeFirst()
    }
    @Synchronized fun text():String=lines.joinToString("\n")
    @Synchronized fun clear(){lines.clear()}
}
