package com.trae.fuckvivofreeze;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.ImageView;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class LogActivity extends Activity {
    private static final class Line {
        final long time;
        final String timestamp;
        final String message;

        Line(long time, String timestamp, String message) {
            this.time = time;
            this.timestamp = timestamp;
            this.message = message;
        }

        @Override public String toString() {
            return timestamp + "  " + message;
        }
    }

    private final List<Line> lines = new ArrayList<>();
    private final Rows rows = new Rows();
    private final List<Line> all = new ArrayList<>();
    private final PathInterpolator ease = new PathInterpolator(.2f, 0f, 0f, 1f);
    private int pendingInserts;
    private final ViewTreeObserver.OnPreDrawListener enterCards = this::animateInserts;
    private TextView empty;
    private EditText filter;
    private ListView list;
    private ImageView copy, share, clear;
    private final SharedPreferences.OnSharedPreferenceChangeListener changes = (prefs, key) -> {
        if (Config.KEY_LOGS.equals(key)) refresh(true);
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = column();
        root.setBackgroundColor(getColor(R.color.surface));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(dp(4), dp(4), dp(12), dp(12));
        root.addView(bar, -1, -2);
        HeaderViews header = new HeaderViews(this);
        ImageButton back = new ImageButton(this);
        android.util.TypedValue ripple = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        back.setBackgroundResource(ripple.resourceId);
        back.setImageResource(R.drawable.ic_back);
        back.setContentDescription("返回");
        back.setOnClickListener(v -> finish());
        bar.addView(back, dp(48), dp(48));
        bar.addView(header.title("运行日志"), new LinearLayout.LayoutParams(0, -2, 1));
        copy = header.tonalButton(R.drawable.ic_copy, "复制当前日志");
        share = header.tonalButton(R.drawable.ic_share, "分享当前日志");
        clear = header.tonalButton(R.drawable.ic_delete, "清除全部日志");
        copy.setOnClickListener(v -> copy(visibleText()));
        share.setOnClickListener(v -> shareLogs());
        clear.setOnClickListener(v -> confirmClear());
        for (ImageView button : new ImageView[]{copy, share, clear}) {
            button.setTooltipText(button.getContentDescription());
            bar.addView(button, dp(48), dp(48));
        }

        filter = header.search("过滤日志…");
        filter.setId(android.R.id.input);
        LinearLayout.LayoutParams field = new LinearLayout.LayoutParams(-1, -2);
        // 与主页一致，圆角区域覆盖列表，避免滚动时两端露出水平切口。
        int overlap = dp(HeaderViews.SEARCH_RADIUS_DP);
        filter.setOutlineProvider(null);
        filter.setTranslationZ(dp(1));
        field.setMargins(dp(16), 0, dp(16), -overlap);
        root.addView(filter, field);
        empty = label("暂无运行日志", 16, R.color.on_surface_variant);
        empty.setGravity(Gravity.CENTER);
        root.addView(empty, -1, -1);
        list = (ListView) getLayoutInflater().inflate(R.layout.card_list, root, false);
        list.setId(android.R.id.list);
        list.setPadding(dp(16), overlap + dp(12), dp(16), dp(16));
        list.setDivider(null);
        list.setDividerHeight(dp(8));
        list.setEmptyView(empty);
        list.setAdapter(rows);
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            copy(lines.get(position).toString());
            return true;
        });
        root.addView(list, -1, -1);
        filter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                applyFilter(true, 0);
            }
        });
        EdgeToEdge.apply(getWindow(), root, list, empty);
        setContentView(root);
    }

    @Override protected void onStart() {
        super.onStart();
        Config.sp(this).registerOnSharedPreferenceChangeListener(changes);
        refresh(false);
    }

    @Override protected void onStop() {
        Config.sp(this).unregisterOnSharedPreferenceChangeListener(changes);
        cancelPendingInserts();
        super.onStop();
    }

    // 日志按时间顺序追加，达到上限后从最旧端裁剪。复用重叠部分以保留列表锚点。
    private int countNewLogs(List<Config.LogEntry> logs) {
        outer: for (int added = Math.max(0, logs.size() - all.size()); added < logs.size(); added++) {
            for (int i = 0; i < logs.size() - added; i++) {
                Config.LogEntry entry = logs.get(logs.size() - 1 - added - i);
                Line old = all.get(i);
                if (old.time != entry.time || !old.message.equals(entry.msg)) continue outer;
            }
            return added;
        }
        return logs.size();
    }

    private void refresh(boolean live) {
        List<Config.LogEntry> logs = Config.loadLogs(this);
        int added = countNewLogs(logs);
        all.subList(logs.size() - added, all.size()).clear();
        SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT);
        for (int i = logs.size() - added; i < logs.size(); i++) {
            Config.LogEntry entry = logs.get(i);
            all.add(0, new Line(entry.time, format.format(new Date(entry.time)), entry.msg));
        }
        applyFilter(false, live ? added : 0);
    }

    private void applyFilter(boolean queryChanged, int added) {
        int first = list.getFirstVisiblePosition();
        int offset = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop() - list.getPaddingTop();
        boolean atTop = first == 0 && offset >= 0;
        Line anchor = !atTop && first >= 0 && first < lines.size() ? lines.get(first) : null;
        String query = filter.getText().toString().trim().toLowerCase(Locale.ROOT);
        int inserted = 0;
        lines.clear();
        for (int i = 0; i < all.size(); i++) {
            Line line = all.get(i);
            if (query.isEmpty() || line.toString().toLowerCase(Locale.ROOT).contains(query)) {
                if (i < added) inserted++;
                lines.add(line);
            }
        }
        if (queryChanged || lines.isEmpty() || !atTop) {
            cancelPendingInserts();
        } else if (inserted > 0 && ValueAnimator.areAnimatorsEnabled()) {
            // 同一帧内可能收到多次通知，等列表布局完成后只处理可见卡片。
            if (pendingInserts == 0) list.getViewTreeObserver().addOnPreDrawListener(enterCards);
            pendingInserts += inserted;
        }
        rows.notifyDataSetChanged();
        if (queryChanged) {
            list.setSelection(0);
        } else if (anchor != null) {
            int index = lines.indexOf(anchor);
            if (index >= 0 && index != first) list.setSelectionFromTop(index, offset);
        }
        empty.setText(all.isEmpty() ? "暂无运行日志" : "没有匹配的日志");
        setAvailable(copy, !lines.isEmpty());
        setAvailable(share, !lines.isEmpty());
        setAvailable(clear, !all.isEmpty());
    }

    private void cancelPendingInserts() {
        if (pendingInserts == 0) return;
        list.getViewTreeObserver().removeOnPreDrawListener(enterCards);
        pendingInserts = 0;
    }

    private boolean animateInserts() {
        int count = Math.min(pendingInserts, list.getChildCount());
        cancelPendingInserts();
        if (count == 0 || list.getFirstVisiblePosition() != 0) return true;
        int shift = list.getChildAt(count - 1).getBottom() + list.getDividerHeight()
                - list.getChildAt(0).getTop();
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (i < count) {
                row.setAlpha(0f);
                row.setScaleX(.97f);
                row.setScaleY(.97f);
                row.setTranslationY(-dp(8));
                row.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0)
                        .setStartDelay(Math.min(i, 3) * 24L).setDuration(250).setInterpolator(ease).start();
            } else {
                row.setTranslationY(-shift);
                row.animate().translationY(0).setStartDelay(0).setDuration(250).setInterpolator(ease).start();
            }
        }
        return true;
    }

    private void setAvailable(View button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.38f);
    }

    private String visibleText() {
        return android.text.TextUtils.join("\n", lines);
    }

    private void copy(String text) {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("运行日志", text));
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, "日志已复制", Toast.LENGTH_SHORT).show();
    }

    private void shareLogs() {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, visibleText());
        try {
            startActivity(Intent.createChooser(send, "分享运行日志"));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "没有可用的分享应用", Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("清除全部日志？")
                .setMessage("包括被过滤的日志，清除后无法恢复。受保护应用列表将保留。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清除", (dialog, which) -> new Thread(() -> {
                    boolean ok = Config.clearLogs(getApplicationContext());
                    runOnUiThread(() -> Toast.makeText(getApplicationContext(),
                            ok ? "日志已清除" : "清除未能保存", Toast.LENGTH_SHORT).show());
                }, "clear-logs").start())
                .show();
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return lines.size(); }
        @Override public Line getItem(int position) { return lines.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout row = (LinearLayout) recycled;
            if (row == null) {
                row = column();
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(getColor(R.color.surface_container_high));
                bg.setCornerRadius(dp(16));
                row.setBackground(bg);
                row.setPadding(dp(16), dp(12), dp(16), dp(12));
                TextView time = label("", 12, R.color.primary);
                time.setTypeface(Typeface.MONOSPACE);
                time.setPadding(0, 0, 0, dp(4));
                row.addView(time);
                row.addView(label("", 15, R.color.on_surface));
            }
            if (recycled != null) {
                row.animate().cancel();
                row.setAlpha(1f);
                row.setScaleX(1f);
                row.setScaleY(1f);
                row.setTranslationY(0);
            }
            Line line = getItem(position);
            ((TextView) row.getChildAt(0)).setText(line.timestamp);
            ((TextView) row.getChildAt(1)).setText(line.message);
            return row;
        }
    }

    private TextView label(String text, int size, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(getColor(color));
        return view;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
