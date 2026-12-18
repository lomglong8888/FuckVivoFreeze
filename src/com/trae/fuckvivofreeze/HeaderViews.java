package com.trae.fuckvivofreeze;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

final class HeaderViews {
    static final int SEARCH_RADIUS_DP = 16;
    private final Context context;

    HeaderViews(Context context) {
        this.context = context;
    }

    private int d(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    TextView title(String text) {
        TextView title = new TextView(context);
        title.setText(text);
        int titleColor = context.getColor(R.color.header_text);
        title.setTextColor(titleColor);
        title.setAccessibilityHeading(true);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setIncludeFontPadding(false);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, 900, false));
        return title;
    }

    EditText search(String hint) {
        EditText search = new EditText(context);
        search.setHint(hint);
        int searchContent = context.getColor(R.color.search_content);
        search.setTypeface(Typeface.create(Typeface.DEFAULT, 400, false));
        search.setHintTextColor(context.getColor(R.color.search_hint));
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
        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setCornerRadius(d(SEARCH_RADIUS_DP));
        searchBg.setColor(context.getColor(R.color.search_background));
        search.setBackground(searchBg);
        search.setMinimumHeight(d(64));
        search.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        search.setPaddingRelative(d(12), d(8), d(16), d(8));
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        Drawable searchIcon = context.getDrawable(R.drawable.ic_search).mutate();
        searchIcon.setTint(context.getColor(R.color.on_surface_variant));
        searchIcon.setBounds(0, 0, d(24), d(24));
        search.setCompoundDrawablesRelative(searchIcon, null, null, null);
        search.setCompoundDrawablePadding(d(12));
        return search;
    }

    /** 48dp 触控区内绘制 40dp 圆钮。 */
    ImageView iconButton(int resId, String description, boolean filled) {
        int[][] states = {{android.R.attr.state_pressed}, {android.R.attr.state_selected}, {}};
        int active = context.getColor(R.color.toggle_active);
        int onActive = context.getColor(R.color.on_toggle_active);
        return circleButton(resId, description,
                new ColorStateList(states, new int[]{active, active,
                        filled ? active : context.getColor(R.color.surface_container_highest)}),
                new ColorStateList(states, new int[]{onActive, onActive,
                        filled ? onActive : context.getColor(R.color.on_surface_variant)}));
    }

    // 对应 revivo 的 AppAction.Tonal，按下时只显示涟漪，不切换为深色填充。
    ImageView tonalButton(int resId, String description) {
        return circleButton(resId, description,
                context.getColorStateList(R.color.surface_container_highest),
                context.getColorStateList(R.color.on_surface_variant));
    }

    private ImageView circleButton(int resId, String description,
                                   ColorStateList background, ColorStateList tint) {
        ImageView button = new ImageView(context);
        button.setContentDescription(description);
        button.setImageResource(resId);
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        button.setImageTintList(tint);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(background);
        int rippleColor = tint.getDefaultColor() & 0x00ffffff | 0x24000000;
        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(rippleColor), circle, null);
        button.setBackground(new InsetDrawable(ripple, d(4)));
        button.setPadding(d(14), d(14), d(14), d(14));
        return button;
    }

}
