package br.daplauncher;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class ArtworkBackground extends View {
    private int top=0xff463b62, accent=0xff665486, middle=0xff30283f;
    private int albumTop=top, albumAccent=accent, albumMiddle=middle, albumSolid=top, androidAccent=0xff7965a8;
    private String style="album";
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final int[] pixels=new int[32*32];
    private Bitmap current;
    ArtworkBackground(Context context) { super(context); }
    int accentColor() { return accent; }
    int dominantColor() { return top; }

    void setHomeStyle(String value,int themeAccent) {
        style=("android".equals(value)||"retro".equals(value))?"android":"poster".equals(value)?"poster":"album";
        androidAccent=themeAccent|0xff000000;
        applyPalette();
        updateShaders();
        invalidate();
    }

    private static int mix(int a,int b,float amount) {
        float keep=1-amount;
        return Color.rgb((int)(Color.red(a)*keep+Color.red(b)*amount),
                (int)(Color.green(a)*keep+Color.green(b)*amount),
                (int)(Color.blue(a)*keep+Color.blue(b)*amount));
    }
    private static int vivid(int color) {
        float[] hsv=new float[3];
        Color.colorToHSV(color,hsv);
        if(hsv[1]>=.16f) {
            hsv[1]=Math.max(hsv[1],.48f);
            hsv[2]=Math.max(hsv[2],.40f);
            return Color.HSVToColor(hsv);
        }
        return color;
    }
    void setArtwork(Bitmap art) {
        if(current==art) return;
        current=art;
        albumTop=0xff463b62; albumAccent=0xff665486; albumMiddle=0xff30283f; albumSolid=albumTop;
        if(art!=null) {
            Bitmap small=Bitmap.createScaledBitmap(art,32,32,true);
            Bitmap readable=small;
            if(android.os.Build.VERSION.SDK_INT>=26 && small.getConfig()==Bitmap.Config.HARDWARE)
                readable=small.copy(Bitmap.Config.ARGB_8888,false);
            if(readable==null) { if(small!=art) small.recycle(); applyPalette(); updateShaders(); invalidate(); return; }
            readable.getPixels(pixels,0,32,0,0,32,32);
            int[] count=new int[13], red=new int[13], green=new int[13], blue=new int[13];
            float[] hsv=new float[3];
            for(int pixel:pixels) {
                Color.colorToHSV(pixel,hsv);
                int bucket=hsv[1]<.16f?12:Math.min(11,(int)(hsv[0]/30));
                int weight=1+(int)(hsv[1]*3);
                count[bucket]+=weight; red[bucket]+=Color.red(pixel)*weight;
                green[bucket]+=Color.green(pixel)*weight; blue[bucket]+=Color.blue(pixel)*weight;
            }
            int first=12;
            for(int i=0;i<12;i++) if(count[i]>count[first]) first=i;
            int primary=vivid(color(first,count,red,green,blue));
            albumSolid=mix(primary,0xff100d14,.10f);
            albumTop=mix(primary,0xff100d14,.14f);
            albumMiddle=mix(primary,0xff100d14,.28f);
            albumAccent=mix(primary,0xff100d14,.42f);
            if(small!=art) small.recycle();
            if(readable!=small && readable!=art) readable.recycle();
        }
        applyPalette();
        updateShaders();
        invalidate();
    }
    private void applyPalette() {
        if("android".equals(style)) {
            top=mix(albumTop,Color.BLACK,.12f);
            middle=0xff050506;
            accent=Color.BLACK;
        } else if("poster".equals(style)) {
            top=middle=accent=albumSolid;
        } else {
            top=albumTop; middle=albumMiddle; accent=albumAccent;
        }
    }
    private static int color(int i,int[] count,int[] r,int[] g,int[] b) {
        int n=Math.max(1,count[i]); return Color.rgb(r[i]/n,g[i]/n,b[i]/n);
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh) {
        super.onSizeChanged(w,h,oldw,oldh); updateShaders();
    }
    private void updateShaders() {
        int w=getWidth(), h=getHeight();
        if(w<=0 || h<=0) return;
        paint.setShader(new LinearGradient(0,0,w*.55f,h,
                new int[]{top,middle,accent},new float[]{0,.52f,1},Shader.TileMode.CLAMP));
    }
    @Override protected void onDraw(Canvas canvas) {
        canvas.drawRect(0,0,getWidth(),getHeight(),paint);
    }
}
