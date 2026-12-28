package com.picalibrary.android;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Text-area status; never covers the artwork or competes with the card's click. */
final class ReadingStatusBadge {
    private ReadingStatusBadge() {}

    static TextView make(Context context, float size) {
        TextView badge = Ui.text(context, label(context), size, Ui.GOOD, true);
        badge.setSingleLine(true);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setPadding(Ui.dp(context,5),Ui.dp(context,1),Ui.dp(context,5),Ui.dp(context,1));
        badge.setBackground(Ui.rounded(Ui.GOOD_SOFT,6,context));
        LinearLayout.LayoutParams sizeParams = new LinearLayout.LayoutParams(-2,-2);
        sizeParams.gravity = Gravity.START;
        sizeParams.topMargin = Ui.dp(context,3);
        sizeParams.bottomMargin = Ui.dp(context,2);
        badge.setLayoutParams(sizeParams);
        return badge;
    }

    static String label(Context context) {
        return LocalizedText.ui(context,"已看过","Seen","既読");
    }

    static void bind(TextView badge, String work) {
        badge.setVisibility(PersonalReadingMarks.seen(badge.getContext(),work) ? View.VISIBLE : View.GONE);
    }
}
