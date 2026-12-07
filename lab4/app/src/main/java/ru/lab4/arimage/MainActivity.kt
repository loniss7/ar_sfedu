package ru.lab4.arimage

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.ar.core.ArCoreApk
import ru.lab4.arimage.ui.ArScreen

class MainActivity : ComponentActivity() {
    private var gate by mutableStateOf<Gate>(Gate.Checking)
    private var resumed = false
    private var availabilityCheck = 0
    private var installRequested = false
    private val requestCamera = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        if (resumed) checkRequirements()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installRequested = savedInstanceState?.getBoolean("installRequested") ?: false
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                when (val state = gate) {
                    Gate.Ready -> ArScreen()
                    else -> Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val message = when (state) {
                                    Gate.Checking -> stringResource(R.string.checking_ar)
                                    Gate.CameraPermission -> stringResource(R.string.camera_required)
                                    Gate.Installing -> stringResource(R.string.installing_ar)
                                    is Gate.Error -> stringResource(state.message)
                                    Gate.Ready -> error("Handled by the AR screen")
                                }
                                Text(message, textAlign = TextAlign.Center)
                                if (state == Gate.CameraPermission) {
                                    Button(onClick = { requestCamera.launch(Manifest.permission.CAMERA) }) {
                                        Text(stringResource(R.string.grant_camera))
                                    }
                                    TextButton(onClick = ::openSettings) { Text(stringResource(R.string.app_settings)) }
                                }
                                if (state is Gate.Error && state.canRetry) {
                                    Button(onClick = {
                                        installRequested = false
                                        checkRequirements()
                                    }) { Text(stringResource(R.string.retry)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        checkRequirements()
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("installRequested", installRequested)
        super.onSaveInstanceState(outState)
    }

    private fun checkRequirements() {
        val check = ++availabilityCheck
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            gate = Gate.CameraPermission
            return
        }
        // Keep the existing AR session when returning from the background.
        if (gate == Gate.Ready) return
        gate = Gate.Checking
        val arCore = ArCoreApk.getInstance()
        arCore.checkAvailabilityAsync(applicationContext) { availability ->
            runOnUiThread {
                if (!resumed || isFinishing || isDestroyed || check != availabilityCheck) return@runOnUiThread
                when {
                    availability.isSupported -> requestArInstallation(arCore)
                    availability == ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE ->
                        gate = Gate.Error(R.string.unsupported_ar, canRetry = false)
                    else -> gate = Gate.Error(R.string.availability_error)
                }
            }
        }
    }

    private fun requestArInstallation(arCore: ArCoreApk) {
        try {
            when (arCore.requestInstall(this, !installRequested)) {
                ArCoreApk.InstallStatus.INSTALLED -> gate = Gate.Ready
                ArCoreApk.InstallStatus.INSTALL_REQUESTED -> {
                    installRequested = true
                    gate = Gate.Installing
                }
            }
        } catch (error: Exception) {
            Log.w("MainActivity", "ARCore installation check failed", error)
            gate = Gate.Error(R.string.ar_install_error)
        }
    }

    private fun openSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private sealed interface Gate {
        data object Checking : Gate
        data object CameraPermission : Gate
        data object Installing : Gate
        data object Ready : Gate
        data class Error(val message: Int, val canRetry: Boolean = true) : Gate
    }
}

