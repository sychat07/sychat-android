package fr.sychat.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** Animation de la liste vide : deux bulles qui flottent et « écrivent ». */
final class EmptyArt extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long jump;

    EmptyArt(Context context) {
        super(context);
        setOnClickListener(v -> jump = SystemClock.uptimeMillis());
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        double t = now / 1000.0;
        float u = getHeight() / 100f, cx = getWidth() / 2f;
        double since = (now - jump) / 600.0;
        float hop = since < 1 ? (float) Math.sin(since * Math.PI) * 14 * u : 0;
        float a = (float) Math.sin(t * 2.2) * 4 * u - hop, b = (float) Math.sin(t * 2.2 + 2) * 4 * u - hop;

        paint.setColor(0x552E9BEF);
        c.drawRoundRect(cx - 4 * u, 14 * u + b, cx + 48 * u, 52 * u + b, 18 * u, 18 * u, paint);
        paint.setColor(MainActivity.ORANGE);
        c.drawRoundRect(cx - 46 * u, 34 * u + a, cx + 20 * u, 82 * u + a, 22 * u, 22 * u, paint);
        c.drawCircle(cx - 36 * u, 80 * u + a, 6 * u, paint);
        paint.setColor(0xFFFFFFFF);
        for (int i = 0; i < 3; i++) {
            float up = (float) Math.max(0, Math.sin(t * 6 - i * .9)) * 6 * u;
            c.drawCircle(cx - 29 * u + i * 16 * u, 58 * u + a - up, 4.5f * u, paint);
        }
        paint.setColor(MainActivity.ORANGE);
        for (int i = 0; i < 6; i++) {
            double angle = t * .6 + i * Math.PI / 3;
            float size = (float) (1.2 + Math.sin(t * 3 + i)) * 1.6f * u;
            c.drawCircle(cx + (float) Math.cos(angle) * 66 * u, 50 * u + (float) Math.sin(angle) * 42 * u, size, paint);
        }
        postInvalidateOnAnimation();
    }
}
