package org.goldenballoon.mobile;
import android.content.Context;
import android.view.Gravity;
import android.widget.*;
/** Event-based steps; no timer ever increments the progress value. */
final class StartupPanel extends LinearLayout {
    final TextView phase, steps;
    final ProgressBar bar;
    StartupPanel(Context c){super(c);setOrientation(VERTICAL);setPadding(MobileUi.dp(c,16),MobileUi.dp(c,16),MobileUi.dp(c,16),MobileUi.dp(c,16));setBackground(GoldUi.surface(c,false));
        TextView title=MobileUi.text(this,"PREPARANDO TU CARRERA",15);title.setTextColor(GoldUi.GOLD);
        phase=MobileUi.text(this,"Esperando el inicio",15);phase.setTextColor(GoldUi.TEXT);phase.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        bar=new ProgressBar(c,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setProgressTintList(android.content.res.ColorStateList.valueOf(GoldUi.GOLD));bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff13191c));addView(bar,new LayoutParams(-1,MobileUi.dp(c,12)));
        steps=MobileUi.text(this,"DISPOSITIVO  ›  ROM  ›  MOTOR  ›  IMAGEN",11);steps.setGravity(Gravity.CENTER);steps.setTextColor(GoldUi.GOLD);
    }
    void update(int percent,String message){bar.setProgress(Math.max(0,Math.min(100,percent)));phase.setText(message);steps.setText(percent>=100?"✓ PRIMERA IMAGEN PRESENTADA":percent>=50?"MOTOR EN INICIALIZACIÓN   ›   IMAGEN":"COMPROBACIONES EN CURSO");}
}
