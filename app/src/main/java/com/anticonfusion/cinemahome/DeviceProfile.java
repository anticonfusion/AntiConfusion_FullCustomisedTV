package com.anticonfusion.cinemahome;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

/** Decisions depend on the device's capabilities rather than on the brand. */
final class DeviceProfile {
    static boolean lowMemory(Context context) {
        ActivityManager am=context.getSystemService(ActivityManager.class);
        return am != null && (am.isLowRamDevice() || am.getMemoryClass()<=96);
    }
    static boolean bluetooth(Context context) {
        PackageManager pm = context.getPackageManager();
        return pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
                || pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE);
    }
    static boolean wifi(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI);
    }
    static String[] media() {
        if (Build.VERSION.SDK_INT < 33) return new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE};
        return new String[]{android.Manifest.permission.READ_MEDIA_IMAGES,android.Manifest.permission.READ_MEDIA_VIDEO};
    }
    static String[] wifiAccess() {
        return Build.VERSION.SDK_INT >= 31 ? new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,
                android.Manifest.permission.ACCESS_FINE_LOCATION} : new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION};
    }
}
