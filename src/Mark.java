package io.github.krotname.splittimezone;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Monochrome symbols drawn on a 24 dp grid. The host supplies the accessible action. */
final class Mark extends Drawable {
    static final int HOME=0, GLOBE=1, LINK=2, SETTINGS=3, REFRESH=4, INFO=5,
            BACK=6, NEXT=7, PHONE=8, START=9, STOP=10, SEARCH=11, PREVIEW=12,
            SUN=13, LANGUAGE=14, EXTERNAL=15, WIFI=16, CHECK=17;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int symbol,size;

    Mark(int symbol,int color,int pixels) {
        this.symbol=symbol;
        size=pixels;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.85f);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(color);
    }

    private void line(Canvas c,float... pts) {
        Path path=new Path();
        path.moveTo(pts[0],pts[1]);
        for(int i=2;i<pts.length;i+=2) path.lineTo(pts[i],pts[i+1]);
        c.drawPath(path,p);
    }

    @Override public void draw(Canvas c) {
        Rect r=getBounds();
        c.save();
        c.translate(r.left,r.top);
        c.scale(r.width()/24f,r.height()/24f);
        switch(symbol) {
            case HOME:
                line(c,2,11,12,3,22,11);line(c,5,9,5,21,10,21,10,15,14,15,14,21,19,21,19,9);break;
            case GLOBE:
                c.drawCircle(12,12,9,p);c.drawOval(8,3,16,21,p);line(c,3,12,21,12);break;
            case LINK:
                c.rotate(-45,12,12);c.drawArc(1,8,11,16,55,250,false,p);
                c.drawArc(13,8,23,16,235,250,false,p);line(c,7,12,17,12);break;
            case SETTINGS:
                for(int i=0;i<3;i++){
                    int y=5+i*7,x=i==1?16:8;
                    line(c,3,y,x-2.5f,y);line(c,x+2.5f,y,21,y);c.drawCircle(x,y,2.5f,p);
                }break;
            case REFRESH:
                c.drawArc(4,4,20,20,-22,295,false,p);line(c,8,5,13,4,12,9);break;
            case INFO:
                c.drawCircle(12,12,9,p);line(c,11,11,12,11,12,16,13,16);c.drawPoint(12,7.5f,p);break;
            case BACK: line(c,15,5,8,12,15,19);break;
            case NEXT: line(c,9,5,16,12,9,19);break;
            case PHONE: c.drawRoundRect(6,2,18,22,3,3,p);line(c,11,18.5f,13,18.5f);break;
            case START: line(c,6,4,20,12,6,20,6,4);break;
            case STOP: c.drawRoundRect(5,5,19,19,2,2,p);break;
            case SEARCH: c.drawCircle(10,10,6.8f,p);line(c,15,15,21,21);break;
            case PREVIEW: line(c,8,6,2,12,8,18);line(c,16,6,22,12,16,18);line(c,14,4,10,20);break;
            case SUN: c.drawCircle(12,12,4,p);
                for(int i=0;i<8;i++){line(c,12,2,12,4);c.rotate(45,12,12);}break;
            case LANGUAGE:
                line(c,3,6,15,6);line(c,9,3,9,6);line(c,5,9,11,16);line(c,13,6,10,12,4,17);
                line(c,12,21,17,10,22,21);line(c,14,17,20,17);break;
            case EXTERNAL:
                line(c,14,3,21,3,21,10);line(c,21,3,10,14);line(c,10,5,4,5,4,20,19,20,19,14);break;
            case WIFI:
                for(int i=0;i<3;i++){int d=6+i*5;c.drawArc(12-d,21-d,12+d,21+d,-130,80,false,p);}
                c.drawPoint(12,19,p);break;
            case CHECK: line(c,3,12,9,18,21,6);break;
        }
        c.restore();
    }
    @Override public int getIntrinsicWidth(){return size;}
    @Override public int getIntrinsicHeight(){return size;}
    @Override public void setAlpha(int alpha){p.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
