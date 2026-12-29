package fr.sychat.app;

import android.graphics.*;

/** Icônes pleines de SyChat, dessinées sur une grille de 24. */
final class Icons {
    static boolean draw(Canvas c, String kind, int color) {
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setColor(color);
        Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
        cut.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        cut.setStrokeWidth(2);
        cut.setStrokeCap(Paint.Cap.ROUND);
        Paint s = new Paint(f);
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeWidth(2.6f);
        s.setStrokeCap(Paint.Cap.ROUND);
        s.setStrokeJoin(Paint.Join.ROUND);
        switch (kind) {
            case "bolt": path(c, f, 14, 2, 4, 14, 11, 14, 10, 22, 20, 10, 13, 10); return true;
            case "palette": c.drawCircle(12, 12, 10, f); c.drawCircle(7.5f, 10, 1.7f, cut); c.drawCircle(12, 7, 1.7f, cut); c.drawCircle(16.5f, 10, 1.7f, cut); c.drawCircle(15.5f, 16, 3, cut); return true;
            case "moon": c.drawCircle(12, 12, 10, f); c.drawCircle(17, 8, 8, cut); return true;
            case "image": c.drawRoundRect(2, 3, 22, 21, 5, 5, f); c.drawCircle(8, 9, 2, cut); path(c, cut, 4, 19, 10, 13, 13, 16, 16, 12, 20, 17, 20, 19); return true;
            case "bell": c.drawArc(5, 3, 19, 19, 180, 180, true, f); c.drawRect(5, 10.5f, 19, 17, f); c.drawRoundRect(3, 16, 21, 18.5f, 1, 1, f); c.drawArc(9, 17, 15, 23, 0, 180, true, f); return true;
            case "app": for (int x = 0; x < 2; x++) for (int y = 0; y < 2; y++) c.drawRoundRect(3 + x * 10, 3 + y * 10, 11 + x * 10, 11 + y * 10, 2.5f, 2.5f, f); return true;
            case "user": c.drawCircle(12, 7.5f, 5, f); c.drawArc(3, 14, 21, 30, 180, 180, true, f); return true;
            case "lock": c.drawArc(7, 2.5f, 17, 14, 180, 180, false, s); c.drawRoundRect(4, 9, 20, 22, 3.5f, 3.5f, f); c.drawCircle(12, 15, 1.8f, cut); return true;
            case "print": for (int r = 3; r <= 10; r += 3) c.drawArc(12 - r, 12 - r, 12 + r, 12 + r, 145, 250, false, s); return true;
            case "exit": c.drawRoundRect(3, 3, 13, 21, 3, 3, f); c.drawLine(9, 12, 20, 12, cut); c.drawLine(11, 12, 21, 12, s); c.drawLine(17, 8, 21, 12, s); c.drawLine(21, 12, 17, 16, s); return true;
            case "trash": c.drawRoundRect(3, 5, 21, 8, 1.5f, 1.5f, f); c.drawRoundRect(9, 2, 15, 6, 1.5f, 1.5f, f); c.drawRoundRect(5, 9, 19, 22, 3, 3, f); c.drawLine(10, 12, 10, 18, cut); c.drawLine(14, 12, 14, 18, cut); return true;
            case "copy": c.drawRoundRect(8, 8, 21, 21, 3, 3, f); path(c, f, 3, 3, 15, 3, 15, 6, 6, 6, 6, 15, 3, 15); return true;
            case "edit": path(c, f, 3, 21, 4, 16, 15, 5, 19, 9, 8, 20); path(c, f, 16, 4, 18, 2, 22, 6, 20, 8); return true;
            case "flag": c.drawLine(5, 3, 5, 21, s); path(c, f, 6, 4, 20, 4, 16, 9, 20, 14, 6, 14); return true;
            case "mic": c.drawRoundRect(8.5f, 2, 15.5f, 15, 3.5f, 3.5f, f); c.drawArc(5, 6, 19, 19, 0, 180, false, s); c.drawLine(12, 19, 12, 22, s); return true;
            case "gear": c.drawCircle(12, 12, 8, f); for (int k = 0; k < 8; k++) { double t = k * Math.PI / 4; c.drawCircle(12 + 8 * (float) Math.cos(t), 12 + 8 * (float) Math.sin(t), 2.3f, f); } c.drawCircle(12, 12, 3.5f, cut); return true;
            default: return false;
        }
    }

    private static void path(Canvas c, Paint paint, float... xy) {
        Path p = new Path();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        p.close();
        c.drawPath(p, paint);
    }
}
