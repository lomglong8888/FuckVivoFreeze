package com.trae.fuckvivofreeze;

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
        final String timestamp;
        final String message;

        Line(String timestamp, String message) {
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
    private TextView empty;
    private EditText filter;
    private ListView list;
    private ImageView copy, share, clear;
    private final SharedPreferences.OnSharedPreferenceChangeListener changes = (prefs, key) -> {
        if (Config.KEY_LOGS.equals(key)) refresh();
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
                applyFilter(true);
            }
        });
        EdgeToEdge.apply(getWindow(), root, list, empty);
        setContentView(root);
    }

    @Override protected void onStart() {
        super.onStart();
        Config.sp(this).registerOnSharedPreferenceChangeListener(changes);
        refresh();
    }

    @Override protected void onStop() {
        Config.sp(this).unregisterOnSharedPreferenceChangeListener(changes);
        super.onStop();
    }

    private void refresh() {
        List<Config.LogEntry> logs = Config.loadLogs(this);
        SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT);
        all.clear();
        for (int i = logs.size() - 1; i >= 0; i--) {
            Config.LogEntry entry = logs.get(i);
            all.add(new Line(format.format(new Date(entry.time)), entry.msg));
        }
        applyFilter(false);
    }

    private void applyFilter(boolean queryChanged) {
        int first = list.getFirstVisiblePosition();
        Line anchor = first > 0 && first < lines.size() ? lines.get(first) : null;
        int offset = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop() - list.getPaddingTop();
        String query = filter.getText().toString().trim().toLowerCase(Locale.ROOT);
        lines.clear();
        for (Line line : all) {
            if (query.isEmpty() || line.toString().toLowerCase(Locale.ROOT).contains(query)) {
                lines.add(line);
            }
        }
        rows.notifyDataSetChanged();
        if (queryChanged) {
            list.setSelection(0);
        } else if (anchor != null) {
            int index = first;
            while (index < lines.size() && !lines.get(index).toString().equals(anchor.toString())) index++;
            if (index < lines.size() && index != first) list.setSelectionFromTop(index, offset);
        }
        empty.setText(all.isEmpty() ? "暂无运行日志" : "没有匹配的日志");
        setAvailable(copy, !lines.isEmpty());
        setAvailable(share, !lines.isEmpty());
        setAvailable(clear, !all.isEmpty());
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
