package com.wifit3.android

/**
 * Native libusb bridge. Android grants access through UsbManager; the opened
 * UsbDeviceConnection FD is wrapped by libusb_wrap_sys_device in native code.
 */
object NativeUsbBridge {
    init {
        System.loadLibrary("wifit3usb")
    }

    @JvmStatic external fun nativeOpen(fileDescriptor: Int, interfaceNumber: Int): String
    @JvmStatic external fun nativeBulkRead(endpoint: Int, size: Int, timeoutMs: Int): ByteArray?
    @JvmStatic external fun nativeLastBulkStatus(): String
    @JvmStatic external fun nativeClose()
}
