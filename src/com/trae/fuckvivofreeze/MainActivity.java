package com.trae.fuckvivofreeze;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 应用勾选界面（Material 风格，纯平台控件 + 程序化布局，无第三方依赖）。
 * 勾选结果写入 Config 并通知 ConfigProvider，system_server 侧据此决定是否放行冻结。
 */
public class MainActivity extends Activity {

    private int cPrimary;
    private int cHeader;
    private int cHeaderText;
    private int cHeaderSub;
    private int cBg;
    private int cSurface;
    private int cText;
    private int cSub;
    private int cTrack;
    private int cRipple;
    private int cNavBar;

    private final List<AppEntry> all = new ArrayList<>();
    private final List<AppEntry> shown = new ArrayList<>();
    private final Set<String> selected = new LinkedHashSet<>();

    private AppAdapter adapter;
    private TextView summary;
    private EditText search;
    private LinearLayout headerView;
    private ListView listView;
    private boolean showSystem = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cPrimary = getColor(R.color.primary);
        cHeader = getColor(R.color.header_bg);
        cHeaderText = getColor(R.color.header_text);
        cHeaderSub = getColor(R.color.header_sub);
        cBg = getColor(R.color.bg);
        cSurface = getColor(R.color.surface);
        cText = getColor(R.color.text);
        cSub = getColor(R.color.sub);
        cTrack = getColor(R.color.track);
        cRipple = getColor(R.color.ripple);
        cNavBar = getColor(R.color.navbar);
        getWindow().setStatusBarColor(getColor(R.color.primary_dark));
        getWindow().setNavigationBarColor(cNavBar);
        selected.addAll(Config.loadTargets(this));
        setContentView(buildUi());
        loadApps();
    }

    // ---------------------------------------------------------------- UI

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);

        // 顶部标题栏
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(cHeader);
        header.setPadding(d(20), d(14), d(20), d(14));
        headerView = header;

        TextView title = new TextView(this);
        title.setText("FuckVivoFreeze");
        title.setTextColor(cHeaderText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(Typeface.DEFAULT_BOLD);

        TextView subtitle = new TextView(this);
        subtitle.setText("阻止 vivo 冻结所选应用，切到后台也能继续运行");
        subtitle.setTextColor(cHeaderSub);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setPadding(0, d(4), 0, 0);

        header.addView(title);
        header.addView(subtitle);
        root.addView(header);

        // 搜索框
        LinearLayout searchWrap = new LinearLayout(this);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setColor(cSurface);
        searchBg.setCornerRadius(d(16));
        searchWrap.setBackground(searchBg);
        searchWrap.setElevation(d(2));
        searchWrap.setPadding(d(14), 0, d(14), 0);
        LinearLayout.LayoutParams searchLp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, d(48));
        searchLp.setMargins(d(16), d(14), d(16), d(6));
        searchWrap.setLayoutParams(searchLp);

        search = new EditText(this);
        search.setHint("搜索应用名称或包名");
        search.setHintTextColor(cSub);
        search.setTextColor(cText);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        search.setSingleLine(true);
        search.setBackground(null);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        Drawable searchIcon = getDrawable(android.R.drawable.ic_menu_search).mutate();
        searchIcon.setTint(cSub);
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(searchIcon, null, null, null);
        search.setCompoundDrawablePadding(d(8));
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        searchWrap.addView(search, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        root.addView(searchWrap);

        // 操作行：全选 / 清空 / 统计
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsLp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsLp.setMargins(d(20), 0, d(20), 0);
        actions.setLayoutParams(actionsLp);

        TextView selectAll = textButton("全选当前");
        selectAll.setOnClickListener(v -> {
            for (AppEntry e : shown) {
                selected.add(e.pkg);
            }
            persist();
            applyFilter();
        });

        TextView clear = textButton("清空当前");
        clear.setOnClickListener(v -> {
            for (AppEntry e : shown) {
                selected.remove(e.pkg);
            }
            persist();
            applyFilter();
        });

        summary = new TextView(this);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        summary.setTextColor(cSub);
        summary.setGravity(Gravity.END);
        summary.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        actions.addView(selectAll);
        actions.addView(clear);
        actions.addView(summary);
        root.addView(actions);

        // 显示系统应用
        LinearLayout sysRow = new LinearLayout(this);
        sysRow.setOrientation(LinearLayout.HORIZONTAL);
        sysRow.setGravity(Gravity.CENTER_VERTICAL);
        sysRow.setPadding(d(20), d(6), d(20), d(2));
        TextView sysLabel = new TextView(this);
        sysLabel.setText("显示系统应用");
        sysLabel.setTextColor(cText);
        sysLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sysLabel.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sysSwitch = new Switch(this);
        sysSwitch.setThumbTintList(ColorStateList.valueOf(cPrimary));
        sysSwitch.setTrackTintList(ColorStateList.valueOf(cTrack));
        sysSwitch.setOnCheckedChangeListener((CompoundButton buttonView, boolean isChecked) -> {
            showSystem = isChecked;
            loadApps();
        });
        sysRow.addView(sysLabel);
        sysRow.addView(sysSwitch);
        root.addView(sysRow);

        // 应用列表：外层圆角容器，与上方固定区域形成圆角交界
        FrameLayout listWrap = new FrameLayout(this);
        GradientDrawable wrapBg = new GradientDrawable();
        wrapBg.setColor(cSurface);
        wrapBg.setCornerRadii(new float[]{
                d(24), d(24), d(24), d(24), 0, 0, 0, 0});
        listWrap.setBackground(wrapBg);
        listWrap.setClipToOutline(true);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setBackgroundColor(Color.TRANSPARENT);
        list.setClipToPadding(false);
        list.setPadding(0, d(6), 0, d(10));
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        listView = list;
        listWrap.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        wrapLp.setMargins(d(10), 0, d(10), 0);
        root.addView(listWrap, wrapLp);

        // 沉浸式适配：状态栏让出高度给标题，导航栏让出高度给列表底部
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top;
            int bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars =
                        insets.getInsets(WindowInsets.Type.systemBars());
                top = bars.top;
                bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            headerView.setPadding(d(20), d(14) + top, d(20), d(14));
            listView.setPadding(0, d(6), 0, d(10) + bottom);
            return insets;
        });

        updateSummary();
        return root;
    }

    private TextView textButton(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(cPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(d(2), d(8), d(14), d(8));
        tv.setBackground(ripple(Color.TRANSPARENT, 8));
        return tv;
    }

    private Drawable ripple(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(d(radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(cRipple), g, null);
    }

    /** 列表行：无底色、无边框，仅保留按压反馈 */
    private Drawable rowBackground() {
        return new RippleDrawable(ColorStateList.valueOf(cRipple), null, null);
    }

    private int d(float dp) {
        return Math.round(getResources().getDisplayMetrics().density * dp);
    }

    // ---------------------------------------------------------------- data

    private void loadApps() {
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            List<AppEntry> loaded = new ArrayList<>();
            boolean localShowSystem = showSystem;
            Set<String> localSelected = new LinkedHashSet<>(selected);
            for (ApplicationInfo ai : pm.getInstalledApplications(PackageManager.GET_META_DATA)) {
                if (getPackageName().equals(ai.packageName)) {
                    continue;
                }
                boolean isSystem = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                boolean isSelected = localSelected.contains(ai.packageName);
                boolean launchable = pm.getLaunchIntentForPackage(ai.packageName) != null;
                if (!launchable && !isSelected) {
                    continue;
                }
                if (isSystem && !localShowSystem && !isSelected) {
                    continue;
                }
                AppEntry e = new AppEntry();
                e.pkg = ai.packageName;
                CharSequence label = ai.loadLabel(pm);
                e.label = label == null ? ai.packageName : label.toString();
                e.icon = ai.loadIcon(pm);
                loaded.add(e);
            }
            Collections.sort(loaded, new Comparator<AppEntry>() {
                @Override
                public int compare(AppEntry a, AppEntry b) {
                    return a.label.compareToIgnoreCase(b.label);
                }
            });
            runOnUiThread(() -> {
                all.clear();
                all.addAll(loaded);
                applyFilter();
            });
        }).start();
    }

    private void applyFilter() {
        String q = search == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (AppEntry e : all) {
            if (q.isEmpty()
                    || e.label.toLowerCase(Locale.ROOT).contains(q)
                    || e.pkg.toLowerCase(Locale.ROOT).contains(q)) {
                shown.add(e);
            }
        }
        // 已勾选的应用排在最前，其余按名称排序
        Collections.sort(shown, (a, b) -> {
            boolean sa = selected.contains(a.pkg);
            boolean sb = selected.contains(b.pkg);
            if (sa != sb) {
                return sa ? -1 : 1;
            }
            return a.label.compareToIgnoreCase(b.label);
        });
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        updateSummary();
    }

    private void updateSummary() {
        if (summary != null) {
            summary.setText("已保护 " + selected.size() + " 个应用");
        }
    }

    private void persist() {
        Config.saveTargets(this, selected);
        try {
            getContentResolver().notifyChange(ConfigProvider.URI_TARGETS, null);
        } catch (Throwable ignored) {
        }
    }

    static final class AppEntry {
        String pkg;
        String label;
        Drawable icon;
    }

    private final class AppAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public AppEntry getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder holder;
            if (convertView == null) {
                LinearLayout card = new LinearLayout(MainActivity.this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding(d(22), d(12), d(16), d(12));
                card.setBackground(rowBackground());
                card.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                ImageView icon = new ImageView(MainActivity.this);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                card.addView(icon, new LinearLayout.LayoutParams(d(42), d(42)));

                LinearLayout textCol = new LinearLayout(MainActivity.this);
                textCol.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                colLp.setMargins(d(12), 0, d(8), 0);
                textCol.setLayoutParams(colLp);

                TextView label = new TextView(MainActivity.this);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                label.setTextColor(cText);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);

                TextView pkg = new TextView(MainActivity.this);
                pkg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                pkg.setTextColor(cSub);
                pkg.setSingleLine(true);
                pkg.setEllipsize(TextUtils.TruncateAt.END);
                pkg.setPadding(0, d(2), 0, 0);

                textCol.addView(label);
                textCol.addView(pkg);
                card.addView(textCol);

                Switch sw = new Switch(MainActivity.this);
                sw.setThumbTintList(ColorStateList.valueOf(cPrimary));
                sw.setTrackTintList(ColorStateList.valueOf(cTrack));
                card.addView(sw, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                holder = new ViewHolder();
                holder.icon = icon;
                holder.label = label;
                holder.pkg = pkg;
                holder.switchView = sw;
                card.setTag(holder);
                convertView = card;
            } else {
                holder = (ViewHolder) convertView.getTag();
            }

            final AppEntry e = shown.get(position);
            holder.icon.setImageDrawable(e.icon);
            holder.label.setText(e.label);
            holder.pkg.setText(e.pkg);
            holder.switchView.setOnCheckedChangeListener(null);
            holder.switchView.setChecked(selected.contains(e.pkg));
            holder.switchView.setOnCheckedChangeListener(
                    (CompoundButton buttonView, boolean isChecked) -> {
                        if (isChecked) {
                            selected.add(e.pkg);
                        } else {
                            selected.remove(e.pkg);
                        }
                        persist();
                        updateSummary();
                        listView.post(MainActivity.this::applyFilter);
                    });
            return convertView;
        }
    }

    private static final class ViewHolder {
        ImageView icon;
        TextView label;
        TextView pkg;
        Switch switchView;
    }
}
