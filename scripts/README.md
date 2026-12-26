# Vendoring Wifit3
Run `bash scripts/vendor_wifit3.sh` to fetch the pinned Termux-port revision and copy its Python package when the expected source layout is present.

The Termux USB transport is intentionally not wired into the Android app. Android USB permissions and transfers must be implemented against UsbManager/UsbDeviceConnection; PyUSB alone does not grant Android USB access.
