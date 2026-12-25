package com.raincat.dolby_beta.view.setting;

import android.content.Context;
import android.util.AttributeSet;

import com.raincat.dolby_beta.helper.ExtraHelper;
import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.view.BaseDialogItem;

public class BlackView extends BaseDialogItem {
    public BlackView(Context context) {
        super(context);
    }

    @Override
    public void init(Context context, AttributeSet attrs) {
        super.init(context, attrs);
        sub = SettingHelper.black_sub;
        key = SettingHelper.black_key;
        updateLabel();

        setOnClickListener(view -> {
            SettingHelper.getInstance().setSetting(key, !checkBox.isChecked());
            updateLabel();
            sendBroadcast(SettingHelper.refresh_setting);
        });
    }

    @Override
    public void refresh() {
        super.refresh();
        updateLabel();
    }

    private void updateLabel() {
        SettingHelper settings = SettingHelper.getInstance();
        title = SettingHelper.black_title;
        if (settings.isBlackEnabled() && hasLocalAccount()) {
            title += " · 本地标识";
        }
        setData(true, settings.getSetting(key));
    }

    private static boolean hasLocalAccount() {
        try {
            return Long.parseLong(ExtraHelper.getExtraDate(ExtraHelper.USER_ID)) > 0;
        } catch (RuntimeException unavailable) {
            // The account store can still be initializing when settings opens.
            return false;
        }
    }
}
