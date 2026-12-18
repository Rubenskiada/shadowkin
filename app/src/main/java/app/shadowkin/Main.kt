package app.shadowkin

import app.shadowkin.content.TheatreStage
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope

/** Shadowkin opens straight into a Stage: hand tracking needs the full space. */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultStage {
            PicoTheme {
                TheatreStage()
            }
        }
    }
