package buda.mappin;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Map picture with one dot. Dot position is a fraction (0..1) of the picture. */
class MapView extends View {
    private final Bitmap map;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF area = new RectF();
    float x, y;

    MapView(Context context, Bitmap map, float x, float y) {
        super(context);
        this.map = map;
        this.x = x;
        this.y = y;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = Math.min(getWidth() / (float) map.getWidth(), getHeight() / (float) map.getHeight());
        float w = map.getWidth() * s, h = map.getHeight() * s;
        float left = 0, top = (getHeight() - h) / 2;
        area.set(left, top, left + w, top + h);
        canvas.drawBitmap(map, null, area, paint);
        float r = Math.max(5, w / 30);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(left + x * w, top + y * h, r + 2, paint);
        paint.setColor(Color.RED);
        canvas.drawCircle(left + x * w, top + y * h, r, paint);
        paint.setColor(Color.BLACK);
    }

    /** Moves the dot to a touch point, in view pixels. */
    void place(float px, float py) {
        if (area.isEmpty()) return;
        x = Math.max(0, Math.min(1, (px - area.left) / area.width()));
        y = Math.max(0, Math.min(1, (py - area.top) / area.height()));
        invalidate();
    }
}
