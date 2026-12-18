package com.trae.fuckvivofreeze;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.BitmapShader;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import java.util.HashMap;
import java.util.Map;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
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
import android.view.Window;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 应用勾选界面（Material Design 3）。
 * 纯平台控件 + 程序化布局，无第三方依赖。
 * 勾选结果写入 Config 并通知 ConfigProvider，system_server 侧据此决定是否放行冻结。
 */
public class MainActivity extends Activity {

    // MD3 color roles
    private int cPrimary;
    private int cOnPrimary;
    private int cSurface;
    private int cSurfaceContainerLow;
    private int cSurfaceContainer;
    private int cSurfaceContainerHigh;
    private int cSurfaceContainerHighest;
    private int cOnSurface;
    private int cOnSurfaceVariant;
    private int cOutline;
    private int cOutlineVariant;

    private final List<AppEntry> all = new ArrayList<>();
    private final List<AppEntry> shown = new ArrayList<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private int loadRequest;
    private boolean scrolling;
    private final List<View> refreshOverlays = new ArrayList<>();

    private AppAdapter adapter;
    private EditText search;
    private LinearLayout topBar;
    private TextView emptyView;
    private ListView listView;
    private View loadingView;
    private View rootView;
    private boolean loading = false;
    private boolean showSystem = false;
    private boolean refreshAnimating = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cPrimary = getColor(R.color.primary);
        cOnPrimary = getColor(R.color.on_primary);
        cSurface = getColor(R.color.surface);
        cSurfaceContainerLow = getColor(R.color.surface_container_low);
        cSurfaceContainer = getColor(R.color.surface_container);
        cSurfaceContainerHigh = getColor(R.color.surface_container_high);
        cSurfaceContainerHighest = getColor(R.color.surface_container_highest);
        cOnSurface = getColor(R.color.on_surface);
        cOnSurfaceVariant = getColor(R.color.on_surface_variant);
        cOutline = getColor(R.color.outline);
        cOutlineVariant = getColor(R.color.outline_variant);
        selected.addAll(Config.loadTargets(this));
        setupEdgeToEdge();
        setContentView(buildUi());
        loadApps();
    }

    /**
     * 横竖屏统一的 edge-to-edge：窗口延伸到系统栏下方，
     * 系统栏与刘海区域只显示根布局背景色，不承载任何内容。
     */
    private void setupEdgeToEdge() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        } else {
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        // 系统栏透明，露出根布局的 surface 背景
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
    }

    // ---------------------------------------------------------------- UI

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // 旋转后系统栏、挖孔位置变化，重新请求 insets 刷新边距
        if (rootView != null) {
            rootView.requestApplyInsets();
        }
    }

    private GradientDrawable cardBackground() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cSurfaceContainerHigh);
        bg.setCornerRadius(dp(16));
        return bg;
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cSurface);
        rootView = root;

        // ---- 顶栏：大标题 + 图标按钮（风格参考截图） ----
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPaddingRelative(d(20), d(8), d(12), d(8));

        TextView title = new TextView(this);
        title.setText("防冻器");
        int titleColor = getColor(R.color.header_text);
        title.setTextColor(titleColor);
        title.setAccessibilityHeading(true);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setIncludeFontPadding(false);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, 900, false));
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(title);

        ImageView logButton = iconButton(R.drawable.ic_log, "查看日志", false);
        logButton.setOnClickListener(v -> showLogs());
        topBar.addView(logButton, iconLp());

        ImageView sysToggle = iconButton(R.drawable.ic_android, "显示系统应用", false);
        sysToggle.setSelected(showSystem);
        sysToggle.setOnClickListener(v -> {
            showSystem = !showSystem;
            v.setSelected(showSystem);
            loadApps();
        });
        topBar.addView(sysToggle, iconLp());

        // 刷新：点击转一圈回原位，动画期间重复点击不叠加
        ImageView refresh = iconButton(R.drawable.ic_refresh, "刷新应用列表", true);
        refresh.setOnClickListener(v -> {
            if (refreshAnimating) {
                return;
            }
            refreshAnimating = true;
            refresh.animate().rotation(360).setDuration(600)
                    .withEndAction(() -> {
                        refresh.setRotation(0);
                        refreshAnimating = false;
                    })
                    .start();
            // 静默刷新：只对列表变化做过渡
            loadApps(false);
        });
        topBar.addView(refresh, iconLp());
        root.addView(topBar);

        // 搜索卡片独立于 ListView，固定在标题下方。
        search = new EditText(this);
        search.setHint("搜索应用…");
        int searchContent = getColor(R.color.search_content);
        search.setTypeface(Typeface.create(Typeface.DEFAULT, 400, false));
        search.setHintTextColor(getColor(R.color.search_hint));
        search.setTextColor(searchContent);
        search.setHighlightColor((searchContent & 0x00FFFFFF) | 0x33000000);
        Drawable cursor = search.getTextCursorDrawable();
        if (cursor != null) {
            cursor = cursor.mutate();
            cursor.setTint(searchContent);
            search.setTextCursorDrawable(cursor);
        }
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        search.setSingleLine(true);
        GradientDrawable searchBg = cardBackground();
        searchBg.setColor(getColor(R.color.search_background));
        search.setBackground(searchBg);
        search.setMinimumHeight(d(64));
        search.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        search.setPaddingRelative(d(12), d(8), d(16), d(8));
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        Drawable searchIcon = getDrawable(R.drawable.ic_search).mutate();
        searchIcon.setTint(cOnSurfaceVariant);
        searchIcon.setBounds(0, 0, d(24), d(24));
        search.setCompoundDrawablesRelative(searchIcon, null, null, null);
        search.setCompoundDrawablePadding(d(12));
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
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int cardGap = d(12);
        // 列表延伸到搜索框圆角下。首行的额外间距随列表滚走。
        int overlap = d(16);
        int listTop = overlap + cardGap;
        search.setOutlineProvider(null);
        search.setTranslationZ(dp(1));
        searchLp.setMargins(d(16), d(4), d(16), -overlap);
        root.addView(search, searchLp);

        // ---- 应用列表：每行独立圆角卡片（surface-container-high） ----
        FrameLayout listWrap = new FrameLayout(this);
        listWrap.setBackgroundColor(cSurface);

        ListView list = new ListView(this);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(cardGap);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setBackgroundColor(Color.TRANSPARENT);
        list.setClipToPadding(false);
        list.setPadding(d(16), listTop, d(16), d(16));
        list.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        list.setVerticalScrollBarEnabled(false);
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        listView = list;
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int state) {
                scrolling = state != SCROLL_STATE_IDLE;
                if (scrolling) clearRefreshOverlays();
            }

            @Override public void onScroll(AbsListView view, int first, int count, int total) {}
        });
        listWrap.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyView = new TextView(this);
        emptyView.setText("没有匹配的应用");
        emptyView.setTextColor(cOnSurfaceVariant);
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setVisibility(View.GONE);
        listWrap.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 载入动画：覆盖在列表上方，加载完成后淡出
        loadingView = buildLoadingView();
        listWrap.addView(loadingView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(listWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // edge-to-edge 适配：横竖屏都处理状态栏、导航栏、刘海/挖孔与输入法
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top;
            int bottom;
            int left;
            int right;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars()
                                | WindowInsets.Type.displayCutout()
                                | WindowInsets.Type.ime());
                top = bars.top;
                bottom = bars.bottom;
                left = bars.left;
                right = bars.right;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
            }
            // 横屏时挖孔在左右两侧，用根布局 padding 让标题、搜索框、列表一起避开
            root.setPadding(left, 0, right, 0);
            // 状态栏区域只保留背景色，标题下移，不出现任何内容
            topBar.setPaddingRelative(d(20), d(8) + top, d(12), d(8));
            listView.setPadding(d(16), listTop, d(16), d(16) + bottom);
            return insets;
        });

        return root;
    }

    /** 载入态：圆形进度 + 提示文字，铺满列表区域 */
    private View buildLoadingView() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(cSurface);

        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        bar.setIndeterminateTintList(ColorStateList.valueOf(cPrimary));
        box.addView(bar, new LinearLayout.LayoutParams(d(36), d(36)));

        TextView tip = new TextView(this);
        tip.setText("正在加载应用…");
        tip.setTextColor(cOnSurfaceVariant);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.topMargin = d(12);
        tip.setLayoutParams(tipLp);
        box.addView(tip);

        box.setVisibility(View.GONE);
        return box;
    }

    private final Runnable showLoadingNow = () -> {
        if (!loading || loadingView == null) {
            return;
        }
        loadingView.animate().cancel();
        loadingView.setAlpha(0f);
        loadingView.setVisibility(View.VISIBLE);
        loadingView.animate().alpha(1f).setDuration(160).start();
    };

    private void showLoading() {
        loading = true;
        if (loadingView == null) {
            return;
        }
        loadingView.removeCallbacks(showLoadingNow);
        // 加载很快时不闪一下，稍作延迟再显示
        loadingView.postDelayed(showLoadingNow, 150);
    }

    private void hideLoading() {
        loading = false;
        if (loadingView == null) {
            return;
        }
        loadingView.removeCallbacks(showLoadingNow);
        loadingView.animate().cancel();
        if (loadingView.getVisibility() != View.VISIBLE) {
            return;
        }
        loadingView.animate().alpha(0f).setDuration(160)
                .withEndAction(() -> loadingView.setVisibility(View.GONE))
                .start();
    }

    /** 48dp 触控区内绘制 40dp 圆钮。刷新常亮，系统应用按钮随筛选状态变色。 */
    private ImageView iconButton(int resId, String description, boolean filled) {
        ImageView button = new ImageView(this);
        button.setContentDescription(description);
        button.setImageResource(resId);
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int[][] states = {
                {android.R.attr.state_pressed},
                {android.R.attr.state_selected},
                {}
        };
        int active = getColor(R.color.toggle_active);
        int onActive = getColor(R.color.on_toggle_active);
        button.setImageTintList(new ColorStateList(states,
                new int[]{onActive, onActive, filled ? onActive : cOnSurfaceVariant}));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(new ColorStateList(states,
                new int[]{active, active, filled ? active : cSurfaceContainerHighest}));
        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(0x24FFFFFF), circle, null);
        button.setBackground(new InsetDrawable(ripple, d(4)));
        button.setPadding(d(14), d(14), d(14), d(14));
        return button;
    }

    private LinearLayout.LayoutParams iconLp() {
        return new LinearLayout.LayoutParams(d(48), d(48));
    }

    /** 展示最近保存的日志，最新的在最上方。 */
    private void showLogs() {
        List<Config.LogEntry> logs = Config.loadLogs(this);
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault());
        for (int i = logs.size() - 1; i >= 0; i--) {
            Config.LogEntry e = logs.get(i);
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(fmt.format(new Date(e.time))).append(' ').append(e.msg);
        }
        if (sb.length() == 0) {
            sb.append("暂无日志");
        }
        new AlertDialog.Builder(this)
                .setTitle("日志")
                .setMessage(sb.toString())
                .setPositiveButton("关闭", null)
                .show();
    }

    /** 按比例把 overlay 混入 color */
    private static int blend(int color, int overlay, float ratio) {
        float inv = 1f - ratio;
        return Color.argb(
                Color.alpha(color),
                Math.round(Color.red(color) * inv + Color.red(overlay) * ratio),
                Math.round(Color.green(color) * inv + Color.green(overlay) * ratio),
                Math.round(Color.blue(color) * inv + Color.blue(overlay) * ratio));
    }

    private int d(float dp) {
        return Math.round(getResources().getDisplayMetrics().density * dp);
    }

    private float dp(float v) {
        return getResources().getDisplayMetrics().density * v;
    }

    // ---------------------------------------------------------------- data

    private void loadApps() {
        loadApps(true);
    }

    // 刷新期间继续显示原列表，只应用最近一次请求的结果。
    private void loadApps(boolean withOverlay) {
        int request = ++loadRequest;
        if (withOverlay) showLoading();
        boolean localShowSystem = showSystem;
        Set<String> localSelected = new LinkedHashSet<>(selected);
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            List<AppEntry> loaded = new ArrayList<>();
            for (ApplicationInfo ai : pm.getInstalledApplications(PackageManager.GET_META_DATA)) {
                if (getPackageName().equals(ai.packageName)) {
                    continue;
                }
                boolean isSystem = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                boolean isSelected = localSelected.contains(ai.packageName);
                // 关闭「显示系统应用」时只列用户应用；开启后列出全部（含无启动图标的系统服务）
                if (isSystem && !localShowSystem && !isSelected) {
                    continue;
                }
                AppEntry e = new AppEntry();
                e.pkg = ai.packageName;
                CharSequence label = ai.loadLabel(pm);
                e.label = label == null ? ai.packageName : label.toString();
                e.icon = ai.loadIcon(pm);
                if (!(e.icon instanceof AdaptiveIconDrawable)) {
                    e.icon = normalizeLegacyIcon(e.icon);
                }
                loaded.add(e);
            }
            Collections.sort(loaded, (a, b) -> a.label.compareToIgnoreCase(b.label));
            runOnUiThread(() -> {
                if (request != loadRequest || isFinishing() || isDestroyed()) return;
                boolean refresh = !withOverlay && !loading;
                hideLoading();
                if (refresh) {
                    Set<String> packages = new LinkedHashSet<>();
                    for (AppEntry e : all) packages.add(e.pkg);
                    for (AppEntry e : loaded) packages.remove(e.pkg);
                    if (packages.isEmpty() && all.size() == loaded.size()) return;
                }
                all.clear();
                all.addAll(loaded);
                if (refresh && !scrolling && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                    animateRefresh();
                } else {
                    applyFilter();
                }
            });
        }).start();
    }

    private final List<String> recentChecks = new ArrayList<>();
    private final PathInterpolator ease = new PathInterpolator(.2f, 0f, 0f, 1f);
    private int revision;

    private final PathInterpolator shiftEase = new PathInterpolator(.4f, 0f, .2f, 1f);

    private static Map<String, Integer> positions(List<AppEntry> entries) {
        Map<String, Integer> result = new HashMap<>();
        for (int i = 0; i < entries.size(); i++) result.put(entries.get(i).pkg, i);
        return result;
    }

    // 旧行还在屏幕上时记录位置。数据立即更新，下一次绘制前再把保留行放回原位。
    private void animateRefresh() {
        Map<String, Integer> before = positions(shown);
        int first = listView.getFirstVisiblePosition();
        int count = listView.getChildCount();
        View top = listView.getChildAt(0);
        int oldTop = top == null ? listView.getPaddingTop() : top.getTop();
        int stride = top == null ? 0 : top.getHeight() + listView.getDividerHeight();
        String anchor = top == null ? null : ((ViewHolder) top.getTag()).key;
        applyFilter();
        Map<String, Integer> after = positions(shown);
        if (before.equals(after)) return;

        // 屏幕上方增删应用时，保持当前首行及其可见偏移。
        int start = first;
        if (first > 0 && after.containsKey(anchor)) {
            start = after.get(anchor);
            listView.setSelectionFromTop(start, oldTop - listView.getPaddingTop());
        }
        Map<String, Float> oldY = new HashMap<>();
        for (int i = 0; i < count; i++) {
            View row = listView.getChildAt(i);
            String key = ((ViewHolder) row.getTag()).key;
            oldY.put(key, row.getY());
            Integer index = after.get(key);
            if (index == null) {
                animateExit(row, 0, true);
            } else if (index >= start + count || index < start) {
                // 被挤出屏幕的旧行也跟着其余卡片平移，避免在边缘突然消失。
                animateExit(row, (index - start - i) * stride, false);
            }
        }

        int current = revision;
        listView.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                listView.getViewTreeObserver().removeOnPreDrawListener(this);
                if (current != revision || scrolling) return true;
                int inserted = 0;
                for (int i = 0; i < listView.getChildCount(); i++) {
                    View row = listView.getChildAt(i);
                    String key = ((ViewHolder) row.getTag()).key;
                    Integer index = before.get(key);
                    if (index == null) {
                        row.setAlpha(0f);
                        row.setScaleX(.97f);
                        row.setScaleY(.97f);
                        row.setTranslationY(dp(8));
                        long delay = (count == 0 ? 0 : 155) + Math.min(inserted++, 3) * 24L;
                        row.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0)
                                .setStartDelay(delay).setDuration(250).setInterpolator(ease).start();
                    } else {
                        float from = oldY.getOrDefault(key, (float) (oldTop + (index - first) * stride));
                        float delta = from - row.getTop();
                        if (Math.abs(delta) < 1) continue;
                        row.setTranslationY(delta);
                        row.animate().translationY(0).setDuration(360).setInterpolator(shiftEase).start();
                    }
                }
                return true;
            }
        });
    }

    // 只为即将被回收的可见卡片保留快照，避免延迟提交整份数据。
    private void animateExit(View row, float delta, boolean removed) {
        if (row.getWidth() <= 0 || row.getHeight() <= 0) return;
        Bitmap image = Bitmap.createBitmap(row.getWidth(), row.getHeight(), Bitmap.Config.ARGB_8888);
        row.draw(new Canvas(image));
        ImageView ghost = new ImageView(this);
        ghost.setImageBitmap(image);
        ghost.layout(row.getLeft(), row.getTop(), row.getRight(), row.getBottom());
        ghost.setY(row.getY());
        ghost.setAlpha(row.getAlpha());
        listView.getOverlay().add(ghost);
        refreshOverlays.add(ghost);
        if (removed) {
            ghost.animate().alpha(0f).scaleX(.96f).scaleY(.96f).translationYBy(-dp(6))
                    .setDuration(180).setInterpolator(ease);
        } else {
            ghost.animate().translationYBy(delta).setDuration(360).setInterpolator(shiftEase);
        }
        ghost.animate().withEndAction(() -> {
            listView.getOverlay().remove(ghost);
            refreshOverlays.remove(ghost);
        }).start();
    }

    private void clearRefreshOverlays() {
        for (View ghost : refreshOverlays) {
            ghost.animate().cancel();
            listView.getOverlay().remove(ghost);
        }
        refreshOverlays.clear();
    }

    private void applyFilter() {
        clearRefreshOverlays();
        revision++;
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
            if (sa) {
                int rankA = recentChecks.indexOf(a.pkg);
                int rankB = recentChecks.indexOf(b.pkg);
                if (rankA != rankB) return Integer.compare(rankB, rankA);
            }
            return a.label.compareToIgnoreCase(b.label);
        });
        if (adapter != null) {
            adapter.notifyDataSetChanged();
            // 加载中不显示空态提示，避免与载入动画同时出现
            emptyView.setVisibility(!loading && shown.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    // 以包名匹配重排前后的可见行，连续点击时从当前动画位置接续。
    private void reorder(String pkg, boolean checked) {
        Map<String, Float> previous = new HashMap<>();
        View moving = null;
        for (int i = 0; i < listView.getChildCount(); i++) {
            View row = listView.getChildAt(i);
            String key = ((ViewHolder) row.getTag()).key;
            previous.put(key, row.getY());
            if (pkg.equals(key)) moving = row;
        }
        applyFilter();
        if (moving == null || !android.animation.ValueAnimator.areAnimatorsEnabled()) return;

        int target = -1;
        for (int i = 0; i < shown.size(); i++) {
            if (pkg.equals(shown.get(i).pkg)) {
                target = i;
                break;
            }
        }
        if (target < 0) return;
        // 目标在屏外时，用单行快照滑出视口，不强制滚动列表。
        if (target < listView.getFirstVisiblePosition() || target > listView.getLastVisiblePosition()) {
            Bitmap bitmap = Bitmap.createBitmap(moving.getWidth(), moving.getHeight(), Bitmap.Config.ARGB_8888);
            moving.draw(new Canvas(bitmap));
            ImageView ghost = new ImageView(this);
            ghost.setImageBitmap(bitmap);
            ghost.layout(moving.getLeft(), moving.getTop(), moving.getRight(), moving.getBottom());
            ghost.setY(moving.getY());
            listView.getOverlay().add(ghost);
            ghost.animate().y(checked ? -moving.getHeight() : listView.getHeight())
                    .alpha(0f).setDuration(310).setInterpolator(ease)
                    .withEndAction(() -> listView.getOverlay().remove(ghost)).start();
        }
        int current = revision;
        listView.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                listView.getViewTreeObserver().removeOnPreDrawListener(this);
                if (current != revision) return true;
                for (int i = 0; i < listView.getChildCount(); i++) {
                    View row = listView.getChildAt(i);
                    String key = ((ViewHolder) row.getTag()).key;
                    Float oldY = previous.get(key);
                    float delta = oldY == null ? (checked ? -1 : 1) *
                            (row.getHeight() + listView.getDividerHeight()) : oldY - row.getTop();
                    if (Math.abs(delta) < 1) continue;
                    row.setTranslationY(delta);
                    if (pkg.equals(key)) row.setTranslationZ(dp(4));
                    row.animate().translationY(0).translationZ(0)
                            .setInterpolator(ease).setDuration(380).start();
                }
                return true;
            }
        });
    }

    // 在加载线程上处理透明边距。实底方形铺满，异形标志保留安全边距。
    private Drawable normalizeLegacyIcon(Drawable source) {
        int size = d(40);
        int n = size * 2;
        Bitmap raw = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        float scale = n / (float) Math.max(1, Math.max(source.getIntrinsicWidth(), source.getIntrinsicHeight()));
        Rect bounds = source.copyBounds();
        int w = source.getIntrinsicWidth() > 0 ? Math.max(1, Math.round(source.getIntrinsicWidth() * scale)) : n;
        int h = source.getIntrinsicHeight() > 0 ? Math.max(1, Math.round(source.getIntrinsicHeight() * scale)) : n;
        source.setBounds(0, 0, w, h);
        source.draw(new Canvas(raw));
        source.setBounds(bounds);
        int[] pixels = new int[n * n];
        raw.getPixels(pixels, 0, n, 0, 0, n, n);
        Rect ink = new Rect(n, n, 0, 0);
        int solid = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int alpha = Color.alpha(pixels[y * n + x]);
                if (alpha < 48) continue;
                ink.left = Math.min(ink.left, x);
                ink.top = Math.min(ink.top, y);
                ink.right = Math.max(ink.right, x + 1);
                ink.bottom = Math.max(ink.bottom, y + 1);
                if (alpha >= 224) solid++;
            }
        }
        if (ink.isEmpty()) return source;
        int longest = Math.max(ink.width(), ink.height());
        int shortest = Math.min(ink.width(), ink.height());
        boolean full = shortest >= longest * .94f && solid > ink.width() * ink.height() * .89f;
        float factor = full ? size * 1.03f / shortest : size * .78f / longest;
        float cx = size / 2f;
        float dx = ink.width() * factor / 2;
        float dy = ink.height() * factor / 2;
        Bitmap tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(tile);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(raw, ink, new RectF(cx - dx, cx - dy, cx + dx, cx + dy), paint);
        raw.recycle();
        Bitmap result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        paint.setShader(new BitmapShader(tile, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        Path mask = new Path();
        buildMask(mask, size, size);
        new Canvas(result).drawPath(mask, paint);
        tile.recycle();
        return new BitmapDrawable(getResources(), result);
    }

    private static void buildMask(Path mask, int w, int h) {
        mask.reset();
        // |x|^2.4 + |y|^2.4 = 1
        for (int i = 0; i < 128; i++) {
            double angle = i * Math.PI / 64;
            float x = w * .5f * (1 + axis(Math.cos(angle)));
            float y = h * .5f * (1 + axis(Math.sin(angle)));
            if (i == 0) mask.moveTo(x, y);
            else mask.lineTo(x, y);
        }
        mask.close();
    }

    private static float axis(double t) {
        return (float) Math.copySign(Math.pow(Math.abs(t), 2.0 / 2.4), t);
    }

    private final class AppIcon extends ImageView {
        private final Path mask = new Path();

        AppIcon() { super(MainActivity.this); }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            buildMask(mask, w, h);
        }

        @Override protected void onDraw(Canvas canvas) {
            int save = canvas.save();

            Drawable icon = getDrawable();
            if (icon instanceof AdaptiveIconDrawable) {
                canvas.clipPath(mask);
                // 分层绘制，避免系统圆形蒙版先切掉四角。
                AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) icon;
                int inset = Math.round(getWidth() * AdaptiveIconDrawable.getExtraInsetFraction());
                drawLayer(canvas, adaptive.getBackground(), inset);
                drawLayer(canvas, adaptive.getForeground(), inset);
            } else {

                super.onDraw(canvas);
            }
            canvas.restoreToCount(save);
        }

        private void drawLayer(Canvas canvas, Drawable layer, int inset) {
            if (layer == null) return;
            layer.setBounds(-inset, -inset, getWidth() + inset, getHeight() + inset);
            layer.draw(canvas);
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
                card.setPadding(d(16), d(8), d(14), d(8));
                card.setMinimumHeight(d(64));
                GradientDrawable cardBg = cardBackground();
                card.setBackground(new RippleDrawable(ColorStateList.valueOf(getColor(R.color.ripple)), cardBg, null));
                card.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                ImageView icon = new AppIcon();
                icon.setScaleType(ImageView.ScaleType.FIT_XY);
                card.addView(icon, new LinearLayout.LayoutParams(d(40), d(40)));

                LinearLayout textCol = new LinearLayout(MainActivity.this);
                textCol.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                colLp.setMargins(d(16), 0, d(8), 0);
                textCol.setLayoutParams(colLp);

                TextView label = new TextView(MainActivity.this);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                label.setTextColor(cOnSurface);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);

                TextView pkg = new TextView(MainActivity.this);
                pkg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                pkg.setTextColor(cOnSurfaceVariant);
                pkg.setSingleLine(true);
                pkg.setEllipsize(TextUtils.TruncateAt.END);
                pkg.setPadding(0, d(2), 0, 0);

                textCol.addView(label);
                textCol.addView(pkg);
                card.addView(textCol);

                Switch sw = new MaterialSwitch();
                card.addView(sw, new LinearLayout.LayoutParams(d(60), d(48)));

                holder = new ViewHolder();
                holder.background = cardBg;
                card.setOnClickListener(v -> sw.performClick());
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
            convertView.animate().cancel();
            convertView.animate().setStartDelay(0);
            convertView.setAlpha(1f);
            convertView.setScaleX(1f);
            convertView.setScaleY(1f);
            convertView.setTranslationY(0);
            convertView.setTranslationZ(0);
            holder.key = e.pkg;
            // 勾选状态只由开关表达，卡片底色保持不变
            holder.background.setColor(cSurfaceContainerHigh);
            holder.switchView.setContentDescription(e.label);
            holder.icon.setImageDrawable(e.icon);
            holder.label.setText(e.label);
            holder.pkg.setText(e.pkg);
            holder.switchView.setOnCheckedChangeListener(null);
            holder.switchView.setChecked(selected.contains(e.pkg));
            holder.switchView.jumpDrawablesToCurrentState();
            holder.switchView.setOnCheckedChangeListener(
                    (CompoundButton buttonView, boolean isChecked) -> {
                        recentChecks.remove(e.pkg);
                        if (isChecked) {
                            recentChecks.add(e.pkg);
                            selected.add(e.pkg);
                        } else {
                            selected.remove(e.pkg);
                        }
                        persist();
                        // 先完成滑块切换，避免重排复用行时打断动画。
                        int pending = ++revision;
                        listView.postDelayed(() -> {
                            if (pending == revision) reorder(e.pkg, isChecked);
                        }, android.animation.ValueAnimator.areAnimatorsEnabled() ? 250 : 0);
                    });
            return convertView;
        }
    }

    // 原生 Switch 负责拖动、键盘及无障碍。透明轨道和滑块提供平台动画坐标。
    private final class MaterialSwitch extends Switch {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int pressedColor = getColor(R.color.primary_container);
        private float emphasis;
        private android.animation.ValueAnimator pressAnimator;

        MaterialSwitch() {
            super(MainActivity.this);
            setBackground(null);
            setPadding(d(4), 0, d(4), 0);
            setGravity(Gravity.CENTER_VERTICAL);
            setShowText(false);
            setSplitTrack(false);
            setSwitchMinWidth(d(52));
            GradientDrawable track = new GradientDrawable();
            track.setColor(Color.TRANSPARENT);
            track.setSize(d(52), d(32));
            track.setPadding(d(6), d(6), d(6), d(6));
            GradientDrawable handle = new GradientDrawable();
            handle.setColor(Color.TRANSPARENT);
            handle.setSize(d(20), d(20));
            setTrackDrawable(track);
            setThumbDrawable(handle);
        }

        @Override public void setPressed(boolean pressed) {
            if (pressed == isPressed()) return;
            super.setPressed(pressed);
            if (pressAnimator != null) pressAnimator.cancel();
            pressAnimator = android.animation.ValueAnimator.ofFloat(emphasis, pressed ? 1f : 0f);
            pressAnimator.setDuration(110);
            pressAnimator.addUpdateListener(a -> {
                emphasis = (float) a.getAnimatedValue();
                invalidate();
            });
            pressAnimator.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            Rect track = getTrackDrawable().getBounds();
            float x = getThumbDrawable().getBounds().exactCenterX();
            float y = track.exactCenterY();
            float t = Math.max(0f, Math.min(1f, (x - track.left - d(6) - d(20) / 2f)
                    / (track.width() - 2 * d(6) - d(20))));
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) t = 1f - t;
            float r = dp(16);
            paint.setColor(blend(cOutline, cPrimary, t));
            canvas.drawRoundRect(track.left, track.top, track.right, track.bottom, r, r, paint);
            float border = dp(2);
            paint.setColor(blend(cSurfaceContainerHighest, cPrimary, t));
            canvas.drawRoundRect(track.left + border, track.top + border,
                    track.right - border, track.bottom - border, r - border, r - border, paint);
            float state = isFocused() || isHovered() ? 1f : emphasis;
            if (state > 0) {
                paint.setColor(blend(cOnSurface, cPrimary, t));
                paint.setAlpha(Math.round(state * (isHovered() ? 20 : 26)));
                canvas.drawCircle(x, y, dp(20), paint);
            }
            int normal = blend(cOutline, cOnPrimary, t);
            paint.setColor(blend(normal, blend(cOnSurfaceVariant, pressedColor, t), state));
            float radius = dp(8 + 4 * t);
            canvas.drawCircle(x, y, radius + (dp(14) - radius) * emphasis, paint);
        }
    }

    private static final class ViewHolder {
        String key;
        GradientDrawable background;
        ImageView icon;
        TextView label;
        TextView pkg;
        Switch switchView;
    }
}
