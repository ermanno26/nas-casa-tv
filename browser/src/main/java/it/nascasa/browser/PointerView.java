package it.nascasa.browser;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Il puntatore (freccia) che si muove sullo schermo. Non intercetta mai i tocchi. */
final class PointerView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    float px, py;
    private final float s;

    PointerView(Context c) {
        super(c);
        s = c.getResources().getDisplayMetrics().density;
        fill.setColor(0xFFFFFFFF);
        line.setColor(0xFF000000);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2f * s);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setShadowLayer(4f * s, 0, 2f * s, 0x99000000);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        setClickable(false);
        setFocusable(false);
        float u = s;
        arrow.moveTo(0, 0);
        arrow.lineTo(0, 24 * u);
        arrow.lineTo(6.5f * u, 18.5f * u);
        arrow.lineTo(11 * u, 28 * u);
        arrow.lineTo(15 * u, 26 * u);
        arrow.lineTo(10.5f * u, 17 * u);
        arrow.lineTo(18.5f * u, 17 * u);
        arrow.close();
    }

    void moveTo(float x, float y) {
        px = x;
        py = y;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        c.save();
        c.translate(px, py);
        c.drawPath(arrow, line);
        c.drawPath(arrow, fill);
        c.restore();
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        return false;
    }
}
