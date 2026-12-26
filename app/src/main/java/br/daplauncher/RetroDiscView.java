package br.daplauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Transparent CD jewel case showing the current album cover in its booklet sleeve. */
final class RetroDiscView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Matrix artMatrix=new Matrix();
    private final RectF caseBounds=new RectF();
    private final RectF insertBounds=new RectF();
    private final RectF detailBounds=new RectF();
    private Bitmap artwork;
    private BitmapShader labelShader;
    private int accent;

    RetroDiscView(Context context,int accent) {
        super(context);
        this.accent=accent|0xff000000;
        setClickable(true); setLongClickable(true);
        setContentDescription("Capa da música dentro de uma caixa de CD");
    }
    void setArtwork(Bitmap bitmap) {
        if(artwork==bitmap) return;
        artwork=bitmap;
        labelShader=bitmap==null?null:new BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
        invalidate();
    }
    void setAccent(int color) { accent=color|0xff000000; invalidate(); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float side=Math.min(getWidth(),getHeight());
        if(side<=0) return;
        float left=(getWidth()-side)*.5f, top=(getHeight()-side)*.5f;
        caseBounds.set(left+dp(3),top+dp(3),left+side-dp(3),top+side-dp(3));
        insertBounds.set(caseBounds.left+side*.075f,caseBounds.top+side*.055f,
                caseBounds.right-side*.055f,caseBounds.bottom-side*.055f);

        paint.setShader(null); paint.setStyle(Paint.Style.FILL); paint.setColor(0x26ffffff);
        canvas.drawRoundRect(caseBounds,dp(15),dp(15),paint);
        drawArtworkRect(canvas,insertBounds);
        paint.setShader(null); paint.setStyle(Paint.Style.FILL); paint.setColor(0x18ffffff);
        detailBounds.set(insertBounds.left,insertBounds.top,insertBounds.right,insertBounds.top+side*.085f);
        canvas.drawRoundRect(detailBounds,dp(5),dp(5),paint);

        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(2)); paint.setColor(0xc8f7f7f8);
        canvas.drawRoundRect(caseBounds,dp(15),dp(15),paint);
        detailBounds.set(caseBounds.left+dp(4),caseBounds.top+dp(4),caseBounds.right-dp(4),caseBounds.bottom-dp(4));
        paint.setStrokeWidth(dp(.7f)); paint.setColor(0x80ffffff);
        canvas.drawRoundRect(detailBounds,dp(12),dp(12),paint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x55ffffff);
        float spineX=caseBounds.left+side*.045f;
        canvas.drawRoundRect(spineX,caseBounds.top+side*.09f,spineX+dp(2),caseBounds.bottom-side*.09f,dp(1),dp(1),paint);
        for(int i=0;i<3;i++) {
            float y=caseBounds.top+side*(.16f+i*.34f);
            canvas.drawRoundRect(caseBounds.left+dp(2),y,caseBounds.left+side*.07f,y+side*.055f,
                    dp(3),dp(3),paint);
        }
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(1)); paint.setColor(0x78ffffff);
        canvas.drawLine(caseBounds.left+side*.075f,caseBounds.top+side*.045f,
                caseBounds.right-side*.075f,caseBounds.top+side*.045f,paint);
        canvas.drawLine(caseBounds.left+side*.075f,caseBounds.bottom-side*.045f,
                caseBounds.right-side*.075f,caseBounds.bottom-side*.045f,paint);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(1.15f)); paint.setColor(0xe8ffffff);
        canvas.drawRoundRect(insertBounds,dp(4),dp(4),paint);
    }
    private void drawArtworkRect(Canvas canvas,RectF bounds) {
        paint.setStyle(Paint.Style.FILL);
        if(labelShader!=null && artwork!=null && !artwork.isRecycled()) {
            float scale=Math.max(bounds.width()/artwork.getWidth(),bounds.height()/artwork.getHeight());
            artMatrix.setScale(scale,scale);
            artMatrix.postTranslate(bounds.left+(bounds.width()-artwork.getWidth()*scale)*.5f,
                    bounds.top+(bounds.height()-artwork.getHeight()*scale)*.5f);
            labelShader.setLocalMatrix(artMatrix); paint.setShader(labelShader); paint.setColor(Color.WHITE);
        } else { paint.setShader(null); paint.setColor(accent); }
        canvas.drawRoundRect(bounds,dp(4),dp(4),paint); paint.setShader(null);
    }
    private float dp(float value) { return value*getResources().getDisplayMetrics().density; }
}
