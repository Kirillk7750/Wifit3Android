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


class _AndroidUsbDeviceFacade:
    """Minimal PyUSB Device surface for the upstream RTL8821CU read path."""

    def __init__(self, bridge):
        self._bridge = bridge

    def ctrl_transfer(self, bmRequestType, bRequest, wValue=0, wIndex=0,
                      data_or_wLength=None, timeout=None):
        # This app-stage adapter is deliberately IN-only. It does not expose
        # vendor writes, bulk OUT, firmware upload, or register modification.
        if (bmRequestType & 0x80) == 0:
            raise PermissionError("Android diagnostic backend blocks USB OUT/control writes")
        if bmRequestType != 0xC0 or bRequest != 0x05 or wIndex != 0:
            raise ValueError("Unsupported RTL8821CU vendor control read")
        if not isinstance(data_or_wLength, int):
            raise ValueError("Control IN requires an explicit read length")
        data = self._bridge.nativeControlRead(
            bmRequestType, bRequest, wValue, wIndex, data_or_wLength,
            700 if timeout is None else int(timeout)
        )
        if data is None:
            from usb.core import USBError
            raise USBError(str(self._bridge.nativeLastBulkStatus()), errno=5)
        return bytes(data)


class _AndroidReadOnlyRtl8821cuTransport:
    """Use upstream register-read/retry logic, while suppressing its page-mirror write."""

    def __new__(cls, device):
        from wifit3.chips.rtl8821cu_dkms.transport import Rtl8821cuTransport

        class ReadOnlyTransport(Rtl8821cuTransport):
            def _mirror(self, low_byte):
                # Upstream transport writes 0x4E0 after ON-section reads.
                # Omitted here to keep this diagnostic strictly read-only.
                return None

            def writeN(self, addr, data):
                raise PermissionError("Read-only Android diagnostic: register writes disabled")

            def bulk_out(self, addr, data):
                raise PermissionError("Read-only Android diagnostic: Bulk OUT disabled")

            def usb_write_port(self, bulkout_id, data):
                raise PermissionError("Read-only Android diagnostic: TX disabled")

        return ReadOnlyTransport(device)


def read_chip_registers():
    """Read chip/version/status through upstream RTL8821CU transport read methods only."""
    try:
        from java import jclass
        bridge = jclass("com.wifit3.android.NativeUsbBridge")
        from wifit3.chips.rtl8821cu_dkms import chipid
        device = _AndroidUsbDeviceFacade(bridge)
        transport = _AndroidReadOnlyRtl8821cuTransport(device)

        reads = (
            ("SYS_CFG2", chipid.REG_SYS_CFG2, 1, transport.read8),
            ("SYS_CFG1", chipid.REG_SYS_CFG1, 4, transport.read32),
            ("SYS_STATUS1", chipid.REG_SYS_STATUS1, 4, transport.read32),
            ("WL_BT_PWR_CTRL", chipid.REG_WL_BT_PWR_CTRL, 4, transport.read32),
        )
        lines = ["RTL8821CU upstream transport — read-only snapshot:"]
        for name, address, length, reader in reads:
            try:
                value = reader(address)
                lines.append("%s[0x%04X] = 0x%0*X" % (
                    name, address, length * 2, value
                ))
            except Exception as exc:
                lines.append("%s[0x%04X] ERROR: %s: %s" % (
                    name, address, type(exc).__name__, str(exc)
                ))
        lines.append("USB OUT/control writes and firmware upload are blocked.")
        return "\\n".join(lines)
    except Exception as exc:
        return "RTL8821CU transport diagnostic error: " + type(exc).__name__ + ": " + str(exc)
