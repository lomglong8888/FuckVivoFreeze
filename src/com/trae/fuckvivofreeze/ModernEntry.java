package com.trae.fuckvivofreeze;

import android.content.ContentValues;
import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * modern（libxposed API 100+）模块入口，运行在 system_server（scope: system）。
 *
 * vivo fast_freezer 实际链路（来自 vivo-services.jar 反编译）：
 *   FrozenAppRecord$H.handleMessage -> FreezerHandle.freezeProcess(ProcessInfo)
 *   -> FreezerManager.freezeProcess(ProcessInfo) -> Process.setProcessFrozen(pid, uid, true) [native]
 * 另有 FreezeRecord.doFreeze(FreezeRequest, boolean) 这条 Owner 请求路径。
 *
 * 受保护应用列表由 UI（MainActivity）写入，通过 ConfigProvider 暴露；
 * 这里只用后台线程拉取并缓存，绝不在冻结调用链上做 Binder 调用，避免持锁死锁。
 */
public class ModernEntry extends XposedModule {

    private static final String TAG = "FuckVivoFreeze";
    private static final Uri URI_TARGETS =
            Uri.parse("content://com.trae.fuckvivofreeze.config/targets");
    private static final Uri URI_LOGS =
            Uri.parse("content://com.trae.fuckvivofreeze.config/logs");

    /** 启动后 2 分钟内快速轮询（等待解锁 / provider 可用），之后降频 */
    private static final long FAST_POLL_MS = 5000L;
    private static final long SLOW_POLL_MS = 60000L;
    private static final int FAST_POLLS = 24;

    private static final int MAX_PENDING_LOGS = 100;

    private volatile Set<String> targets = Collections.emptySet();
    private volatile Context sysCtx;
    private final ArrayDeque<PendingLog> pendingLogs = new ArrayDeque<>();
    private Handler logHandler;

