package com.wifit3.android

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbManager

/**
 * Android USB Host + native libusb transport probe.
 * Android grants access and supplies the FD; native libusb wraps it and claims
 * the interface. Only a read-only Bulk IN probe is exposed at this stage.
 */
class UsbTransport(private val usbManager: UsbManager) {
    private var connection: UsbDeviceConnection? = null
    private var bulkInEndpoint: UsbEndpoint? = null

    data class ProbeResult(
        val deviceName: String,
        val interfaceId: Int,
        val interfaceClass: Int,
        val interfaceSubclass: Int,
        val interfaceProtocol: Int,
        val endpoints: List<String>,
        val bulkIn: Int,
        val bulkOut: Int,
        val descriptorSummary: List<String>
    ) {
        fun asText(): String = buildString {
            appendLine("Android USB открыт; интерфейс захвачен через native libusb")
            appendLine("Интерфейс захвачен: $interfaceId")
            appendLine("Class/Subclass/Protocol: %02x/%02x/%02x".format(
                interfaceClass, interfaceSubclass, interfaceProtocol
            ))
            appendLine("Bulk IN: ${if (bulkIn == 0) "нет" else "0x%02x".format(bulkIn)}")
            appendLine("Bulk OUT: ${if (bulkOut == 0) "нет" else "0x%02x".format(bulkOut)}")
            descriptorSummary.forEach { appendLine(it) }
            endpoints.forEach { appendLine(it) }
            appendLine("Передача данных ещё не проверена")
        }.trim()
    }

    @Synchronized
    fun open(device: UsbDevice): ProbeResult {
        close()
        check(usbManager.hasPermission(device)) { "Нет разрешения Android на USB" }
        check(device.interfaceCount > 0) { "У USB-устройства нет интерфейсов" }

        val summary = mutableListOf<String>()
        summary += "Device VID:PID=%04x:%04x".format(device.vendorId, device.productId)
        summary += "Конфигураций: ${device.configurationCount}; интерфейсов в активной конфигурации: ${device.interfaceCount}"
        for (c in 0 until device.configurationCount) {
            val config = device.getConfiguration(c)
            summary += "Config[$c]: id=${config.id}, interfaces=${config.interfaceCount}, selfPowered=${config.isSelfPowered()}, remoteWakeup=${config.isRemoteWakeup()}, maxPower=${config.maxPower}mA"
            for (i in 0 until config.interfaceCount) {
                val intf = config.getInterface(i)
                summary += "  Interface[$i]: id=${intf.id}, alt=${intf.alternateSetting}, class/sub/proto=%02x/%02x/%02x, endpoints=${intf.endpointCount}".format(
                    intf.interfaceClass, intf.interfaceSubclass, intf.interfaceProtocol
                )
            }
        }

        val usbInterface = device.getInterface(0)
        val usbConnection = usbManager.openDevice(device)
            ?: error("Android не смог открыть USB-устройство")
        val fd = usbConnection.fileDescriptor
        if (fd < 0) {
            usbConnection.close()
            error("Android не предоставил файловый дескриптор USB")
        }
        val nativeStatus = try {
            NativeUsbBridge.nativeOpen(fd, usbInterface.id)
        } catch (e: UnsatisfiedLinkError) {
            usbConnection.close()
            error("Нативный libusb не загружен: ${e.message}")
        }
        if (!nativeStatus.startsWith("libusb ")) {
            usbConnection.close()
            error(nativeStatus)
        }

        connection = usbConnection

        val endpointLines = mutableListOf<String>()
        var bulkIn = 0
        var bulkOut = 0
        var selectedIn: UsbEndpoint? = null
        for (i in 0 until usbInterface.endpointCount) {
            val ep = usbInterface.getEndpoint(i)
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
            if (ep.type == 2 && ep.direction == 0x80 && selectedIn == null) {
                bulkIn = ep.address
                selectedIn = ep
            }
            if (ep.type == 2 && ep.direction == 0x00 && bulkOut == 0) bulkOut = ep.address
        }
        bulkInEndpoint = selectedIn

        return ProbeResult(
            device.deviceName, usbInterface.id, usbInterface.interfaceClass,
            usbInterface.interfaceSubclass, usbInterface.interfaceProtocol,
            endpointLines, bulkIn, bulkOut, summary
        )
    }

    /** Read-only probe: waits briefly for incoming data and sends nothing. */
    @Synchronized
    fun readBulkInOnce(bufferSize: Int = 512, timeoutMs: Int = 700): String {
        connection ?: error("USB-транспорт закрыт")
        val endpoint = bulkInEndpoint ?: error("Bulk IN endpoint не найден")
        val data = NativeUsbBridge.nativeBulkRead(endpoint.address, bufferSize.coerceIn(1, 4096), timeoutMs)
            ?: return "libusb ${NativeUsbBridge.nativeLastBulkStatus()} (данные не отправлялись)"
        return if (data.isEmpty()) {
            "libusb Bulk IN: получено 0 байт; ${NativeUsbBridge.nativeLastBulkStatus()}"
        } else {
            "libusb Bulk IN: получено ${data.size} байт; HEX: " +
                data.joinToString(" ") { "%02X".format(it) }
        }
    }

    @Synchronized
    fun close() {
        val oldConnection = connection
        connection = null
        bulkInEndpoint = null
        if (oldConnection != null) {
            try { NativeUsbBridge.nativeClose() } catch (_: Exception) {}
            oldConnection.close()
        }
    }

    @Synchronized
    fun isOpen(): Boolean = connection != null
}
