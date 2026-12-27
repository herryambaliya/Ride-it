package com.herry.bikedashboard

data class RideReading(
    val speed: Int? = null, val heading: Int? = null,
    val meters: Int = 0, val seconds: Int = 0,
    val average: Int? = null, val maximum: Int? = null,
    val status: String = "Waiting for GPS"
)

