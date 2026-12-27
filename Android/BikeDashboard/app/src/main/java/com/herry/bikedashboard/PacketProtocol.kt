package com.herry.bikedashboard

// Navigation travels only in the structured V3 binary envelope.
object PacketProtocol {
    fun time() = "TIME|${System.currentTimeMillis()/1000}"
    fun battery(percent: Int, charging: Boolean) = "BAT|$percent|${if(charging) 1 else 0}"
    fun gps(r: RideReading) = "GPS|${r.speed ?: "-"}|${r.heading ?: "-"}"
    fun trip(r: RideReading) = "TRP|${r.meters}|${r.seconds}"
    fun stats(r: RideReading) = "STAT|${r.average ?: "-"}|${r.maximum ?: "-"}"
    fun test(active: Boolean) = "TEST|${if(active) 1 else 0}"
}
