package com.speakerswitch;

import android.Manifest;
import android.app.AlertDialog;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.widget.*;
import java.io.IOException;
import java.util.*;

final class RelayPanel {
    static final int PERMISSION_REQUEST = 2;
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb");
    private static final UUID BLE_SERVICE = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb");
    private static final UUID BLE_WRITE = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb");
    private static final byte[] ON = {(byte)0xA0, 0x01, 0x01, (byte)0xA2};
    private static final byte[] OFF = {(byte)0xA0, 0x01, 0x00, (byte)0xA1};

    private final MainActivity a;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Button connect, on, off;
    private final TextView status;
    private final LinkedHashMap<String, BluetoothDevice> found = new LinkedHashMap<>();
    private BluetoothLeScanner scanner;
    private BluetoothSocket socket;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic write;
    private BluetoothDevice device;
    private boolean scanning, ready, busy, desired, destroyed;
    private int generation;
    private final Runnable timeout = () -> fail("Bluetooth operation timed out; relay state unknown.");

    RelayPanel(MainActivity activity, LinearLayout layout) {
        a = activity;
        // The previous Wi-Fi integration is no longer used.
        a.getSharedPreferences("outlet", 0).edit().clear().apply();
        try {
            java.security.KeyStore keys = java.security.KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            if (keys.containsAlias("speaker_outlet_key")) keys.deleteEntry("speaker_outlet_key");
        } catch (Exception ignored) { }
        TextView title = new TextView(a);
        title.setText("House Speakers • Bluetooth");
        title.setTextColor(-1);
        title.setTextSize(22);
        layout.addView(title);
        status = new TextView(a);
        status.setTextColor(-1);
        layout.addView(status);
        LinearLayout buttons = new LinearLayout(a);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        on = new Button(a);
        on.setText("Relay ON");
        off = new Button(a);
        off.setText("Relay OFF");
        buttons.addView(on, new LinearLayout.LayoutParams(0, -2, 1));
        buttons.addView(off, new LinearLayout.LayoutParams(0, -2, 1));
        layout.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        connect = new Button(a);
        layout.addView(connect, new LinearLayout.LayoutParams(-1, -2));
        connect.setOnClickListener(v -> {
            if (device != null || scanning) {
                close();
                render("Disconnected; relay state unknown.");
            } else find();
        });
        on.setOnClickListener(v -> send(true));
        off.setOnClickListener(v -> send(false));
        render("Connect the LC Technology single-channel relay.");
    }

    boolean usesDevice(BluetoothDevice d) {
        return device != null && device.getAddress().equals(d.getAddress());
    }

    private boolean isMainRelay(BluetoothDevice d) {
        return a.gatt != null && a.gatt.getDevice().getAddress().equals(d.getAddress());
    }

    private void render(String message) {
        status.setText(message);
        on.setEnabled(ready && !busy);
        off.setEnabled(ready && !busy);
        connect.setText(scanning ? "Cancel relay scan" : device != null ?
                "Disconnect single-channel relay" : "Connect single-channel relay");
    }

