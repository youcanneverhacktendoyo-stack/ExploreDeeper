package com.picoxr.exploredeeper.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.picoxr.exploredeeper.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
