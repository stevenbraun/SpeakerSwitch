package com.speakerswitch;

import android.Manifest;
import android.app.AlertDialog;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.*;
import android.view.Gravity;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;

final class RelayPanel {
    static final int PERMISSION_REQUEST = 2;
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb");
    private static final byte[] ON = {(byte)0xA0, 0x01, 0x01, (byte)0xA2};
    private static final byte[] OFF = {(byte)0xA0, 0x01, 0x00, (byte)0xA1};

    private final MainActivity a;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Button connect, on, off;
    private final TextView status;
    private BluetoothSocket socket;
    private BluetoothDevice device;
    private boolean ready, busy, desired, destroyed;
    private int generation;
    private final Runnable timeout = () -> fail("Bluetooth operation timed out; relay state unknown.");

    RelayPanel(MainActivity activity, LinearLayout layout) {
        a = activity;
        a.getSharedPreferences("outlet", 0).edit().clear().apply();
        try {
            java.security.KeyStore keys = java.security.KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            if (keys.containsAlias("speaker_outlet_key")) keys.deleteEntry("speaker_outlet_key");
        } catch (Exception ignored) { }
        status = new TextView(a);
        status.setTextColor(-1);
        status.setGravity(Gravity.CENTER);
        layout.addView(status, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout buttons = new LinearLayout(a);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        on = new Button(a);
        on.setText("System On");
        on.setAllCaps(false);
        off = new Button(a);
        off.setText("System Off");
        off.setAllCaps(false);
        buttons.addView(on, new LinearLayout.LayoutParams(0, -2, 1));
        buttons.addView(off, new LinearLayout.LayoutParams(0, -2, 1));
        layout.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        connect = new Button(a);
        connect.setAllCaps(false);
        layout.addView(connect, new LinearLayout.LayoutParams(-1, -2));
        connect.setOnClickListener(v -> {
            if (device != null) {
                close();
                render("Disconnected; state unknown");
            } else find();
        });
        on.setOnClickListener(v -> send(true));
        off.setOnClickListener(v -> send(false));
        render("Disconnected; state unknown");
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
        connect.setText(device != null ? "Disconnect System Relay" : "Connect System Relay");
    }

    private boolean permitted() {
        return a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    void onPermissionResult() {
        if (permitted()) find();
        else render("Nearby devices permission is required.");
    }

    private static String displayName(BluetoothDevice d) {
        String alias = d.getAlias();
        String name = d.getName();
        if (alias != null && !alias.isEmpty()) return alias;
        return name != null && !name.isEmpty() ? name : "Unknown device";
    }

    private void find() {
        if (!permitted()) {
            a.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, PERMISSION_REQUEST);
            return;
        }
        if (a.adapter == null || !a.adapter.isEnabled()) {
            render("Enable Bluetooth first.");
            return;
        }
        try {
            ArrayList<BluetoothDevice> paired = new ArrayList<>();
            for (BluetoothDevice d : a.adapter.getBondedDevices()) {
                if (!isMainRelay(d) && d.getType() != BluetoothDevice.DEVICE_TYPE_LE) paired.add(d);
            }
            if (paired.isEmpty()) {
                render("No paired Bluetooth serial devices. Pair the system relay in Bluetooth settings.");
                return;
            }
            paired.sort(Comparator.comparing(RelayPanel::displayName, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(BluetoothDevice::getAddress));
            String[] names = new String[paired.size()];
            for (int i = 0; i < names.length; i++) {
                BluetoothDevice d = paired.get(i);
                names[i] = displayName(d) + "\n" + d.getAddress();
            }
            new AlertDialog.Builder(a)
                    .setTitle("Paired Bluetooth devices")
                    .setItems(names, (dialog, which) -> link(paired.get(which)))
                    .setNegativeButton("Cancel", null)
                    .show();
        } catch (Exception e) {
            fail("Could not list paired Bluetooth devices.");
        }
    }

    private void link(BluetoothDevice d) {
        if (isMainRelay(d)) { render("The system relay must be a separate paired device."); return; }
        close();
        device = d;
        final int token = generation;
        render("Connecting to system relay…");
        handler.postDelayed(timeout, 15000);
        try {
            BluetoothSocket s = d.createRfcommSocketToServiceRecord(SPP);
            socket = s;
            new Thread(() -> {
                String error = null;
                try { s.connect(); }
                catch (Exception e) { error = "Serial connection failed. Check pairing and relay power."; }
                final String message = error;
                handler.post(() -> {
                    if (destroyed || token != generation || s != socket) return;
                    if (message != null) fail(message);
                    else {
                        handler.removeCallbacks(timeout);
                        ready = true;
                        render("Connected; relay state unknown.");
                    }
                });
            }, "lc-relay-connect").start();
        } catch (Exception e) { fail("Could not open relay connection."); }
    }

    private void send(boolean turnOn) {
        if (!ready || busy || socket == null) return;
        desired = turnOn;
        busy = true;
        final byte[] bytes = turnOn ? ON : OFF;
        final int token = generation;
        final BluetoothSocket s = socket;
        render("Sending relay " + (turnOn ? "ON" : "OFF") + " command…");
        handler.postDelayed(timeout, 5000);
        new Thread(() -> {
            String error = null;
            try { s.getOutputStream().write(bytes); s.getOutputStream().flush(); }
            catch (Exception e) { error = "Serial write failed; relay state unknown."; }
            final String message = error;
            handler.post(() -> {
                if (destroyed || generation != token || s != socket) return;
                if (message != null) fail(message);
                else {
                    handler.removeCallbacks(timeout);
                    busy = false;
                    render((desired ? "ON" : "OFF") + " command sent");
                }
            });
        }, "lc-relay-write").start();
    }

    private void fail(String message) {
        close();
        render(message);
    }

    private void close() {
        ++generation;
        handler.removeCallbacks(timeout);
        busy = false;
        ready = false;
        device = null;
        BluetoothSocket oldSocket = socket;
        socket = null;
        if (oldSocket != null) try { oldSocket.close(); } catch (IOException ignored) { }
    }

    void destroy() {
        destroyed = true;
        close();
        handler.removeCallbacksAndMessages(null);
    }
}
