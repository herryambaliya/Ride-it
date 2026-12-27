package com.herry.bikedashboard
import kotlinx.coroutines.flow.MutableStateFlow
object DashboardState {
    val localMapEnabled = MutableStateFlow(false)
    val localMapStatus = MutableStateFlow("Local map off")
    val provider = MutableStateFlow("GOOGLE")
    val googleMuted = MutableStateFlow(false)
    val running = MutableStateFlow(false)
    val connected = MutableStateFlow(false)
    val status = MutableStateFlow("Disconnected")
    val lastPacket = MutableStateFlow("--")
    val lastNavigationWrite = MutableStateFlow("--")
    val simulation = MutableStateFlow("")
    val benchStatus = MutableStateFlow("Bench test stopped")
    val battery = MutableStateFlow("--")
    val ride = MutableStateFlow(RideReading())
    val compass = MutableStateFlow(CompassReading())
    val gpsEnabled = MutableStateFlow(false)
    val engine = MutableStateFlow(EngineReading())
    val recording = MutableStateFlow(false)
    val history = MutableStateFlow<List<SavedRide>>(emptyList())
    val historyStatus = MutableStateFlow("")
}
