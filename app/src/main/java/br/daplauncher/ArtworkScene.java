package br.daplauncher;

import android.content.Context;
import android.graphics.*;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

/** Displays album artwork sharply, cropped to fill the upper player area. */
final class ArtworkScene extends View {
    interface SwipeListener {
        void onPrevious();
        void onNext();
    }
    private Bitmap artwork;
    private SwipeListener swipeListener;
    private final GestureDetector gestures;
    private float downX, downY;
    private boolean longPressed;
    private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint placeholder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF target = new RectF();

    ArtworkScene(Context context) {
        super(context);
        setContentDescription("Arte do álbum");
        setClickable(true);
        setLongClickable(true);
        gestures=new GestureDetector(context,new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public void onLongPress(MotionEvent event) {
                longPressed=true;
                performLongClick();
            }
        });
    }

    void setSwipeListener(SwipeListener listener) { swipeListener=listener; }

    @Override public boolean onTouchEvent(MotionEvent event) {
        gestures.onTouchEvent(event);
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN) {
            longPressed=false;
            downX=event.getX(); downY=event.getY();
            return true;
        }
        if(event.getActionMasked()==MotionEvent.ACTION_UP) {
            if(longPressed) { longPressed=false; return true; }
            float dx=event.getX()-downX, dy=event.getY()-downY;
            if(Math.abs(dx)>dp(64) && Math.abs(dx)>Math.abs(dy)*1.25f && swipeListener!=null) {
                if(dx<0) swipeListener.onNext(); else swipeListener.onPrevious();
            } else performClick();
            return true;
        }
        return event.getActionMasked()==MotionEvent.ACTION_MOVE ||
                event.getActionMasked()==MotionEvent.ACTION_CANCEL;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    void setArtwork(Bitmap bitmap) {
        if (artwork == bitmap) return;
        artwork = bitmap;
        updateShader();
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateShader();
    }

    private void updateShader() {
        int w = getWidth(), h = getHeight();
        if (artwork == null || w <= 0 || h <= 0) { image.setShader(null); return; }
        float scale = Math.max((float) w / artwork.getWidth(), (float) h / artwork.getHeight());
        float width = artwork.getWidth() * scale, height = artwork.getHeight() * scale;
        target.set((w - width) / 2, 0, (w + width) / 2, height);

        BitmapShader bitmap = new BitmapShader(artwork, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix matrix = new Matrix();
        matrix.setRectToRect(new RectF(0, 0, artwork.getWidth(), artwork.getHeight()), target, Matrix.ScaleToFit.FILL);
        bitmap.setLocalMatrix(matrix);
        float fadeStart=Math.max(0,h-dp(72));
        Shader edgeBlend=new LinearGradient(0,fadeStart,0,h,
                new int[]{0xffffffff,0x00ffffff},new float[]{0,1},Shader.TileMode.CLAMP);
        image.setShader(new ComposeShader(bitmap,edgeBlend,PorterDuff.Mode.DST_IN));
    }

    private float dp(float value) {
        return value*getResources().getDisplayMetrics().density;
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (artwork != null && image.getShader() != null) canvas.drawRect(target, image);
        else drawPlaceholder(canvas, w, h);
    }

    private void drawPlaceholder(Canvas canvas, int w, int h) {
        float x = w * .5f, y = h * .48f, r = Math.min(w, h) * .31f;
        if (r <= 0) return;
        placeholder.setStyle(Paint.Style.FILL); placeholder.setColor(0x22ffffff);
        canvas.drawCircle(x, y, r, placeholder);
        placeholder.setStyle(Paint.Style.STROKE); placeholder.setStrokeWidth(1); placeholder.setColor(0x33ffffff);
        for (int i = 2; i < 18; i++) canvas.drawCircle(x, y, r * i / 18, placeholder);
        placeholder.setStyle(Paint.Style.FILL); placeholder.setColor(0x44ffffff);
        canvas.drawCircle(x, y, r * .18f, placeholder); placeholder.setColor(0x33000000);
        canvas.drawCircle(x, y, r * .04f, placeholder);
    }
}
