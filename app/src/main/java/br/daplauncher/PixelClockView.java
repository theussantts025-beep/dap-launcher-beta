package br.daplauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/** Small 5x7 bitmap-style clock digits for the retro player. */
final class PixelClockView extends View {
    private final Paint paint=new Paint();
    private String text="00:00";

    PixelClockView(Context context,int color,Typeface typeface) {
        super(context); paint.setColor(color); paint.setStyle(Paint.Style.FILL);
        paint.setAntiAlias(false); paint.setTypeface(typeface); setContentDescription("Relógio digital retrô");
    }
    void setText(String value) {
        if(value!=null && !value.equals(text)) { text=value; invalidate(); }
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if(text.isEmpty()) return;
        paint.setTextScaleX(1f);
        paint.setTextSize(getHeight()*.82f);
        float measured=paint.measureText(text);
        if(measured>getWidth()-dp(2)) paint.setTextScaleX((getWidth()-dp(2))/measured);
        Paint.FontMetrics metrics=paint.getFontMetrics();
        float baseline=(getHeight()-(metrics.ascent+metrics.descent))*.5f;
        canvas.drawText(text,(getWidth()-paint.measureText(text)*paint.getTextScaleX())*.5f,baseline,paint);
    }
    private float dp(float value) { return value*getResources().getDisplayMetrics().density; }
}
