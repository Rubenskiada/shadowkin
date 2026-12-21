package app.shadowkin

import androidx.compose.ui.unit.dp
import app.shadowkin.content.DioramaWindow
import app.shadowkin.content.TheatreStage
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize

const val THEATRE_STAGE_ID = "Theatre"
const val DIORAMA_WINDOW_ID = "ShadowkinDiorama"

/**
 * Shadowkin opens straight into its Full Space Theatre for live hand-shadow puppetry,
 * and can fold into a Shared Space Volumetric Diorama so your creatures stroll beside other apps.
 */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultStage {
            PicoTheme {
                TheatreStage()
            }
        }
        WindowContainer(
            id = DIORAMA_WINDOW_ID,
            form = Form.Volumetric,
            defaultSize = WindowContainerSize(width = 760.dp, height = 560.dp, depth = 520.dp),
        ) {
            PicoTheme {
                DioramaWindow()
            }
        }
    }
