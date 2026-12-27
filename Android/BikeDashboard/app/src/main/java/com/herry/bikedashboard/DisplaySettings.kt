package com.herry.bikedashboard
import android.content.Context

data class DisplaySettings(val contrast: Int = 127, val autoNav: Boolean = true, val theme: Int = 0) {
    fun packet() = "CFG|$contrast|${if(autoNav) 1 else 0}|$theme"
    companion object {
        fun load(context: Context): DisplaySettings {
            val p=context.getSharedPreferences("bike_display", Context.MODE_PRIVATE)
            return DisplaySettings(p.getInt("contrast",127).coerceIn(16,127),p.getBoolean("auto",true),p.getInt("theme",0).coerceIn(0,1))
        }
    }
    fun save(context: Context) {
        context.getSharedPreferences("bike_display",Context.MODE_PRIVATE).edit()
            .putInt("contrast",contrast).putBoolean("auto",autoNav).putInt("theme",theme).apply()
    }
}
