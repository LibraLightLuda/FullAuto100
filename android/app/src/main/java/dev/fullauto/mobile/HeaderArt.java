package dev.fullauto.mobile;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

final class HeaderArt extends Drawable {
    private final Bitmap image;
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect crop=new Rect();

    HeaderArt(Resources resources) {
        image=BitmapFactory.decodeResource(resources,R.drawable.flake_capsule_hero);
    }

    @Override protected void onBoundsChange(Rect bounds) {
        int width=image.getWidth();
        int height=image.getHeight();
        float scale=Math.max(bounds.width()/(float)width,bounds.height()/(float)height);
        if (scale<=0) { crop.setEmpty(); return; }
        int cropWidth=Math.min(width,Math.round(bounds.width()/scale));
        int cropHeight=Math.min(height,Math.round(bounds.height()/scale));
        int left=(width-cropWidth)/2;
        int top=(height-cropHeight)/2;
        crop.set(left,top,left+cropWidth,top+cropHeight);
    }

    @Override public void draw(Canvas canvas) {
        if (!crop.isEmpty()) canvas.drawBitmap(image,crop,getBounds(),paint);
    }

    @Override public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
