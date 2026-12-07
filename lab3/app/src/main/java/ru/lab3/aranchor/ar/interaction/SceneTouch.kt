package ru.lab3.aranchor.ar.interaction

import android.content.Context
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import io.github.sceneview.node.Node
import ru.lab3.aranchor.ar.scene.PlacementScene
import ru.lab3.aranchor.model.PlacedObject
import kotlin.math.hypot

internal class SceneTouch(context: Context, private val scene: PlacementScene) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var touched: PlacedObject? = null
    private var dragging = false
    private var multiTouch = false

    private val pinch = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean =
                scene.selected != null

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val factor = detector.scaleFactor
                if (factor.isFinite() && factor > 0f) scene.resize(factor)
                return true
            }
        }
    ).apply {
        isQuickScaleEnabled = false
        isStylusScaleEnabled = false
    }

    fun handle(event: MotionEvent, hitNode: Node?): Boolean {
        pinch.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                touched = scene.objectAt(hitNode)
                dragging = false
                multiTouch = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = true
                scene.cancelMotion()
            }
            MotionEvent.ACTION_MOVE -> if (!multiTouch) {
                dragging = dragging || hypot(event.x - downX, event.y - downY) > slop
                val item = touched
                if (dragging && item != null && item === scene.selected) {
                    scene.move(item, event.x, event.y, commit = false)
                }
            }
            MotionEvent.ACTION_UP -> if (!multiTouch) {
                val item = touched
                val moved = dragging || hypot(event.x - downX, event.y - downY) > slop
                if (moved) {
                    if (item != null && item === scene.selected) {
                        scene.move(item, event.x, event.y, commit = true)
                    }
                } else {
                    val target = item ?: scene.objectAt(hitNode)
                    if (scene.isAdding) {
                        if (target == null) scene.place(event.x, event.y)
                    } else if (target != null) {
                        scene.select(target)
                    }
                }
                touched = null
            }
            MotionEvent.ACTION_CANCEL -> {
                scene.cancelMotion()
                touched = null
            }
        }
        return true
    }
}
