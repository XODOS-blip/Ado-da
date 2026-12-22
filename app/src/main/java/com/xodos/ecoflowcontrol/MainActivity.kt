package com.xodos.ecoflowcontrol

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.UUID

/**
 * EcoFlow Control foundation.
 * Only standard BLE Battery Service reads are interpreted automatically.
 * Model-specific EcoFlow commands are deliberately not guessed or transmitted.
 */
class MainActivity : Activity() {
    private val permissionRequest = 410
    private val handler = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var scanning = false
    private val found = linkedMapOf<String, BluetoothDevice>()
    private val deviceRows = linkedMapOf<String, Button>()
    private val deviceNames = linkedMapOf<String, String>()

    private lateinit var status: TextView
    private lateinit var devicesBox: LinearLayout
    private lateinit var details: TextView
    private lateinit var scanButton: Button
    private lateinit var batteryValue: TextView
    private lateinit var inputValue: TextView
    private lateinit var outputValue: TextView
    private lateinit var runtimeValue: TextView
    private lateinit var controlInfo: TextView

    private val bluetoothAdapter: BluetoothAdapter?
        get() = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        status.text = "Listo. Enciende Bluetooth y acerca tu estación EcoFlow."
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 28)
            setBackgroundColor(0xFF101820.toInt())
        }
        page.addView(text("EcoFlow Control", 28f, 0xFFFFFFFF.toInt(), true))
        page.addView(text("Panel de energía · Bluetooth LE", 14f, 0xFFB9C7D2.toInt()))
        status = text("Preparando Bluetooth…", 14f, 0xFF8FE3B0.toInt()).also { it.setPadding(0, 16, 0, 12) }
        page.addView(status)

        scanButton = Button(this).apply {
            text = "BUSCAR DISPOSITIVOS ECOFLOW"
            setOnClickListener { startScan() }
        }
        page.addView(scanButton)

        page.addView(sectionTitle("ESTADO DE LA ESTACIÓN"))
        val dashboard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 14, 16, 14)
            setBackgroundColor(0xFF1B2935.toInt())
        }
        batteryValue = metric(dashboard, "Batería", "-- %")
        inputValue = metric(dashboard, "Potencia de entrada", "No disponible")
        outputValue = metric(dashboard, "Potencia de salida", "No disponible")
        runtimeValue = metric(dashboard, "Autonomía estimada", "No disponible")
        page.addView(dashboard)

        page.addView(sectionTitle("CONTROLES DE ENERGÍA"))
        controlInfo = text(
            "Los controles aparecerán habilitados cuando se identifique un protocolo compatible y se valide cada comando para el modelo conectado.",
            13f, 0xFFFFD18A.toInt()
        )
        controlInfo.setPadding(0, 4, 0, 8)
        page.addView(controlInfo)
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        addUnavailableControl(controls, "Salida AC", "Encender / apagar AC")
        addUnavailableControl(controls, "Salidas USB", "Encender / apagar USB")
        addUnavailableControl(controls, "Salida DC", "Encender / apagar DC")
        addUnavailableControl(controls, "Carga", "Velocidad y límites de carga")
        addUnavailableControl(controls, "Automatizaciones", "Horarios y reserva de batería")
        page.addView(controls)

        page.addView(sectionTitle("DISPOSITIVOS CERCANOS"))
        devicesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(devicesBox)
        page.addView(sectionTitle("INFORMACIÓN BLUETOOTH"))
        details = text("Todavía no hay ningún dispositivo conectado.", 13f, 0xFFFFFFFF.toInt())
        page.addView(details)
        page.addView(text(
            "Compatibilidad: el escaneo y la exploración GATT son genéricos. La lectura de batería se intenta mediante el servicio BLE estándar (si el equipo lo expone). Los datos y controles EcoFlow específicos necesitan el protocolo/API correspondiente; esta app no envía comandos inventados.",
            12f, 0xFFB9C7D2.toInt()
        ).apply { setPadding(0, 20, 0, 0) })

        setContentView(ScrollView(this).apply { addView(page) })
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun sectionTitle(value: String) = text(value, 13f, 0xFF8FA6B8.toInt(), true).apply {
        setPadding(0, 22, 0, 10)
    }

    private fun metric(parent: LinearLayout, label: String, initial: String): TextView {
        parent.addView(text(label.uppercase(), 11f, 0xFF8FA6B8.toInt(), true))
        val value = text(initial, 20f, 0xFFFFFFFF.toInt(), true).apply { setPadding(0, 2, 0, 12) }
        parent.addView(value)
        return value
    }

    private fun addUnavailableControl(parent: LinearLayout, title: String, description: String) {
        val button = Button(this).apply {
            text = "$title · $description"
            isEnabled = false
            contentDescription = "$title no disponible hasta validar el protocolo del dispositivo"
        }
        parent.addView(button)
    }

    private fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun hasPermissions(): Boolean = requiredPermissions().all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun startScan() {
        if (!hasPermissions()) {
            requestPermissions(requiredPermissions(), permissionRequest)
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            status.text = "Activa el Bluetooth del teléfono e inténtalo de nuevo."
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            status.text = "Este teléfono no ofrece Bluetooth LE."
            return
        }
        found.clear()
        deviceRows.clear()
        deviceNames.clear()
        devicesBox.removeAllViews()
        scanning = true
        scanButton.isEnabled = false
        status.text = "Buscando todos los dispositivos BLE (incluido EF-P32M0924)…"
        try {
            // No se aplica filtro de nombre ni de UUID: algunos EcoFlow anuncian
            // el nombre solamente dentro del registro de escaneo y no en device.name.
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setReportDelay(0)
                .build()
            scanner.startScan(null, settings, scanCallback)
            handler.postDelayed({ if (scanning) stopScan() }, 30_000)
        } catch (e: SecurityException) {
            scanning = false
            scanButton.isEnabled = true
            status.text = "Permiso Bluetooth denegado: ${e.message}"
        }
    }

    private fun stopScan() {
        try { bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback) } catch (_: Exception) { }
        scanning = false
        scanButton.isEnabled = true
        status.text = if (found.isEmpty()) {
            "No se encontraron anuncios BLE. Acerca la DELTA 3 Classic, activa Bluetooth y vuelve a buscar."
        } else {
            "Búsqueda terminada: ${found.size} dispositivo(s). Selecciona EF-P32M0924 si aparece."
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val address = try { device.address } catch (_: SecurityException) { return }
            val advertisedName = result.scanRecord?.deviceName
            val cachedName = try { device.name } catch (_: SecurityException) { null }
            val name = advertisedName?.takeIf { it.isNotBlank() }
                ?: cachedName?.takeIf { it.isNotBlank() }
                ?: "Dispositivo BLE sin nombre"
            runOnUiThread {
                found[address] = device
                val oldName = deviceNames[address]
                // Actualiza la fila si Android recibió el nombre después del primer anuncio.
                if (oldName != name || !deviceRows.containsKey(address)) {
                    deviceNames[address] = name
                    addOrUpdateDevice(device, address, name, result.rssi)
                }
            }
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach { onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, it) }
        }

        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                scanning = false
                scanButton.isEnabled = true
                status.text = "Falló el escaneo Bluetooth (código $errorCode)."
            }
        }
    }

    private fun addOrUpdateDevice(device: BluetoothDevice, address: String, name: String, rssi: Int) {
        val row = deviceRows[address] ?: Button(this).also { button ->
            button.setOnClickListener {
                val selected = found[address]
                if (selected != null) connect(selected)
            }
            deviceRows[address] = button
            devicesBox.addView(button)
        }
        row.text = "$name\n$address · señal $rssi dBm\nTOCAR PARA CONECTAR"
    }

    private fun connect(device: BluetoothDevice) {
        if (!hasPermissions()) {
            requestPermissions(requiredPermissions(), permissionRequest)
            return
        }
        try {
            gatt?.disconnect()
            gatt?.close()
            batteryValue.text = "-- %"
            inputValue.text = "No disponible"
            outputValue.text = "No disponible"
            runtimeValue.text = "No disponible"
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
                    try { g.discoverServices() } catch (_: SecurityException) { status.text = "Falta permiso para consultar servicios." }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    status.text = "Dispositivo desconectado."
                    details.text = "Sin conexión."
                    batteryValue.text = "-- %"
                    g.close()
                    if (gatt === g) gatt = null
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                runOnUiThread { details.text = "No se pudieron consultar los servicios GATT." }
                return
            }
            val lines = mutableListOf("Servicios y características detectados:")
            var batteryCharacteristic: BluetoothGattCharacteristic? = null
            for (service in g.services) {
                lines += "\nServicio: ${service.uuid}"
                for (characteristic in service.characteristics) {
                    lines += "  • ${characteristic.uuid} | propiedades: ${characteristic.properties}"
                    if (service.uuid == BATTERY_SERVICE && characteristic.uuid == BATTERY_LEVEL) {
                        batteryCharacteristic = characteristic
                    }
                }
            }
            runOnUiThread {
                details.text = lines.joinToString("\n")
                status.text = "Conectado. Exploración GATT completada."
                if (batteryCharacteristic == null) {
                    batteryValue.text = "No expuesta por BLE"
                } else {
                    batteryValue.text = "Consultando…"
                    try { g.readCharacteristic(batteryCharacteristic) } catch (_: SecurityException) {
                        batteryValue.text = "Permiso denegado"
                    }
                }
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, statusCode: Int) {
            if (characteristic.uuid == BATTERY_LEVEL) {
                val raw = characteristic.value
                runOnUiThread {
                    batteryValue.text = if (statusCode == BluetoothGatt.GATT_SUCCESS && raw != null && raw.isNotEmpty()) {
                        "${raw[0].toInt() and 0xFF} %"
                    } else "Lectura no disponible"
                }
            }
        }

        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, statusCode: Int) {
            if (characteristic.uuid == BATTERY_LEVEL) {
                runOnUiThread {
                    batteryValue.text = if (statusCode == BluetoothGatt.GATT_SUCCESS && value.isNotEmpty()) {
                        "${value[0].toInt() and 0xFF} %"
                    } else "Lectura no disponible"
                }
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == permissionRequest) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) startScan()
            else status.text = "Necesitamos permiso Bluetooth para buscar la EcoFlow."
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { if (scanning && hasPermissions()) bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback) } catch (_: Exception) { }
        try { gatt?.close() } catch (_: Exception) { }
        gatt = null
    }

    companion object {
        private val BATTERY_SERVICE: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        private val BATTERY_LEVEL: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
    }
}
