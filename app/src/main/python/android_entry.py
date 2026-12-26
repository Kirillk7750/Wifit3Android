def diagnostics():
    try:
        import usb.core
        usb_status = "PyUSB imported"
    except Exception as exc:
        usb_status = "PyUSB unavailable: " + str(exc)
    return "Python 3.11 embedded; " + usb_status + ". Android USB transport is not connected yet."
