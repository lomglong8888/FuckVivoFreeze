package com.trae.fuckvivofreeze;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * 只读配置提供者：把「受保护应用列表」暴露给 system_server 侧的模块代码。
 *
 * 单列 pkg，每行一个包名。system_server 以 uid 1000 访问导出的 provider 是允许的；
 * 模块侧只在后台线程查询并缓存，绝不会在冻结调用链上做 Binder 调用（避免持锁死锁）。
 */
public class ConfigProvider extends ContentProvider {

    public static final String AUTHORITY = "com.trae.fuckvivofreeze.config";
    public static final Uri URI_TARGETS = Uri.parse("content://" + AUTHORITY + "/targets");

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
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
