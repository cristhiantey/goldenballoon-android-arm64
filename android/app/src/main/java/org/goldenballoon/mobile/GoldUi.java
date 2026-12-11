package org.goldenballoon.mobile;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Premium dark launcher components, drawn natively without a permanent animation loop. */
final class GoldUi {
    static final int GOLD=0xffa78bfa, INK=0xff111827, TEXT=0xfff9fafb;
    private static final int VIOLET=0xff7c3aed, PINK=0xfff472b6, CARD=0xff1f2937, BORDER=0xff374151;
    static GradientDrawable surface(Context c,boolean primary){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,primary?
            new int[]{0xff8b5cf6,0xff6d28d9,0xff4c1d95}:new int[]{0xff273449,CARD,0xff182233});
        d.setCornerRadius(MobileUi.dp(c,16));
        d.setStroke(MobileUi.dp(c,1),primary?0xffa78bfa:BORDER);
        return d;
    }
    static void style(Button b,boolean primary){
        b.setTextColor(primary?0xffffffff:0xffe5e7eb);
        Drawable base=surface(b.getContext(),primary);
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33ffffff),base,null));
        b.setElevation(MobileUi.dp(b.getContext(),primary?5:2));
        b.setMinHeight(MobileUi.dp(b.getContext(),52));
        b.setTypeface(Typeface.create("sans-serif-medium",0));b.setAllCaps(false);
        b.setLetterSpacing(0.01f);
    }
    static Button button(LinearLayout parent,String label,boolean primary,Runnable action){Button b=MobileUi.button(parent,label,action);style(b,primary);return b;}
    static LinearLayout panel(LinearLayout parent){
        LinearLayout c=MobileUi.column(parent.getContext());c.setBackground(surface(c.getContext(),false));c.setElevation(MobileUi.dp(c.getContext(),3));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=MobileUi.dp(c.getContext(),9);p.bottomMargin=MobileUi.dp(c.getContext(),9);parent.addView(c,p);return c;
    }
    static LinearLayout disclosure(LinearLayout parent,String title){
        LinearLayout card=panel(parent),body=new LinearLayout(parent.getContext());body.setOrientation(1);body.setVisibility(View.GONE);
        Button heading=button(card,"▸  "+title,false,()->{});heading.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        heading.setOnClickListener(v->{boolean open=body.getVisibility()!=View.VISIBLE;body.setVisibility(open?View.VISIBLE:View.GONE);heading.setText((open?"▾  ":"▸  ")+title);heading.setContentDescription(title+(open?", expandido":", cerrado"));if(open){body.setAlpha(0f);body.setTranslationY(MobileUi.dp(body.getContext(),8));body.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();}});
        heading.setContentDescription(title+", cerrado");card.addView(body);return body;
    }
    static void backdrop(View view){
        view.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff111827,0xff0f172a,0xff080d18}));
    }
    static View logo(Context c){return new View(c){
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float s=Math.min(getWidth()/370f,getHeight()/120f);canvas.save();canvas.translate((getWidth()-370*s)/2,(getHeight()-120*s)/2);canvas.scale(s,s);
            p.setShader(new LinearGradient(0,0,78,96,new int[]{0xffc4b5fd,0xff8b5cf6,0xfff472b6},null,Shader.TileMode.CLAMP));
            canvas.drawRoundRect(new RectF(5,22,76,91),21,21,p);
            p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(4.5f);p.setStrokeCap(Paint.Cap.ROUND);p.setColor(0xff111827);
            canvas.drawRoundRect(new RectF(17,38,64,68),8,8,p);canvas.drawLine(26,52,37,52,p);canvas.drawLine(31.5f,46.5f,31.5f,57.5f,p);canvas.drawCircle(51,49,2.5f,p);canvas.drawCircle(57,57,2.5f,p);p.setStyle(Paint.Style.FILL);
            p.setTypeface(Typeface.create("sans-serif-black",0));p.setTextSize(38);p.setShader(new LinearGradient(0,0,0,50,new int[]{0xffffffff,0xffe5e7eb},null,Shader.TileMode.CLAMP));canvas.drawText("GOLDEN",94,50,p);canvas.drawText("BALLOON",94,93,p);
            p.setShader(new LinearGradient(0,0,250,0,new int[]{0xffa78bfa,0xfff472b6},null,Shader.TileMode.CLAMP));p.setTextSize(11);p.setTypeface(Typeface.create("sans-serif-medium",0));canvas.drawText("ANDROID  ·  NATIVE GAME EXPERIENCE",96,113,p);p.setShader(null);canvas.restore();
        }
    };}
}
