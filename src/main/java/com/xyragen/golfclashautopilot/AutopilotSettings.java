// Copyright (C) 2026 Xyragen
// SPDX-License-Identifier: GPL-3.0-or-later

package com.xyragen.golfclashautopilot;

import android.content.Context;
import android.content.SharedPreferences;

import com.xyragen.golfclashautopilot.engine.AutopilotEngine;

/**
 * Persistent autopilot options. Changes take effect the next time the autopilot service
 * starts, because the service copies them into an AutopilotEngine.Config.
 */
public final class AutopilotSettings {
    private static final String PREFS = "autopilotSettings";
    private static final String KEY_AIM_ASSIST = "aimAssist";
    private static final String KEY_RELEASE_LEAD = "releaseLeadMs";
    private static final String KEY_PULL_PERCENT = "pullPercent";

    private final SharedPreferences prefs;

    public AutopilotSettings(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean aimAssist() {
        return prefs.getBoolean(KEY_AIM_ASSIST, true);
    }

    public void setAimAssist(boolean value) {
        prefs.edit().putBoolean(KEY_AIM_ASSIST, value).apply();
    }

    /** Release lead in milliseconds; shown in the UI as "release earlier". Range -50..100. */
    public int releaseLeadMs() {
        return Math.max(-50, Math.min(100, prefs.getInt(KEY_RELEASE_LEAD, 20)));
    }

    public void setReleaseLeadMs(int value) {
        prefs.edit().putInt(KEY_RELEASE_LEAD, value).apply();
    }

    /** Fallback pull height as a percentage of the screen height. Range 10..35. */
    public int pullPercent() {
        return Math.max(10, Math.min(35, prefs.getInt(KEY_PULL_PERCENT, 21)));
    }

    public void setPullPercent(int value) {
        prefs.edit().putInt(KEY_PULL_PERCENT, value).apply();
    }

    public AutopilotEngine.Config toConfig() {
        AutopilotEngine.Config config = new AutopilotEngine.Config();
        config.aimAssist = aimAssist();
        config.releaseLeadMs = releaseLeadMs();
        config.pullFraction = pullPercent() / 100f;
        return config;
    }
}
