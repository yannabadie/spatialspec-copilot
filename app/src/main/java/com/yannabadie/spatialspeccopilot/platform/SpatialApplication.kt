package com.yannabadie.spatialspeccopilot.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.yannabadie.spatialspeccopilot.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
