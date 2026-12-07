package ru.lab4.arimage.ar

import com.google.ar.core.AugmentedImage
import com.google.ar.core.Frame
import com.google.ar.core.TrackingState

internal class ImageTrackingController {
    private var marker: AugmentedImage? = null
    private var hasRecognizedMarker = false

    fun update(frame: Frame): ImageTrackingState {
        for (image in frame.getUpdatedTrackables(AugmentedImage::class.java)) {
            if (image.name != "marker") continue
            if (image.trackingState != TrackingState.STOPPED) {
                marker = image
            } else if (marker == image) {
                marker = null
            }
        }

        val image = marker
        if (frame.camera.trackingState == TrackingState.TRACKING &&
            image?.trackingState == TrackingState.TRACKING &&
            image.trackingMethod == AugmentedImage.TrackingMethod.FULL_TRACKING
        ) {
            hasRecognizedMarker = true
            return ImageTrackingState.Recognized
        }

        return if (hasRecognizedMarker) ImageTrackingState.Lost else ImageTrackingState.Searching
    }
}

internal enum class ImageTrackingState {
    Searching,
    Recognized,
    Lost,
}
