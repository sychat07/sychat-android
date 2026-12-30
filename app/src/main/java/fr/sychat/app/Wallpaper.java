package fr.sychat.app;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Fonds de discussion dessinés pour SyChat : dégradé et petits motifs. */
final class Wallpaper extends Drawable {
    static final String[] NAMES = {"Aurore", "Lagon", "Crépuscule", "Uni"};
    private static final int[][] DARK = {{0xFF0F2027, 0xFF1D3B36, 0xFF15202B}, {0xFF0B1F33, 0xFF103B4A, 0xFF0B2A2A}, {0xFF231535, 0xFF3A1C3C, 0xFF1B1630}};
    private static final int[][] LIGHT = {{0xFFD9F0DF, 0xFFF3F0C8, 0xFFCDE8E4}, {0xFFCFE8FA, 0xFFD9F5F0, 0xFFC4DCF5}, {0xFFEAD9F5, 0xFFFADFE4, 0xFFDAD6F5}};
    private final int style;
    private final float unit;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    Wallpaper(int style, float density) {
        this.style = style;
        this.unit = density;
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        if (style >= DARK.length) {
            c.drawColor(MainActivity.LIGHT ? 0xFFFFFFFF : 0xFF000000);
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000); // sinon la transparence des motifs efface le dégradé
        paint.setShader(new LinearGradient(0, 0, b.width(), b.height(), (MainActivity.LIGHT ? LIGHT : DARK)[style], null, Shader.TileMode.CLAMP));
        c.drawRect(b, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f * unit);
        paint.setColor(MainActivity.LIGHT ? 0x26000000 : 0x1FFFFFFF);
        float step = 56 * unit;
        for (int row = 0; row * step < b.height() + step; row++) {
            for (int col = 0; col * step < b.width() + step; col++) {
                c.save();
                c.translate(col * step + (row % 2) * step / 2, row * step);
                c.rotate((row * 37 + col * 53) % 60 - 30);
                float r = 9 * unit;
                switch ((row * 3 + col) % 4) {
                    case 0: c.drawRoundRect(-r, -r * .7f, r, r * .6f, r / 2, r / 2, paint); c.drawLine(-r / 2, r * .6f, -r, r, paint); break;
                    case 1: c.drawLine(-r, 0, r, 0, paint); c.drawLine(0, -r, 0, r, paint); break;
                    case 2: c.drawCircle(0, 0, r * .6f, paint); c.drawOval(-r * 1.2f, -r * .3f, r * 1.2f, r * .3f, paint); break;
                    default: c.drawArc(-r, -r, r, r, 200, 250, false, paint);
                }
                c.restore();
            }
        }
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
