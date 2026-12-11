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
    private static final int SCAN_ROM_FOLDER = 12;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private TextView status;
    private LinearLayout romScanPanel, romVersionChips, romScanList;
    private TextView romScanSummary;
    private final java.util.List<RomCandidate> romCandidates=new java.util.ArrayList<>();
    private static final class RomCandidate {
        final String name; final Uri uri; final String build;
        RomCandidate(String name,Uri uri,String build){this.name=name;this.uri=uri;this.build=build;}
    }
    private Button play, select;
    private boolean busy;
    static native String nativeValidate(String path);
    static native String nativeRomBuild(String path);
    private ProgressBar bootProgress;
    private ProbeClient probe;
    private boolean forceSafe;
    // 0 = automatic, 1 = standard OpenGL ES, 2 = Super Lite, 3 = gama baja.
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
        profile.setAdapter(MobileUi.choices(this,new String[]{"Gráficos · Automático","Gráficos · OpenGL normal","Gráficos · Super Lite","Gráficos para gama baja"}));
        profile.setSelection(requestedProfile);
        profile.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> p){}
            public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int pos,long id){
                requestedProfile=Math.max(0,Math.min(3,pos));
                launcherPrefs().edit().putInt("graphicsProfile",requestedProfile).apply();
            }
        });
        choices.addView(profile);
        MobileUi.text(choices,"Automático ajusta el perfil a las capacidades detectadas. OpenGL normal conserva la calidad estándar. Super Lite prioriza memoria y estabilidad en dispositivos modestos. Gráficos para gama baja es el perfil más ligero y pixelado: pensado para dispositivos reales de gama baja (32 bits, 2 GB de RAM y GPU débil).",14);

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
        TextView romTitle = MobileUi.text(romCopy,"NECESITAS TU COPIA LEGÍTIMA DE CONSOLA",14);
        romTitle.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        romTitle.setTextColor(MobileUi.TEXT);
        romTitle.setPadding(0,MobileUi.dp(this,2),0,MobileUi.dp(this,3));
        TextView romDetails = MobileUi.text(romCopy,
            "Golden Balloon no incluye ni distribuye ROMs. Necesitas una copia legítima de tu propia consola: la imagen extraída de tu cartucho original de Nintendo 64, de la versión que quieras usar. Sin tu copia legítima de esa versión, esa versión no se puede jugar ni usar como base de mods.\n" +
            "Versiones admitidas de tu copia legítima: US 1.0 (NTSC-U Rev 0), US 1.1 (NTSC-U Rev 1) y Europea 1.1 (PAL Rev 1), imagen limpia sin cabecera de exactamente 12 MiB (12.582.912 bytes), en .z64, .v64 o .n64. Cada versión que importes o encuentres escaneando queda guardada en tu biblioteca de ROMs.\n" +
            "Japón, Europea 1.0, otras revisiones y copias modificadas o dañadas no están admitidas. Los mods Legacy se aplican sobre la copia legítima limpia y verificada de la versión exacta que declara cada mod. US 1.0 se limita a juego local/offline y mods compatibles; el multijugador por Internet sigue limitado a US 1.1 y Europea 1.1.", 12);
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
        Button scanRom=GoldUi.button(box,"🔎  BUSCAR ROM EN EL ALMACENAMIENTO",false,()->{
            cancelAutoStart();
            Intent tree=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            try{startActivityForResult(tree,SCAN_ROM_FOLDER);}
            catch(android.content.ActivityNotFoundException ex){statusSafeSet("No hay un selector de carpetas disponible.");}
        });
        scanRom.setTextSize(14);
        MobileUi.text(box,"Elige la carpeta donde guardas la copia legítima extraída de tu consola (por ejemplo Descargas). Se buscan archivos .z64/.v64/.n64 de 12 MiB y cada uno se identifica por su huella: US 1.0, US 1.1 o Europea 1.1. Luego eliges la versión que quieras usar.",12).setTextColor(MobileUi.MUTED);
        romScanPanel=GoldUi.panel(box);
        romScanPanel.setVisibility(android.view.View.GONE);
        TextView scanTitle=MobileUi.text(romScanPanel,"ROMs encontradas · elige versión",15);
        scanTitle.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        romVersionChips=new LinearLayout(this);romVersionChips.setOrientation(LinearLayout.HORIZONTAL);
        romScanPanel.addView(romVersionChips,new LinearLayout.LayoutParams(-1,-2));
        romScanSummary=MobileUi.text(romScanPanel,"",12);romScanSummary.setTextColor(MobileUi.MUTED);
        romScanList=MobileUi.column(this);romScanList.setPadding(0,0,0,0);
        romScanPanel.addView(romScanList,new LinearLayout.LayoutParams(-1,-2));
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
        if(p.contains("graphicsProfile"))return Math.max(0,Math.min(3,p.getInt("graphicsProfile",0)));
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
            LegacyModManager.storeRomInLibrary(LauncherActivity.this,rom(),LegacyModManager.identifyCleanRom(rom()));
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
        if(request==SCAN_ROM_FOLDER){
            if(result!=RESULT_OK||data==null||data.getData()==null)return;
            scanRomTree(data.getData());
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
                        public void done(android.os.Bundle data){String verifiedBuild=data.getString("romBuild", "");io.execute(()->{try{Files.move(temp.toPath(),rom().toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);LegacyModManager.storeRomInLibrary(LauncherActivity.this,rom(),LegacyModManager.identifyCleanRom(rom()));runOnUiThread(()->{busy=false;bootProgress.setProgress(100);showRomStatus(verifiedBuild);refresh();});}catch(Exception e){runOnUiThread(()->fail(e));}});}
                    });probe.start();
                });
            } catch (Exception ex) { temp.delete(); runOnUiThread(() -> fail(ex)); }
        });
    }
    /** Walk the picked folder, fingerprint every 12 MiB ROM candidate. */
    private void scanRomTree(Uri treeUri){
        busy=true;refresh();statusSafeSet("Buscando ROMs en la carpeta elegida…");
        if(romScanPanel!=null){romScanPanel.setVisibility(android.view.View.VISIBLE);
            romScanSummary.setText("Escaneando y verificando huellas…");romScanList.removeAllViews();romVersionChips.removeAllViews();}
        io.execute(()->{
            java.util.List<RomCandidate> found=new java.util.ArrayList<>();
            try{
                String rootId=android.provider.DocumentsContract.getTreeDocumentId(treeUri);
                scanRomChildren(treeUri,rootId,0,found);
            }catch(Exception ignored){}
            runOnUiThread(()->{
                busy=false;refresh();
                romCandidates.clear();romCandidates.addAll(found);
                renderRomScanResults();
                long admitted=0;for(RomCandidate c:found)if(c.build!=null)admitted++;
                statusSafeSet(found.isEmpty()
                    ? "No se encontraron ROMs .z64/.v64/.n64 de 12 MiB en esa carpeta."
                    : "ROMs encontradas: "+found.size()+" · versiones admitidas: "+admitted+". Elige la versión que quieras usar.");
            });
        });
    }

    private void scanRomChildren(Uri treeUri,String parentId,int depth,java.util.List<RomCandidate> found){
        if(depth>5||found.size()>=40)return;
        Uri children=android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri,parentId);
        String[] columns={android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
            android.provider.DocumentsContract.Document.COLUMN_SIZE};
        try(android.database.Cursor c=getContentResolver().query(children,columns,null,null,null)){
            if(c==null)return;
            while(c.moveToNext()&&found.size()<40){
                String docId=c.getString(0);String name=c.getString(1);String mime=c.getString(2);
                long size=c.isNull(3)?-1L:c.getLong(3);
                if(docId==null||name==null)continue;
                if(android.provider.DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)){
                    scanRomChildren(treeUri,docId,depth+1,found);
                }else{
                    String lower=name.toLowerCase(java.util.Locale.ROOT);
                    boolean romName=lower.endsWith(".z64")||lower.endsWith(".v64")||lower.endsWith(".n64");
                    if(!romName)continue;
                    if(size>0&&size!=12582912L)continue;
                    Uri docUri=android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri,docId);
                    String build=identifyRomDocument(docUri);
                    found.add(new RomCandidate(name,docUri,build));
                }
            }
        }catch(RuntimeException ignored){}
    }

    /** Copy a candidate to cache and fingerprint it; null build = not admitted. */
    private String identifyRomDocument(Uri uri){
        File temp=new File(getCacheDir(),"rom-scan.tmp");
        try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(temp)){
            if(in==null)return null;
            byte[] b=new byte[65536];int n;long total=0;
            while((n=in.read(b))!=-1){total+=n;if(total>12582912L)return null;out.write(b,0,n);}
            out.getFD().sync();
            if(total!=12582912L)return null;
            String build=LegacyModManager.identifyCleanRom(temp);
            if(build!=null)LegacyModManager.storeRomInLibrary(this,temp,build);
            return build;
        }catch(IOException ex){return null;}
        finally{temp.delete();}
    }

    private String romBuildShortLabel(String build){
        if(RomBuildInfo.US10.equals(build))return "US 1.0";
        if(RomBuildInfo.US11.equals(build))return "US 1.1";
        if(RomBuildInfo.EU11.equals(build))return "EU 1.1";
        return "No admitida";
    }

    /** Version selector chips + one row per ROM found in storage. */
    private void renderRomScanResults(){
        if(romScanPanel==null)return;
        romScanPanel.setVisibility(android.view.View.VISIBLE);
        romVersionChips.removeAllViews();romScanList.removeAllViews();
        String currentBuild=LegacyModManager.selectedRomBuild(this);
        String[] builds={RomBuildInfo.US10,RomBuildInfo.US11,RomBuildInfo.EU11};
        java.util.Set<String> stored=LegacyModManager.storedRomBuilds(this);
        for(String build:builds){
            RomCandidate first=null;int count=0;
            for(RomCandidate c:romCandidates)if(build.equals(c.build)){count++;if(first==null)first=c;}
            final RomCandidate target=first;
            boolean inLibrary=stored.contains(build);
            boolean isCurrent=build.equals(currentBuild)&&rom().isFile();
            Button chip=new Button(this);chip.setAllCaps(false);
            chip.setText(romBuildShortLabel(build)+(count>0?" · "+count:inLibrary?" · guardada":" · —")+(isCurrent?" ✓":""));
            chip.setTextSize(12);chip.setMinWidth(0);chip.setMinimumWidth(0);chip.setMinHeight(0);chip.setElevation(0);
            chip.setGravity(Gravity.CENTER);
            boolean selectable=target!=null||inLibrary;
            chip.setBackground(MobileUi.rounded(isCurrent?MobileUi.ACCENT:selectable?MobileUi.CARD:0xff141c2b));
            chip.setTextColor(isCurrent?MobileUi.BACK:selectable?MobileUi.TEXT:MobileUi.MUTED);
            chip.setEnabled(selectable&&!isCurrent);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,MobileUi.dp(this,42),1);
            lp.leftMargin=MobileUi.dp(this,2);lp.rightMargin=MobileUi.dp(this,2);
            chip.setLayoutParams(lp);
            MobileUi.pressable(chip);
            if(target!=null)chip.setOnClickListener(v->selectScannedRom(target));
            else if(inLibrary)chip.setOnClickListener(v->selectLibraryRom(build));
            romVersionChips.addView(chip);
        }
        long admitted=0;for(RomCandidate c:romCandidates)if(c.build!=null)admitted++;
        romScanSummary.setText(romCandidates.isEmpty()
            ? "Sin ROMs de 12 MiB en esa carpeta. Prueba con la carpeta donde guardas tus copias."
            : "Encontradas "+romCandidates.size()+" · admitidas "+admitted+" · en uso: "
                +(rom().isFile()?RomBuildInfo.romLabel(currentBuild):"ninguna todavía")
                +". Toca una versión o «Usar esta ROM».");
        int index=0;
        for(RomCandidate candidate:romCandidates){
            LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            romScanList.addView(row,new LinearLayout.LayoutParams(-1,-2));
            LinearLayout details=MobileUi.column(this);details.setPadding(0,MobileUi.dp(this,4),MobileUi.dp(this,8),MobileUi.dp(this,4));
            row.addView(details,new LinearLayout.LayoutParams(0,-2,1f));
            TextView name=MobileUi.text(details,candidate.name,13);
            name.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            name.setPadding(0,0,0,0);
            TextView badge=MobileUi.text(details,candidate.build!=null
                ? "✓ "+RomBuildInfo.romLabel(candidate.build)
                : "✕ No es una ROM limpia admitida (US 1.0 / US 1.1 / EU 1.1 de 12 MiB)",11);
            badge.setPadding(0,0,0,0);
            badge.setTextColor(candidate.build!=null?0xff86efac:0xffffb4b4);
            Button use=GoldUi.button(row,candidate.build!=null?"Usar esta ROM":"No admitida",candidate.build!=null,
                ()->selectScannedRom(candidate));
            use.setTextSize(11);use.setMinWidth(0);use.setMinimumWidth(0);
            use.setLayoutParams(new LinearLayout.LayoutParams(MobileUi.dp(this,118),MobileUi.dp(this,44)));
            use.setEnabled(candidate.build!=null);
            MobileUi.enter(row,index++);
        }
        MobileUi.enter(romScanPanel,0);
    }

    /** Make a scanned ROM the active game.rom (original file untouched). */
    private void selectScannedRom(RomCandidate candidate){
        if(candidate==null||candidate.build==null||busy)return;
        cancelAutoStart();busy=true;romStatusGeneration++;refresh();
        statusSafeSet("Copiando y verificando "+candidate.name+"…");
        io.execute(()->{
            File temp=new File(getFilesDir(),"import.tmp");
            try{
                try(InputStream in=getContentResolver().openInputStream(candidate.uri);
                    FileOutputStream out=new FileOutputStream(temp)){
                    if(in==null)throw new IOException("No se pudo leer la ROM elegida.");
                    byte[] b=new byte[65536];int n;long total=0;
                    while((n=in.read(b))!=-1){total+=n;if(total>12582912L)throw new IOException("La ROM supera 12 MiB.");out.write(b,0,n);}
                    out.getFD().sync();
                    if(total!=12582912L)throw new IOException("La ROM no mide exactamente 12 MiB.");
                }
                String build=LegacyModManager.identifyCleanRom(temp);
                if(build==null)throw new IOException("La huella no coincide con US 1.0, US 1.1 ni EU 1.1 limpias.");
                Files.move(temp.toPath(),rom().toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                LegacyModManager.storeRomInLibrary(this,rom(),build);
                boolean legacyWasActive=LegacyModManager.activeRom(this)!=null;
                if(legacyWasActive)LegacyModManager.deactivate(this);
                runOnUiThread(()->{
                    busy=false;showRomStatus(build);refresh();renderRomScanResults();
                    statusSafeSet("ROM activa: "+RomBuildInfo.romLabel(build)
                        +(legacyWasActive?" · Legacy desactivado al cambiar de ROM base.":"")
                        +" Pulsa INICIAR JUEGO.");
                });
            }catch(Exception ex){
                temp.delete();
                runOnUiThread(()->fail(ex));
            }
        });
    }

    /** Activate a ROM version already kept in the library. */
    private void selectLibraryRom(String build){
        if(busy)return;
        cancelAutoStart();busy=true;romStatusGeneration++;refresh();
        statusSafeSet("Activando ROM "+romBuildShortLabel(build)+" desde la biblioteca…");
        io.execute(()->{
            try{
                File library=LegacyModManager.libraryRom(this,build);
                if(library==null)throw new IOException("Esa versión ya no está verificada en la biblioteca; vuelve a buscarla en el almacenamiento.");
                File temp=new File(getFilesDir(),"import.tmp");
                try(InputStream in=new FileInputStream(library);FileOutputStream out=new FileOutputStream(temp)){
                    byte[] b=new byte[65536];int n;
                    while((n=in.read(b))!=-1)out.write(b,0,n);
                    out.getFD().sync();
                }
                if(!build.equals(LegacyModManager.identifyCleanRom(temp))){temp.delete();throw new IOException("La copia guardada no superó la verificación de huella.");}
                Files.move(temp.toPath(),rom().toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                boolean legacyWasActive=LegacyModManager.activeRom(this)!=null;
                if(legacyWasActive)LegacyModManager.deactivate(this);
                runOnUiThread(()->{
                    busy=false;showRomStatus(build);refresh();renderRomScanResults();
                    statusSafeSet("ROM activa: "+RomBuildInfo.romLabel(build)
                        +(legacyWasActive?" · Legacy desactivado al cambiar de ROM base.":"")
                        +" Pulsa INICIAR JUEGO.");
                });
            }catch(Exception ex){
                runOnUiThread(()->fail(ex));
            }
        });
    }

    private void validateAndPlay() {
        cancelAutoStart();
        if(busy)return;
        if(!rom().isFile()){fail(new IOException("Primero importa tu ROM."));return;}
        org.json.JSONObject old=BootState.read(this);
        if(BootState.alive(this,old.optInt("pid",-1))){startActivity(new Intent(this,GameActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));return;}
        busy=true;refresh();bootProgress.setProgress(0);status.setText("Preparando comprobaciones…");
        android.os.Bundle args=new android.os.Bundle();args.putString("rom",rom().getAbsolutePath());args.putBoolean("graphics",true);args.putBoolean("safe",forceSafe||requestedProfile>=2);args.putInt("profile",requestedProfile);
        probe=new ProbeClient(this,args,new ProbeClient.Listener(){
            public void stage(int p,String t){startup.update(p,t);BootState.write(LauncherActivity.this,t,p,0,false);}
            public void failed(String t){lastFailure=t;BootState.write(LauncherActivity.this,t,bootProgress.getProgress(),0,false);fail(new IOException(t));}
            public void done(android.os.Bundle data){
                int detected=data.getInt("tier",0);
                int tier=requestedProfile==3?3:(forceSafe||requestedProfile==2?2:(requestedProfile==1?0:detected));
                forceSafe=false;
                String profileName=requestedProfile==3?"Gráficos para gama baja":requestedProfile==2?"Super Lite":requestedProfile==1?"OpenGL normal":(tier==2?"Automático · Super Lite":tier==1?"Automático · ligero":"Automático · estándar");
                String gpu=data.getString("gpu","OpenGL ES verificado");
                String romBuild=data.getString("romBuild", "");
                showRomStatus(romBuild);
                systemInfo.setText(RomBuildInfo.romLabel(romBuild)+"\n"+RomBuildInfo.engineLabel(romBuild)+"\n"+gpu+"\nMemoria disponible: "+data.getLong("available")/1048576+" MiB\nPerfil aplicado: "+profileName);
                status.setText(gpu+"\nPreparando el motor OpenGL ES…");
                BootState.write(LauncherActivity.this,"Comprobación OpenGL ES completada; preparando motor",48,0,false);
                if(requestedProfile==3)applyLowEndVideoConfig();
                busy=false;refresh();
                startActivity(new Intent(LauncherActivity.this,GameActivity.class)
                    .putExtra("automaticProfile",requestedProfile==0)
                    .putExtra("fpsCeiling",requestedProfile==3?30:requestedProfile==1?60:data.getInt("fpsCeiling",30))
                    .putExtra("glesMinor",data.getInt("glesMinor",0))
                    .putExtra("glesDepth",data.getInt("glesDepth",16))
                    .putExtra("compatTier",tier)
                    .putExtra("profileName",profileName)
                    .putExtra("probeSummary",gpu));
            }
        });probe.start();
    }
    /**
     * "Gráficos para gama baja" rendering optimization, written into the
     * engine's video.ini before it starts so a real low-end device (32-bit,
     * 2 GB RAM, weak GPU) never renders the heavy path even once: minimum
     * internal scale, classic 4:3 (far fewer pixels than widescreen), no
     * MSAA/effects/interpolation/shadows, reduced draw distance, 30 FPS.
     * Only the listed keys change; every other setting is preserved.
     */
    private void applyLowEndVideoConfig(){
        String[][] values={
            {"Video","Mode","pure"},{"Video","Aspect","4:3"},{"Video","RenderScale","0.5"},
            {"Video","MSAA","0"},{"Video","AnisotropicFiltering","1"},{"Video","Mipmaps","0"},
            {"Video","RemasterFX","0"},{"Video","WorldShadows","off"},{"Video","HighResolutionText","0"},
            {"Video","WidescreenHUD","0"},{"Video","FrameLimit","30"},{"Video","MotionSmoothing","off"},
            {"Enhancements","DrawDistance","70"},{"Enhancements","LodBias","0"}};
        File ini=new File(getFilesDir(),"video.ini");
        try{
            java.util.List<String> lines=new java.util.ArrayList<>();
            if(ini.isFile())lines.addAll(Files.readAllLines(ini.toPath(),java.nio.charset.StandardCharsets.UTF_8));
            java.util.Set<String> done=new java.util.HashSet<>();
            String section="";
            for(int i=0;i<lines.size();i++){
                String trimmed=lines.get(i).trim();
                if(trimmed.startsWith("[")&&trimmed.contains("]")){
                    section=trimmed.substring(1,trimmed.indexOf(']')).trim();
                    continue;
                }
                int eq=trimmed.indexOf('=');
                if(eq<=0)continue;
                String key=trimmed.substring(0,eq).trim();
                for(String[] v:values){
                    if(v[0].equals(section)&&v[1].equals(key)){
                        lines.set(i,v[1]+"="+v[2]);
                        done.add(v[0]+"."+v[1]);
                    }
                }
            }
            String currentSection=null;
            for(String[] v:values){
                if(done.contains(v[0]+"."+v[1]))continue;
                if(!v[0].equals(currentSection)){lines.add("["+v[0]+"]");currentSection=v[0];}
                lines.add(v[1]+"="+v[2]);
            }
            File tmp=new File(getFilesDir(),"video.ini.gb-tmp");
            Files.write(tmp.toPath(),lines,java.nio.charset.StandardCharsets.UTF_8);
            Files.move(tmp.toPath(),ini.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(Exception ignored){}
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

    /** Modern crash-report sheet: summary first, full internal log below. */
    private void showCrashReportDialog() {
        Dialog dialog=new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root=MobileUi.column(this);
        root.setBackground(MobileUi.panel(this,MobileUi.BACK));
        root.setPadding(MobileUi.dp(this,18),MobileUi.dp(this,16),MobileUi.dp(this,18),MobileUi.dp(this,14));
        TextView title=MobileUi.text(root,"⚠  Golden Balloon se cerró inesperadamente",19);
        title.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));
        title.setTextColor(0xffffb4b4);title.setPadding(0,0,0,MobileUi.dp(this,2));
        TextView subtitle=MobileUi.text(root,"Informe interno de diagnóstico · se guarda solo en la app y el próximo cierre lo reemplaza. No se crea ningún archivo en Descargas.",12);
        subtitle.setTextColor(MobileUi.MUTED);subtitle.setPadding(0,0,0,MobileUi.dp(this,10));
        LinearLayout card=GoldUi.panel(root);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        TextView report=new TextView(this);
        report.setText(CrashDiagnostics.reportPreview(this,12000));
        report.setTextColor(MobileUi.TEXT);report.setTextSize(11);
        report.setTypeface(Typeface.MONOSPACE);
        report.setTextIsSelectable(true);
        scroll.addView(report,new ScrollView.LayoutParams(-1,-2));
        card.addView(scroll,new LinearLayout.LayoutParams(-1,MobileUi.dp(this,300)));
        TextView hint=MobileUi.text(root,"Al compartir se incluye el ZIP completo: renderizado/GPU, rendimiento, eventos, cierre y glitches. Android solo proporciona el motivo exacto cuando el sistema lo conserva.",11);
        hint.setTextColor(MobileUi.MUTED);hint.setPadding(0,MobileUi.dp(this,8),0,MobileUi.dp(this,10));
        LinearLayout actions=new LinearLayout(this);actions.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(actions,new LinearLayout.LayoutParams(-1,-2));
        Button telegram=GoldUi.button(actions,"Enviar a Telegram",true,()->{dialog.dismiss();export(false,true);});
        telegram.setTextSize(13);
        Button share=GoldUi.button(actions,"Compartir registros…",false,()->{dialog.dismiss();export(false,false);});
        share.setTextSize(13);
        Button close=GoldUi.button(actions,"Cerrar",false,dialog::dismiss);
        close.setTextSize(13);
        equalButtons(actions);
        dialog.setContentView(root);
        if(dialog.getWindow()!=null){
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            int w=(int)(getResources().getDisplayMetrics().widthPixels*0.94f);
            dialog.getWindow().setLayout(w,-2);
        }
        dialog.show();
        MobileUi.enter(root,0);
    }

    /** Render / performance / close / glitch summary bundled into the log ZIP. */
    private String performanceSummary(){
        StringBuilder out=new StringBuilder();
        out.append("Golden Balloon — resumen de renderizado, rendimiento y cierre\n");
        out.append("Generado: ").append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z",java.util.Locale.ROOT).format(new java.util.Date())).append('\n');
        out.append("Versión: V4.9 (versionCode 40900)\n");
        out.append("Dispositivo: ").append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL)
           .append(" · Android ").append(android.os.Build.VERSION.RELEASE).append(" / API ").append(android.os.Build.VERSION.SDK_INT).append('\n');
        String[] profiles={"Automático","OpenGL normal","Super Lite","Gráficos para gama baja"};
        out.append("Perfil gráfico elegido: ").append(profiles[Math.max(0,Math.min(3,requestedProfile))]).append('\n');
        android.util.DisplayMetrics dm=getResources().getDisplayMetrics();
        out.append("Pantalla: ").append(dm.widthPixels).append('x').append(dm.heightPixels)
           .append(" · densidad ").append(dm.densityDpi).append(" dpi\n");
        try{
            android.view.Display display=getWindowManager().getDefaultDisplay();
            out.append("Refresco de pantalla: ").append(String.format(java.util.Locale.ROOT,"%.1f",display.getRefreshRate())).append(" Hz\n");
        }catch(Exception ignored){}
        android.app.ActivityManager am=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
        if(am!=null){
            android.app.ActivityManager.MemoryInfo mi=new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            out.append("Memoria total: ").append(mi.totalMem/1048576L).append(" MiB · disponible: ")
               .append(mi.availMem/1048576L).append(" MiB · presión baja: ").append(mi.lowMemory).append('\n');
            out.append("Heap Java máximo: ").append(Runtime.getRuntime().maxMemory()/1048576L).append(" MiB\n");
        }
        String build=LegacyModManager.selectedRomBuild(this);
        out.append("ROM activa: ").append(rom().isFile()?RomBuildInfo.romLabel(build):"ninguna").append('\n');
        out.append("ROMs en biblioteca: ").append(LegacyModManager.storedRomBuilds(this)).append('\n');
        out.append("Legacy activo: ").append(LegacyModManager.activeRom(this)!=null).append('\n');
        out.append("\n— Renderizado/GPU (probe) —\n");
        appendFileTail(out,new File(getFilesDir(),"probe-report.txt"),4000);
        out.append("\n— Última sesión del motor (cola de session.log: FPS, glitches, cierre) —\n");
        appendFileTail(out,new File(getFilesDir(),"session.log"),12000);
        out.append("\n— Eventos de cierre/glitch —\n");
        appendFileTail(out,new File(getFilesDir(),"crash-events.log"),6000);
        return out.toString();
    }

    private void appendFileTail(StringBuilder out,File file,int maxChars){
        if(!file.isFile()){out.append("(sin datos todavía)\n");return;}
        try{
            byte[] bytes=Files.readAllBytes(file.toPath());
            String text=new String(bytes,java.nio.charset.StandardCharsets.UTF_8);
            if(text.length()>maxChars)text="…(recortado)…\n"+text.substring(text.length()-maxChars);
            out.append(text);
            if(!text.endsWith("\n"))out.append('\n');
        }catch(Exception ex){out.append("(no se pudo leer: ").append(ex.getMessage()).append(")\n");}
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
                        z.putNextEntry(new ZipEntry("rendimiento-render-cierre.txt"));
                        z.write(performanceSummary().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        z.closeEntry();
                        for (String n : new String[]{"session.log", "boot-state.json", "probe-report.txt", "crash-session.json", "crash-events.log", "crash-report-latest.txt", "crash-exception-latest.txt", "crash-native-trace.pb"}) zipFile(z, new File(this.getFilesDir(), n), n);
                    }
                }
                Uri uri = new Uri.Builder().scheme("content").authority(getPackageName()+".files").appendPath(out.getName()).build();
                runOnUiThread(() -> {
                    Intent send = new Intent(Intent.ACTION_SEND).setType("application/zip")
                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    send.setClipData(android.content.ClipData.newUri(getContentResolver(), "Golden Balloon logs", uri));
                    if (telegram && !saves) {
                        send.putExtra(Intent.EXTRA_TEXT, "Diagnóstico Golden Balloon V4.9\nDispositivo: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL +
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
