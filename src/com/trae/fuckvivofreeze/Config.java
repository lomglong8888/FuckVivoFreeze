package com.trae.fuckvivofreeze;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 勾选配置的本地存储。
 * 使用 device-protected 存储，保证开机（system_server 起来后、用户解锁前后）都能取到。
 */
final class Config {

    static final String PREFS = "fuckvivofreeze";
    static final String KEY_TARGETS = "targets";
    static final String KEY_CONFIGURED = "configured";
    static final String KEY_LOGS = "logs";
    static final int MAX_LOGS = 100;

    private Config() {
    }

    static final class LogEntry {
        final long time;
        final String msg;

        LogEntry(long time, String msg) {
            this.time = time;
            this.msg = msg;
        }
    }

    static SharedPreferences sp(Context c) {
        return c.createDeviceProtectedStorageContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Set<String> loadTargets(Context c) {
        SharedPreferences p = sp(c);
        if (!p.getBoolean(KEY_CONFIGURED, false)) {
            // 首次使用默认不保护任何应用，由用户在界面上自行勾选
            return new LinkedHashSet<>();
        }
        return new LinkedHashSet<>(p.getStringSet(KEY_TARGETS, Collections.<String>emptySet()));
    }

    static void saveTargets(Context c, Set<String> targets) {
        sp(c).edit()
                .putBoolean(KEY_CONFIGURED, true)
                .putStringSet(KEY_TARGETS, new LinkedHashSet<>(targets))
                .commit();
    }

    /** 按时间顺序返回已保存的日志（最旧在前）。 */
    static List<LogEntry> loadLogs(Context c) {
        List<LogEntry> out = new ArrayList<>();
        String raw = sp(c).getString(KEY_LOGS, null);
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) {
                    out.add(new LogEntry(o.optLong("time"), o.optString("msg")));
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    static synchronized boolean clearLogs(Context c) {
        return sp(c).edit().remove(KEY_LOGS).commit();
    }

    /** 追加一条日志，只保留最近 MAX_LOGS 条。 */
    static synchronized void appendLog(Context c, long time, String msg) {
        if (msg == null || msg.isEmpty()) {
            return;
        }
        List<LogEntry> logs = loadLogs(c);
        logs.add(new LogEntry(time, msg));
        while (logs.size() > MAX_LOGS) {
            logs.remove(0);
        }
        JSONArray arr = new JSONArray();
        try {
            for (LogEntry e : logs) {
                JSONObject o = new JSONObject();
                o.put("time", e.time);
                o.put("msg", e.msg);
                arr.put(o);
            }
        } catch (Throwable ignored) {
        }
        sp(c).edit().putString(KEY_LOGS, arr.toString()).commit();
    }
}
