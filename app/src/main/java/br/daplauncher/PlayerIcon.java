package br.daplauncher;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class PlayerIcon extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String kind;
    private int color;
    private final float iconSize;

    PlayerIcon(Context context, String kind, int color, float iconSize) {
        super(context);
        this.kind = kind;
        this.color = color;
        this.iconSize = iconSize;
    }
    void setColor(int value) { color=value; invalidate(); }
    private void line(Canvas c, float a, float b, float d, float e) { c.drawLine(a, b, d, e, p); }
    private void poly(Canvas c, float... xy) {
        Path path = new Path();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i+1]);
        path.close(); c.drawPath(path, p);
    }
    @Override protected void onDraw(Canvas c) {
        float size = iconSize * getResources().getDisplayMetrics().density;
        c.save(); c.translate((getWidth()-size)/2, (getHeight()-size)/2); c.scale(size/24, size/24);
        p.setColor(color); p.setStrokeWidth(2); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        p.setStyle(Paint.Style.STROKE);
        switch (kind) {
            case "play": p.setStyle(Paint.Style.FILL); p.setPathEffect(new CornerPathEffect(2)); poly(c, 7, 3, 21, 12, 7, 21); p.setPathEffect(null); break;
            case "pause": p.setStyle(Paint.Style.FILL); c.drawRoundRect(6,4,10,20,1.5f,1.5f,p); c.drawRoundRect(14,4,18,20,1.5f,1.5f,p); break;
            case "next": p.setStyle(Paint.Style.FILL); poly(c,4,5,15,12,4,19); c.drawRoundRect(17,5,20,19,1,1,p); break;
            case "prev": p.setStyle(Paint.Style.FILL); poly(c,20,5,9,12,20,19); c.drawRoundRect(4,5,7,19,1,1,p); break;
            case "rewind": p.setStyle(Paint.Style.FILL); p.setPathEffect(new CornerPathEffect(2));
                poly(c,13,3,1,12,13,21); poly(c,23,3,11,12,23,21); p.setPathEffect(null); break;
            case "forward": p.setStyle(Paint.Style.FILL); p.setPathEffect(new CornerPathEffect(2));
                poly(c,1,3,13,12,1,21); poly(c,11,3,23,12,11,21); p.setPathEffect(null); break;
            case "heart":
            case "heartFill":
                if(color==0xffffffff || kind.equals("heartFill")) p.setStyle(Paint.Style.FILL);
                Path heart=new Path(); heart.moveTo(12,21); heart.cubicTo(9,18,2,14,2,8);
                heart.cubicTo(2,2,9,1,12,7); heart.cubicTo(15,1,22,2,22,8);
                heart.cubicTo(22,14,15,18,12,21); heart.close(); c.drawPath(heart,p); break;
            case "star4":
                p.setStyle(Paint.Style.FILL);
                poly(c,12,1.5f,14.5f,9.5f,22.5f,12,14.5f,14.5f,
                        12,22.5f,9.5f,14.5f,1.5f,12,9.5f,9.5f);
                break;
            case "star":
                p.setStyle(Paint.Style.FILL);
                poly(c,12,1.5f,14.8f,8.6f,22.5f,9.2f,16.5f,14,
                        18.5f,22,12,17.5f,5.5f,22,7.5f,14,1.5f,9.2f,9.2f,8.6f);
                break;
            case "up": line(c,5,15,12,8); line(c,12,8,19,15); break;
            case "down": line(c,5,9,12,16); line(c,12,16,19,9); break;
            case "more": p.setStyle(Paint.Style.FILL); c.drawCircle(5,12,2, p); c.drawCircle(12,12,2,p); c.drawCircle(19,12,2,p); break;
            case "menu": line(c,4,8,20,8); line(c,4,16,20,16); break;
            case "shuffle": line(c,3,6,7,6); line(c,7,6,17,18); line(c,17,18,21,18); line(c,18,15,21,18); line(c,21,18,18,21); line(c,3,18,7,18); line(c,7,18,10,14); line(c,14,9,17,6); line(c,17,6,21,6); line(c,18,3,21,6); line(c,21,6,18,9); break;
            case "repeat": line(c,4,10,4,7); line(c,4,7,20,7); line(c,17,4,20,7); line(c,20,7,17,10); line(c,20,14,20,17); line(c,20,17,4,17); line(c,7,14,4,17); line(c,4,17,7,20); break;
            case "lyrics":
                c.drawRoundRect(3,4,21,18,2,2,p); line(c,7,9,17,9); line(c,7,13,14,13);
                line(c,7,18,7,21); line(c,7,21,11,18); break;
            case "library": line(c,4,4,4,20); line(c,9,4,9,20); line(c,14,5,20,19); break;
            case "queue": for (int y=6;y<=18;y+=6) { line(c,4,y,6,y); line(c,10,y,20,y); } break;
            case "apps": for (int x=5;x<=15;x+=10) for(int y=5;y<=15;y+=10) c.drawRoundRect(x,y,x+4,y+4,1,1,p); break;
            case "settings": c.drawCircle(12,12,4,p); c.drawCircle(12,12,8,p); break;
            case "back": line(c,15,5,8,12); line(c,8,12,15,19); break;
            case "music": line(c,10,17,10,5); line(c,10,5,20,3); line(c,20,3,20,15); c.drawOval(4,15,10,20,p); c.drawOval(14,13,20,18,p); break;
            case "volume":
                p.setStyle(Paint.Style.FILL); poly(c,3,9,7,9,12,5,12,19,7,15,3,15);
                p.setStyle(Paint.Style.STROKE); line(c,15,9,17,12); line(c,17,12,15,15);
                line(c,18,6,21,12); line(c,21,12,18,18); break;
        }
        c.restore();
    }
}
