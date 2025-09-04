package com.philips.wifiawaredroid

import android.Manifest
import android.os.Bundle
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.philips.wifiawaredroid.ui.theme.WifiAwareDroidTheme
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {

    private lateinit var wifiAwareManager: LocalWifiAwareManager
    private var isWifiAwareReady by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wifiAwareManager = LocalWifiAwareManager(this)
        wifiAwareManager.start {
            isWifiAwareReady = true
        }
        enableEdgeToEdge()
        setContent {
            WifiAwareDroidTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    AppContent(
                        wifiAwareManager = wifiAwareManager,
                        isWifiAwareReady = isWifiAwareReady,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        wifiAwareManager.stop()
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun AppContent(
    wifiAwareManager: LocalWifiAwareManager,
    isWifiAwareReady: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val permissionsState = rememberMultiplePermissionsState(
        permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.NEARBY_WIFI_DEVICES
            )
        } else {
            listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
            )
        }
    )

    var isPublisher by remember { mutableStateOf<Boolean?>(null) }
    var satellitePosition by remember { mutableStateOf(Offset(0f, 0f)) }
    val subscribedPosition by wifiAwareManager.satellitePosition.collectAsState()
    val connectedPeersCount by wifiAwareManager.connectedPeersCount.collectAsState()
    val subscriberStatus by wifiAwareManager.subscriberStatus.collectAsState()

    LaunchedEffect(Unit) {
        permissionsState.launchMultiplePermissionRequest()
    }

    LaunchedEffect(isPublisher) {
        if (isPublisher == true) {
            var angle = 0.0
            while (true) {
                val x = 100 * cos(angle)
                val y = 100 * sin(angle)
                satellitePosition = Offset(x.toFloat(), y.toFloat())
                wifiAwareManager.broadcastPosition(x.toFloat(), y.toFloat())
                angle += 0.05
                delay(50)
            }
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (isPublisher == null) {
            Button(
                onClick = {
                    isPublisher = true
                    wifiAwareManager.startPublishing()
                },
                enabled = isWifiAwareReady
            ) {
                Text("Become Publisher")
            }
            Button(
                onClick = {
                    isPublisher = false
                    wifiAwareManager.startSubscribing()
                },
                enabled = isWifiAwareReady
            ) {
                Text("Become Subscriber")
            }
        } else {
            if (isPublisher == true) {
                Text("Publisher")
                Text("Connected Subscribers: $connectedPeersCount")
                SatelliteView(satellitePosition)
            } else {
                Text("Subscriber")
                Text("Status: $subscriberStatus")
                SatelliteView(subscribedPosition)
            }
        }
    }
}

@Composable
fun SatelliteView(position: Offset) {
    Canvas(modifier = Modifier.size(200.dp)) {
        drawCircle(Color.Blue, radius = 50f, center = center)
        drawCircle(
            Color.Gray,
            radius = 10f,
            center = Offset(center.x + position.x, center.y + position.y)
        )
    }
}

@Preview(showBackground = true)
@Composable
fun DefaultPreview() {
    WifiAwareDroidTheme {
        AppContent(LocalWifiAwareManager(LocalContext.current), isWifiAwareReady = true)
    }
}