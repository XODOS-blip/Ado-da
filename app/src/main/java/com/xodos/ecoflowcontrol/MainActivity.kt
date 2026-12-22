package com.xodos.ecoflowcontrol

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.UUID

class MainActivity : Activity() {
    private val requestCode = 410
    private val handler = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var scanning = false
    private val found = linkedMapOf<String, BluetoothDevice>()
    private lateinit var status: TextView
    private lateinit var devicesBox: LinearLayout
    private lateinit var details: TextView
    private lateinit var scanButton: Button

    private val adapter: BluetoothAdapter?
        get() = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        status.text = "Listo. Enciende el Bluetooth y acerca tu EcoFlow."
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 32, 28, 24)
            setBackgroundColor(0xFF101820.toInt())
        }
        val title = TextView(this).apply {
            text = "EcoFlow Control"
            textSize = 27f
            setTextColor(0xFFFFFFFF.toInt())
        }
        val subtitle = TextView(this).apply {
            text = "Conexión Bluetooth LE · Explorador de dispositivos"
            textSize = 14f
            setTextColor(0xFFB9C7D2.toInt())
            setPadding(0, 8, 0, 18)
        }
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(0xFF8FE3B0.toInt())
            setPadding(0, 8, 0, 16)
        }
        scanButton = Button(this).apply {
            text = "BUSCAR ECOFLOW POR BLUETOOTH"
            setOnClickListener { startScan() }
        }
        val deviceTitle = TextView(this).apply {
            text = "DISPOSITIVOS ENCONTRADOS"
            textSize = 13f
            setTextColor(0xFF8FA6B8.toInt())
            setPadding(0, 22, 0, 10)
        }
        devicesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        details = TextView(this).apply {
            text = "Todavía no hay ningún dispositivo conectado."
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 20, 0, 8)
        }
        val note = TextView(this).apply {
            text = "Nota: esta primera versión detecta dispositivos BLE y muestra sus servicios y características. Los controles de batería, carga y salidas se activarán al integrar el protocolo específico del modelo EcoFlow."
            textSize = 12f
            setTextColor(0xFFB9C7D2.toInt())
            setPadding(0, 20, 0, 8)
        }
        page.addView(title)
        page.addView(subtitle)
        page.addView(status)
        page.addView(scanButton)
        page.addView(deviceTitle)
        page.addView(devicesBox)
        page.addView(details)
        page.addView(note)
        val scroll = ScrollView(this).apply { addView(page) }
        setContentView(scroll)
    }

    private fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        ) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun hasPermissions() = requiredPermissions().all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun startScan() {
        if (!hasPermissions()) {
            requestPermissions(requiredPermissions(), requestCode)
            return
        }
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            status.text = "Activa el Bluetooth del teléfono e inténtalo de nuevo."
            return
        }
        val scanner = bt.bluetoothLeScanner
        if (scanner == null) {
            status.text = "Este teléfono no ofrece un escáner Bluetooth LE."
            return
        }
        found.clear()
        devicesBox.removeAllViews()
        scanning = true
        status.text = "Buscando dispositivos Bluetooth LE durante 12 segundos…"
        scanButton.isEnabled = false
        try {
            scanner.startScan(scanCallback)
            handler.postDelayed({
                if (scanning) stopScan()
            }, 12_000)
        } catch (e: SecurityException) {
            status.text = "Permiso Bluetooth denegado: ${e.message}"
            scanButton.isEnabled = true
        }
    }

    private fun stopScan() {
        if (!hasPermissions()) return
        try { adapter?.bluetoothLeScanner?.stopScan(scanCallback) } catch (_: Exception) {}
        scanning = false
        scanButton.isEnabled = true
        status.text = if (found.isEmpty()) {
            "No se encontraron dispositivos. Acerca la estación y vuelve a buscar."
        } else {
            "Búsqueda terminada: ${found.size} dispositivo(s) detectado(s)."
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val key = device.address ?: return
            if (found.containsKey(key)) return
            found[key] = device
            runOnUiThread { addDevice(device, result.rssi) }
        }
        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                scanning = false
                scanButton.isEnabled = true
                status.text = "Falló el escaneo Bluetooth (código $errorCode)."
            }
        }
    }

    private fun addDevice(device: BluetoothDevice, rssi: Int) {
        val name = try { device.name ?: "Dispositivo sin nombre" }
                   catch (_: SecurityException) { "Dispositivo Bluetooth" }
        val button = Button(this).apply {
            text = "$name\n${device.address} · señal $rssi dBm\nTOCAR PARA CONECTAR"
            setOnClickListener { connect(device) }
        }
        devicesBox.addView(button)
    }

    private fun connect(device: BluetoothDevice) {
        if (!hasPermissions()) {
            requestPermissions(requiredPermissions(), requestCode)
            return
        }
        try {
            gatt?.close()
            status.text = "Conectando con ${device.address}…"
            gatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: Exception) {
            status.text = "No se pudo iniciar la conexión: ${e.message}"
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
            runOnUiThread {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    status.text = "Bluetooth conectado. Consultando servicios…"
                    try { g.discoverServices() } catch (e: SecurityException) {
                        status.text = "Falta permiso para consultar servicios."
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    status.text = "Dispositivo desconectado."
                    details.text = "Sin conexión."
                    g.close()
                    if (gatt === g) gatt = null
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            runOnUiThread {
                if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                    details.text = "No se pudieron consultar los servicios GATT."
                    return@runOnUiThread
                }
                val lines = mutableListOf("Servicios y características detectados:")
                for (service in g.services) {
                    lines += "\nServicio: ${service.uuid}"
                    for (characteristic in service.characteristics) {
                        lines += "  • ${characteristic.uuid} | propiedades: ${characteristic.properties}"
                    }
                }
                details.text = lines.joinToString("\n")
                status.text = "Conectado. Exploración GATT completada."
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == this.requestCode) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                startScan()
            } else {
                status.text = "Necesitamos permiso Bluetooth para buscar la EcoFlow."
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { if (scanning && hasPermissions()) adapter?.bluetoothLeScanner?.stopScan(scanCallback) } catch (_: Exception) {}
        gatt?.close()
        gatt = null
    }
}