    private boolean permitted() {
        return a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                && a.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
    }
    void onPermissionResult() {
        if (permitted()) find();
        else render("Nearby devices permission is required.");
    }
    private void find() {
        if (!permitted()) {
            a.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN}, PERMISSION_REQUEST);
            return;
        }
        if (a.adapter == null || !a.adapter.isEnabled()) {
            render("Enable Bluetooth first.");
            return;
        }
        new AlertDialog.Builder(a).setTitle("LC Technology relay")
                .setItems(new String[]{"Paired Bluetooth serial device", "Scan for BLE relay"},
                    (dialog, which) -> { if (which == 0) paired(); else scan(); })
                .setNegativeButton("Cancel", null).show();
    }
    private void paired() {
        try {
            ArrayList<BluetoothDevice> list = new ArrayList<>();
            for (BluetoothDevice d : a.adapter.getBondedDevices()) {
                if (!isMainRelay(d) && d.getType() != BluetoothDevice.DEVICE_TYPE_LE) list.add(d);
            }
            choose(list, false);
        } catch (Exception e) { fail("Could not list paired devices."); }
    }
    private void scan() {
        try {
            scanner = a.adapter.getBluetoothLeScanner();
            if (scanner == null) { render("BLE scanner unavailable."); return; }
            found.clear();
            scanning = true;
            int token = ++generation;
            render("Scanning for single-channel BLE relay…");
            scanner.startScan(scanCallback);
            handler.postDelayed(() -> {
                if (destroyed || !scanning || token != generation) return;
                stopScan();
                render("Select the LC Technology relay.");
                choose(new ArrayList<>(found.values()), true);
            }, 6000);
        } catch (Exception e) { fail("BLE scan failed."); }
    }
    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult result) {
            handler.post(() -> {
                if (scanning && !isMainRelay(result.getDevice()))
                    found.put(result.getDevice().getAddress(), result.getDevice());
            });
        }
        @Override public void onScanFailed(int error) {
            handler.post(() -> { if (scanning) fail("BLE scan failed: " + error); });
        }
    };
    private void stopScan() {
        if (scanning && scanner != null) try { scanner.stopScan(scanCallback); } catch (Exception ignored) {}
        scanning = false;
        scanner = null;
    }
    private void choose(ArrayList<BluetoothDevice> list, boolean ble) {
        if (list.isEmpty()) {
            render(ble ? "No BLE devices found." : "No paired serial devices. Pair the relay in Android Bluetooth settings first.");
            return;
        }
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) {
            BluetoothDevice d = list.get(i);
            String name = d.getName();
            names[i] = (name == null ? "Unknown" : name) + "\n" + d.getAddress();
        }
        new AlertDialog.Builder(a).setTitle("Choose your LC Technology relay")
                .setItems(names, (dialog, i) -> link(list.get(i), ble))
                .setNegativeButton("Cancel", null).show();
    }
    private void link(BluetoothDevice d, boolean ble) {
        if (isMainRelay(d)) { render("Select a different device from the four-channel relay."); return; }
        close();
        device = d;
        int token = generation;
        render("Connecting to single-channel relay…");
        handler.postDelayed(timeout, 15000);
        try {
            if (ble) {
                gatt = d.connectGatt(a, false, callback, BluetoothDevice.TRANSPORT_LE);
                if (gatt == null) fail("Could not open BLE connection.");
            } else {
                BluetoothSocket s = d.createRfcommSocketToServiceRecord(SPP);
                socket = s;
                new Thread(() -> {
                    String error = null;
                    try { s.connect(); } catch (Exception e) { error = "Serial connection failed. Check pairing and relay power."; }
                    final String message = error;
                    handler.post(() -> {
                        if (destroyed || token != generation || s != socket) return;
                        if (message != null) fail(message);
                        else connected();
                    });
                }, "lc-relay-connect").start();
            }
        } catch (Exception e) { fail("Could not open relay connection."); }
    }
    private void connected() {
        handler.removeCallbacks(timeout);
        ready = true;
        render("Connected; relay state unknown. Choose ON or OFF.");
    }
    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int result, int state) {
            handler.post(() -> {
                if (g != gatt || destroyed) return;
                if (result != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                    fail("BLE relay disconnected; state unknown.");
                } else if (state == BluetoothProfile.STATE_CONNECTED) {
                    if (!g.discoverServices()) fail("BLE service discovery failed.");
                }
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int result) {
            handler.post(() -> {
                if (g != gatt || destroyed) return;
                BluetoothGattService svc = g.getService(BLE_SERVICE);
                write = svc == null ? null : svc.getCharacteristic(BLE_WRITE);
                if (result != BluetoothGatt.GATT_SUCCESS || write == null ||
                    (write.getProperties() & (BluetoothGattCharacteristic.PROPERTY_WRITE |
                       BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) == 0) {
                    fail("Compatible BLE serial service FFE0/FFE1 not found. Try paired serial mode if supported.");
                    return;
                }
                connected();
            });
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int result) {
            handler.post(() -> {
                if (g != gatt || c != write || !busy || destroyed ||
                    (write.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0) return;
                if (result == BluetoothGatt.GATT_SUCCESS) sent();
                else fail("BLE write failed; relay state unknown.");
            });
        }
    };
    private void send(boolean turnOn) {
        if (!ready || busy) return;
        desired = turnOn;
        busy = true;
        final byte[] bytes = turnOn ? ON : OFF;
        final int token = generation;
        render("Sending relay " + (turnOn ? "ON" : "OFF") + " command…");
        handler.postDelayed(timeout, 5000);
        try {
            if (socket != null) {
                final BluetoothSocket s = socket;
                new Thread(() -> {
                    String error = null;
                    try { s.getOutputStream().write(bytes); s.getOutputStream().flush(); }
                    catch (Exception e) { error = "Serial write failed; relay state unknown."; }
                    final String message = error;
                    handler.post(() -> {
                        if (destroyed || generation != token || s != socket) return;
                        if (message == null) sent(); else fail(message);
                    });
                }, "lc-relay-write").start();
            } else if (gatt != null && write != null) {
                boolean response = (write.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
                int type = response ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
                boolean ok;
                if (Build.VERSION.SDK_INT >= 33)
                    ok = gatt.writeCharacteristic(write, bytes, type) == BluetoothStatusCodes.SUCCESS;
                else {
                    write.setWriteType(type);
                    write.setValue(bytes);
                    ok = gatt.writeCharacteristic(write);
                }
                if (!ok) fail("BLE command rejected; relay state unknown.");
                else if (!response) handler.postDelayed(() -> {
                    if (generation == token && busy) sent();
                }, 250);
            } else fail("Relay disconnected.");
        } catch (Exception e) { fail("Relay command failed; state unknown."); }
    }
    private void sent() {
        handler.removeCallbacks(timeout);
        busy = false;
        render((desired ? "ON" : "OFF") + " command sent (relay state not verified).");
    }
    private void fail(String message) {
        close();
        render(message);
    }
    private void close() {
        ++generation;
        handler.removeCallbacks(timeout);
        stopScan();
        busy = false;
        ready = false;
        device = null;
        write = null;
        BluetoothSocket oldSocket = socket;
        socket = null;
        if (oldSocket != null) try { oldSocket.close(); } catch (IOException ignored) { }
        BluetoothGatt oldGatt = gatt;
        gatt = null;
        if (oldGatt != null) {
            try { oldGatt.disconnect(); } catch (Exception ignored) { }
            try { oldGatt.close(); } catch (Exception ignored) { }
        }
    }
    void destroy() {
        destroyed = true;
        close();
        handler.removeCallbacksAndMessages(null);
    }
}
