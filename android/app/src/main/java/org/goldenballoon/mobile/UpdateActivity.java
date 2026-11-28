package org.goldenballoon.mobile;

import android.app.*;
import android.os.*;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.*;

/** Premium in-app release/update screen; never leaves the app to read release notes. */
public final class UpdateActivity extends Activity {
    static UpdateActivity visible;
    private TextView status;
    private ProgressBar progress;
    private Button check,install;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);MobileUi.applyTheme(new MobilePrefs(this));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        LinearLayout root=MobileUi.column(this);root.setBackgroundColor(MobileUi.BACK);root.setPadding(MobileUi.dp(this,18),MobileUi.dp(this,18),MobileUi.dp(this,18),MobileUi.dp(this,24));scroll.addView(root);setContentView(scroll);
        LinearLayout hero=GoldUi.panel(root);hero.setPadding(MobileUi.dp(this,16),MobileUi.dp(this,14),MobileUi.dp(this,16),MobileUi.dp(this,16));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);hero.addView(top);
        ImageView rocket=new ImageView(this);rocket.setImageResource(R.drawable.ic_tab_update);rocket.setColorFilter(MobileUi.ACCENT);rocket.setScaleType(ImageView.ScaleType.CENTER_INSIDE);rocket.setPadding(MobileUi.dp(this,13),MobileUi.dp(this,13),MobileUi.dp(this,13),MobileUi.dp(this,13));rocket.setBackground(MobileUi.rounded(0xff35245f));rocket.setContentDescription("Actualizaciones");rocket.setLayoutParams(new LinearLayout.LayoutParams(MobileUi.dp(this,54),MobileUi.dp(this,54)));top.addView(rocket);
        LinearLayout titleColumn=new LinearLayout(this);titleColumn.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams titleLp=new LinearLayout.LayoutParams(0,-2,1);titleLp.leftMargin=MobileUi.dp(this,12);top.addView(titleColumn,titleLp);
        TextView title=MobileUi.text(titleColumn,"GOLDEN BALLOON",23);title.setTypeface(android.graphics.Typeface.create("sans-serif-black",0));
        TextView subtitle=MobileUi.text(titleColumn,"CENTRO DE ACTUALIZACIONES",11);subtitle.setTextColor(0xffc4b5fd);
        MobileUi.text(hero,"Descarga las nuevas compilaciones y revisa las novedades sin salir de la aplicación.",14).setTextColor(MobileUi.MUTED);
        LinearLayout features=GoldUi.panel(root);
        MobileUi.text(features,"Notas de V4.6",18).setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        note(features,R.drawable.ic_tab_network,"P2P online","Partida rápida global de 2–4 jugadores; requiere una URL HTTPS de señalización disponible y transporte de red compatible.");
        note(features,R.drawable.ic_tab_controller,"Multijugador local","Wi‑Fi Direct y Bluetooth siguen siendo opciones locales independientes.");
        note(features,R.drawable.ic_tab_settings,"Diseño premium","Tema oscuro, navegación lateral desplazable, animación de selección y trucos locales restringidos fuera de P2P.");
        note(features,R.drawable.ic_tab_update,"Compatibilidad de actualización","La actualización se instala sobre la app existente solo si el package y la firma coinciden. Usa la clave de publicación autorizada.");
        LinearLayout updater=GoldUi.panel(root);
        MobileUi.text(updater,"Buscar una nueva versión",18).setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        option(updater,"Buscar automáticamente cada 24 horas","auto",false);
        option(updater,"Descargar automáticamente solo con Wi‑Fi","wifi",true);
        option(updater,"Incluir releases experimentales","prereleases",true);
        status=MobileUi.text(updater,"Consultando estado del repositorio…",13);status.setTextColor(MobileUi.MUTED);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);updater.addView(progress);
        check=GoldUi.button(updater,"Buscar y descargar ahora",true,()->startCheck());
        install=GoldUi.button(updater,"Instalar actualización descargada",false,()->{try{UpdateManager.install(this);}catch(Exception e){status.setText(e.getMessage());}});
        GoldUi.button(root,"Volver al launcher",false,this::finish);
        refresh();
    }
    private void note(LinearLayout parent,int iconRes,String title,String body){
        LinearLayout card=MobileUi.card(this);card.setBackground(MobileUi.panel(this,MobileUi.BACK));
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.TOP);card.addView(row);
        ImageView glyph=new ImageView(this);glyph.setImageResource(iconRes);glyph.setColorFilter(MobileUi.ACCENT);glyph.setScaleType(ImageView.ScaleType.CENTER_INSIDE);glyph.setContentDescription(title);glyph.setLayoutParams(new LinearLayout.LayoutParams(MobileUi.dp(this,40),MobileUi.dp(this,42)));row.addView(glyph);
        LinearLayout text=new LinearLayout(this);text.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=MobileUi.dp(this,8);row.addView(text,lp);
        TextView h=MobileUi.text(text,title,15);h.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        MobileUi.text(text,body,12).setTextColor(MobileUi.MUTED);parent.addView(card,new LinearLayout.LayoutParams(-1,-2));
    }
    private void option(LinearLayout parent,String text,String key,boolean fallback){
        Switch s=new Switch(this);s.setText(text);s.setTextColor(MobileUi.TEXT);MobileUi.tintSwitch(s);s.setMinHeight(MobileUi.dp(this,45));s.setChecked(UpdateManager.prefs(this).getBoolean(key,fallback));parent.addView(s);
        s.setOnCheckedChangeListener((v,on)->{UpdateManager.prefs(this).edit().putBoolean(key,on).apply();UpdateManager.schedule(this);if(on&&key.equals("auto")&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},31);});
    }
    private void startCheck(){
        check.setEnabled(false);install.setEnabled(false);status.setText("Conectando a GitHub…");
        new Thread(()->{try{UpdateManager.check(getApplicationContext(),true,(s,p)->runOnUiThread(()->{if(!isFinishing()){status.setText(s);progress.setIndeterminate(p<0);if(p>=0)progress.setProgress(p);}}));}
            catch(Exception e){runOnUiThread(()->status.setText(e.getMessage()==null?"No se pudo comprobar la release.":e.getMessage()));}
            finally{runOnUiThread(()->{check.setEnabled(true);install.setEnabled(UpdateManager.apk(this).isFile());progress.setIndeterminate(false);});}},"GB-premium-update").start();
    }
    private void refresh(){UpdateManager.reconcile(this);status.setText(UpdateManager.prefs(this).getString("status","Repositorio oficial: "+ReleasePolicy.REPO));install.setEnabled(UpdateManager.apk(this).isFile()&&!UpdateManager.working.get());}
    @Override public void onResume(){super.onResume();visible=this;if(status!=null)refresh();}
    @Override public void onPause(){if(visible==this)visible=null;super.onPause();}
}
