package ru.lab3.aranchor.ui

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import ru.lab3.aranchor.ar.interaction.SceneTouch
import ru.lab3.aranchor.ar.scene.PlacementScene
import ru.lab3.aranchor.ar.session.sessionError
import ru.lab3.aranchor.ar.session.trackingStatus

@Composable
internal fun ArScreen() {
    var attempt by remember { mutableIntStateOf(0) }
    key(attempt) { ActiveArScreen(onRetry = { attempt++ }) }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ActiveArScreen(onRetry: () -> Unit) {
    val context = LocalContext.current
    val engine = rememberEngine()
    val loader = rememberModelLoader(engine)
    val scene = remember { PlacementScene() }
    val touch = remember(context, scene) { SceneTouch(context, scene) }
    var status by remember { mutableStateOf("Запуск AR-сессии…") }
    var failure by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = loader,
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
            planeRenderer = true,
            permissionHandler = null,
            onSessionPaused = {
                scene.cancelMotion()
                status = "AR-сессия приостановлена"
            },
            onSessionFailed = { error ->
                Log.w("ArScreen", "AR session failed", error)
                scene.cancelMotion()
                failure = sessionError(error)
            },
            onSessionUpdated = { session, frame ->
                failure = null
                status = trackingStatus(session, frame)
                scene.onFrame(frame)
            },
            onTouchEvent = { event, hit ->
                if (failure == null) touch.handle(event, hit?.node) else true
            },
        ) {
            scene.items.forEach { item ->
                key(item.id) {
                    // Register asset release before node disposal so the node leaves the
                    // Filament scene before its underlying asset is destroyed.
                    val instance = remember(loader) {
                        runCatching { loader.createModelInstance("models/robot.glb") }
                            .onFailure { Log.e("ArScreen", "Could not load robot.glb", it) }
                            .getOrNull()
                    }
                    if (instance == null) {
                        LaunchedEffect(item) {
                            scene.modelUnavailable(item)
                        }
                    } else {
                        DisposableEffect(instance) {
                            onDispose { loader.destroyModel(instance.asset) }
                        }
                        AnchorNode(anchor = item.initialAnchor, apply = { item.anchorNode = this }) {
                            ModelNode(
                                modelInstance = instance,
                                position = item.previewPosition ?: Position(0f),
                                rotation = Rotation(0f, item.worldYaw - item.anchorYaw, 0f),
                                scale = Scale(item.size),
                                apply = { item.modelNode = this },
                            ) {
                                if (scene.selected === item) {
                                    SphereNode(
                                        radius = 0.015f,
                                        position = Position(0f, 0.155f, 0f),
                                        apply = {
                                            isHittable = false
                                            isTouchable = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            HudPanel(Modifier.align(Alignment.TopCenter)) {
                Text(failure ?: scene.feedback ?: status, style = MaterialTheme.typography.bodyMedium)
                Text("Объекты  ${scene.items.size}", style = MaterialTheme.typography.labelLarge)
                if (failure != null) {
                    FilledTonalButton(onClick = onRetry) { Text("Повторить") }
                }
            }

            HudPanel(Modifier.align(Alignment.BottomCenter)) {
                val hasSelection = scene.selected != null
                FilledTonalButton(enabled = failure == null, onClick = scene::toggleAdding) {
                    Text(if (scene.isAdding) "Завершить добавление" else "Добавить объекты")
                }
                Text(
                    when {
                        scene.isAdding -> "Коснитесь свободной точки на сетке для размещения."
                        hasSelection -> "Щипок — масштаб. Перетащите модель по сетке."
                        else -> "Коснитесь модели, чтобы выбрать её для редактирования."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        enabled = hasSelection,
                        onClick = { scene.rotate(-15f) },
                        modifier = Modifier.semantics { contentDescription = "Повернуть влево на 15 градусов" },
                    ) {
                        Text("↶ 15°")
                    }
                    FilledTonalButton(
                        enabled = hasSelection,
                        onClick = { scene.rotate(15f) },
                        modifier = Modifier.semantics { contentDescription = "Повернуть вправо на 15 градусов" },
                    ) {
                        Text("↷ 15°")
                    }
                    FilledTonalButton(enabled = hasSelection, onClick = scene::deleteSelected) {
                        Text("Удалить")
                    }
                    FilledTonalButton(
                        enabled = !scene.isAdding && scene.items.isNotEmpty(),
                        onClick = scene::clear,
                    ) {
                        Text("Очистить")
                    }
                }
            }
        }
    }
}

@Composable
private fun HudPanel(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier,
        color = Color(0xE622282F),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) { content() }
    }
}
