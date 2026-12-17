package com.example.gingerbar;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;

public class MainActivity extends Activity {
    private LinearLayout list;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(40, 200, 40, 40);
        button("1. Accessibility (draws the bar)", () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        button("2. Notification access", () -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        button("3. Allow calls and network type", () -> requestPermissions(new String[]{"android.permission.ANSWER_PHONE_CALLS", "android.permission.READ_PHONE_STATE"}, 1));
        CheckBox hide = new CheckBox(this);
        hide.setText("Hide bar in fullscreen");
        hide.setChecked(getSharedPreferences("p", 0).getBoolean("hide", true));
        hide.setOnCheckedChangeListener((v, on) -> getSharedPreferences("p", 0).edit().putBoolean("hide", on).apply());
        list.addView(hide);
        button("4. Display over other apps (fullscreen hiding)", () -> startActivity(new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + getPackageName()))));
        RadioGroup themes = new RadioGroup(this);
        String[] names = {"Gingerbread 2.3", "Eclair 2.1", "Jelly Bean 4.2"};
        for (int i = 0; i < names.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setText(names[i]);
            r.setId(100 + i);
            themes.addView(r);
        }
        themes.check(100 + getSharedPreferences("p", 0).getInt("theme", 0));
        themes.setOnCheckedChangeListener((g, id) -> getSharedPreferences("p", 0).edit().putInt("theme", id - 100).apply());
        list.addView(themes);
        CheckBox pc = new CheckBox(this);
        pc.setText("Show battery % in status bar");
        pc.setChecked(getSharedPreferences("p", 0).getBoolean("percent", false));
        pc.setOnCheckedChangeListener((v, on) -> getSharedPreferences("p", 0).edit().putBoolean("percent", on).apply());
        list.addView(pc);
        CheckBox tw = new CheckBox(this);
        tw.setText("TouchWiz icons (Jelly Bean theme only)");
        tw.setChecked(getSharedPreferences("p", 0).getBoolean("tw", false));
        tw.setOnCheckedChangeListener((v, on) -> getSharedPreferences("p", 0).edit().putBoolean("tw", on).apply());
        list.addView(tw);
        TextView t = new TextView(this);
        t.setText("Bar height (middle = default)");
        list.addView(t);
        SeekBar seek = new SeekBar(this);
        seek.setMax(30);
        seek.setProgress(getSharedPreferences("p", 0).getInt("size", 15));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean u) { getSharedPreferences("p", 0).edit().putInt("size", v).apply(); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        list.addView(seek);
        TextView label = new TextView(this);
        label.setText("Extra side padding");
        list.addView(label);
        SeekBar side = new SeekBar(this);
        side.setMax(30);
        side.setProgress(getSharedPreferences("p", 0).getInt("side", 0));
        side.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean u) { getSharedPreferences("p", 0).edit().putInt("side", v).apply(); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        list.addView(side);
        ScrollView page = new ScrollView(this);
        page.addView(list);
        setContentView(page);
    }
    private void button(String text, Runnable r) {
        Button x = new Button(this);
        x.setText(text);
        x.setOnClickListener(v -> r.run());
        list.addView(x);
    }
}
