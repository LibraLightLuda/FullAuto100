package dev.fullauto.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

// The dashboard creates these glyphs in code with an explicit shape and tint.
@android.annotation.SuppressLint("ViewConstructor")
final class StageGlyph extends View {
    enum Kind { MISSION, SLOT, CAPSULE }

    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Kind kind;

    StageGlyph(Context context,Kind kind,int color) {
        super(context);
        this.kind=kind;
        ink.setColor(color);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(1.5f);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size=Math.min(getWidth(),getHeight());
        canvas.save();
        canvas.translate((getWidth()-size)/2f,(getHeight()-size)/2f);
        canvas.scale(size/24f,size/24f);
        switch (kind) {
            case MISSION -> {
                canvas.drawRoundRect(5,4,19,21,2,2,ink);
                canvas.drawLine(9,9,15,9,ink);
                canvas.drawLine(9,15,11,17,ink);
                canvas.drawLine(11,17,15,13,ink);
            }
            case SLOT -> {
                canvas.drawRoundRect(3,6,20,18,2,2,ink);
                for (int x=7; x<=17; x+=5) canvas.drawLine(x,10,x,14,ink);
                canvas.drawLine(20,12,23,9,ink);
            }
            case CAPSULE -> {
                canvas.rotate(35,12,12);
                canvas.drawRoundRect(7,3,17,21,5,5,ink);
                canvas.drawLine(7,12,17,12,ink);
            }
        }
        canvas.restore();
    }
}
