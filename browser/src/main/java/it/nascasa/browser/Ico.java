package it.nascasa.browser;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Cerchio colorato con una icona disegnata a mano (nessuna immagine: leggerissimo). */
public class Ico extends View {
    private final String name;
    private final int bg, fg;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path();
    private final RectF r = new RectF();

    public Ico(Context c, String name, int bg, int fg) {
        super(c);
        this.name = name;
        this.bg = bg;
        this.fg = fg;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        fill.setColor(bg);
        fill.setStyle(Paint.Style.FILL);
        c.drawCircle(w / 2, h / 2, Math.min(w, h) / 2f, fill);
        float s = Math.min(w, h) * 0.52f / 24f;           // icona = 52% del cerchio
        c.save();
        c.translate(w / 2 - 12 * s, h / 2 - 12 * s);
        c.scale(s, s);
        line.setColor(fg);
        fill.setColor(fg);
        line.setStrokeWidth(2.3f);
        draw24(c);
        c.restore();
    }

    private void poly(Canvas c, boolean close, float... xy) {
        p.reset();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        if (close) p.close();
        c.drawPath(p, line);
    }

    private void draw24(Canvas c) {
        switch (name) {
            case "back": poly(c, false, 15, 5, 8, 12, 15, 19); break;
            case "home":
                poly(c, true, 4, 11, 12, 4, 20, 11, 20, 20, 15, 20, 15, 14, 9, 14, 9, 20, 4, 20);
                break;
            case "reload":
                r.set(4, 4, 20, 20);
                c.drawArc(r, -7, -313, false, line);
                poly(c, false, 20, 4, 20, 11, 13, 11);
                break;
            case "menu":
                c.drawCircle(6, 12, 1.7f, fill);
                c.drawCircle(12, 12, 1.7f, fill);
                c.drawCircle(18, 12, 1.7f, fill);
                break;
            case "phone":
                r.set(7, 2.5f, 17, 21.5f);
                c.drawRoundRect(r, 2.5f, 2.5f, line);
                poly(c, false, 11, 18.5f, 13, 18.5f);
                break;
            case "search":
                c.drawCircle(11, 11, 6.5f, line);
                poly(c, false, 16, 16, 21, 21);
                break;
            case "plus": poly(c, false, 12, 5, 12, 19); poly(c, false, 5, 12, 19, 12); break;
            case "minus": poly(c, false, 5, 12, 19, 12); break;
            case "x": poly(c, false, 6, 6, 18, 18); poly(c, false, 18, 6, 6, 18); break;
            case "star": {
                p.reset();
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / 5;
                    float rad = (i % 2 == 0) ? 9f : 4.2f;
                    float x = 12 + (float) Math.cos(a) * rad, y = 12.5f + (float) Math.sin(a) * rad;
                    if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                }
                p.close();
                c.drawPath(p, line);
                break;
            }
            case "shield":
                p.reset();
                p.moveTo(12, 3);
                p.lineTo(19, 6);
                p.lineTo(19, 12);
                p.cubicTo(19, 16.5f, 16, 19.5f, 12, 21);
                p.cubicTo(8, 19.5f, 5, 16.5f, 5, 12);
                p.lineTo(5, 6);
                p.close();
                c.drawPath(p, line);
                poly(c, false, 9, 12, 11, 14, 15, 10);
                break;
            case "vid":
                r.set(3, 5, 21, 19);
                c.drawRoundRect(r, 3, 3, line);
                p.reset();
                p.moveTo(10, 9.5f); p.lineTo(10, 14.5f); p.lineTo(14.5f, 12); p.close();
                c.drawPath(p, fill);
                break;
            case "power":
                poly(c, false, 12, 3, 12, 11);
                r.set(4, 5, 20, 21);
                c.drawArc(r, 232, -284, false, line);
                break;
            case "note":
                poly(c, false, 9, 17, 9, 5, 19, 3, 19, 15);
                c.drawCircle(7, 17, 2.4f, fill);
                c.drawCircle(17, 15, 2.4f, fill);
                break;
            case "play":
                p.reset();
                p.moveTo(8, 5); p.lineTo(19, 12); p.lineTo(8, 19); p.close();
                c.drawPath(p, fill);
                break;
            default: c.drawCircle(12, 12, 3, fill);
        }
    }
}
