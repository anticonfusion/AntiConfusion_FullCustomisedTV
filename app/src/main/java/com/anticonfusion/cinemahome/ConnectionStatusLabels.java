package com.anticonfusion.cinemahome;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.widget.TextView;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

/** Refresh connection names only while Home is visible. */
final class ConnectionStatusLabels {
    private final Context context;
    private final TextView wifiLabel, bluetoothLabel;
    private final Map<Integer, LinkedHashSet<String>> devices = new LinkedHashMap<>();
    private boolean started;
    private int generation;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refresh(); }
    };

    ConnectionStatusLabels(Context context, TextView wifiLabel, TextView bluetoothLabel) {
        this.context = context;
        this.wifiLabel = wifiLabel;
        this.bluetoothLabel = bluetoothLabel;
    }

    void start() {
        if (started) return;
        started = true;
        IntentFilter filter = new IntentFilter();
        filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        filter.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        else context.registerReceiver(receiver, filter);
        refresh();
    }

    void stop() {
        if (!started) return;
        started = false;
        generation++;
        context.unregisterReceiver(receiver);
    }

    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    private void refresh() {
        final int revision = ++generation;
        String ssid = "";
        try {
            WifiManager manager = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            WifiInfo info = manager != null ? manager.getConnectionInfo() : null;
            if (info != null && info.getNetworkId() >= 0) {
                String name = info.getSSID();
                if (name != null && !name.equals(WifiManager.UNKNOWN_SSID)) ssid = name.replace("\"", "");
            }
        } catch (SecurityException ignored) { }
        wifiLabel.setText(ssid);
        devices.clear();
        bluetoothLabel.setText("");
        updateVisibility();
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager != null ? manager.getAdapter() : null;
        if (adapter == null) return;
        try {
            if (!adapter.isEnabled()) return;
            // Display connected speakers/headphones, excluding HID remotes and keyboards.
            for (int profile : new int[] {BluetoothProfile.A2DP, BluetoothProfile.HEADSET}) {
                adapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
                    @Override public void onServiceConnected(int id, BluetoothProfile proxy) {
                        try {
                            if (!started || revision != generation) return;
                            LinkedHashSet<String> names = new LinkedHashSet<>();
                            for (BluetoothDevice device : proxy.getConnectedDevices()) {
                                String name = device.getName();
                                if (name != null && !name.trim().isEmpty()) names.add(name.trim());
                            }
                            devices.put(id, names);
                            LinkedHashSet<String> all = new LinkedHashSet<>();
                            for (LinkedHashSet<String> values : devices.values()) all.addAll(values);
                            bluetoothLabel.setText(android.text.TextUtils.join(", ", all));
                            updateVisibility();
                        } catch (SecurityException ignored) {
                        } finally { adapter.closeProfileProxy(id, proxy); }
                    }
                    @Override public void onServiceDisconnected(int id) { }
                }, profile);
            }
        } catch (SecurityException ignored) { }
    }

    private void updateVisibility() {
        boolean wifiConnected = wifiLabel.length() > 0;
        boolean bluetoothConnected = bluetoothLabel.length() > 0;
        wifiLabel.setVisibility(wifiConnected ? android.view.View.VISIBLE : android.view.View.GONE);
        bluetoothLabel.setVisibility(bluetoothConnected ? android.view.View.VISIBLE : android.view.View.GONE);
        ((android.view.View) wifiLabel.getParent()).setVisibility(
                wifiConnected || bluetoothConnected ? android.view.View.VISIBLE : android.view.View.GONE);
    }
}
