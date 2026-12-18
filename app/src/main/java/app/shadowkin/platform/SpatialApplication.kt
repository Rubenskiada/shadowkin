package app.shadowkin.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import app.shadowkin.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
