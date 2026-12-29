package com.herry.bikedashboard

import android.util.Log
import net.osmand.plus.OsmandApplication

/** In-process OsmAnd integration, restricted to navigation-relevant features. */
class BikeApplication : OsmandApplication() {

    override fun onCreate() {
        super.onCreate()

        // OsmAnd skips initialization in isolated/restart processes.
        val customization = getAppCustomization() ?: return
        registerActivityLifecycleCallbacks(DestinationMapPicker())

        // OsmAndCustomizationConstants.CONTEXT_MENU_ONLINE_PHOTOS_ID.
        // Disable only the optional location photo row, before MapActivity
        // creates a context menu. Route planning and coordinates remain enabled.
        customization.setFeaturesDisabledIds(listOf(ONLINE_PHOTOS_ID))

        // Diagnostics only: loading the class without initialization tells us
        // whether the actual installed APK can find the missing Coil class.
        val coilPresent = try {
            Class.forName("coil3.ImageLoader\$Builder", false, javaClass.classLoader)
            true
        } catch (_: ClassNotFoundException) {
            false
        } catch (_: LinkageError) {
            false
        }

        Log.i("BikeNavigation",
            "RIDEIT_V321_BOOT: onlinePhotosEnabled=${customization.isFeatureEnabled(ONLINE_PHOTOS_ID)}" +
                " coilBuilderPresent=$coilPresent")
    }

    companion object {
        private const val ONLINE_PHOTOS_ID = "context.menu.rows.online_photos"
    }
}
