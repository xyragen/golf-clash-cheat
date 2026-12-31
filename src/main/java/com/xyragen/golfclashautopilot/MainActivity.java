// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Setup screen. It checks the three permissions the autopilot needs (display over other
 * apps, the accessibility service and notifications), exposes the tuning options and
 * starts or stops AutopilotService.
 *
 * Screen capture consent cannot be granted here directly: Start autopilot opens the
 * system dialog from MediaProjectionManager and forwards the result to the service.
 */
public final class MainActivity extends Activity {
    private static final int REQ_CAPTURE = 1001;
    private static final int REQ_NOTIFICATIONS = 1002;

    private AutopilotSettings settings;
    private TextView permissionsView;
    private TextView leadValueView;
    private TextView pullValueView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new AutopilotSettings(this);
        setContentView(buildContent());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissions();
    }

    private View buildContent() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("Golf Clash Autopilot");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView intro = new TextView(this);
        intro.setText("Plays your Golf Clash swing: it taps Take Shot, pulls the ball into the "
                + "power ring and lets go when the needle reaches the bullseye. Putts use a "
                + "different interface and are left to you.");
        intro.setPadding(0, dp(8), 0, dp(12));
        root.addView(intro);

        permissionsView = new TextView(this);
        permissionsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        permissionsView.setPadding(0, 0, 0, dp(8));
        root.addView(permissionsView);

        addButton(root, "1. Allow display over other apps", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            }
        });
        addButton(root, "2. Enable the accessibility service", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        addButton(root, "3. Allow notifications", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
                }
            }
        });

        TextView optionsTitle = new TextView(this);
        optionsTitle.setText("Options");
        optionsTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        optionsTitle.setTypeface(null, Typeface.BOLD);
        optionsTitle.setPadding(0, dp(12), 0, 0);
        root.addView(optionsTitle);

        CheckBox aim = new CheckBox(this);
        aim.setText("Auto aim: drag the landing target onto the pin");
        aim.setChecked(settings.aimAssist());
        aim.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                settings.setAimAssist(isChecked);
            }
        });
        root.addView(aim);

        leadValueView = new TextView(this);
        root.addView(leadValueView);
        SeekBar lead = new SeekBar(this);
        lead.setMax(150);
        lead.setProgress(settings.releaseLeadMs() + 50);
        lead.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = progress - 50;
                settings.setReleaseLeadMs(value);
                updateLeadLabel(value);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        root.addView(lead);
        updateLeadLabel(settings.releaseLeadMs());

        pullValueView = new TextView(this);
        root.addView(pullValueView);
        SeekBar pull = new SeekBar(this);
        pull.setMax(25);
        pull.setProgress(settings.pullPercent() - 10);
        pull.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = progress + 10;
                settings.setPullPercent(value);
                updatePullLabel(value);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        root.addView(pull);
        updatePullLabel(settings.pullPercent());

        TextView hint = new TextView(this);
        hint.setText("Release lead moves the let go moment earlier (positive) or later"
                + " (negative) to cancel capture and input delay. Fallback pull height is used"
                + " only when the cyan power ring is not on screen. Restart the autopilot"
                + " after changing an option.");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setPadding(0, dp(4), 0, dp(12));
        root.addView(hint);

        addButton(root, "Start autopilot", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startAutopilot();
            }
        });
        addButton(root, "Stop autopilot", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, AutopilotService.class));
                refreshPermissions();
            }
        });

        TextView footer = new TextView(this);
        footer.setText("How to use: start the autopilot, open Golf Clash and begin a match. When"
                + " it is your turn the autopilot aims and shoots. The floating pill switches"
                + " the autopilot on and off without stopping screen capture. Keep the phone in"
                + " portrait. Screen capture stops when you press Stop autopilot or the Stop"
                + " action in the notification.");
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        footer.setPadding(0, dp(12), 0, dp(20));
        root.addView(footer);
        return scroll;
    }

    private Button addButton(LinearLayout parent, String text, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(listener);
        parent.addView(b);
        return b;
    }

    private void updateLeadLabel(int value) {
        leadValueView.setText("Release lead: " + (value > 0 ? "+" : "") + value + " ms");
    }

    private void updatePullLabel(int value) {
        pullValueView.setText("Fallback pull height: " + value + "% of screen height");
    }

    private void refreshPermissions() {
        boolean overlay = Settings.canDrawOverlays(this);
        boolean accessibility = isAccessibilityEnabled();
        NotificationManager nm = getSystemService(NotificationManager.class);
        boolean notifications = nm != null && nm.areNotificationsEnabled();
        permissionsView.setText("Display over other apps: " + (overlay ? "allowed" : "not allowed")
                + "\nAccessibility service: " + (accessibility ? "enabled" : "not enabled")
                + "\nNotifications: " + (notifications ? "allowed" : "not allowed (optional)")
                + "\nAutopilot: " + (AutopilotService.isRunning() ? "running" : "stopped"));
    }

    private boolean isAccessibilityEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) {
            return false;
        }
        ComponentName component = new ComponentName(this, AutopilotAccessibilityService.class);
        String flat = component.flattenToString();
        String shortFlat = component.flattenToShortString();
        for (String part : enabled.split(":")) {
            if (part.equalsIgnoreCase(flat) || part.equalsIgnoreCase(shortFlat)) {
                return true;
            }
        }
        return false;
    }

    private void startAutopilot() {
        if (AutopilotService.isRunning()) {
            Toast.makeText(this, "Autopilot is already running", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow display over other apps first", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        if (!isAccessibilityEnabled()) {
            Toast.makeText(this, "Enable the Golf Clash Autopilot accessibility service first",
                    Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
        MediaProjectionManager mpm = getSystemService(MediaProjectionManager.class);
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CAPTURE && resultCode == RESULT_OK && data != null) {
            Intent start = new Intent(this, AutopilotService.class);
            start.setAction(AutopilotService.ACTION_START);
            start.putExtra(AutopilotService.EXTRA_RESULT_CODE, resultCode);
            start.putExtra(AutopilotService.EXTRA_RESULT_DATA, data);
            startForegroundService(start);
            Toast.makeText(this, "Autopilot starting", Toast.LENGTH_SHORT).show();
        }
        refreshPermissions();
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }
}
