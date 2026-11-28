package org.goldenballoon.mobile;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;
import android.view.Gravity;
import android.view.Window;
import android.graphics.Typeface;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.zip.*;

public final class LauncherActivity extends Activity {
    private static final int PICK_ROM = 10;
    private static final int PICK_SAVES = 11;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private TextView status;
    private Button play, select;
    private boolean busy;
    static native String nativeValidate(String path);
    static native String nativeRomBuild(String path);
    private ProgressBar bootProgress;
    private ProbeClient probe;
    private boolean forceSafe;
    // 0 = automatic, 1 = standard OpenGL ES, 2 = Super Lite.
    private int requestedProfile;
    private String lastFailure="";
    private boolean crashReportCreated;
    // Prevent a slow startup fingerprint read from overwriting a newer ROM import.
    private int romStatusGeneration;
    private File rom() { return new File(this.getFilesDir(), "game.rom"); }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        crashReportCreated=CrashDiagnostics.inspectPrevious(this);
        MobilePrefs themePrefs = new MobilePrefs(this); MobileUi.applyTheme(themePrefs);
        LinearLayout box = MobileUi.column(this); GoldUi.backdrop(box);
        // Keep system bars out of the content area (notably Android 15 edge-to-edge)
        // and constrain tablet layouts so lines and buttons do not stretch excessively.
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(0xff0f172a);
        FrameLayout viewport = new FrameLayout(this);
        int screenWidthDp = getResources().getConfiguration().screenWidthDp;
        int contentWidthDp = screenWidthDp >= 700 ? Math.min(760, screenWidthDp - 32) : -1;
        FrameLayout.LayoutParams boxParams = new FrameLayout.LayoutParams(
            contentWidthDp > 0 ? MobileUi.dp(this, contentWidthDp) : FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        viewport.addView(box, boxParams);
        scroll.addView(viewport, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        final int basePaddingLeft = box.getPaddingLeft();
        final int basePaddingTop = box.getPaddingTop();
        final int basePaddingRight = box.getPaddingRight();
        final int basePaddingBottom = box.getPaddingBottom();
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            int leftInset = insets.getSystemWindowInsetLeft();
            int topInset = insets.getSystemWindowInsetTop();
            int rightInset = insets.getSystemWindowInsetRight();
            int bottomInset = insets.getSystemWindowInsetBottom();
            // Include display cutouts and three-button/gesture navigation safe areas.
            box.setPadding(basePaddingLeft + leftInset, basePaddingTop + topInset,
                basePaddingRight + rightInset, basePaddingBottom + bottomInset);
            return insets.consumeSystemWindowInsets();
        });
        setContentView(scroll);
        scroll.post(scroll::requestApplyInsets);
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);box.addView(top);
        Button gear=GoldUi.button(top,"",false,this::launcherSettings);
        gear.setContentDescription("Abrir configuración del launcher");
        gear.setTooltipText("Configuración");
        gear.setLayoutParams(new LinearLayout.LayoutParams(MobileUi.dp(this,56),MobileUi.dp(this,56)));
        gear.setGravity(Gravity.CENTER);
        gear.setPadding(0,0,0,0);
        gear.setCompoundDrawablesWithIntrinsicBounds(null,getDrawable(R.drawable.ic_tab_settings),null,null);
        gear.setCompoundDrawablePadding(0);
        android.view.View logo=GoldUi.logo(this);logo.setContentDescription("Golden Balloon");box.addView(logo,new LinearLayout.LayoutParams(-1,MobileUi.dp(this,132)));
        TextView subtitle=MobileUi.text(box,"Tu carrera. Tus controles.\nP2P por Internet · Multijugador local nativo · Android "+android.os.Build.VERSION.RELEASE+" · ARM",16);subtitle.setGravity(android.view.Gravity.CENTER);subtitle.setTextColor(GoldUi.TEXT);
        play=GoldUi.button(box,"▶  INICIAR JUEGO",true,this::validateAndPlay);play.setTextSize(22);
        LinearLayout choices=GoldUi.panel(box);
        requestedProfile = readGraphicsProfile();
        Spinner profile=new Spinner(this);
        profile.setAdapter(MobileUi.choices(this,new String[]{"Gráficos · Automático","Gráficos · OpenGL normal","Gráficos · Super Lite"}));
        profile.setSelection(requestedProfile);
        profile.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> p){}
            public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int pos,long id){
                requestedProfile=Math.max(0,Math.min(2,pos));
                launcherPrefs().edit().putInt("graphicsProfile",requestedProfile).apply();
            }
        });
        choices.addView(profile);
        MobileUi.text(choices,"Automático ajusta el perfil a las capacidades detectadas. OpenGL normal conserva la calidad estándar. Super Lite prioriza memoria y estabilidad en dispositivos modestos.",14);

        // A visible, compact requirement card prevents unsupported or pirated-image
        // expectations before the user reaches the import picker.
        LinearLayout romRequirement = GoldUi.panel(box);
        LinearLayout romRequirementRow = new LinearLayout(this);
        romRequirementRow.setOrientation(LinearLayout.HORIZONTAL);
        romRequirementRow.setGravity(Gravity.TOP | Gravity.CENTER_VERTICAL);
        romRequirement.addView(romRequirementRow);
        ImageView romIcon = new ImageView(this);
        romIcon.setImageResource(R.drawable.ic_rom_requirement);
        romIcon.setColorFilter(MobileUi.ICON);
        romIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        romIcon.setContentDescription("Requisitos de ROM");
        LinearLayout.LayoutParams romIconLp = new LinearLayout.LayoutParams(
            MobileUi.dp(this,32), MobileUi.dp(this,36));
        romIconLp.rightMargin = MobileUi.dp(this,10);
        romRequirementRow.addView(romIcon, romIconLp);
        LinearLayout romCopy = new LinearLayout(this);
        romCopy.setOrientation(LinearLayout.VERTICAL);
        romRequirementRow.addView(romCopy, new LinearLayout.LayoutParams(0, -2, 1));
        TextView romTitle = MobileUi.text(romCopy,"ROM PROPIA Y VERSIONES ADMITIDAS",14);
        romTitle.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        romTitle.setTextColor(MobileUi.TEXT);
        romTitle.setPadding(0,MobileUi.dp(this,2),0,MobileUi.dp(this,3));
        TextView romDetails = MobileUi.text(romCopy,
            "Usa únicamente una ROM obtenida legalmente desde una copia que tengas derecho a usar conforme a la ley local. Golden Balloon no incluye ni distribuye ROMs.\n" +
            "Compatibles: US 1.0 (NTSC-U Rev 0), US 1.1 (NTSC-U Rev 1) y Europea 1.1 (PAL Rev 1), imagen limpia sin cabecera de exactamente 12 MiB (12.582.912 bytes), en .z64, .v64 o .n64.\n" +
            "Japón, Europea 1.0, otras revisiones y copias modificadas o dañadas no están admitidas. Los mods Legacy se aplican sobre la ROM US limpia y verificada que esté importada; un rom-base.json explícito debe coincidir con esa revisión. US 1.0 se limita a juego local/offline y mods compatibles; el multijugador por Internet sigue limitado a US 1.1 y Europea 1.1.", 12);
        romDetails.setTextColor(MobileUi.MUTED);
        romDetails.setLineSpacing(MobileUi.dp(this,2),1.0f);
        romDetails.setPadding(0,0,0,MobileUi.dp(this,2));

        LinearLayout actions=new LinearLayout(this);box.addView(actions);
        select=add(actions,"IMPORTAR ROM · .z64 / .v64 / .n64",()->{cancelAutoStart();Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(pick,PICK_ROM);});
        select.setCompoundDrawablesWithIntrinsicBounds(null,getDrawable(R.drawable.ic_tab_repository),null,null);
        select.setCompoundDrawablePadding(MobileUi.dp(this,3));
        Button updates=add(actions,"VERIFICAR ACTUALIZACIONES",()->{cancelAutoStart();startActivity(new Intent(this,UpdateActivity.class));});
        updates.setCompoundDrawablesWithIntrinsicBounds(null,getDrawable(R.drawable.ic_tab_update),null,null);
        updates.setCompoundDrawablePadding(MobileUi.dp(this,3));
        equalButtons(actions);
        Switch quickStart = new Switch(this);
        quickStart.setText("Inicio rápido · omitir logos y conservar música del título");
        quickStart.setTextColor(MobileUi.TEXT);
        MobileUi.tintSwitch(quickStart);
        quickStart.setMinHeight(MobileUi.dp(this, 48));
        quickStart.setChecked(themePrefs.flag("quickStart", false));
        box.addView(quickStart);
        quickStart.setOnCheckedChangeListener((button, enabled) -> {
            themePrefs.put("quickStart", enabled);
            try { themePrefs.save(); statusSafeSet("Inicio rápido " + (enabled ? "activado" : "desactivado") + ". La música nativa de la pantalla de título se conserva."); }
            catch (IOException ex) { statusSafeSet("No se pudo guardar Inicio rápido: " + ex.getMessage()); }
        });
        // Advanced recovery stays in the settings dialog; the launcher keeps one graphics selector.
        startup=new StartupPanel(this);box.addView(startup);status=startup.phase;bootProgress=startup.bar;
        romVersionIndicator=MobileUi.text(box,RomBuildInfo.indicator(null),13);
        romVersionIndicator.setTextColor(RomBuildInfo.indicatorColor(null));
        romVersionIndicator.setBackgroundColor(RomBuildInfo.indicatorBackground(null));
        int romIndicatorPadding=MobileUi.dp(this,8);
        romVersionIndicator.setPadding(romIndicatorPadding,romIndicatorPadding/2,romIndicatorPadding,romIndicatorPadding/2);
        refreshStoredRomStatus();
        cancelAuto=add(box,"Cancelar inicio automático",()->{cancelAutoStart();status.setText("Inicio automático cancelado. Puedes iniciar manualmente.");});cancelAuto.setVisibility(android.view.View.GONE);
        LinearLayout info=GoldUi.disclosure(box,"Información del sistema");
        systemInfo=MobileUi.text(info,"Android "+android.os.Build.VERSION.RELEASE+" · "+android.os.Build.MODEL+"\nABI: "+java.util.Arrays.toString(android.os.Build.SUPPORTED_ABIS)+"\nCPU: "+android.os.Build.HARDWARE+"\nGPU y GLES: se comprueban al iniciar; no se deducen del modelo.",14);
        MobileUi.text(info,"Requiere OpenGL ES 3.0 y ROM DKR US 1.0, US 1.1 o EU 1.1 limpia de 12 MiB. No se incluyen ROMs. Los mods Legacy usan la ROM limpia importada como base salvo que el paquete fije otra revisión en rom-base.json; en ese caso la huella debe coincidir. US 1.0 no está habilitada para el fingerprint de partidas online.\nMando: "+ControllerStatusView.describe(this),14);
        MobileUi.text(box,"HERRAMIENTAS",17).setTextColor(MobileUi.ICON);
        LinearLayout tools=new LinearLayout(this);box.addView(tools);
        add(tools,"Compartir registros",()->{cancelAutoStart();export(false);});
        add(tools,"Exportar partidas",()->{cancelAutoStart();export(true);});
        add(tools,"Importar partidas",()->{cancelAutoStart();Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(pick,PICK_SAVES);});
        equalButtons(tools);
        UpdateManager.reconcile(this);UpdateManager.schedule(this);
        autoHandled=state!=null&&state.getBoolean("autoHandled",false);
        refresh();
        boolean restartAfterContentChange = getIntent().getBooleanExtra("restartAfterContentChange", false);
        if (restartAfterContentChange) {
            // The native registry is process-scoped. After the scheduled process
            // restart, validate again and launch the game only when a ROM exists.
            autoHandled = true;
            launchHandler.post(this::awaitNativeExitThenLaunch);
        } else {
            showWelcomeIfNeeded();
            if(crashReportCreated) showCrashReportDialog();
        }
    }
    private void statusSafeSet(String message) { if (status != null) status.setText(message); }
    private final android.os.Handler launchHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private void awaitNativeExitThenLaunch() { awaitNativeExitThenLaunch(0); }
    private void awaitNativeExitThenLaunch(int attempt) {
        org.json.JSONObject previous = BootState.read(this);
        if (!BootState.alive(this, previous.optInt("pid", -1))) {
            if (rom().isFile()) validateAndPlay();
            else statusSafeSet("Los paquetes están instalados. Importa una ROM y pulsa INICIAR JUEGO para aplicarlos.");
            return;
        }
        // The native process is being asked to quit; polling in short increments is
        // faster and more reliable than assuming a fixed shutdown duration.
        if (attempt < 80) launchHandler.postDelayed(() -> awaitNativeExitThenLaunch(attempt + 1), 50L);
        else statusSafeSet("Los paquetes se guardaron, pero el motor sigue cerrándose. Vuelve a pulsar INICIAR JUEGO en unos segundos.");
    }
    private boolean autoHandled;
    private Button cancelAuto;
    private TextView systemInfo;
    private TextView romVersionIndicator;
    private StartupPanel startup;
    private void showWelcomeIfNeeded(){
        final long version;
        try{
            android.content.pm.PackageInfo info=getPackageManager().getPackageInfo(getPackageName(),0);
            version=android.os.Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;
        }catch(Exception e){return;}
        SharedPreferences notes=getSharedPreferences("gb-release-notes",MODE_PRIVATE);
        if(notes.getLong("shownVersionCode",0L)>=version)return;

        final Dialog dialog=new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout shell=MobileUi.column(this);
        shell.setPadding(MobileUi.dp(this,18),MobileUi.dp(this,16),MobileUi.dp(this,18),MobileUi.dp(this,16));
        shell.setBackground(MobileUi.panel(this,MobileUi.BACK));
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setOrientation(LinearLayout.HORIZONTAL);shell.addView(header);
        ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.ic_brand_gamepad);mark.setColorFilter(MobileUi.ACCENT);mark.setScaleType(ImageView.ScaleType.CENTER_INSIDE);mark.setPadding(MobileUi.dp(this,11),MobileUi.dp(this,11),MobileUi.dp(this,11),MobileUi.dp(this,11));mark.setContentDescription("Golden Balloon");mark.setLayoutParams(new LinearLayout.LayoutParams(MobileUi.dp(this,52),MobileUi.dp(this,52)));mark.setBackground(MobileUi.rounded(0xff35245f));header.addView(mark);
        LinearLayout heading=new LinearLayout(this);heading.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams headingLp=new LinearLayout.LayoutParams(0,-2,1);headingLp.leftMargin=MobileUi.dp(this,12);header.addView(heading,headingLp);
        TextView title=MobileUi.text(heading,"GOLDEN BALLOON",21);title.setTypeface(Typeface.create("sans-serif-black",0));
        TextView subtitle=MobileUi.text(heading,"PATCH29 · ROM US 1.0 · XDELTA POR BASE · MOTORES US 1.0/1.1",11);subtitle.setTextColor(0xffc4b5fd);
        TextView intro=MobileUi.text(shell,"PATCH29: se conserva la corrección del layout de magic codes v77/v80, se selecciona la base XDelta desde la ROM limpia importada y se muestra el estado de compatibilidad por revisión. El motor se elige después de verificar la huella completa.",14);intro.setTextColor(MobileUi.MUTED);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);LinearLayout.LayoutParams scrollLp=new LinearLayout.LayoutParams(-1,0,1);scrollLp.topMargin=MobileUi.dp(this,5);shell.addView(scroll,scrollLp);
        LinearLayout list=MobileUi.column(this);list.setPadding(MobileUi.dp(this,2),MobileUi.dp(this,2),MobileUi.dp(this,2),MobileUi.dp(this,8));scroll.addView(list);
        releaseCard(list,R.drawable.ic_tab_tricks,"Selección de personajes estable","Los selectores visuales se cierran antes de liberar los recursos de selección, evitando punteros obsoletos al cargar una pista.");
        releaseCard(list,R.drawable.ic_tab_network,"Internet y P2P","Se conserva la búsqueda rápida y la lista global; la compatibilidad real de Internet sigue dependiendo del servicio compartido y debe probarse entre dispositivos.");
        releaseCard(list,R.drawable.ic_tab_network,"Relay y latencia","Los candidatos de relay configurados se ordenan mediante latencia medida; disponibilidad y conexión entre redes requieren prueba real.");
        releaseCard(list,R.drawable.ic_tab_save,"Conexiones locales","Se mantiene LAN/hotspot, Wi-Fi Direct y Bluetooth. No se inventan códigos globales si el servicio no está comprobado.");
        releaseCard(list,R.drawable.ic_tab_controller,"Multijugador local","Wi‑Fi Direct y Bluetooth permanecen separados de P2P por Internet.");
        releaseCard(list,R.drawable.ic_tab_settings,"Interfaz premium","Menú lateral desplazable, animaciones de selección, acceso superior al launcher y controles descritos.");
        releaseCard(list,R.drawable.ic_tab_tricks,"Trucos locales","Acceso nativo a corredores extra compatibles y formas disponibles fuera del modo online.");
        releaseCard(list,R.drawable.ic_tab_tricks,"Cohete en tres fases","Sin efecto al estar parado; iluminación atenuada al despegar y turbo azul nativo al acelerar.");
        releaseCard(list,R.drawable.ic_tab_controller,"Pistas y acrobacias","Se conserva la física de aeroplano y la colisión de hovercraft en pistas de agua; R1 vuelve a llegar al solver nativo.");
        releaseCard(list,R.drawable.ic_tab_controller,"HUD ampliable","Importación JSON de perfiles con hasta 16 controles, máscaras de botones del juego y controles de tamaño/opacidad rápidos en el editor.");
        TextView caveat=MobileUi.text(list,"Importante: para jugar por Internet debes configurar el servidor HTTPS de señalización incluido. El transporte nativo utiliza relay con intento de UDP directo; los relays públicos son de terceros y no garantizan disponibilidad. Prueba con otro teléfono y otra red antes de considerar una carrera online estable.",12);
        caveat.setTextColor(0xfffcd34d);caveat.setBackground(MobileUi.rounded(0xff29263a));caveat.setPadding(MobileUi.dp(this,12),MobileUi.dp(this,8),MobileUi.dp(this,12),MobileUi.dp(this,8));
        MobileUi.button(shell,"Entendido · continuar",()->dialog.dismiss());
        dialog.setContentView(shell);dialog.setCancelable(true);dialog.setCanceledOnTouchOutside(true);
        dialog.setOnShowListener(d->{
            try{notes.edit().putLong("shownVersionCode",version).apply();}catch(RuntimeException ignored){}
            android.view.Window window=dialog.getWindow();if(window!=null)window.setBackgroundDrawableResource(android.R.color.transparent);
        });
        dialog.show();
        android.view.Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawableResource(android.R.color.transparent);android.util.DisplayMetrics dm=getResources().getDisplayMetrics();window.setLayout(Math.min(dm.widthPixels-MobileUi.dp(this,24),MobileUi.dp(this,620)),(int)(dm.heightPixels*.86f));}
    }
    private void releaseCard(LinearLayout parent,int iconRes,String title,String text){
        LinearLayout card=MobileUi.card(this);card.setBackground(MobileUi.panel(this,MobileUi.CARD));
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.TOP|Gravity.CENTER_VERTICAL);card.addView(row);
        ImageView icon=new ImageView(this);icon.setImageResource(iconRes);icon.setColorFilter(MobileUi.ACCENT);icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);icon.setContentDescription(title);icon.setLayoutParams(new LinearLayout.LayoutParams(MobileUi.dp(this,34),MobileUi.dp(this,38)));row.addView(icon);
        LinearLayout copy=new LinearLayout(this);copy.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams copyLp=new LinearLayout.LayoutParams(0,-2,1);copyLp.leftMargin=MobileUi.dp(this,8);row.addView(copy,copyLp);
        TextView h=MobileUi.text(copy,title,16);h.setTypeface(Typeface.create("sans-serif-medium",0));h.setTextColor(MobileUi.TEXT);
        TextView body=MobileUi.text(copy,text,13);body.setTextColor(MobileUi.MUTED);parent.addView(card,new LinearLayout.LayoutParams(-1,-2));
    }
    private SharedPreferences launcherPrefs(){return getSharedPreferences("launcher-v311",MODE_PRIVATE);}
    private int readGraphicsProfile(){
        SharedPreferences p=launcherPrefs();
        if(p.contains("graphicsProfile"))return Math.max(0,Math.min(2,p.getInt("graphicsProfile",0)));
        // V4.2 had separate renderer and performance selectors. Treat old renderer
        // values (including Vulkan=2) as OpenGL Auto; migrate old ultra-low mode to Super Lite.
        int legacy=p.getInt("profile",0);
        int migrated=legacy==2?2:0;
        p.edit().putInt("graphicsProfile",migrated).remove("renderer").apply();
        return migrated;
    }
    private void cancelAutoStart(){autoHandled=true;launchHandler.removeCallbacksAndMessages(null);if(cancelAuto!=null)cancelAuto.setVisibility(android.view.View.GONE);}
    private void scheduleAutoStart(){
        if(autoHandled)return;autoHandled=true;
        if(!launcherPrefs().getBoolean("autoStart",false)||!rom().isFile()||busy)return;
        org.json.JSONObject previous=BootState.read(this);
        if(previous.length()>0&&!previous.optBoolean("ready")){status.setText("Inicio automático pausado: el último arranque no se completó. Revisa los registros o usa el Super Lite.");return;}
        if(BootState.alive(this,previous.optInt("pid",-1)))return;
        cancelAuto.setVisibility(android.view.View.VISIBLE);
        launchHandler.post(new Runnable(){int seconds=3;public void run(){if(seconds==0){cancelAuto.setVisibility(android.view.View.GONE);validateAndPlay();return;}status.setText("Inicio automático en "+seconds+" s · puedes cancelarlo");seconds--;launchHandler.postDelayed(this,1000);}});
    }
    @Override protected void onPause(){cancelAutoStart();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle state){state.putBoolean("autoHandled",autoHandled);super.onSaveInstanceState(state);}

    private void equalButtons(LinearLayout row) {
        int widthDp = getResources().getConfiguration().screenWidthDp;
        // Two primary actions can share a row on ordinary phones; three utility
        // actions need a wider viewport. In compact/split-screen windows, stack them.
        int columns = row.getChildCount() >= 3 ? 3 : 2;
        boolean stack = widthDp < (columns == 3 ? 560 : 360);
        row.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        for (int i=0;i<row.getChildCount();i++) {
            android.view.View v=row.getChildAt(i);
            LinearLayout.LayoutParams lp = stack
                ? new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(MobileUi.dp(this,3),MobileUi.dp(this,5),MobileUi.dp(this,3),MobileUi.dp(this,5));
            v.setLayoutParams(lp);
            if (v instanceof TextView) {
                TextView t=(TextView)v;
                t.setTextSize(stack ? 14 : 12.5f);
                t.setSingleLine(false);
                t.setMaxLines(4);
                t.setEllipsize(null);
                t.setGravity(Gravity.CENTER);
                t.setPadding(MobileUi.dp(this,10),MobileUi.dp(this,8),MobileUi.dp(this,10),MobileUi.dp(this,8));
                t.setMinHeight(MobileUi.dp(this,stack ? 56 : 76));
            }
        }
    }
    private Button add(LinearLayout box, String text, Runnable action) {
        return GoldUi.button(box,text,false,action);
    }
    private void launcherSettings() {
        cancelAutoStart();
        MobilePrefs prefs=new MobilePrefs(this);
        MobileUi.applyTheme(prefs);
        LinearLayout box=MobileUi.column(this);box.setBackgroundColor(MobileUi.BACK);
        Switch automatic=new Switch(this);automatic.setText("Iniciar el juego al abrir el launcher");automatic.setTextColor(MobileUi.TEXT);MobileUi.tintSwitch(automatic);automatic.setChecked(launcherPrefs().getBoolean("autoStart",false));box.addView(automatic);
        MobileUi.text(box,"Desactivado por defecto. Requiere una ROM importada, permite cancelar durante 3 segundos y se pausa si el último inicio falló.",14);
        String[] keys={"fps","fullscreen","limiter"};
        String[] labels={"Mostrar FPS reales","Pantalla completa","Limitador de picos de audio"};
        for(int i=0;i<keys.length;i++) {
            final String key=keys[i];Switch s=new Switch(this);MobileUi.tintSwitch(s);s.setText(labels[i]);s.setTextColor(MobileUi.TEXT);
            s.setChecked(prefs.flag(key,i!=0));s.setOnCheckedChangeListener((b,v) -> prefs.put(key,v));box.addView(s);
        }
        MobileUi.text(box,"Los perfiles gráficos principales están en el launcher. Diagnóstico y registros se pueden exportar desde Herramientas.",14);
        add(box,"Reintentar inicio seguro (Super Lite)",()->{forceSafe=true;validateAndPlay();});
        new AlertDialog.Builder(this).setTitle(" Configuración").setView(box).setNegativeButton("Cancelar",null)
            .setPositiveButton("Guardar",(d,w) -> { try {prefs.save();launcherPrefs().edit().putBoolean("autoStart",automatic.isChecked()).apply();}catch(IOException ex){fail(ex);} }).show();
    }
    private void showRomStatus(String build) {
        if (romVersionIndicator == null) return;
        romVersionIndicator.setText(RomBuildInfo.indicator(build));
        romVersionIndicator.setTextColor(RomBuildInfo.indicatorColor(build));
        romVersionIndicator.setBackgroundColor(RomBuildInfo.indicatorBackground(build));
    }
    private void refreshStoredRomStatus() {
        final int request = ++romStatusGeneration;
        io.execute(() -> {
            String build = LegacyModManager.selectedRomBuild(LauncherActivity.this);
            runOnUiThread(() -> {
                if (request != romStatusGeneration || busy || isFinishing()) return;
                showRomStatus(build);
            });
        });
    }
    private void refresh() {
        play.setEnabled(!busy && rom().isFile()); select.setEnabled(!busy);
        if (!busy) status.setText(rom().isFile() ? "ROM importada. Lista para validar e iniciar." : "Selecciona tu ROM para comenzar.");
    }
    private void fail(Exception ex) { busy = false; refresh(); new AlertDialog.Builder(this).setTitle("No se pudo completar").setMessage(ex.getMessage()).setPositiveButton("Aceptar", null).show(); }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if(request==PICK_SAVES){
            if(result!=RESULT_OK||data==null||data.getData()==null)return;
            Uri saveUri=data.getData();busy=true;refresh();status.setText("Validando archivo de guardado…");
            io.execute(()->{
                try(InputStream in=getContentResolver().openInputStream(saveUri)){
                    if(in==null)throw new IOException("No se pudo leer el archivo seleccionado.");
                    String message=new SaveDataManager(this).importZip(in);
                    runOnUiThread(()->{busy=false;refresh();android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_LONG).show();});
                }catch(Exception ex){runOnUiThread(()->{busy=false;refresh();new AlertDialog.Builder(this).setTitle("No se pudo importar el guardado").setMessage(ex.getMessage()==null?ex.toString():ex.getMessage()).setPositiveButton("Aceptar",null).show();});}
            });
            return;
        }
        if (request != PICK_ROM || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData(); busy = true; romStatusGeneration++; refresh(); status.setText("Copiando y verificando la ROM…");
        io.execute(() -> {
            File temp = new File(this.getFilesDir(), "import.tmp");
            try {
                try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream out = new FileOutputStream(temp)) {
                    if (in == null) throw new IOException("No se pudo leer el documento.");
                    byte[] b = new byte[65536]; int n; long total = 0;
                    while ((n = in.read(b)) != -1) {
                        total += n; if (total > 12582912L) throw new IOException("La ROM supera 12 MiB. Selecciona el archivo sin ZIP.");
                        out.write(b, 0, n);
                    } out.getFD().sync();
                }
                runOnUiThread(()->{
                    android.os.Bundle args=new android.os.Bundle();args.putString("rom",temp.getAbsolutePath());args.putBoolean("graphics",false);
                    probe=new ProbeClient(this,args,new ProbeClient.Listener(){
                        public void stage(int p,String t){startup.update(p,t);}
                        public void failed(String t){temp.delete();fail(new IOException(t));}
                        public void done(android.os.Bundle data){String verifiedBuild=data.getString("romBuild", "");io.execute(()->{try{Files.move(temp.toPath(),rom().toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);runOnUiThread(()->{busy=false;bootProgress.setProgress(100);showRomStatus(verifiedBuild);refresh();});}catch(Exception e){runOnUiThread(()->fail(e));}});}
                    });probe.start();
                });
            } catch (Exception ex) { temp.delete(); runOnUiThread(() -> fail(ex)); }
        });
    }
    private void validateAndPlay() {
        cancelAutoStart();
        if(busy)return;
        if(!rom().isFile()){fail(new IOException("Primero importa tu ROM."));return;}
        org.json.JSONObject old=BootState.read(this);
        if(BootState.alive(this,old.optInt("pid",-1))){startActivity(new Intent(this,GameActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));return;}
        busy=true;refresh();bootProgress.setProgress(0);status.setText("Preparando comprobaciones…");
        android.os.Bundle args=new android.os.Bundle();args.putString("rom",rom().getAbsolutePath());args.putBoolean("graphics",true);args.putBoolean("safe",forceSafe||requestedProfile==2);args.putInt("profile",requestedProfile);
        probe=new ProbeClient(this,args,new ProbeClient.Listener(){
            public void stage(int p,String t){startup.update(p,t);BootState.write(LauncherActivity.this,t,p,0,false);}
            public void failed(String t){lastFailure=t;BootState.write(LauncherActivity.this,t,bootProgress.getProgress(),0,false);fail(new IOException(t));}
            public void done(android.os.Bundle data){
                int detected=data.getInt("tier",0);
                int tier=forceSafe||requestedProfile==2?2:(requestedProfile==1?0:detected);
                forceSafe=false;
                String profileName=requestedProfile==2?"Super Lite":requestedProfile==1?"OpenGL normal":(tier==2?"Automático · Super Lite":tier==1?"Automático · ligero":"Automático · estándar");
                String gpu=data.getString("gpu","OpenGL ES verificado");
                String romBuild=data.getString("romBuild", "");
                showRomStatus(romBuild);
                systemInfo.setText(RomBuildInfo.romLabel(romBuild)+"\n"+RomBuildInfo.engineLabel(romBuild)+"\n"+gpu+"\nMemoria disponible: "+data.getLong("available")/1048576+" MiB\nPerfil aplicado: "+profileName);
                status.setText(gpu+"\nPreparando el motor OpenGL ES…");
                BootState.write(LauncherActivity.this,"Comprobación OpenGL ES completada; preparando motor",48,0,false);
                busy=false;refresh();
                startActivity(new Intent(LauncherActivity.this,GameActivity.class)
                    .putExtra("automaticProfile",requestedProfile==0)
                    .putExtra("fpsCeiling",requestedProfile==1?60:data.getInt("fpsCeiling",30))
                    .putExtra("glesMinor",data.getInt("glesMinor",0))
                    .putExtra("glesDepth",data.getInt("glesDepth",16))
                    .putExtra("compatTier",tier)
                    .putExtra("profileName",profileName)
                    .putExtra("probeSummary",gpu));
            }
        });probe.start();
    }
    @Override protected void onResume(){super.onResume();if(status==null)return;
        if(CrashDiagnostics.inspectPrevious(this)) showCrashReportDialog();
        org.json.JSONObject state=BootState.read(this);
        if(state.length()>0&&!state.optBoolean("ready")&&!BootState.alive(this,state.optInt("pid",-1))){
            lastFailure="El último inicio no llegó a presentar una imagen. Última etapa: "+state.optString("phase","desconocida");status.setText(lastFailure+"\nPuedes reintentar con Super Lite o compartir los registros.");bootProgress.setProgress(state.optInt("progress"));
        }
        scheduleAutoStart();
    }
    private static final String TELEGRAM_INVITE = "https://t.me/+AFYCEa7Un2VlOWZh";

    private void showCrashReportDialog() {
        new AlertDialog.Builder(this)
            .setTitle("Golden Balloon se cerró inesperadamente")
            .setMessage(CrashDiagnostics.reportPreview(this, 5600) + "\n\nPuedes adjuntar el ZIP de registros en Telegram. Android solo proporciona el motivo exacto cuando el sistema lo conserva.")
            .setPositiveButton("Enviar registros a Telegram", (d,w) -> export(false, true))
            .setNegativeButton("Compartir registros…", (d,w) -> export(false, false))
            .setNeutralButton("Cerrar", (d,w) -> {})
            .show();
    }

    private void export(boolean saves) { export(saves, false); }
    private void export(boolean saves, boolean telegram) {
        io.execute(() -> {
            try {
                File dir = new File(getCacheDir(), "exports"); if (!dir.exists() && !dir.mkdirs()) throw new IOException("No se pudo crear la exportación.");
                File out = new File(dir, saves ? "goldenballoon-saves.zip" : "goldenballoon-logs.zip");
                if(saves){
                    try(FileOutputStream output=new FileOutputStream(out)){new SaveDataManager(this).exportZip(output);}
                }else{
                    try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out))) {
                        for (String n : new String[]{"session.log", "boot-state.json", "probe-report.txt", "crash-session.json", "crash-events.log", "crash-report-latest.txt", "crash-exception-latest.txt", "crash-native-trace.pb"}) zipFile(z, new File(this.getFilesDir(), n), n);
                    }
                }
                Uri uri = new Uri.Builder().scheme("content").authority(getPackageName()+".files").appendPath(out.getName()).build();
                runOnUiThread(() -> {
                    Intent send = new Intent(Intent.ACTION_SEND).setType("application/zip")
                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    send.setClipData(android.content.ClipData.newUri(getContentResolver(), "Golden Balloon logs", uri));
                    if (telegram && !saves) {
                        send.putExtra(Intent.EXTRA_TEXT, "Diagnóstico Golden Balloon V4.6\nDispositivo: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL +
                            " · Android " + android.os.Build.VERSION.RELEASE + "\nCanal de soporte: " + TELEGRAM_INVITE +
                            "\nAdjunto el ZIP de diagnóstico. Incluye información técnica del dispositivo y del proceso.");
                        send.setPackage("org.telegram.messenger");
                        try { startActivity(send); }
                        catch (ActivityNotFoundException ex) {
                            Toast.makeText(this, "Telegram no está disponible. Abre el canal y usa Compartir registros para adjuntar el ZIP.", Toast.LENGTH_LONG).show();
                            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_INVITE))); }
                            catch (ActivityNotFoundException ignored) { startActivity(Intent.createChooser(send.setPackage(null), "Compartir registros")); }
                        }
                    } else {
                        startActivity(Intent.createChooser(send, saves ? "Exportar partidas" : "Compartir registros"));
                    }
                });
            } catch (Exception ex) { runOnUiThread(() -> fail(ex)); }
        });
    }
    private void zipDir(ZipOutputStream z, File dir, String prefix) throws IOException {
        File[] files = dir.listFiles(); if (files == null) return;
        for (File f : files) { if (f.isDirectory()) zipDir(z,f,prefix+f.getName()+"/"); else zipFile(z,f,prefix+f.getName()); }
    }
    private void zipFile(ZipOutputStream z, File f, String name) throws IOException {
        if (!f.isFile()) return; z.putNextEntry(new ZipEntry(name));
        try (InputStream in = new FileInputStream(f)) { byte[] b = new byte[65536]; int n; while ((n=in.read(b)) != -1) z.write(b,0,n); } z.closeEntry();
    }
    @Override protected void onDestroy() { cancelAutoStart();if(probe!=null)probe.close();io.shutdown(); super.onDestroy(); }
}
