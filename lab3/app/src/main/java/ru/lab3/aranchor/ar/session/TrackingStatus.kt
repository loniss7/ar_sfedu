package ru.lab3.aranchor.ar.session

import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.UnavailableApkTooOldException
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException
import ru.lab3.aranchor.ar.plane.isPlacementSurface

internal fun trackingStatus(session: Session, frame: Frame): String {
    val camera = frame.camera
    if (camera.trackingState == TrackingState.TRACKING) {
        return if (session.getAllTrackables(Plane::class.java).any { it.isPlacementSurface }) {
            "Трекинг активен · коснитесь сетки"
        } else {
            "Сканирование · медленно наведите камеру на пол или стол"
        }
    }

    return when (camera.trackingFailureReason) {
        TrackingFailureReason.INSUFFICIENT_LIGHT -> "Трекинг приостановлен · добавьте света"
        TrackingFailureReason.EXCESSIVE_MOTION -> "Трекинг приостановлен · двигайтесь медленнее"
        TrackingFailureReason.INSUFFICIENT_FEATURES ->
            "Трекинг приостановлен · наведите камеру на поверхность с текстурой"
        else -> "Ожидание трекинга · медленно перемещайте камеру"
    }
}

internal fun sessionError(error: Exception): String = when (error) {
    is UnavailableDeviceNotCompatibleException -> "Устройство не поддерживает ARCore"
    is UnavailableArcoreNotInstalledException -> "Установите Google Play Services for AR"
    is UnavailableApkTooOldException -> "Обновите Google Play Services for AR"
    is UnavailableSdkTooOldException -> "Для работы с ARCore нужно обновить приложение"
    is UnavailableUserDeclinedInstallationException -> "Для запуска нужны Google Play Services for AR"
    is CameraNotAvailableException -> "Камера недоступна · закройте другие приложения с камерой"
    is SecurityException -> "Разрешите использование камеры в настройках"
    else -> "Не удалось запустить AR-сессию"
}
