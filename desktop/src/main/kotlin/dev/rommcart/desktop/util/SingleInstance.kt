package dev.rommcart.desktop.util

import java.net.InetAddress
import java.net.ServerSocket

/**
 * Ensures only one RomMCart instance runs by binding a loopback socket. If binding
 * fails, another instance already holds it.
 */
object SingleInstance {
    private const val PORT = 47_599
    private var socket: ServerSocket? = null

    fun acquire(): Boolean = try {
        socket = ServerSocket(PORT, 1, InetAddress.getLoopbackAddress())
        true
    } catch (_: Exception) {
        false
    }

    fun release() {
        runCatching { socket?.close() }
        socket = null
    }
}
