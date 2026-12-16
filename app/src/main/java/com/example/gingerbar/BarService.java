package com.example.gingerbar;

import android.accessibilityservice.AccessibilityService;
import android.bluetooth.BluetoothAdapter;
import android.content.*;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.*;
import android.provider.Settings;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.text.format.DateFormat;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.widget.*;
import java.util.Date;

public class BarService extends AccessibilityService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout bar;
    private ImageView bt, ringer, wifi, signal, battery;
    private TextView clock;
    private int height, frame;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            update();
            handler.postDelayed(this, 1000);
        }
    };

    @Override protected void onServiceConnected() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        float dp = getResources().getDisplayMetrics().density;
        height = id > 0 ? getResources().getDimensionPixelSize(id) : (int) (25 * dp);

        bar = new LinearLayout(this);
        bar.setBackgroundColor(Color.BLACK);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        // Side padding keeps icons clear of rounded corners
        bar.setPadding((int) (12 * dp), 0, (int) (12 * dp), 0);
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        bt = icon(); ringer = icon(); wifi = icon(); signal = icon(); battery = icon();
        clock = new TextView(this);
        clock.setTextColor(Color.rgb(190, 190, 190));
        clock.setTypeface(Typeface.DEFAULT_BOLD);
        clock.setTextSize(0, height * 0.55f);
        clock.setPadding((int) (4 * dp), 0, 0, 0);
        bar.addView(clock);

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                -1, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE);
        p.gravity = Gravity.TOP;
        if (Build.VERSION.SDK_INT >= 28)
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (Build.VERSION.SDK_INT >= 30) p.setFitInsetsTypes(0);
        getSystemService(WindowManager.class).addView(bar, p);
        handler.post(tick);
    }

    private ImageView icon() {
        ImageView v = new ImageView(this);
        v.setAdjustViewBounds(true);
        bar.addView(v, new LinearLayout.LayoutParams(-2, height));
        return v;
    }

    private void show(ImageView v, String name) {
        if (name == null) { v.setVisibility(View.GONE); return; }
        v.setImageResource(getResources().getIdentifier("stat_sys_" + name, "drawable", getPackageName()));
        v.setMaxHeight(height);
        v.setVisibility(View.VISIBLE);
    }

    private void update() {
        clock.setText(DateFormat.getTimeFormat(this).format(new Date()));

        Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i != null) {
            int pct = i.getIntExtra("level", 0) * 100 / Math.max(1, i.getIntExtra("scale", 100));
            boolean charging = i.getIntExtra("status", 0) == BatteryManager.BATTERY_STATUS_CHARGING;
            int step = pct >= 100 ? 100 : pct < 10 ? 0 : pct / 5 * 5;
            show(battery, charging ? "battery_charge_anim" + (frame++ % 6) : "battery_" + step);
        }

        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        show(bt, a != null && a.isEnabled() ? "data_bluetooth" : null);

        int mode = getSystemService(AudioManager.class).getRingerMode();
        show(ringer, mode == AudioManager.RINGER_MODE_SILENT ? "ringer_silent"
                : mode == AudioManager.RINGER_MODE_VIBRATE ? "ringer_vibrate" : null);

        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
        if (n != null && n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            WifiManager w = getApplicationContext().getSystemService(WifiManager.class);
            int level = WifiManager.calculateSignalLevel(w.getConnectionInfo().getRssi(), 5);
            show(wifi, "wifi_signal_" + level);
        } else show(wifi, null);

        if (Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1) {
            show(signal, "signal_flightmode");
        } else {
            int level = 0;
            if (Build.VERSION.SDK_INT >= 28) {
                SignalStrength s = getSystemService(TelephonyManager.class).getSignalStrength();
                if (s != null) level = s.getLevel();
            }
            show(signal, "signal_" + level);
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        if (bar != null) getSystemService(WindowManager.class).removeView(bar);
        super.onDestroy();
    }
}
