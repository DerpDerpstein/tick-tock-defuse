package com.ticktockpasscode.server

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {

    fun getLocalIpv4Address(context: Context? = null): String {
        // 1. Prefer Android's active network LinkProperties (authoritative on Android 12+)
        if (context != null) {
            try {
                val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val lp = cm?.getLinkProperties(cm.activeNetwork)
                val activeIpv4 = lp?.linkAddresses
                    ?.map { it.address }
                    ?.firstOrNull { addr ->
                        addr is Inet4Address &&
                            !addr.isLoopbackAddress &&
                            !addr.hostAddress.isNullOrBlank() &&
                            !addr.hostAddress!!.startsWith("169.254.")
                    }
                    ?.hostAddress
                if (!activeIpv4.isNullOrBlank()) {
                    return activeIpv4
                }
            } catch (_: Throwable) {
            }
        }

        // 2. Fallback to NetworkInterface scan preferring wlan / eth
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val sorted = interfaces.sortedBy { iface ->
                val name = iface.name.lowercase()
                when {
                    name.startsWith("wlan") -> 0
                    name.startsWith("eth") -> 1
                    name.startsWith("en") -> 2
                    else -> 3
                }
            }
            for (iface in sorted) {
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                for (addr in iface.inetAddresses.toList()) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val ip = addr.hostAddress
                        if (!ip.isNullOrBlank() && !ip.startsWith("169.254.")) {
                            return ip
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return "127.0.0.1"
    }

    /**
     * Returns the router's IPv4 default gateway address on the active LAN so we can send
     * tiny periodic keepalive datagrams that keep Chromecast's Wi-Fi radio out of
     * 802.11 power-save sleep and keep router ARP/bridge tables warm across bands.
     */
    fun getGatewayIpv4Address(context: Context): String? {
        try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val lp = cm?.getLinkProperties(cm.activeNetwork)
            val routeGateway = lp?.routes
                ?.mapNotNull { it.gateway }
                ?.firstOrNull { gw ->
                    gw is Inet4Address &&
                        !gw.isAnyLocalAddress &&
                        !gw.isLoopbackAddress &&
                        !gw.hostAddress.isNullOrBlank()
                }
                ?.hostAddress
            if (!routeGateway.isNullOrBlank()) {
                return routeGateway
            }
        } catch (_: Throwable) {
        }

        val localIp = getLocalIpv4Address(context)
        val parts = localIp.split(".")
        if (parts.size == 4 && localIp != "127.0.0.1") {
            return "${parts[0]}.${parts[1]}.${parts[2]}.1"
        }
        return null
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 2
            )
            val bitMatrix = QRCodeWriter().encode(
                content,
                BarcodeFormat.QR_CODE,
                sizePx,
                sizePx,
                hints
            )
            val width = bitMatrix.width
            val height = bitMatrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (bitMatrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        } catch (_: Throwable) {
            null
        }
    }
}
