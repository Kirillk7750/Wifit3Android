"""Android-side RTL8821CU diagnostics using the app-owned native libusb handle."""

def diagnostics():
    try:
        import usb.core
        usb_status = "PyUSB imported"
    except Exception as exc:
        usb_status = "PyUSB unavailable: " + str(exc)

    try:
        from wifit3.chips.rtl8821cu_dkms import SUPPORTED_IDS, import_driver
        driver_class = import_driver()
        mu6h_supported = any(
            item.vid == 0x2C4E and item.pid == 0x0105
            for item in SUPPORTED_IDS
        )
        driver_status = (
            "RTL8821CU driver package imported; "
            + ("MU6H v1.3 (2c4e:0105) supported"
               if mu6h_supported else "MU6H VID:PID missing from supported-ID table")
            + "; class=" + driver_class.__name__
        )
    except Exception as exc:
        driver_status = "RTL8821CU driver import failed: " + type(exc).__name__ + ": " + str(exc)

    return (
        "Python 3.11 embedded; " + usb_status + "; " + driver_status
        + ". Native libusb bridge ready; read-only chip-ID probe available. "
        + "Full driver initialization and monitor mode are not connected yet."
    )


def read_chip_id():
    """Read RTL8821CU SYS_CFG2 (0xFC) through vendor IN control request only.
    No register writes, firmware upload, or bulk OUT are performed.
    """
    try:
        from java import jclass
        bridge = jclass("com.wifit3.android.NativeUsbBridge")
        # USB_DIR_IN | USB_TYPE_VENDOR | USB_RECIP_DEVICE
        data = bridge.nativeControlRead(0xC0, 0x05, 0x00FC, 0x0000, 1, 500)
        if data is None:
            return "Chip ID read failed: " + str(bridge.nativeLastBulkStatus())
        if len(data) != 1:
            return "Chip ID read returned unexpected length: " + str(len(data))
        chip_id = data[0] & 0xFF
        if chip_id == 0x09:
            return "SYS_CFG2[0xFC] = 0x09 — RTL8821C chip ID confirmed."
        return "SYS_CFG2[0xFC] = 0x%02X — value differs from RTL8821C expected 0x09." % chip_id
    except Exception as exc:
        return "Chip ID probe error: " + type(exc).__name__ + ": " + str(exc)


def read_chip_registers():
    """Read chip identification/status registers with vendor IN requests only.
    Deliberately bypasses the upstream transport's 0x4E0 page-confirm write:
    this diagnostic performs no USB OUT/control writes.
    """
    try:
        from java import jclass
        bridge = jclass("com.wifit3.android.NativeUsbBridge")
        registers = (
            ("SYS_CFG1", 0x00F0, 4),
            ("SYS_STATUS1", 0x00F4, 4),
            ("WL_BT_PWR_CTRL", 0x0068, 4),
        )
        lines = ["RTL8821CU read-only register snapshot:"]
        for name, address, length in registers:
            data = bridge.nativeControlRead(0xC0, 0x05, address, 0x0000, length, 700)
            if data is None:
                lines.append("%s[0x%04X]: ERROR — %s" % (
                    name, address, bridge.nativeLastBulkStatus()
                ))
                continue
            if len(data) != length:
                lines.append("%s[0x%04X]: short read %d/%d" % (
                    name, address, len(data), length
                ))
                continue
            value = int.from_bytes(bytes(data), "little")
            lines.append("%s[0x%04X] = 0x%08X" % (name, address, value))
        return "\\n".join(lines)
    except Exception as exc:
        return "Register snapshot error: " + type(exc).__name__ + ": " + str(exc)
