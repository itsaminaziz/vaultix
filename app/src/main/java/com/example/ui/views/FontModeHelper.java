package com.example.ui.views;

import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import com.example.domain.model.FontMode;

public final class FontModeHelper {

    private FontModeHelper() {}

    public static void apply(@NonNull View view, @NonNull FontMode mode) {
        if (view instanceof TextView) {
            TextView textView = (TextView) view;
            Typeface current = textView.getTypeface();
            int style = current != null ? current.getStyle() : Typeface.NORMAL;
            Typeface base = mode == FontMode.SYSTEM
                    ? Typeface.DEFAULT
                    : Typeface.create("sans-serif", Typeface.NORMAL);
            textView.setTypeface(Typeface.create(base, style));
        }

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                apply(group.getChildAt(index), mode);
            }
        }
    }
}
