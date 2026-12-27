package com.herry.bikedashboard
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.*
import java.util.UUID
import android.util.Log

@SuppressLint("MissingPermission")
class BleManager(context: Context, private val onStatus: (String)->Unit, private val onReady: (Boolean)->Unit, private val onSent: (String)->Unit) {
    private val ctx = context.applicationContext
    private val h = Handler(Looper.getMainLooper())
    private val adapter get() = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val service = UUID.fromString("12345678-1234-1234-1234-123456789010")
    private val characteristic = UUID.fromString("12345678-1234-1234-1234-123456789011")
    private var gatt: BluetoothGatt? = null
    private var ch: BluetoothGattCharacteristic? = null
    private var scanner: BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null
    private var wanted = false
    private var ready = false
    private var inFlight: String? = null
    private val queue = linkedMapOf<String,String>()
    // One active ordered binary snapshot and at most one newer replacement.
    // Never replace the tail of an in-flight snapshot with a different sequence.
    private val fragments = java.util.ArrayDeque<ByteArray>()
    private var pendingSnapshot: List<ByteArray>? = null
    private var pendingUrgent=false
    private val mapParts=java.util.ArrayDeque<ByteArray>()
    private var mapPending:List<ByteArray>?=null
    private var mapPendingAt=0L
    private var mapPartsAt=0L
    fun sendLocalMap(batch:List<ByteArray>, clear:Boolean=false) {
        if(!ready||batch.isEmpty()||batch.any{it.size !in 11..20||it[0].toInt()!=94})return
        if(clear)mapParts.clear()
        mapPending=batch.map{it.copyOf()}
        mapPendingAt=SystemClock.elapsedRealtime()
        pump()
    }
    fun sendSnapshot(batch: List<ByteArray>, urgent: Boolean = false) {
        if (!ready || batch.isEmpty() || batch.any { it.size !in 11..20 || it[0].toInt()!=126 }) return
        if (urgent) { fragments.clear(); pendingUrgent=true } // receiver drops partial old sequence at the next index-0 frame
        pendingSnapshot = batch.map { it.copyOf() }
        pump()
    }
    private var retryMs = 3000L
    private val retry = Runnable { scan() }
    private val timeout = Runnable { fail("BLE operation timed out") }
    private fun arm(ms: Long) { h.removeCallbacks(timeout); h.postDelayed(timeout,ms) }
    fun start() { if(wanted) return; wanted=true; retryMs=3000; scan() }
    private fun scan() {
        if(!wanted) return
        try {
            val a=adapter
            if(a==null || !a.isEnabled) { fail("Turn on Bluetooth"); return }
            val sc=a.bluetoothLeScanner ?: run { fail("Scanner unavailable"); return }
            val cb=object: ScanCallback() {
                override fun onScanResult(type: Int, result: ScanResult) { h.post {
                    if(scanCallback !== this || !wanted) return@post
                    stopScan(); onStatus("Connecting..."); arm(15000)
                    try { gatt=result.device.connectGatt(ctx,false,callback,BluetoothDevice.TRANSPORT_LE); if(gatt==null) fail("Connection failed") } catch(e: Exception) { fail("Connection failed: ${e.message}") }
                } }
                override fun onScanFailed(code: Int) { h.post { if(scanCallback === this) fail("Scan failed: $code") } }
            }
            scanner=sc; scanCallback=cb; onStatus("Scanning for V3.0.1 firmware...")
            sc.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(service)).build()),ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),cb)
            arm(10000)
        } catch(e: Exception) { fail("Bluetooth unavailable: ${e.message}") }
    }
    private fun stopScan() { val cb=scanCallback; scanCallback=null; if(cb!=null) runCatching { scanner?.stopScan(cb) }; scanner=null }
    private fun closeLink() {
        h.removeCallbacks(timeout); stopScan(); ready=false; ch=null; inFlight=null; clearPending()
        val old=gatt; gatt=null; runCatching { old?.disconnect() }; runCatching { old?.close() }; onReady(false)
    }
    private fun fail(reason: String) { NavDiagnostics.log("BLE FAIL: $reason"); closeLink(); onStatus(reason); h.removeCallbacks(retry); if(wanted) { h.postDelayed(retry,retryMs); retryMs=(retryMs*2).coerceAtMost(30000L) } }
    fun stop() { wanted=false; h.removeCallbacks(retry); closeLink(); onStatus("Disconnected") }
    private val callback=object: BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) { h.post {
            if(g !== gatt) return@post
            if(status==BluetoothGatt.GATT_SUCCESS && state==BluetoothProfile.STATE_CONNECTED) {
                onStatus("Discovering services..."); arm(10000)
                if(!runCatching { g.discoverServices() }.getOrDefault(false)) fail("Service discovery failed")
            } else if(status!=BluetoothGatt.GATT_SUCCESS || state==BluetoothProfile.STATE_DISCONNECTED) fail("Connection lost ($status)")
        } }
        override fun onServicesDiscovered(g: BluetoothGatt,status: Int) { h.post {
            if(g !== gatt) return@post
            val c=g.getService(service)?.getCharacteristic(characteristic)
            if(status!=BluetoothGatt.GATT_SUCCESS || c==null || (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) == 0) { fail("Writable characteristic unavailable"); return@post }
            h.removeCallbacks(timeout); ch=c; ready=true; retryMs=3000; onStatus("Connected"); onReady(true)
        } }
        override fun onCharacteristicWrite(g: BluetoothGatt,c: BluetoothGattCharacteristic,status: Int) { h.post {
            if(g !== gatt || c.uuid!=characteristic || inFlight==null) return@post
            h.removeCallbacks(timeout); val sent=inFlight!!; inFlight=null
            if(status!=BluetoothGatt.GATT_SUCCESS) fail("Write failed: $status") else { onSent(sent); pump() }
        } }
    }
    // One latest pending value per category; NAV and STATE share a category.
    fun clearPending() { queue.clear(); fragments.clear(); pendingSnapshot=null; pendingUrgent=false; mapParts.clear();mapPending=null }
    fun send(packet: String) {
        if(!ready || packet.toByteArray(Charsets.UTF_8).size>20) return
        val key=packet.substringBefore('|')
        queue[key]=packet; pump()
    }
    private fun pump() {
        if(!ready || inFlight!=null) return
        val g=gatt ?: return; val c=ch ?: return
        val priority=queue.entries.firstOrNull { it.key=="TEST" || it.key=="CFG" }
        // Finish current snapshot before normal telemetry. Between snapshots,
        // emit pending telemetry first, keeping GPS separate from navigation.
        val entry=priority ?: if(fragments.isEmpty() && !pendingUrgent) queue.entries.firstOrNull() else null
        val bytes: ByteArray
        if(entry!=null) {
            val packet=entry.value; queue.remove(entry.key); inFlight=packet
            bytes=packet.toByteArray(Charsets.UTF_8)
        } else {
            if(fragments.isEmpty()&&pendingSnapshot!=null) {
                val batch=pendingSnapshot!!
                pendingSnapshot=null; pendingUrgent=false; fragments.addAll(batch)
            }
            val map=fragments.isEmpty()
            if(map){
                val now=SystemClock.elapsedRealtime()
                if(mapParts.isNotEmpty() && now-mapPartsAt>5000L)mapParts.clear()
                if(mapParts.isEmpty()){
                    val batch=mapPending ?: return
                    mapPending=null
                    if(now-mapPendingAt>3500L)return
                    mapPartsAt=now;mapParts.addAll(batch)
                }
            }
            bytes=if(map)mapParts.removeFirst() else fragments.removeFirst()
            inFlight=if(map)"LOCAL MAP fragment" else "V301 frame ${com.herry.bikedashboard.v3.V31Transport.digit(bytes[7].toInt().toChar())+1}/${com.herry.bikedashboard.v3.V31Transport.digit(bytes[8].toInt().toChar())}"
        }
        val started=runCatching {
            if(Build.VERSION.SDK_INT>=33) g.writeCharacteristic(c,bytes,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)==BluetoothStatusCodes.SUCCESS
            else { @Suppress("DEPRECATION") c.value=bytes; @Suppress("DEPRECATION") c.writeType=BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; @Suppress("DEPRECATION") g.writeCharacteristic(c) }
        }.getOrDefault(false)
        if(started) arm(5000) else fail("Unable to start write")
    }
}
