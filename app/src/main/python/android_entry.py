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
            + ("MU6H v1.3 (2c4e:0105) is in its supported-ID table"
               if mu6h_supported else "MU6H VID:PID is missing from supported-ID table")
            + "; class=" + driver_class.__name__
        )
    except Exception as exc:
        driver_status = "RTL8821CU driver import failed: " + type(exc).__name__ + ": " + str(exc)

    return (
        "Python 3.11 embedded; "
        + usb_status
        + "; "
        + driver_status
        + ". Android USB Host transport is still a diagnostic-only bridge; "
        + "driver hardware initialization is not connected yet."
    )