    @Override
    public void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) {
        ClassLoader cl = param.getClassLoader();
        HandlerThread logThread = new HandlerThread("fvf-log");
        logThread.start();
        logHandler = new Handler(logThread.getLooper());
        moduleLog(Log.INFO, TAG, "system_server starting");
        hookFreezerManager(cl);
        hookFreezeRecord(cl);
        hookProcessSetFrozen(cl);
        startConfigSync();
    }

    // ------------------------------------------------------------ 日志

    private static final class PendingLog {
        final long time = System.currentTimeMillis();
        final String msg;

        PendingLog(String msg) {
            this.msg = msg;
        }
    }

    private void moduleLog(int priority, String tag, String msg) {
        super.log(priority, tag, msg);
        recordLog(msg);
    }

    private void moduleLog(int priority, String tag, String msg, Throwable tr) {
        super.log(priority, tag, msg, tr);
        recordLog(tr == null ? msg : msg + ": " + tr);
    }

    /** 只入队，不在冻结调用链上做 Binder 调用；由 fvf-log 线程写入 App 侧日志存储。 */
    private void recordLog(String msg) {
        if (msg == null || msg.isEmpty()) {
            return;
        }
        synchronized (pendingLogs) {
            while (pendingLogs.size() >= MAX_PENDING_LOGS) {
                pendingLogs.pollFirst();
            }
            pendingLogs.addLast(new PendingLog(msg));
        }
        Handler handler = logHandler;
        if (handler != null) {
            handler.post(this::flushLogs);
        }
    }

    private void flushLogs() {
        Context ctx = sysCtx;
        if (ctx == null) {
            return;
        }
        while (true) {
            PendingLog item;
            synchronized (pendingLogs) {
                item = pendingLogs.pollFirst();
            }
            if (item == null) {
                return;
            }
            try {
                ContentValues cv = new ContentValues();
                cv.put("time", item.time);
                cv.put("msg", item.msg);
                ctx.getContentResolver().insert(URI_LOGS, cv);
            } catch (Throwable t) {
                super.log(Log.WARN, TAG, "write log failed", t);
                synchronized (pendingLogs) {
                    if (pendingLogs.size() < MAX_PENDING_LOGS) {
                        pendingLogs.addFirst(item);
                    }
                }
                if (logHandler != null) {
                    logHandler.postDelayed(this::flushLogs, 30000L);
                }
                return;
            }
        }
    }

    // ------------------------------------------------------------ 配置同步

    private void startConfigSync() {
        HandlerThread thread = new HandlerThread("fvf-config");
        thread.start();
        Handler handler = new Handler(thread.getLooper());
        handler.post(() -> {
            Context ctx = systemContext();
            int guard = 0;
            while (ctx == null && guard++ < 240) {
                try {
                    Thread.sleep(500L);
                } catch (InterruptedException ignored) {
                }
                ctx = systemContext();
            }
            if (ctx == null) {
                moduleLog(Log.WARN, TAG, "system context unavailable, config sync disabled");
                return;
            }
            sysCtx = ctx;
            if (logHandler != null) {
                logHandler.post(this::flushLogs);
            }
            // 刚开机时 ActivityManager / ContentService 尚未就绪，等待配置 Provider 可访问后再注册观察者
            boolean ready = false;
            for (int i = 0; i < 120 && !ready; i++) {
                try (Cursor c = ctx.getContentResolver().query(URI_TARGETS, null, null, null, null)) {
                    ready = c != null;
                } catch (Throwable ignored) {
                }
                if (!ready) {
                    try {
                        Thread.sleep(1000L);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
            if (!ready) {
                moduleLog(Log.WARN, TAG, "config provider not ready, will keep polling");
            }
            try {
                ctx.getContentResolver().registerContentObserver(URI_TARGETS, true,
                        new ContentObserver(handler) {
                            @Override
                            public void onChange(boolean selfChange) {
                                refreshTargets();
                            }
                        });
            } catch (Throwable t) {
                moduleLog(Log.WARN, TAG, "register config observer failed", t);
            }
            int round = 0;
            while (true) {
                refreshTargets();
                long delay = round++ < FAST_POLLS ? FAST_POLL_MS : SLOW_POLL_MS;
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ignored) {
                }
            }
        });
    }

    private void refreshTargets() {
        Context ctx = sysCtx;
        if (ctx == null) {
            return;
        }
        try (Cursor c = ctx.getContentResolver().query(URI_TARGETS, null, null, null, null)) {
            if (c == null) {
                return;
            }
            HashSet<String> set = new HashSet<>();
            while (c.moveToNext()) {
                String pkg = c.getString(0);
                if (pkg != null && !pkg.isEmpty()) {
                    set.add(pkg);
                }
            }
            Set<String> loaded = Collections.unmodifiableSet(set);
            if (!loaded.equals(targets)) {
                targets = loaded;
                moduleLog(Log.INFO, TAG, "targets loaded: " + loaded);
            }
        } catch (Throwable t) {
            moduleLog(Log.WARN, TAG, "load targets failed", t);
        }
    }

    /** system_server 里拿 Context：优先 AppGlobals，其次 ActivityThread.getSystemContext */
    private static Context systemContext() {
        try {
            Class<?> ag = Class.forName("android.app.AppGlobals");
            Object app = ag.getMethod("getInitialApplication").invoke(null);
            if (app instanceof Context) {
                return (Context) app;
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object cur = at.getMethod("currentActivityThread").invoke(null);
            if (cur != null) {
                Object ctx = at.getMethod("getSystemContext").invoke(cur);
                if (ctx instanceof Context) {
                    return (Context) ctx;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // ------------------------------------------------------------ hooks

    /** FreezerManager.freezeProcess(ProcessInfo)：fast_freezer 单进程冻结入口 */
    private void hookFreezerManager(ClassLoader cl) {
        try {
            Class<?> mgr = Class.forName("com.vivo.services.freezer.FreezerManager", false, cl);
            Class<?> pi = Class.forName("com.vivo.services.rms.appmng.ProcessInfo", false, cl);
            Method m = mgr.getDeclaredMethod("freezeProcess", pi);
            m.setAccessible(true);
            hook(m).intercept(chain -> {
                try {
                    String hit = protectedPkgOfInfo(chain.getArg(0));
                    if (hit != null) {
                        moduleLog(Log.INFO, TAG, "skip FreezerManager.freezeProcess for " + hit);
                        return null; // void 方法：直接跳过，不冻结
                    }
                } catch (Throwable t) {
                    moduleLog(Log.ERROR, TAG, "check ProcessInfo failed", t);
                }
                return chain.proceed();
            });
            moduleLog(Log.INFO, TAG, "hooked FreezerManager.freezeProcess");
        } catch (Throwable t) {
            moduleLog(Log.ERROR, TAG, "hook FreezerManager.freezeProcess failed", t);
        }
    }

    /** FreezeRecord.doFreeze(FreezeRequest, boolean)：record 级冻结入口（兜底） */
    private void hookFreezeRecord(ClassLoader cl) {
        try {
            Class<?> rec = Class.forName("com.vivo.services.freezer.FreezeRecord", false, cl);
            Class<?> req = Class.forName("com.vivo.services.freezer.FreezeRequest", false, cl);
            Method m = rec.getDeclaredMethod("doFreeze", req, boolean.class);
            m.setAccessible(true);
            hook(m).intercept(chain -> {
                try {
                    String pkg = basePkg(readStringField(chain.getThisObject(), "pkgName"));
                    if (pkg != null && targets.contains(pkg)) {
                        moduleLog(Log.INFO, TAG, "skip FreezeRecord.doFreeze for " + pkg);
                        return Boolean.FALSE;
                    }
                } catch (Throwable t) {
                    moduleLog(Log.ERROR, TAG, "check FreezeRecord failed", t);
                }
                return chain.proceed();
            });
            moduleLog(Log.INFO, TAG, "hooked FreezeRecord.doFreeze");
        } catch (Throwable t) {
            moduleLog(Log.ERROR, TAG, "hook FreezeRecord.doFreeze failed", t);
        }
    }

    /** 最底层兜底：拦截 android.os.Process.setProcessFrozen(pid, uid, frozen) */
    private void hookProcessSetFrozen(ClassLoader cl) {
        try {
            Class<?> process = Class.forName("android.os.Process", false, cl);
            int count = 0;
            for (Method m : process.getDeclaredMethods()) {
                if (!"setProcessFrozen".equals(m.getName())) {
                    continue;
                }
                try {
                    m.setAccessible(true);
                    hook(m).intercept(chain -> {
                        try {
                            boolean frozen = false;
                            int pid = -1;
                            for (Object a : chain.getArgs()) {
                                if (a instanceof Boolean) {
                                    frozen = (Boolean) a;
                                } else if (a instanceof Integer && pid < 0) {
                                    pid = (Integer) a;
                                }
                            }
                            if (frozen && pid > 0) {
                                String pkg = basePkg(readCmdline(pid));
                                if (pkg != null && targets.contains(pkg)) {
                                    moduleLog(Log.INFO, TAG,
                                            "skip Process.setProcessFrozen, pid=" + pid + " pkg=" + pkg);
                                    Class<?> rt = ((Method) chain.getExecutable()).getReturnType();
                                    return rt == boolean.class ? Boolean.TRUE : null;
                                }
                            }
                        } catch (Throwable t) {
                            moduleLog(Log.ERROR, TAG, "check setProcessFrozen args failed", t);
                        }
                        return chain.proceed();
                    });
                    count++;
                } catch (Throwable t) {
                    moduleLog(Log.WARN, TAG, "hook setProcessFrozen overload failed: " + m, t);
                }
            }
            moduleLog(Log.INFO, TAG, "Process.setProcessFrozen hooks installed: " + count);
        } catch (Throwable t) {
            moduleLog(Log.ERROR, TAG, "hook Process.setProcessFrozen failed", t);
        }
    }

    /** 从 ProcessInfo 判断是否命中受保护应用，命中则返回包名 */
    private String protectedPkgOfInfo(Object info) {
        if (info == null) {
            return null;
        }
        String pkg = basePkg(readStringField(info, "mPkgName"));
        if (pkg != null && targets.contains(pkg)) {
            return pkg;
        }
        String proc = basePkg(readStringField(info, "mProcName"));
        if (proc != null && targets.contains(proc)) {
            return proc;
        }
        Integer pid = readIntField(info, "mPid");
        if (pid != null && pid > 0) {
            String fromCmd = basePkg(readCmdline(pid));
            if (fromCmd != null && targets.contains(fromCmd)) {
                return fromCmd;
            }
        }
        return null;
    }

    /** "com.foo:remote" -> "com.foo" */
    private static String basePkg(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        int idx = name.indexOf(':');
        return idx > 0 ? name.substring(0, idx) : name;
    }

    private static String readStringField(Object obj, String name) {
        try {
            Field f = obj.getClass().getField(name);
            Object v = f.get(obj);
            return v instanceof String ? (String) v : null;
        } catch (Throwable ignore) {
            return null;
        }
    }

    private static Integer readIntField(Object obj, String name) {
        try {
            Field f = obj.getClass().getField(name);
            Object v = f.get(obj);
            return v instanceof Integer ? (Integer) v : null;
        } catch (Throwable ignore) {
            return null;
        }
    }

    private static String readCmdline(int pid) {
        try (FileInputStream in = new FileInputStream("/proc/" + pid + "/cmdline")) {
            byte[] buf = new byte[256];
            int n = in.read(buf);
            if (n <= 0) {
                return null;
            }
            int end = 0;
            while (end < n && buf[end] != 0) {
                end++;
            }
            return new String(buf, 0, end, "UTF-8");
        } catch (Throwable t) {
            return null;
        }
    }
}
