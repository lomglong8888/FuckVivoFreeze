package com.trae.fuckvivofreeze;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * 配置/日志提供者：把「受保护应用列表」暴露给 system_server 侧的模块代码，
 * 同时接收模块写入的运行日志。
 *
 * /targets 返回 pkg 列；/logs 返回 time、msg 列并支持 insert。
 * 模块侧只在后台线程访问 provider，绝不会在冻结调用链上做 Binder 调用（避免持锁死锁）。
 */
public class ConfigProvider extends ContentProvider {

    public static final String AUTHORITY = "com.trae.fuckvivofreeze.config";
    public static final Uri URI_TARGETS = Uri.parse("content://" + AUTHORITY + "/targets");
    public static final Uri URI_LOGS = Uri.parse("content://" + AUTHORITY + "/logs");

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        if ("logs".equals(uri.getLastPathSegment())) {
            MatrixCursor cursor = new MatrixCursor(new String[]{"time", "msg"});
            if (getContext() == null) {
                return cursor;
            }
            for (Config.LogEntry e : Config.loadLogs(getContext())) {
                cursor.addRow(new Object[]{e.time, e.msg});
            }
            return cursor;
        }
        MatrixCursor cursor = new MatrixCursor(new String[]{"pkg"});
        if (getContext() == null) {
            return cursor;
        }
        for (String pkg : Config.loadTargets(getContext())) {
            cursor.addRow(new Object[]{pkg});
        }
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        if ("logs".equals(uri.getLastPathSegment()) && getContext() != null && values != null) {
            String msg = values.getAsString("msg");
            Long time = values.getAsLong("time");
            Config.appendLog(getContext(),
                    time == null ? System.currentTimeMillis() : time, msg);
            return uri;
        }
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
