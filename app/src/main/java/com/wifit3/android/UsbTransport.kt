package com.wifit3.android

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager

/**
 * Minimal Android USB Host transport layer.
 *
 * This opens the device and claims its first interface. It deliberately does not
 * send chipset-specific vendor commands or upload firmware: those must be
 * implemented from the matching RTL8811CU protocol/driver sources.
 */
class UsbTransport(private val usbManager: UsbManager) {
    private var connection: UsbDeviceConnection? = null
    private var claimedInterface: UsbInterface? = null

    data class ProbeResult(
        val deviceName: String,
        val interfaceId: Int,
        val interfaceClass: Int,
        val interfaceSubclass: Int,
        val interfaceProtocol: Int,
        val endpoints: List<String>,
        val bulkIn: Int,
        val bulkOut: Int
    ) {
        fun asText(): String = buildString {
            appendLine("USB transport открыт")
            appendLine("Интерфейс: $interfaceId")
            appendLine("Class/Subclass/Protocol: %02x/%02x/%02x".format(
                interfaceClass, interfaceSubclass, interfaceProtocol
            ))
            appendLine("Bulk IN: $bulkIn; Bulk OUT: $bulkOut")
            endpoints.forEach { appendLine(it) }
        }.trim()
    }

    @Synchronized
    fun open(device: UsbDevice): ProbeResult {
        close()
        check(usbManager.hasPermission(device)) { "Нет разрешения Android на USB" }
        check(device.interfaceCount > 0) { "У USB-устройства нет интерфейсов" }

        val usbInterface = device.getInterface(0)
        val usbConnection = usbManager.openDevice(device)
            ?: error("Android не смог открыть USB-устройство")

        if (!usbConnection.claimInterface(usbInterface, true)) {
            usbConnection.close()
            error("Не удалось захватить USB-интерфейс ${usbInterface.id}")
        }

        connection = usbConnection
        claimedInterface = usbInterface

        val endpointLines = mutableListOf<String>()
        var bulkIn = 0
        var bulkOut = 0
        for (i in 0 until usbInterface.endpointCount) {
            val ep: UsbEndpoint = usbInterface.getEndpoint(i)
            val direction = if (ep.direction == 0x80) "IN" else "OUT"
            val type = when (ep.type) {
                0 -> "control"
                1 -> "isochronous"
                2 -> "bulk"
                3 -> "interrupt"
                else -> "unknown"
            }
            endpointLines += "Endpoint 0x%02x %s %s maxPacket=%d".format(
                ep.address, direction, type, ep.maxPacketSize
            )
            if (ep.type == 2 && ep.direction == 0x80) bulkIn = ep.address
            if (ep.type == 2 && ep.direction == 0x00) bulkOut = ep.address
        }

        return ProbeResult(
            device.deviceName,
            usbInterface.id,
            usbInterface.interfaceClass,
            usbInterface.interfaceSubclass,
            usbInterface.interfaceProtocol,
            endpointLines,
            bulkIn,
            bulkOut
        )
    }

    @Synchronized
    fun close() {
        val oldConnection = connection
        val oldInterface = claimedInterface
        connection = null
        claimedInterface = null
        if (oldConnection != null) {
            if (oldInterface != null) {
                try { oldConnection.releaseInterface(oldInterface) } catch (_: Exception) {}
            }
            oldConnection.close()
        }
    }

    fun isOpen(): Boolean = connection != null
}
