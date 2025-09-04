package com.philips.wifiawaredroid

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.aware.*
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresPermission
import java.lang.Exception
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.compose.ui.geometry.Offset
import androidx.core.app.ActivityCompat

private const val TAG = "WifiAwareManager"
private const val SERVICE_NAME = "TEST"

class LocalWifiAwareManager(private val context: Context) {

    private var wifiAwareManager: WifiAwareManager? = null
    private var wifiAwareSession: WifiAwareSession? = null
    private var publishDiscoverySession: PublishDiscoverySession? = null
    private var subscribeDiscoverySession: SubscribeDiscoverySession? = null
    private val connectedPeers = mutableSetOf<PeerHandle>()
    private val _connectedPeersCount = MutableStateFlow(0)
    val connectedPeersCount = _connectedPeersCount.asStateFlow()

    private val _satellitePosition = MutableStateFlow(Offset(0f, 0f))
    val satellitePosition = _satellitePosition.asStateFlow()

    private val _subscriberStatus = MutableStateFlow("Discovering...")
    val subscriberStatus = _subscriberStatus.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())

    private var isAttachCalled = false

    fun start(onAttached: () -> Unit = {}) {
        wifiAwareManager = context.getSystemService(Context.WIFI_AWARE_SERVICE) as WifiAwareManager?
        if (wifiAwareManager?.isAvailable == false) {
            Log.e(TAG, "Wi-Fi Aware is not available.")
            return
        }
        Log.d(TAG, "Wi-Fi Aware is available.")

        if (!isAttachCalled) {
            isAttachCalled = true
            wifiAwareManager?.attach(object : AttachCallback() {
                override fun onAttached(session: WifiAwareSession) {
                    super.onAttached(session)
                    wifiAwareSession = session
                    Log.d(TAG, "Wi-Fi Aware session attached.")
                    onAttached()
                }

                override fun onAttachFailed() {
                    super.onAttachFailed()
                    Log.e(TAG, "Wi-Fi Aware session attach failed.")
                }
            }, handler)
        }
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.NEARBY_WIFI_DEVICES])
    fun startPublishing() {
        val config = PublishConfig.Builder().setServiceName(SERVICE_NAME).build()

        if (ActivityCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED || ActivityCompat.checkSelfPermission(
                context, Manifest.permission.NEARBY_WIFI_DEVICES
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            // TODO: Consider calling
            //    ActivityCompat#requestPermissions
            // here to request the missing permissions, and then overriding
            //   public void onRequestPermissionsResult(int requestCode, String[] permissions,
            //                                          int[] grantResults)
            // to handle the case where the user grants the permission. See the documentation
            // for ActivityCompat#requestPermissions for more details.
            return
        }
        wifiAwareSession?.publish(config, object : DiscoverySessionCallback() {
            override fun onPublishStarted(session: PublishDiscoverySession) {
                super.onPublishStarted(session)
                publishDiscoverySession = session
                Log.d(TAG, "Publishing started.")
            }

            override fun onMessageReceived(peerHandle: PeerHandle, message: ByteArray) {
                super.onMessageReceived(peerHandle, message)
                Log.d(TAG, "Message received from subscriber: $peerHandle")
                connectedPeers.add(peerHandle)
                _connectedPeersCount.value = connectedPeers.size
            }
        }, handler)
    }

    fun broadcastPosition(x: Float, y: Float) {
        val message = ByteBuffer.allocate(8).putFloat(x).putFloat(y).array()
        val disconnectedPeers = mutableSetOf<PeerHandle>()
        connectedPeers.forEach { peerHandle ->
            try {
                publishDiscoverySession?.sendMessage(peerHandle, 0, message)
                Log.d(TAG, "Sent position to $peerHandle")
            } catch (e: Exception) {
                Log.e(TAG, "Error sending message to $peerHandle, removing from connected peers", e)
                disconnectedPeers.add(peerHandle)
            }
        }
        if (disconnectedPeers.isNotEmpty()) {
            connectedPeers.removeAll(disconnectedPeers)
            _connectedPeersCount.value = connectedPeers.size
        }
    }

    @SuppressLint("MissingPermission")
    fun startSubscribing() {
        val config = SubscribeConfig.Builder()
            .setServiceName(SERVICE_NAME)
            .setSubscribeType(SubscribeConfig.SUBSCRIBE_TYPE_ACTIVE)
            .build()

        wifiAwareSession?.subscribe(config, object : DiscoverySessionCallback() {
            override fun onSubscribeStarted(session: SubscribeDiscoverySession) {
                super.onSubscribeStarted(session)
                subscribeDiscoverySession = session
                Log.d(TAG, "Subscribing started.")
            }

            override fun onServiceDiscovered(
                peerHandle: PeerHandle, serviceSpecificInfo: ByteArray, matchFilter: List<ByteArray>
            ) {
                super.onServiceDiscovered(peerHandle, serviceSpecificInfo, matchFilter)
                Log.d(
                    TAG, "Service discovered from peer: $peerHandle. Sending subscription request."
                )
                _subscriberStatus.value = "Connecting..."
                // Send a message to the publisher to initiate communication
                subscribeDiscoverySession?.sendMessage(peerHandle, 0, "subscribe".toByteArray())
            }

            override fun onMessageReceived(peerHandle: PeerHandle, message: ByteArray) {
                super.onMessageReceived(peerHandle, message)
                _subscriberStatus.value = "Connected"
                val buffer = ByteBuffer.wrap(message)
                val x = buffer.float
                val y = buffer.float
                _satellitePosition.value = Offset(x, y)
                Log.d(TAG, "Position received from peer $peerHandle: ($x, $y)")
            }
        }, handler)
    }

    fun stop() {
        publishDiscoverySession?.close()
        subscribeDiscoverySession?.close()
        wifiAwareSession?.close()
        Log.d(TAG, "Wi-Fi Aware resources released.")
    }
}
