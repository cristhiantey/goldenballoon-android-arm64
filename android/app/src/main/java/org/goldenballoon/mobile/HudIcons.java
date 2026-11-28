package org.goldenballoon.mobile;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.content.Context;

/** Resolution-independent line icons. No bitmap, font glyph or animation loop. */
final class HudIcons extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final boolean check;
    private int opacity=255;
    HudIcons(boolean check) {
        this.check=check;
        if(check){path.moveTo(5,12);path.lineTo(10,17);path.lineTo(19,7);}
        else {
            for(int i=0;i<32;i++) {
                double angle=Math.PI*2*i/32-Math.PI/2;
                float radius=(i%4==1||i%4==2)?10:8;
                float x=12+(float)Math.cos(angle)*radius,y=12+(float)Math.sin(angle)*radius;
                if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
            }path.close();
        }
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);
    }
    @Override public void draw(Canvas c) {
        Rect b=getBounds();float scale=Math.min(b.width(),b.height())/24f;
        c.save();c.translate(b.centerX()-12*scale,b.centerY()-12*scale);c.scale(scale,scale);
        paint.setColor(Color.argb(opacity*3/5,0,0,0));paint.setStrokeWidth(3);c.drawPath(path,paint);if(!check)c.drawCircle(12,12,3.2f,paint);
        paint.setColor(MobileUi.alpha(MobileUi.ICON,opacity));paint.setStrokeWidth(1.4f);c.drawPath(path,paint);if(!check)c.drawCircle(12,12,3.2f,paint);c.restore();
    }
    @Override public void setAlpha(int a){opacity=a;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter f){paint.setColorFilter(f);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    static Drawable background(Context c) {
        android.graphics.drawable.GradientDrawable base=MobileUi.rounded(MobileUi.alpha(MobileUi.BACK,38));base.setCornerRadius(MobileUi.dp(c,14));
        base.setStroke(MobileUi.dp(c,1),MobileUi.alpha(MobileUi.TEXT,24));
        return new RippleDrawable(ColorStateList.valueOf(MobileUi.alpha(MobileUi.ACCENT,60)),base,null);
    }
}
