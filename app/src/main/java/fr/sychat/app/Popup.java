package fr.sychat.app;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Fenêtre de Sychat : feuille arrondie en bas de l'écran, mêmes méthodes qu'AlertDialog.Builder. */
final class Popup {
    private final Context context;
    private final Dialog dialog;
    private String title, message, yes, no, other;
    private View view;
    private String[] items;
    private DialogInterface.OnClickListener onItem, onYes, onNo, onOther;

    Popup(Context context) {
        this.context = context;
        dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    }

    Popup setTitle(String value) { title = value; return this; }
    Popup setMessage(String value) { message = value; return this; }
    Popup setView(View value) { view = value; return this; }
    Popup setItems(String[] values, DialogInterface.OnClickListener l) { items = values; onItem = l; return this; }
    Popup setPositiveButton(String text, DialogInterface.OnClickListener l) { yes = text; onYes = l; return this; }
    Popup setNegativeButton(String text, DialogInterface.OnClickListener l) { no = text; onNo = l; return this; }
    Popup setNeutralButton(String text, DialogInterface.OnClickListener l) { other = text; onOther = l; return this; }

    void show() {
        LinearLayout sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(20), dp(12), dp(20), dp(20));
        sheet.setBackground(shape(0xFF141417, 28));

        View handle = new View(context);
        handle.setBackground(shape(0xFF3A3A42, 2));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(40), dp(4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = dp(14);
        sheet.addView(handle, handleLp);

        if (title != null) {
            TextView t = text(title, 20, 0xFFEDEDED);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            sheet.addView(t);
        }
        if (message != null) {
            TextView m = text(message, 15, 0xFFB4B4BC);
            m.setPadding(0, dp(8), 0, dp(6));
            sheet.addView(m);
        }
        if (view != null) {
            if (view instanceof EditText) {
                EditText e = (EditText) view;
                e.setTextColor(0xFFEDEDED);
                e.setHintTextColor(0xFF777780);
                e.setBackground(shape(0xFF222227, 16));
                e.setPadding(dp(16), dp(14), dp(16), dp(14));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(14);
            sheet.addView(view, lp);
        }
        if (items != null) {
            for (int i = 0; i < items.length; i++) {
                final int which = i;
                sheet.addView(choice(items[i], 0xFF222227, 0xFFEDEDED, onItem, which), spaced());
            }
        }
        if (yes != null) sheet.addView(choice(yes, MainActivity.ORANGE, 0xFF06120D, onYes, DialogInterface.BUTTON_POSITIVE), spaced());
        if (other != null) sheet.addView(choice(other, 0xFF26262D, 0xFFEDEDED, onOther, DialogInterface.BUTTON_NEUTRAL), spaced());
        if (no != null) sheet.addView(choice(no, 0x00000000, 0xFF9A9AA2, onNo, DialogInterface.BUTTON_NEGATIVE), spaced());

        ScrollView scroll = new ScrollView(context);
        scroll.addView(sheet);
        dialog.setContentView(scroll);
        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setGravity(Gravity.BOTTOM);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(.7f);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);
        dialog.show();
        w.getDecorView().setPadding(dp(10), 0, dp(10), dp(10));
        w.setLayout(-1, -2);
    }

    private TextView choice(String label, int back, int front, DialogInterface.OnClickListener l, int which) {
        TextView b = text(label, 15, front);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(50));
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setBackground(shape(back, 16));
        b.setOnClickListener(v -> {
            dialog.dismiss();
            if (l != null) l.onClick(dialog, which);
        });
        return b;
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(context);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        return lp;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private int dp(int v) { return Math.round(v * context.getResources().getDisplayMetrics().density); }
}
