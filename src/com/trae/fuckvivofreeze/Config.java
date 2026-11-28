package com.trae.fuckvivofreeze;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 勾选配置的本地存储。
 * 使用 device-protected 存储，保证开机（system_server 起来后、用户解锁前后）都能取到。
 */
final class Config {

    static final String PREFS = "fuckvivofreeze";
    static final String KEY_TARGETS = "targets";
    static final String KEY_CONFIGURED = "configured";

    private Config() {
    }

    private static SharedPreferences sp(Context c) {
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
}
