package com.speakerswitch;

import android.Manifest;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.*;
import java.util.Collections;
import java.util.UUID;

final class RelayPanel {
    static final int PERMISSION_REQUEST = 2;
    static final String SYSTEM_ADDRESS = "C8:47:81:06:E1:BF";
    private static final UUID SERVICE = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb");
    private static final UUID CHARACTERISTIC = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb");
    private static final byte[] ON = {(byte)0xA0, 0x01, 0x01, (byte)0xA2};
    private static final byte[] OFF = {(byte)0xA0, 0x01, 0x00, (byte)0xA1};

    private final MainActivity a;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MainActivity.BorderedButton on, off;
    private final MainActivity.ConnectionButton connect;
    private final TextView status;
    private final android.graphics.drawable.GradientDrawable systemStatusBorder;
    private BluetoothLeScanner scanner;
    private ScanCallback activeScan;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic ch;
    private boolean scanning, ready, busy, desired, destroyed, systemOnCommandSent;
    private int generation;
    private final Runnable timeout = () -> fail("Bluetooth operation timed out; relay state unknown.");
    private final Runnable scanTimeout = () -> {
        if (scanning) fail("DSD Tech system relay not found; check its power.");
    };

    RelayPanel(MainActivity activity, LinearLayout layout) {
        a = activity;
        a.getSharedPreferences("outlet", 0).edit().clear().apply();
        try {
            java.security.KeyStore keys = java.security.KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            if (keys.containsAlias("speaker_outlet_key")) keys.deleteEntry("speaker_outlet_key");
        } catch (Exception ignored) { }
        status = new TextView(a);
        status.setTextColor(MainActivity.STATUS_COLOR);
        status.setGravity(Gravity.CENTER);
        status.setMinHeight(a.dp(32));
        status.setPadding(a.dp(10),0,a.dp(10),0);
        systemStatusBorder=new android.graphics.drawable.GradientDrawable();
        systemStatusBorder.setColor(0x00000000);
        systemStatusBorder.setCornerRadius(a.dp(3));
        systemStatusBorder.setStroke(a.dp(2),0xff000000);
        layout.addView(status, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout buttons = new LinearLayout(a);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        on = new MainActivity.BorderedButton(a);
        on.setText("System On");
        on.setAllCaps(false);
        off = new MainActivity.BorderedButton(a);
        off.setText("System Off");
        off.setAllCaps(false);
        buttons.addView(on, new LinearLayout.LayoutParams(0, -2, 1));
        buttons.addView(off, new LinearLayout.LayoutParams(0, -2, 1));
        layout.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        connect = new MainActivity.ConnectionButton(a);
        connect.setAllCaps(false);
        layout.addView(connect, new LinearLayout.LayoutParams(-1, -2));
        connect.setOnClickListener(v -> {
            if (gatt != null || scanning) {
                close();
                render("Disconnected");
            } else find();
        });
        on.setOnClickListener(v -> send(true));
        off.setOnClickListener(v -> send(false));
        render("Disconnected");
    }


    // Reserve this address even while disconnected so the room selector can never use it.
    boolean usesDevice(BluetoothDevice d) {
        return d != null && SYSTEM_ADDRESS.equalsIgnoreCase(d.getAddress());
    }

    boolean isSystemOnCommandSent() { return ready && systemOnCommandSent; }

    private void render(String message) {
        status.setText(message);
        status.setBackground("System ON".equals(message)||"System OFF".equals(message)?systemStatusBorder:null);
        status.setPadding(a.dp(10),0,a.dp(10),0);
        on.setEnabled(ready && !busy);
        off.setEnabled(ready && !busy);
        on.setConnectedHighlight(ready);
        off.setConnectedHighlight(ready);
        connect.setText(gatt != null || scanning ? "Disconnect" : "Connect DSD Tech Power");
        connect.setHighlighted(!ready);
        a.updateSpeakerConnectionColor();
    }

    private boolean permitted() {
        return a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            && a.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
    }

    void onPermissionResult() {
        if (destroyed) return;
        if (permitted()) find();
        else render("Nearby devices permission is required.");
    }

    private void find() {
        if (destroyed || scanning || gatt != null) return;
        if (!permitted()) {
            a.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT}, PERMISSION_REQUEST);
            return;
        }
        if (a.adapter == null || !a.adapter.isEnabled()) {
            render("Enable Bluetooth first.");
            return;
        }
        try {
            scanner = a.adapter.getBluetoothLeScanner();
            if (scanner == null) { fail("BLE scanner unavailable."); return; }
            final int token = ++generation;
            scanning = true;
            render("Looking for DSD Tech system relay…");
            activeScan = new ScanCallback() {
                @Override public void onScanResult(int type, ScanResult result) {
                    handler.post(() -> {
                        if (destroyed || !scanning || generation != token) return;
                        BluetoothDevice device = result.getDevice();
                        if (!usesDevice(device)) return;
                        stopScan();
                        link(device);
                    });
                }
                @Override public void onScanFailed(int error) {
                    handler.post(() -> {
                        if (!destroyed && scanning && generation == token)
                            fail("System relay BLE scan failed: " + error);
                    });
                }
            };
            // Match by address, not by advertised name. Use the discovered device
            // object to preserve Android's BLE address-type information.
            ScanSettings settings = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
            scanner.startScan(Collections.emptyList(), settings, activeScan);
            handler.postDelayed(scanTimeout, 10000);
        } catch (Exception e) { fail("Could not scan for DSD Tech system relay."); }
    }

    private void stopScan() {
        handler.removeCallbacks(scanTimeout);
        scanning = false;
        BluetoothLeScanner s = scanner;
        ScanCallback cb = activeScan;
        scanner = null;
        activeScan = null;
        if (s != null && cb != null) try { s.stopScan(cb); } catch (Exception ignored) {}
    }

    private void link(BluetoothDevice d) {
        if (!usesDevice(d) || destroyed) { fail("Unexpected system relay address."); return; }
        if (a.gatt != null && usesDevice(a.gatt.getDevice())) {
            fail("System and room relays must be separate devices.");
            return;
        }
        try {
            gatt = d.connectGatt(a, false, callback, BluetoothDevice.TRANSPORT_LE);
            if (gatt == null) { fail("Could not open system BLE connection."); return; }
            render("Connecting to DSD Tech system relay…");
            handler.postDelayed(timeout, 15000);
        } catch (Exception e) { fail("Could not open system BLE connection."); }
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int result, int state) {
            handler.post(() -> {
                if (destroyed || g != gatt) return;
                if (result != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                    fail("Disconnected");
                    return;
                }
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    try {
                        if (!g.discoverServices()) fail("System relay service discovery failed.");
                    } catch (Exception e) { fail("System relay service discovery failed."); }
                }
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int result) {
            handler.post(() -> {
                if (destroyed || g != gatt || ready) return;
                BluetoothGattService service = g.getService(SERVICE);
                BluetoothGattCharacteristic candidate = service == null ? null : service.getCharacteristic(CHARACTERISTIC);
                if (result != BluetoothGatt.GATT_SUCCESS || candidate == null ||
                    (candidate.getProperties() & (BluetoothGattCharacteristic.PROPERTY_WRITE |
                        BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) == 0) {
                    fail("Expected system relay BLE write service not found.");
                    return;
                }
                handler.removeCallbacks(timeout);
                ch = candidate;
                ready = true;
                // Do not switch system power merely by connecting.
                render("Connected");
            });
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int result) {
            handler.post(() -> {
                if (destroyed || g != gatt || !busy || c != ch ||
                    (ch.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0) return;
                if (result != BluetoothGatt.GATT_SUCCESS) fail("BLE write failed; relay state unknown.");
                else completeWrite();
            });
        }
    };

    private void send(boolean turnOn) {
        if (!ready || busy || gatt == null || ch == null) return;
        desired = turnOn;
        busy = true;
        final byte[] bytes = turnOn ? ON : OFF;
        final BluetoothGatt link = gatt;
        final boolean response = (ch.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
        final int type = response ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        render("Sending relay " + (turnOn ? "ON" : "OFF") + " command…");
        try {
            boolean accepted;
            if (Build.VERSION.SDK_INT >= 33) accepted = link.writeCharacteristic(ch, bytes, type) == BluetoothStatusCodes.SUCCESS;
            else {
                ch.setWriteType(type);
                ch.setValue(bytes);
                accepted = link.writeCharacteristic(ch);
            }
            if (!accepted) { fail("BLE write rejected; relay state unknown."); return; }
            if (response) handler.postDelayed(timeout, 5000);
            else handler.postDelayed(() -> {
                if (!destroyed && link == gatt && busy) completeWrite();
            }, 250);
        } catch (Exception e) { fail("BLE write failed; relay state unknown."); }
    }

    private void completeWrite() {
        handler.removeCallbacks(timeout);
        busy = false;
        systemOnCommandSent = desired;
        render(desired ? "System ON" : "System OFF");
    }

    private void fail(String message) {
        close();
        render(message);
    }

    private void close() {
        ++generation;
        stopScan();
        handler.removeCallbacks(timeout);
        busy = false;
        ready = false;
        systemOnCommandSent = false;
        ch = null;
        BluetoothGatt old = gatt;
        gatt = null;
        if (old != null) {
            try { old.disconnect(); } catch (Exception ignored) {}
            try { old.close(); } catch (Exception ignored) {}
        }
    }

    void destroy() {
        destroyed = true;
        close();
        handler.removeCallbacksAndMessages(null);
    }
}
