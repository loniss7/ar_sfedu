package ru.lab4.arimage.ui

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView
import ru.lab4.arimage.R
import ru.lab4.arimage.ar.ImageTrackingController
import ru.lab4.arimage.ar.ImageTrackingState

@Composable
internal fun ArScreen() {
    var attempt by remember { mutableIntStateOf(0) }
    key(attempt) {
        CameraScene(onRetry = { attempt++ })
    }
}

@Composable
private fun CameraScene(onRetry: () -> Unit) {
    val assets = LocalContext.current.assets
    val tracker = remember { ImageTrackingController() }
    var tracking by remember { mutableStateOf<ImageTrackingState?>(null) }
    var errorMessage by remember { mutableStateOf<Int?>(null) }

    Box(Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            permissionHandler = null,
            planeFindingMode = Config.PlaneFindingMode.DISABLED,
            planeRenderer = false,
            sessionConfiguration = { session, config ->
                try {
                    config.augmentedImageDatabase = assets.open("markers/marker.imgdb").use {
                        AugmentedImageDatabase.deserialize(session, it)
                    }
                } catch (error: Exception) {
                    Log.e("ARImage", "Cannot load the image database", error)
                    errorMessage = R.string.marker_database_error
                }
            },
            onSessionUpdated = { _, frame ->
                if (errorMessage == null && frame.timestamp != 0L) {
                    tracking = tracker.update(frame)
                }
            },
            onSessionPaused = { tracking = null },
            onSessionFailed = { error ->
                Log.w("ARImage", "AR session failed", error)
                errorMessage = R.string.ar_session_error
            },
        )

        Surface(
            modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(16.dp),
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val status = errorMessage ?: when (tracking) {
                    null -> R.string.starting_ar
                    ImageTrackingState.Searching -> R.string.marker_searching
                    ImageTrackingState.Recognized -> R.string.marker_recognized
                    ImageTrackingState.Lost -> R.string.marker_lost
                }
                Text(stringResource(status))
                if (errorMessage != null) {
                    Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                } else if (tracking == ImageTrackingState.Searching || tracking == ImageTrackingState.Lost) {
                    Text(stringResource(R.string.marker_hint))
                }
            }
        }
    }
}
