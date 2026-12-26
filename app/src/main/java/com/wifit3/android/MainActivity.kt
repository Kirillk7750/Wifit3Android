package com.wifit3.android

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform

class MainActivity : ComponentActivity() {
    private val actionUsbPermission = "com.wifit3.android.USB_PERMISSION"
    private lateinit var usb: UsbManager
    private var devices = mutableListOf<String>()
    private var status = "Python runtime not started"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usb = getSystemService(Context.USB_SERVICE) as UsbManager
        if (!Python.isStarted()) Python.start(AndroidPlatform(this))
        status = try { Python.getInstance().getModule("android_entry").callAttr("diagnostics").toString() }
                 catch (e: Exception) { "Python error: ${e.message}" }
        refreshDevices()
        val filter = IntentFilter(actionUsbPermission)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(receiver, filter)
        render()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == actionUsbPermission) refreshDevices()
        }
    }

    private fun refreshDevices() {
        devices.clear()
        usb.deviceList.values.forEach { d ->
            val info = "${d.deviceName}: VID=${d.vendorId.toString(16)} PID=${d.productId.toString(16)} interfaces=${d.interfaceCount}"
            devices.add(info)
        }
    }

    private fun requestUsbPermission(deviceName: String) {
        val device = usb.deviceList[deviceName] ?: return
        val pi = PendingIntent.getBroadcast(this, 0, Intent(actionUsbPermission).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        usb.requestPermission(device, pi)
    }

    private fun render() {
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Wifit3 Android", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(8.dp))
                        Text("Runtime: $status")
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { refreshDevices(); render() }) { Text("Обновить USB") }
                        LazyColumn {
                            items(devices) { item ->
                                Text(item, Modifier.fillMaxWidth().padding(vertical = 8.dp))
                                val name = item.substringBefore(":")
                                TextButton(onClick = { requestUsbPermission(name) }) { Text("Запросить USB-доступ") }
                                Divider()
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
