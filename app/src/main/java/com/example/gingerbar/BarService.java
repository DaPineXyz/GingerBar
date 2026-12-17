package com.example.gingerbar;

import android.accessibilityservice.AccessibilityService;
import android.bluetooth.BluetoothAdapter;
import android.content.*;
import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.hardware.camera2.CameraManager;
import android.service.notification.StatusBarNotification;
import android.telecom.TelecomManager;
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
    private int height, frame, maxIcons = 4;
    static BarService me;
    private FrameLayout root;
    private View probe;
    private LinearLayout icons, rows;
    private FrameLayout panel;
    private TextView percent;
    private ImageView data;
    private long lastRx, lastTx;
    private boolean eclair, holo;
    private int theme;
    private int level;
    private LinearLayout ticker;
    private TextView tickerText;
    private WindowManager.LayoutParams params;
    private boolean full, torch;
    private float downY;
    private final java.util.Map<String, String> seen = new java.util.HashMap<>();

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            update();
            handler.postDelayed(this, 500);
        }
    };

    @Override protected void onServiceConnected() {
        me = this;
        float dp = getResources().getDisplayMetrics().density;
        height = measure();

        bar = new LinearLayout(this);
        bar.setBackgroundColor(Color.BLACK);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        // Side padding keeps icons clear of rounded corners
        bar.setPadding((int) (12 * dp), 0, (int) (12 * dp), 0);
        icons = new LinearLayout(this);
        icons.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(icons, new LinearLayout.LayoutParams(0, -1, 1));
        bt = icon(); ringer = icon(); wifi = icon(); data = icon(); signal = icon(); battery = icon();
        percent = new TextView(this);
        percent.setTextColor(Color.rgb(190, 190, 190));
        percent.setPadding((int) (2 * dp), 0, 0, 0);
        bar.addView(percent);
        clock = new TextView(this);
        clock.setTextColor(Color.rgb(190, 190, 190));
        clock.setTypeface(Typeface.DEFAULT_BOLD);
        clock.setTextSize(0, height * 0.55f);
        clock.setPadding((int) (8 * dp), 0, 0, 0);
        bar.addView(clock);

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                -1, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP;
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        p.setFitInsetsTypes(0);
        root = new FrameLayout(this);
        root.addView(bar, -1, -1);
        ticker = new LinearLayout(this);
        ticker.setBackgroundColor(Color.BLACK);
        ticker.setPadding((int) (12 * dp), 0, (int) (12 * dp), 0);
        ticker.setGravity(Gravity.CENTER_VERTICAL);
        ticker.setVisibility(View.GONE);
        root.addView(ticker, -1, -1);
        root.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) downY = e.getRawY();
            else if (e.getAction() != MotionEvent.ACTION_DOWN && e.getRawY() - downY > height / 2) open();
            return true;
        });
        params = p;
        getSystemService(WindowManager.class).addView(root, p);
        handler.post(tick);
    }

    private ImageView icon() {
        ImageView v = new ImageView(this);
        v.setAdjustViewBounds(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, height);
        lp.leftMargin = (int) (4 * getResources().getDisplayMetrics().density);
        bar.addView(v, lp);
        return v;
    }

    private void show(ImageView v, String name) {
        if (name == null) { v.setVisibility(View.GONE); return; }
        int res = 0;
        if (eclair) {
            // Eclair has no "fully" icons and fewer battery steps
            String e = name.replace("_fully", "").replace("fully_", "");
            if (e.matches("battery_[0-9]+")) {
                int p = Integer.parseInt(e.substring(8));
                e = "battery_" + (p >= 100 ? 100 : p >= 20 ? p / 20 * 20 : p / 10 * 10);
            }
            res = getResources().getIdentifier("e_stat_sys_" + e, "drawable", getPackageName());
        }
        if (holo) {
            String h = name.replaceAll("_(in|out|inandout)_", "_connected_");
            if (getSharedPreferences("p", 0).getBoolean("tw", false)) res = holoIcon("t_stat_sys_", h);
            if (res == 0) res = holoIcon("h_stat_sys_", h);
        }
        v.clearColorFilter();
        if (res == 0) {
            res = getResources().getIdentifier("stat_sys_" + name, "drawable", getPackageName());
            if (eclair) v.setColorFilter(Color.DKGRAY);
        }
        v.setImageResource(res);
        android.graphics.drawable.Drawable d = v.getDrawable();
        if (d != null) v.getLayoutParams().width = d.getIntrinsicWidth() * iconHeight() / d.getIntrinsicHeight();
        v.requestLayout();
        v.getLayoutParams().height = iconHeight();
        v.setMaxHeight(iconHeight());
        v.setVisibility(View.VISIBLE);
    }

    private void update() {
        int want = getSharedPreferences("p", 0).getInt("theme", 0);
        if (want != theme) {
            theme = want;
            eclair = want == 1;
            holo = want == 2;
            int white = getResources().getIdentifier("e_statusbar_background", "drawable", getPackageName());
            for (View v : new View[]{bar, ticker}) {
                if (eclair) v.setBackgroundResource(white);
                else v.setBackgroundColor(Color.BLACK);
            }
            close();
            refresh();
        }
        int ink = eclair ? Color.BLACK : holo ? Color.rgb(51, 181, 229) : Color.rgb(190, 190, 190);
        clock.setTextColor(eclair ? Color.rgb(50, 50, 50) : ink);
        percent.setTextColor(ink);
        if (panel != null) paint();
        // Only a window below the system status bar is told when an app hides that bar
        if (probe == null && Settings.canDrawOverlays(this)) addProbe();
        WindowInsets in = probe == null ? null : probe.getRootWindowInsets();
        boolean f = getSharedPreferences("p", 0).getBoolean("hide", true)
                && in != null && !in.isVisible(WindowInsets.Type.statusBars());
        int h = measure();
        if (f != full || h != height) {
            full = f;
            height = h;
            params.height = h;
            int no = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            params.flags = f ? params.flags | no : params.flags & ~no;
            getSystemService(WindowManager.class).updateViewLayout(root, params);
            root.getChildAt(0).animate().translationY(f ? -h : 0).setDuration(250);
            if (f) ticker.setVisibility(View.GONE);
        }
        avoidCutout();
        clock.setTextSize(0, 22 * unit());
        clock.setText(DateFormat.getTimeFormat(this).format(new Date()).replaceAll("[\\s\\u00A0\\u202F]", ""));
        percent.setVisibility(getSharedPreferences("p", 0).getBoolean("percent", false) ? View.VISIBLE : View.GONE);

        Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i != null) {
            int pct = i.getIntExtra("level", 0) * 100 / Math.max(1, i.getIntExtra("scale", 100));
            boolean charging = i.getIntExtra("status", 0) == BatteryManager.BATTERY_STATUS_CHARGING;
            level = pct;
            percent.setTextSize(0, 20 * unit());
            percent.setText(pct + "%");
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
        // "fully" icons mean the internet really works on this connection
        boolean online = n != null && n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        String full = online ? "_fully" : "";
        showData(n, online);
        if (n != null && n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            WifiManager w = getApplicationContext().getSystemService(WifiManager.class);
            int level = WifiManager.calculateSignalLevel(w.getConnectionInfo().getRssi(), 5);
            show(wifi, "wifi_signal_" + level + (level > 0 ? full : ""));
        } else show(wifi, null);

        // Gingerbread's Wi-Fi fan and signal bars leave a visible hole, so pull them together
        boolean close = !eclair && !holo && wifi.getVisibility() == View.VISIBLE && data.getVisibility() != View.VISIBLE;
        ((LinearLayout.LayoutParams) signal.getLayoutParams()).leftMargin =
                close ? (int) (-2 * unit()) : (int) (4 * getResources().getDisplayMetrics().density);
        if (Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1) {
            show(signal, "signal_flightmode");
        } else {
            int level = 0;
            {
                SignalStrength s = getSystemService(TelephonyManager.class).getSignalStrength();
                if (s != null) level = s.getLevel();
            }
            show(signal, "signal_" + level + full);
        }
    }

    private void showData(NetworkCapabilities n, boolean online) {
        long rx = android.net.TrafficStats.getMobileRxBytes(), tx = android.net.TrafficStats.getMobileTxBytes();
        boolean in = rx > lastRx, out = tx > lastTx;
        lastRx = rx;
        lastTx = tx;
        String type = null;
        if (n != null && n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
            int t = 0;
            try { t = getSystemService(TelephonyManager.class).getDataNetworkType(); }
            catch (SecurityException e) { /* phone permission not granted */ }
            switch (t) {
                case 1: case 16: type = "g"; break;
                case 2: type = "e"; break;
                case 4: case 7: case 11: type = "1x"; break;
                case 3: case 5: case 6: case 12: case 14: case 17: type = "3g"; break;
                case 8: case 9: case 10: case 15: type = "h"; break;
                case 13: case 18: case 20: type = "4g"; break;
            }
        }
        String move = in && out ? "inandout" : in ? "in" : out ? "out" : "connected";
        show(data, type == null ? null : "data_" + (online ? "fully_" : "") + move + "_" + type);
    }

    private float unit() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        return Math.min(m.widthPixels, m.heightPixels) / 720f;
    }

    private int drawable(String name) {
        return getResources().getIdentifier(name, "drawable", getPackageName());
    }

    // 4.2 and TouchWiz sets share names; TouchWiz lacks some "fully" variants
    private int holoIcon(String prefix, String h) {
        if (h.startsWith("battery_")) {
            boolean charge = h.startsWith("battery_charge_anim");
            int p = charge ? Integer.parseInt(h.substring(19)) * 20 : Integer.parseInt(h.substring(8));
            String base = prefix + (charge ? "battery_charge_anim" : "battery_");
            int r = 0;
            for (; p >= 0 && r == 0; p--) r = drawable(base + p);
            return r;
        }
        if (prefix.startsWith("t_") && h.startsWith("wifi_signal_")) {
            int r = drawable(prefix + h.replace("_fully", "") + "_hideinout");
            if (r != 0) return r;
        }
        int r = drawable(prefix + h);
        return r != 0 ? r : drawable(prefix + h.replace("_fully", "").replace("fully_", ""));
    }

    private boolean touchWiz() {
        return holo && getSharedPreferences("p", 0).getBoolean("tw", false);
    }

    // Distance from the screen edge that keeps content inside the rounded corners
    private int sidePadding() {
        int radius = 0;
        if (Build.VERSION.SDK_INT >= 31 && root.getRootWindowInsets() != null) {
            RoundedCorner c = root.getRootWindowInsets().getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT);
            if (c != null) radius = c.getRadius();
        }
        double y = height * 0.25;
        int curve = radius > y ? (int) (radius - Math.sqrt(radius * (double) radius - (radius - y) * (radius - y))) : 0;
        int safe = radius > 0 ? curve + (int) (14 * unit()) : (int) (32 * unit());
        return safe + (int) (getSharedPreferences("p", 0).getInt("side", 0) * 2 * unit());
    }

    private int iconHeight() {
        return Math.min(height, Math.round((holo ? 28 : eclair ? 33 : 38) * unit()));
    }

    // Keeps icons and ticker text out from under the camera cutout
    private void avoidCutout() {
        android.view.WindowMetrics m = getSystemService(WindowManager.class).getMaximumWindowMetrics();
        DisplayCutout c = m.getWindowInsets().getDisplayCutout();
        float dp = getResources().getDisplayMetrics().density;
        int w = m.getBounds().width(), pad = (int) (22 * unit());
        int side = sidePadding();
        int left = Math.max(pad, side), tickerRight = left, end = w / 2;
        boolean center = false;
        if (c != null && !c.getBoundingRectTop().isEmpty()) {
            android.graphics.Rect r = c.getBoundingRectTop();
            if (r.right < w / 2) left = r.right + pad / 2;
            else if (r.left > w / 4 && r.left < w * 3 / 4) {
                end = r.left;
                center = true;
                tickerRight = w - r.left + pad / 2;
            }
        }
        bar.setPadding(left, 0, Math.max((int) (16 * unit()), side), 0);
        ticker.setPadding(left, 0, tickerRight, 0);
        // With a middle notch the clock moves to the left side
        if (bar.indexOfChild(clock) != 0) {
            bar.removeView(clock);
            bar.addView(clock, 0);
            clock.setPadding(0, 0, dp(8), 0);
        }
        int max = Math.max(0, Math.min(5, (end - left - clock.getWidth()) / (int) (28 * unit() + 8 * dp)));
        if (max != maxIcons) {
            maxIcons = max;
            refresh();
        }
    }

    private int measure() {
        int top = getSystemService(WindowManager.class).getCurrentWindowMetrics().getWindowInsets()
                .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top;
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (id > 0) top = Math.max(top, getResources().getDimensionPixelSize(id));
        float dp = getResources().getDisplayMetrics().density;
        top = Math.max(top, (int) (59 * unit()));
        return Math.max((int) (16 * dp), top + (int) ((getSharedPreferences("p", 0).getInt("size", 15) - 15) * dp));
    }

    private TextView text(CharSequence t, int sp) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(Color.WHITE);
        v.setPadding(24, 8, 24, 8);
        return v;
    }

    private java.util.List<StatusBarNotification> list() {
        java.util.List<StatusBarNotification> out = new java.util.ArrayList<>();
        try {
            for (StatusBarNotification s : Notifs.me.getActiveNotifications())
                if ((s.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) == 0) out.add(s);
        } catch (Exception e) { /* notification access not granted yet */ }
        return out;
    }

    private boolean isCall(StatusBarNotification s) {
        return Notification.CATEGORY_CALL.equals(s.getNotification().category);
    }

    private ImageView smallIcon(StatusBarNotification s, int size) {
        ImageView v = new ImageView(this);
        if (isCall(s)) v.setImageResource(getResources().getIdentifier("stat_sys_phone_call", "drawable", getPackageName()));
        if (v.getDrawable() == null && s.getNotification().getSmallIcon() != null) {
            v.setImageDrawable(s.getNotification().getSmallIcon().loadDrawable(this));
            v.setColorFilter(Color.rgb(190, 190, 190));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.rightMargin = (int) (8 * getResources().getDisplayMetrics().density);
        v.setLayoutParams(lp);
        return v;
    }

    private String describe(StatusBarNotification s) {
        CharSequence t = s.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence x = s.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT);
        return (t == null ? "" : t) + (x == null ? "" : ": " + x);
    }

    void posted(StatusBarNotification s) {
        refresh();
        String now = describe(s);
        String before = seen.put(s.getKey(), now);
        boolean fresh = before == null || (!s.isOngoing() && !before.equals(now));
        if (ticker == null || full || !fresh) return;
        ticker.removeAllViews();
        ImageView small = smallIcon(s, (int) (28 * unit()));
        if (eclair) small.setColorFilter(Color.DKGRAY);
        ticker.addView(small);
        tickerText = text(now, 13);
        tickerText.setPadding(0, 0, 0, 0);
        tickerText.setSingleLine();
        if (eclair) tickerText.setTextColor(Color.BLACK);
        tickerText.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        tickerText.setSelected(true);
        ticker.addView(tickerText, new LinearLayout.LayoutParams(0, -2, 1));
        ticker.setGravity(Gravity.CENTER_VERTICAL);
        root.getChildAt(0).animate().translationY(-height).setDuration(300);
        ticker.setVisibility(View.VISIBLE);
        ticker.setTranslationY(height);
        ticker.animate().translationY(0).setDuration(300).withEndAction(null);
        handler.removeCallbacks(hide);
        handler.postDelayed(hide, 4500);
    }

    private final Runnable hide = () -> {
        root.getChildAt(0).animate().translationY(full ? -height : 0).setDuration(300);
        ticker.animate().translationY(height).setDuration(300)
                .withEndAction(() -> ticker.setVisibility(View.GONE));
    };

    void refresh() {
        if (icons == null) return;
        icons.removeAllViews();
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (StatusBarNotification s : list()) {
            keys.add(s.getKey());
            if (icons.getChildCount() < maxIcons) {
                ImageView n = smallIcon(s, (int) (28 * unit()));
                if (eclair) n.setColorFilter(Color.DKGRAY);
                icons.addView(n);
            }
        }
        seen.keySet().retainAll(keys);
        if (panel != null) fill();
    }

    private void button(LinearLayout to, String label, Runnable r) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(11);
        b.setOnClickListener(v -> r.run());
        to.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void addProbe() {
        View v = new View(this);
        WindowManager.LayoutParams q = new WindowManager.LayoutParams(1, -1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        q.gravity = Gravity.TOP | Gravity.LEFT;
        q.setFitInsetsTypes(0);
        try {
            getApplicationContext().getSystemService(WindowManager.class).addView(v, q);
            probe = v;
        } catch (RuntimeException e) { probe = null; }
    }

    private void go(String action) {
        close();
        try { startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, "Not available on this phone", Toast.LENGTH_SHORT).show(); }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private final ImageView[] tileIcons = new ImageView[11];
    private final View[] tileLines = new View[11];
    private TextView head, empty;

    private void tile(LinearLayout row, int i, String icon, String label, Runnable r) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setBackgroundColor(holo ? Color.rgb(44, 44, 44) : Color.rgb(90, 94, 98));
        ImageView v = new ImageView(this);
        v.setImageResource(getResources().getIdentifier(icon, "drawable", getPackageName()));
        tileIcons[i] = v;
        t.addView(v, new LinearLayout.LayoutParams(dp(touchWiz() ? 56 : 32), dp(touchWiz() ? 52 : holo ? 44 : 32)));
        TextView name = text(label, 10);
        name.setSingleLine();
        name.setPadding(0, dp(2), 0, dp(4));
        name.setGravity(Gravity.CENTER);
        t.addView(name);
        tileLines[i] = new View(this);
        t.addView(tileLines[i], new LinearLayout.LayoutParams(-1, dp(holo ? 0 : 3)));
        t.setOnClickListener(x -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(getResources().getDisplayMetrics().widthPixels / 5, dp(holo ? 80 : 64));
        lp.setMargins(0, 0, dp(holo ? 3 : 1), dp(holo ? 3 : 1));
        row.addView(t, lp);
    }

    private void paint() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        boolean mobile = false;
        try { mobile = getSystemService(TelephonyManager.class).isDataEnabled(); }
        catch (SecurityException e) { /* phone permission not granted */ }
        boolean[] on = {
            getApplicationContext().getSystemService(WifiManager.class).isWifiEnabled(),
            a != null && a.isEnabled(),
            getSystemService(android.location.LocationManager.class).isLocationEnabled(),
            getSystemService(AudioManager.class).getRingerMode() == AudioManager.RINGER_MODE_NORMAL,
            Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1,
            mobile,
            Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1,
            getSystemService(android.app.NotificationManager.class).getCurrentInterruptionFilter() > 1,
            torch,
            getSystemService(PowerManager.class).isPowerSaveMode(),
            false };
        for (int i = 0; i < on.length; i++) {
            int c = on[i] ? (holo ? Color.rgb(51, 181, 229) : Color.rgb(166, 224, 0)) : Color.rgb(170, 170, 170);
            tileIcons[i].setColorFilter(c, android.graphics.PorterDuff.Mode.SRC_IN);
            tileLines[i].setBackgroundColor(on[i] ? c : Color.rgb(60, 60, 60));
            if (!touchWiz()) continue;
            // This graphic is the thin indicator strip under each button
            tileLines[i].setBackgroundResource(drawable(on[i] ? "t_tw_quick_panel_on" : "t_tw_quick_panel_off"));
            tileLines[i].getLayoutParams().height = dp(5);
            tileLines[i].requestLayout();
            // Torch and Settings have no TouchWiz art, so they keep the tinted icon
            String[] art = {"wifi", "bluetooth", "gps", null, "rotation", "data_connection", "airplane", "dormant_mode", null, "powersave", null};
            String file = art[i] == null ? null : art[i] + (on[i] ? "_on" : "_off");
            if (i == 3) {
                int mode = getSystemService(AudioManager.class).getRingerMode();
                file = mode == AudioManager.RINGER_MODE_NORMAL ? "silent_off"
                        : mode == AudioManager.RINGER_MODE_VIBRATE ? "silent_mode_on_on" : "silent_on";
            }
            if (file != null) {
                tileIcons[i].setImageResource(drawable("t_tw_quick_panel_icon_" + file));
                tileIcons[i].clearColorFilter();
            }
        }
        long left = getSystemService(BatteryManager.class).getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        if (left > 100000) left /= 1000;
        head.setText(java.text.DateFormat.getDateInstance().format(new Date()) + "    " + level + "%"
                + (left > 0 ? " (" + left + " mAh)" : "") + "    " + DateFormat.getTimeFormat(this).format(new Date()));
    }

    private SeekBar brightness() {
        SeekBar s = new SeekBar(this);
        s.setMax(255);
        s.setPadding(dp(24), dp(12), dp(24), dp(12));
        s.setProgress(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int v, boolean user) {
                if (!user || !Settings.System.canWrite(BarService.this)) return;
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.max(1, v));
            }
            public void onStartTrackingTouch(SeekBar b) {
                if (!Settings.System.canWrite(BarService.this)) rotate();
            }
            public void onStopTrackingTouch(SeekBar b) {}
        });
        return s;
    }

    private void rotate() {
        if (!Settings.System.canWrite(this)) {
            close();
            startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    android.net.Uri.parse("package:" + getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        int now = Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
        Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1 - now);
        paint();
    }

    private void open() {
        if (panel != null) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.rgb(36, 37, 38));
        head = text("", 12);
        head.setBackgroundColor(Color.BLACK);
        head.setPadding(dp(8), height, dp(8), dp(4));
        box.addView(head);
        String[] icons = {"wifi", "bluetooth", "gps", "sound", "rotate", "data", "air", "dnd", "torch", "saver", "set"};
        String[] names = {"Wi-Fi", "Bluetooth", "GPS", "Sound", "Auto rotate", "Data", "Airplane",
                "Do not disturb", "Torch", "Battery saver", "Settings"};
        Runnable[] acts = {
            () -> go(Settings.Panel.ACTION_WIFI),
            () -> go(Settings.ACTION_BLUETOOTH_SETTINGS),
            () -> go(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
            () -> go(Settings.Panel.ACTION_VOLUME),
            this::rotate,
            () -> go(Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
            () -> go(Settings.ACTION_AIRPLANE_MODE_SETTINGS),
            () -> go("android.settings.ZEN_MODE_SETTINGS"),
            () -> {
                try {
                    CameraManager c = getSystemService(CameraManager.class);
                    c.setTorchMode(c.getCameraIdList()[0], torch = !torch);
                } catch (Exception e) { torch = false; }
            },
            () -> go(Settings.ACTION_BATTERY_SAVER_SETTINGS),
            () -> go(Settings.ACTION_SETTINGS) };
        LinearLayout q = new LinearLayout(this);
        for (int k = 0; k < icons.length; k++) tile(q, k, "q_" + icons[k], names[k], acts[k]);
        HorizontalScrollView swipe = new HorizontalScrollView(this);
        swipe.setHorizontalScrollBarEnabled(false);
        swipe.addView(q);
        box.addView(swipe);
        SeekBar slider = brightness();
        if (touchWiz()) {
            box.setBackgroundResource(drawable("t_notification_panel_bg"));
            box.setPadding(0, 0, 0, 0);
            android.content.res.ColorStateList green = android.content.res.ColorStateList.valueOf(Color.rgb(166, 224, 0));
            slider.setProgressTintList(green);
            slider.setThumbTintList(green);
            LinearLayout line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            ImageView sun = new ImageView(this);
            sun.setImageResource(drawable("t_ic_qs_brightness_on"));
            line.addView(sun, dp(40), dp(40));
            line.addView(slider, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(line);
        } else box.addView(slider);
        LinearLayout carrier = new LinearLayout(this);
        carrier.setBackgroundColor(Color.rgb(78, 82, 86));
        carrier.setGravity(Gravity.CENTER_VERTICAL);
        carrier.addView(text(getSystemService(TelephonyManager.class).getNetworkOperatorName(), 15),
                new LinearLayout.LayoutParams(0, -2, 1));
        TextView oneui = text("One UI", 13);
        oneui.setOnClickListener(v -> { close(); performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); });
        carrier.addView(oneui);
        box.addView(carrier);
        empty = text("", 12);
        empty.setBackgroundColor(Color.rgb(55, 57, 59));
        empty.setOnClickListener(v -> { if (Notifs.me != null) Notifs.me.cancelAllNotifications(); });
        box.addView(empty);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(rows);
        box.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView handle = text("\u2550\u2550\u2550", 14);
        handle.setGravity(Gravity.CENTER);
        handle.setBackgroundColor(Color.rgb(100, 102, 105));
        handle.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_UP) close();
            return true;
        });
        box.addView(handle);
        if (touchWiz()) {
            handle.setText("");
            handle.setBackgroundResource(drawable("t_status_bar_close_off"));
        }
        panel = new FrameLayout(this);
        panel.addView(box, -1, -1);
        fill();
        paint();
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        p.setFitInsetsTypes(WindowInsets.Type.navigationBars());
        getSystemService(WindowManager.class).addView(panel, p);
        box.setTranslationY(-getResources().getDisplayMetrics().heightPixels);
        box.animate().translationY(0).setDuration(350);
    }

    private void close() {
        if (panel == null) return;
        FrameLayout old = panel;
        panel = null;
        old.getChildAt(0).animate().translationY(-old.getHeight()).setDuration(300)
                .withEndAction(() -> getSystemService(WindowManager.class).removeView(old));
    }

    private void fill() {
        rows.removeAllViews();
        empty.setText(list().isEmpty() ? "No notifications" : "Notifications  (tap here to clear)");
        for (StatusBarNotification s : list()) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(16, 16, 16, 16);
            row.addView(smallIcon(s, height));
            row.addView(text(describe(s), 14), new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> {
                PendingIntent i = s.getNotification().contentIntent;
                close();
                if (i == null) return;
                try {
                    ActivityOptions o = ActivityOptions.makeBasic();
                    if (Build.VERSION.SDK_INT >= 34)
                        o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                    i.send(this, 0, null, null, null, null, o.toBundle());
                } catch (PendingIntent.CanceledException e) { refresh(); }
            });
            rows.addView(row);
            if (isCall(s)) {
                LinearLayout c = new LinearLayout(this);
                button(c, "Answer", () -> call(true));
                button(c, "End / Decline", () -> call(false));
                rows.addView(c);
            }
        }
    }

    @SuppressWarnings({"deprecation", "MissingPermission"})
    private void call(boolean answer) {
        try {
            TelecomManager t = getSystemService(TelecomManager.class);
            if (answer) t.acceptRingingCall(); else t.endCall();
            close();
        } catch (SecurityException e) {
            Toast.makeText(this, "Allow call control in GingerBar first", Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        close();
        if (root != null) getSystemService(WindowManager.class).removeView(root);
        if (probe != null) getApplicationContext().getSystemService(WindowManager.class).removeView(probe);
        me = null;
        super.onDestroy();
    }
}
