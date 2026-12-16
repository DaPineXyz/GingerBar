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
    private LinearLayout icons, panel, rows;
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
        bt = icon(); ringer = icon(); wifi = icon(); signal = icon(); battery = icon();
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
            else if (e.getAction() == MotionEvent.ACTION_UP && e.getRawY() - downY > height / 2) open();
            return true;
        });
        params = p;
        getSystemService(WindowManager.class).addView(root, p);
        probe = new View(this);
        WindowManager.LayoutParams q = new WindowManager.LayoutParams(1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        q.gravity = Gravity.TOP | Gravity.LEFT;
        q.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        q.setFitInsetsTypes(WindowInsets.Type.statusBars());
        getSystemService(WindowManager.class).addView(probe, q);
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
        v.setImageResource(getResources().getIdentifier("stat_sys_" + name, "drawable", getPackageName()));
        v.getLayoutParams().height = iconHeight();
        v.setMaxHeight(iconHeight());
        v.setVisibility(View.VISIBLE);
    }

    private void update() {
        // The probe starts below the status bar, so it only reaches y=0 when an app hides that bar
        int[] at = new int[2];
        probe.getLocationOnScreen(at);
        boolean f = getSharedPreferences("p", 0).getBoolean("hide", true)
                && probe.isAttachedToWindow() && probe.getHeight() > 0 && at[1] == 0;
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
        clock.setTextSize(0, iconHeight() * 0.6f);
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
            {
                SignalStrength s = getSystemService(TelephonyManager.class).getSignalStrength();
                if (s != null) level = s.getLevel();
            }
            show(signal, "signal_" + level);
        }
    }

    private int iconHeight() {
        return Math.min(height, (int) (22 * getResources().getDisplayMetrics().density));
    }

    // Keeps icons and ticker text out from under the camera cutout
    private void avoidCutout() {
        android.view.WindowMetrics m = getSystemService(WindowManager.class).getMaximumWindowMetrics();
        DisplayCutout c = m.getWindowInsets().getDisplayCutout();
        float dp = getResources().getDisplayMetrics().density;
        int w = m.getBounds().width(), pad = (int) (12 * dp);
        int left = pad, tickerRight = pad, end = w / 2;
        if (c != null && !c.getBoundingRectTop().isEmpty()) {
            android.graphics.Rect r = c.getBoundingRectTop();
            if (r.right < w / 2) left = r.right + pad / 2;
            else if (r.left > w / 4 && r.left < w * 3 / 4) {
                end = r.left;
                tickerRight = w - r.left + pad / 2;
            }
        }
        bar.setPadding(left, 0, pad, 0);
        ticker.setPadding(left, 0, tickerRight, 0);
        int max = Math.max(1, Math.min(5, (end - left) / (int) (iconHeight() * 0.75f + 8 * dp)));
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
        ticker.addView(smallIcon(s, (int) (iconHeight() * 0.75f)));
        tickerText = text(now, 13);
        tickerText.setPadding(0, 0, 0, 0);
        tickerText.setSingleLine();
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
            if (icons.getChildCount() < maxIcons) icons.addView(smallIcon(s, (int) (iconHeight() * 0.75f)));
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

    private void go(String action) {
        close();
        startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void open() {
        if (panel != null) return;
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.rgb(30, 30, 30));
        panel.setPadding(0, height, 0, 0);
        panel.addView(text(java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL).format(new Date()), 16));
        LinearLayout q = new LinearLayout(this);
        button(q, "Wi-Fi", () -> go(Settings.Panel.ACTION_WIFI));
        button(q, "BT", () -> go(Settings.ACTION_BLUETOOTH_SETTINGS));
        button(q, "Sound", () -> go(Settings.Panel.ACTION_VOLUME));
        button(q, "Torch", () -> {
            try {
                CameraManager c = getSystemService(CameraManager.class);
                c.setTorchMode(c.getCameraIdList()[0], torch = !torch);
            } catch (Exception e) { torch = false; }
        });
        button(q, "One UI", () -> { close(); performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); });
        panel.addView(q);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(rows);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bottom = new LinearLayout(this);
        button(bottom, "Clear", () -> { if (Notifs.me != null) Notifs.me.cancelAllNotifications(); });
        button(bottom, "▲ Close", this::close);
        panel.addView(bottom);
        fill();
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.OPAQUE);
        p.setFitInsetsTypes(WindowInsets.Type.navigationBars());
        getSystemService(WindowManager.class).addView(panel, p);
    }

    private void close() {
        if (panel != null) getSystemService(WindowManager.class).removeView(panel);
        panel = null;
    }

    private void fill() {
        rows.removeAllViews();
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
        if (probe != null) getSystemService(WindowManager.class).removeView(probe);
        me = null;
        super.onDestroy();
    }
}
