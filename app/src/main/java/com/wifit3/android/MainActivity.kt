package com.wifit3.android

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform

class MainActivity : ComponentActivity() {
    private val actionUsbPermission = "com.wifit3.android.USB_PERMISSION"
    private lateinit var usb: UsbManager
    private val devices = mutableStateListOf<UsbDevice>()
    private val status = mutableStateOf("Запуск Python…")
    private val permissionStatus = mutableStateOf("USB-доступ ещё не запрашивался")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usb = getSystemService(Context.USB_SERVICE) as UsbManager
        if (!Python.isStarted()) Python.start(AndroidPlatform(this))
        status.value = try {
            Python.getInstance().getModule("android_entry").callAttr("diagnostics").toString()
        } catch (e: Exception) {
            "Python error: ${e.message}"
        }

        val filter = IntentFilter(actionUsbPermission)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(receiver, filter)
        }
        refreshDevices()
        render()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != actionUsbPermission) return
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val device: UsbDevice? = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            permissionStatus.value = when {
                device == null -> "Android вернул результат без USB-устройства"
                granted -> "Доступ разрешён для VID=%04x PID=%04x".format(device.vendorId, device.productId)
                else -> "В доступе отказано для VID=%04x PID=%04x".format(device.vendorId, device.productId)
            }
            refreshDevices()
        }
    }

    private fun refreshDevices() {
        devices.clear()
        devices.addAll(usb.deviceList.values.sortedBy { it.deviceName })
        if (devices.isEmpty()) permissionStatus.value = "USB-устройства не обнаружены"
    }

    private fun requestUsbPermission(device: UsbDevice) {
        try {
            if (usb.hasPermission(device)) {
                permissionStatus.value = "Доступ уже предоставлен для VID=%04x PID=%04x".format(device.vendorId, device.productId)
                return
            }
            permissionStatus.value = "Отправлен запрос разрешения Android для VID=%04x PID=%04x".format(device.vendorId, device.productId)
            val intent = Intent(actionUsbPermission).setPackage(packageName)
            val pi = PendingIntent.getBroadcast(
                this,
                device.deviceId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            usb.requestPermission(device, pi)
        } catch (e: Exception) {
            permissionStatus.value = "Ошибка запроса USB-доступа: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    private fun render() {
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Wifit3 Android", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(8.dp))
                        Text("Runtime: ${status.value}")
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { refreshDevices() }) { Text("Обновить USB") }
                        Spacer(Modifier.height(8.dp))
                        Text(permissionStatus.value, style = MaterialTheme.typography.bodyMedium)
                        LazyColumn {
                            items(devices, key = { it.deviceName }) { device ->
                                val info = "${device.deviceName}: VID=%04x PID=%04x interfaces=%d".format(
                                    device.vendorId, device.productId, device.interfaceCount
                                )
                                Text(info, Modifier.fillMaxWidth().padding(vertical = 8.dp))
                                TextButton(onClick = { requestUsbPermission(device) }) {
                                    Text(if (usb.hasPermission(device)) "USB-доступ получен" else "Запросить USB-доступ")
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        super.onDestroy()
    }
}
