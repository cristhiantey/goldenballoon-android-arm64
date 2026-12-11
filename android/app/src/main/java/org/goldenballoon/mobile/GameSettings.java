package org.goldenballoon.mobile;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import android.webkit.*;
import org.json.JSONObject;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class GameSettings {
    private final GameActivity game;
    private final MobilePrefs prefs;
    private final Runnable closed;
    private final Dialog dialog;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService networkExecutor=Executors.newSingleThreadExecutor();
    private final ExecutorService lobbyExecutor=Executors.newSingleThreadExecutor();
    private final ExecutorService contentExecutor=Executors.newSingleThreadExecutor();
    private int contentRefreshGeneration;
    private boolean dismissed;
    private final Map<String,String> initial=new LinkedHashMap<>();
    private final Map<String,String> hiddenNativeValues=new HashMap<>();
    private final Map<String,Value> fields=new LinkedHashMap<>();
    private final Map<String,java.util.function.Consumer<String>> setters=new HashMap<>();
    private final Map<String,View> nativeSettingAnchors=new HashMap<>();
    private TextView status;
    private Button apply, resume, exitLauncher;
    private View applyFooter;
    private Switch localBossesSwitch, localRacerFormsSwitch;
    private boolean pending;
    private boolean localSettingsPending;
    private boolean contentRestartPending;
    private int initialOnlineAction;
    private boolean fromNativeMultiplayer;
    private Button quickMatchButton;
    private Button refreshLobbiesButton;
    private EditText playerNameInput, lobbySearchInput, serverUrlInput;
    private Spinner regionInput;
    private final Button[] playerCountButtons = new Button[3];
    private int quickMatchPlayerCount=2;
    private LinearLayout publicLobbiesList;
    private TextView publicLobbiesSummary;
    private TextView onlineStatus, controllerLiveStatus, localRoomStatusView;
    private Button openRoomButton;
    private boolean p2pRoomPrepared;
    private String preparedOnlineRoomCode="";
    private volatile boolean p2pQuickSearchActive;
    private Runnable controllerWatch;
    private LinearLayout installedModsList, installedTexturesList, installedTracksList;
    private LinearLayout[] contentPanels;
    private Button[] contentSubTabs;
    private int contentSubIndex=1;
    private LinearLayout storeList, scanCard, scanResultsList;
    private TextView storeSummary, scanSummary;
    private EditText storeSearch;
    private String storeFilter="Todos";
    private List<ModStoreClient.Item> storeItems;
    private boolean storeLoaded, storeLoading;
    private List<GameActivity.ScannedMod> lastScan=new ArrayList<>();
    private LinearLayout floatingBar;
    private TextView floatingName, floatingStage;
    private ProgressBar floatingProgress;
    private String floatingTitle="Mod";
    private final Runnable hideFloatingBar=()->{
        if(floatingBar==null)return;
        floatingBar.animate().cancel();
        floatingBar.animate().alpha(0f).translationY(-MobileUi.dp(floatingBar.getContext(),46)).setDuration(240)
            .setInterpolator(new android.view.animation.AccelerateInterpolator())
            .withEndAction(()->{if(floatingBar!=null)floatingBar.setVisibility(View.GONE);}).start();
    };
    private LinearLayout legacyModsList;
    private TextView modsSummary, texturesSummary, tracksSummary, legacySummary;
    private TextView legacyImportStatus;
    private String pendingLegacyStatus="";
    private int pendingLegacyStatusState;
    private TextView contentImportStatus;
    private ProgressBar contentImportProgress;
    private boolean contentManagerPending;
    private final List<InstalledPack> contentPacksSnapshot = new ArrayList<>();
    private static final class InstalledPack {
        final File file;
        final ContentPackManager.Inspection inspection;
        final String error;
        InstalledPack(File file, ContentPackManager.Inspection inspection, String error) {
            this.file=file; this.inspection=inspection; this.error=error;
        }
    }
    interface Value { String get(); }
    GameSettings(GameActivity game,MobilePrefs prefs,Runnable closed) {
        this.game=game;this.prefs=prefs;this.closed=closed;dialog=new Dialog(game);
        localSettingsPending=prefs.flag("settingsApplyPending",false);
        contentRestartPending=prefs.flag("contentRestartPending",false);
    }
    private final Map<String,LinearLayout> pages=new LinkedHashMap<>();
    private final Map<String,Button> tabs=new LinkedHashMap<>();
    private final Map<String,Integer> tabIconIds=new LinkedHashMap<>();
    private String selected="Pantalla";
    private FrameLayout pageHost;
    void show() { show("Pantalla", 0); }
    void show(String initialTab, int onlineAction) {
        selected=initialTab==null?"Pantalla":initialTab;
        initialOnlineAction=Math.max(0,Math.min(3,onlineAction));
        fromNativeMultiplayer="Multijugador".equals(initialTab);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root=MobileUi.column(game);
        root.setPadding(MobileUi.dp(game,14),MobileUi.dp(game,10),MobileUi.dp(game,14),MobileUi.dp(game,10));
        root.setBackground(MobileUi.panel(game,MobileUi.BACK));
        FrameLayout titleBar=new FrameLayout(game);root.addView(titleBar,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,38)));
        LinearLayout titleRow=new LinearLayout(game);titleRow.setGravity(Gravity.CENTER);titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleBar.addView(titleRow,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
        TextView title=MobileUi.text(titleRow,"GOLDEN BALLOON",22);title.setTypeface(android.graphics.Typeface.create("sans-serif-black",0));title.setTextColor(MobileUi.TEXT);setStartIcon(title,R.drawable.ic_brand_gamepad,MobileUi.ACCENT);
        TextView badge=MobileUi.text(titleRow,"V4.9",12);badge.setTextColor(MobileUi.ACCENT);badge.setGravity(Gravity.CENTER);badge.setBackground(MobileUi.panel(game,MobileUi.CARD));
        LinearLayout.LayoutParams badgeLp=new LinearLayout.LayoutParams(MobileUi.dp(game,56),MobileUi.dp(game,32));badgeLp.leftMargin=MobileUi.dp(game,8);badge.setLayoutParams(badgeLp);
        exitLauncher=new Button(game);exitLauncher.setText("");exitLauncher.setContentDescription("Salir al launcher");exitLauncher.setTooltipText("Salir al launcher");
        exitLauncher.setBackground(MobileUi.rounded(MobileUi.CARD));exitLauncher.setMinWidth(0);exitLauncher.setMinimumWidth(0);exitLauncher.setMinHeight(0);exitLauncher.setPadding(0,0,0,0);exitLauncher.setElevation(0);
        setStartIcon(exitLauncher,R.drawable.ic_exit_launcher,MobileUi.MUTED);MobileUi.pressable(exitLauncher);
        exitLauncher.setOnClickListener(v->{if(!pending){game.savePrefs();dialog.dismiss();game.quitGame();}});
        FrameLayout.LayoutParams exitTopLp=new FrameLayout.LayoutParams(MobileUi.dp(game,34),MobileUi.dp(game,30),Gravity.END|Gravity.CENTER_VERTICAL);exitTopLp.rightMargin=MobileUi.dp(game,1);titleBar.addView(exitLauncher,exitTopLp);
        TextView subtitle=MobileUi.text(root,"Configuración premium · rendimiento, conexión y personalización",12);subtitle.setTextColor(MobileUi.MUTED);subtitle.setGravity(Gravity.CENTER);
        status=MobileUi.text(root,"Juego en pausa · los cambios se aplican al guardar.",12);
        status.setTextColor(MobileUi.MUTED); status.setMaxLines(2);status.setGravity(Gravity.CENTER);
        LinearLayout resetRow=new LinearLayout(game);resetRow.setOrientation(LinearLayout.HORIZONTAL);
        resetRow.setGravity(Gravity.CENTER_VERTICAL);root.addView(resetRow,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,38)));
        Button resetRecent=MobileUi.button(resetRow,"Descartar cambios",this::resetRecentNativeChanges);
        resetRecent.setTextSize(11);resetRecent.setTextColor(MobileUi.MUTED);resetRecent.setBackground(MobileUi.rounded(MobileUi.CARD));
        Button resetAll=MobileUi.button(resetRow,"Restablecer ajustes",this::confirmResetAllNativeSettings);
        resetAll.setTextSize(11);resetAll.setTextColor(MobileUi.TEXT);resetAll.setBackground(MobileUi.rounded(MobileUi.CARD));
        LinearLayout.LayoutParams resetLp=new LinearLayout.LayoutParams(0,-1,1);resetLp.setMargins(0,0,MobileUi.dp(game,5),0);resetRecent.setLayoutParams(resetLp);
        LinearLayout.LayoutParams resetAllLp=new LinearLayout.LayoutParams(0,-1,1);resetAllLp.setMargins(MobileUi.dp(game,5),0,0,0);resetAll.setLayoutParams(resetAllLp);
        LinearLayout workbench=new LinearLayout(game);workbench.setOrientation(LinearLayout.HORIZONTAL);workbench.setBaselineAligned(false);
        root.addView(workbench,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView sidebarScroll=new ScrollView(game);sidebarScroll.setFillViewport(true);sidebarScroll.setVerticalScrollBarEnabled(true);sidebarScroll.setScrollbarFadingEnabled(false);sidebarScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        sidebarScroll.setBackground(MobileUi.panel(game,MobileUi.CARD));
        LinearLayout sidebar=MobileUi.column(game);sidebar.setPadding(MobileUi.dp(game,5),MobileUi.dp(game,6),MobileUi.dp(game,5),MobileUi.dp(game,6));sidebarScroll.addView(sidebar,new ScrollView.LayoutParams(-1,-2));
        LinearLayout.LayoutParams sideLp=new LinearLayout.LayoutParams(MobileUi.dp(game,138),-1);sideLp.rightMargin=MobileUi.dp(game,10);workbench.addView(sidebarScroll,sideLp);
        pageHost=new FrameLayout(game);pageHost.setBackground(MobileUi.panel(game,MobileUi.CARD));
        workbench.addView(pageHost,new LinearLayout.LayoutParams(0,-1,1));
        String[] pageNames={"Pantalla","Controles","Guardado rápido","Sonido","General","Trucos","Mods y texturas","Update","Multijugador","Repositorio"};
        String[] tabLabels={"Pantalla","Controles","Guardado","Sonido","General","Trucos","Mods / texturas","Novedades","P2P / Internet","Repositorio"};
        int[] iconIds={R.drawable.ic_tab_display,R.drawable.ic_tab_controller,R.drawable.ic_tab_save,R.drawable.ic_tab_sound,R.drawable.ic_tab_settings,R.drawable.ic_tab_tricks,R.drawable.ic_tab_mods,R.drawable.ic_tab_update,R.drawable.ic_tab_network,R.drawable.ic_tab_repository};
        for(int i=0;i<pageNames.length;i++){
            final String name=pageNames[i];
            ScrollView scroll=new ScrollView(game);scroll.setFillViewport(true);scroll.setClipToPadding(false);
            LinearLayout page=MobileUi.column(game);page.setPadding(MobileUi.dp(game,10),MobileUi.dp(game,8),MobileUi.dp(game,10),MobileUi.dp(game,14));
            scroll.addView(page);pageHost.addView(scroll,new FrameLayout.LayoutParams(-1,-1));pages.put(name,page);
            Button tab=MobileUi.button(sidebar,tabLabels[i],()->selectTab(name));
            tabIconIds.put(name,iconIds[i]);setStartIcon(tab,iconIds[i],MobileUi.MUTED);
            tab.setLayoutParams(new LinearLayout.LayoutParams(-1,MobileUi.dp(game,42)));tab.setTextSize(12);tab.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);tab.setPadding(MobileUi.dp(game,7),0,MobileUi.dp(game,4),0);tab.setMinHeight(MobileUi.dp(game,40));tabs.put(name,tab);
        }
        Map<String,LinearLayout> groups=new LinkedHashMap<>();
        LinearLayout display=section(pages.get("Pantalla"),"Pantalla y rendimiento");
        MobileUi.text(display,"Pestañas rápidas · salta directamente al ajuste que quieres cambiar.",12).setTextColor(MobileUi.MUTED);
        LinearLayout videoQuickRow=new LinearLayout(game);videoQuickRow.setOrientation(LinearLayout.HORIZONTAL);videoQuickRow.setGravity(Gravity.CENTER_VERTICAL);display.addView(videoQuickRow,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,42)));
        String[] videoQuickLabels={"Imagen","Resolución","FPS / interpolación","Avanzado"};
        for(String quickLabel:videoQuickLabels){
            Button quickTab=MobileUi.button(videoQuickRow,quickLabel,()->{
                if ("FPS / interpolación".equals(quickLabel)) {
                    View anchor=nativeSettingAnchors.get("Video.MotionSmoothing");
                    scrollToSettingsGroup(anchor!=null?anchor:groups.get("Pantalla/FPS e interpolación"));
                } else {
                    String key="Pantalla/"+("Imagen".equals(quickLabel)?"Imagen":"Resolución".equals(quickLabel)?"Resolución y renderizado":"Gráficos avanzados");
                    scrollToSettingsGroup(groups.get(key));
                }
            });
            quickTab.setTextSize(10);quickTab.setMinWidth(0);quickTab.setMinimumWidth(0);quickTab.setPadding(MobileUi.dp(game,4),0,MobileUi.dp(game,4),0);
            LinearLayout.LayoutParams quickLp=new LinearLayout.LayoutParams(0,MobileUi.dp(game,38),1);quickLp.setMargins(MobileUi.dp(game,2),0,MobileUi.dp(game,2),0);quickTab.setLayoutParams(quickLp);
        }
        toggle(display,"Adaptar automáticamente sin estirar","autoFit",true);
        MobileUi.text(display,"Ajusta la vista 3D a la pantalla y conserva la proporción de los menús. Desactiva esta opción para elegir un formato fijo; se usarán bandas si es necesario.",13);
        toggle(display,"Mostrar FPS reales","fps",false);
        toggle(display,"Pantalla completa","fullscreen",true);
        toggle(display,"Ocultar HUD del juego","hideHud",false);
        MobileUi.button(display,"Aplicar Super Lite",() -> {
            String[][] values={{"Video.RenderScale","0.5"},{"Video.MSAA","0"},{"Video.AnisotropicFiltering","1"},
                {"Video.Mipmaps","0"},{"Video.RemasterFX","0"},{"Video.WorldShadows","off"},{"Video.FrameLimit","30"}};
            for(String[] pair:values) if(setters.containsKey(pair[0])) setters.get(pair[0]).accept(pair[1]);
            markLocalSettingsChanged();
            status.setText("Super Lite preparado: escala interna 0,5×, MSAA desactivado, efectos reducidos y límite de 30 FPS. Pulsa Aplicar; algunos ajustes requieren reiniciar.");
        });
        MobileUi.button(display,"Aplicar Gráficos para gama baja",() -> {
            String[][] values={{"Video.RenderScale","0.5"},{"Video.MSAA","0"},{"Video.AnisotropicFiltering","1"},
                {"Video.Mipmaps","0"},{"Video.RemasterFX","0"},{"Video.WorldShadows","off"},{"Video.FrameLimit","30"},
                {"Video.MotionSmoothing","off"},{"Video.Mode","pure"},{"Video.HighResolutionText","0"},
                {"Enhancements.LodBias","0"},{"Enhancements.DrawDistance","70"},{"Video.Aspect","4:3"},{"Video.WidescreenHUD","0"}};
            for(String[] pair:values) if(setters.containsKey(pair[0])) setters.get(pair[0]).accept(pair[1]);
            markLocalSettingsChanged();
            status.setText("Gráficos para gama baja preparado: imagen pixelada al mínimo, sin efectos ni interpolación, distancia de dibujado reducida y límite de 30 FPS. Pensado para 32 bits, 2 GB de RAM y GPU débil. Pulsa Aplicar; algunos ajustes requieren reiniciar. Elige también el perfil «Gráficos para gama baja» en el launcher para la superficie mínima.");
        });
        LinearLayout touch=section(pages.get("Controles"),"Control táctil");
        toggle(touch,"Mostrar botones táctiles","touch",true);
        toggle(touch,"Ocultarlos al conectar un mando","hideTouchWhenController",true);
        mobileSlider(touch,"Opacidad","opacity",65,20,100);
        mobileSlider(touch,"Tamaño general","size",125,60,180);
        MobileUi.text(touch,"Los ajustes globales afectan a todo el HUD. Para tamaño/opacidad de cada botón usa Personalización de controles.",12);

        LinearLayout customize=section(pages.get("Controles"),"Personalización de controles");
        MobileUi.text(customize,"Perfiles compatibles: .gbhud.json V3/V2/V1, .json y .hud legado. Cada botón y la palanca tienen tamaño y opacidad propios.",12);
        MobileUi.text(customize,"Diseño visual",14);
        Spinner hudStyle=new Spinner(game);hudStyle.setAdapter(MobileUi.choices(game,new String[]{"Clásico sólido","Aro transparente","Relieve 3D","Cristal premium","Neón dinámico"}));
        hudStyle.setSelection(game.hudStyle());customize.addView(hudStyle);
        hudStyle.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int i,long id){if(i!=game.hudStyle()){game.setHudStyle(i);markLocalSettingsChanged();}}});
        MobileUi.text(customize,"Color de los botones",14);
        int[] hudColors={0xffa78bfa,0xffd6b56d,0xffdce6f2,0xff7c9bd4};
        Spinner hudColor=new Spinner(game);hudColor.setAdapter(MobileUi.choices(game,new String[]{"Violeta Golden","Oro suave","Blanco hielo","Azul suave"}));
        int colorIndex=0;for(int i=0;i<hudColors.length;i++)if(hudColors[i]==game.hudColor())colorIndex=i;
        hudColor.setSelection(colorIndex);customize.addView(hudColor);
        hudColor.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int i,long id){if(hudColors[i]!=game.hudColor()){game.setHudColor(hudColors[i]);markLocalSettingsChanged();}}});
        MobileUi.text(customize,"Distribución de controles",14);
        Spinner hudPreset=new Spinner(game);hudPreset.setAdapter(MobileUi.choices(game,new String[]{"Original","Mano izquierda invertida","Botones más abajo"}));customize.addView(hudPreset);
        MobileUi.button(customize,"Aplicar distribución",()->{game.setHudPreset(hudPreset.getSelectedItemPosition());markLocalSettingsChanged();status.setText("Distribución preparada. Pulsa Aplicar para confirmar los ajustes.");});
        String[] hudNames=new String[Math.max(1,game.hudElementCount())];
        for(int i=0;i<hudNames.length;i++)hudNames[i]=game.hudElementName(i);
        Spinner hudElement=new Spinner(game);hudElement.setAdapter(MobileUi.choices(game,hudNames));customize.addView(hudElement);
        TextView hudSizeLabel=MobileUi.text(customize,"Tamaño individual: 100 %",13);
        SeekBar hudSize=new SeekBar(game);hudSize.setMax(180);customize.addView(hudSize);
        TextView hudAlphaLabel=MobileUi.text(customize,"Opacidad individual: 100 %",13);
        SeekBar hudAlpha=new SeekBar(game);hudAlpha.setMax(90);customize.addView(hudAlpha);
        final boolean[] hudBinding={false};
        Runnable loadHudElement=()->{hudBinding[0]=true;int i=hudElement.getSelectedItemPosition();int sv=game.hudElementScale(i),av=game.hudElementOpacity(i);hudSize.setProgress(Math.max(0,sv-45));hudAlpha.setProgress(Math.max(0,av-10));hudSizeLabel.setText("Tamaño individual: "+sv+" %");hudAlphaLabel.setText("Opacidad individual: "+av+" %");hudBinding[0]=false;};
        hudElement.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int position,long id){loadHudElement.run();}});
        hudSize.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int value,boolean user){if(!hudBinding[0]&&user){int v=value+45;game.setHudElementScale(hudElement.getSelectedItemPosition(),v);hudSizeLabel.setText("Tamaño individual: "+v+" %");markLocalSettingsChanged();}}});
        hudAlpha.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int value,boolean user){if(!hudBinding[0]&&user){int v=value+10;game.setHudElementOpacity(hudElement.getSelectedItemPosition(),v);hudAlphaLabel.setText("Opacidad individual: "+v+" %");markLocalSettingsChanged();}}});
        loadHudElement.run();
        MobileUi.button(customize,"Crear HUD nuevo desde cero",() -> {if(!pending){game.newHudProfile();markLocalSettingsChanged();status.setText("HUD nuevo preparado. Pulsa Aplicar para confirmar la configuración.");}});
        MobileUi.button(customize,"Editar posiciones del HUD",() -> { if(!pending) { game.savePrefs();dialog.dismiss();game.editControls(); } });
        MobileUi.button(customize,"Importar perfil HUD",game::importHud);
        MobileUi.button(customize,"Exportar perfil HUD",game::exportHud);
        MobileUi.button(customize,"Restablecer HUD completo",() -> {game.newHudProfile();markLocalSettingsChanged();status.setText("HUD restablecido. Pulsa Aplicar para confirmar la configuración.");});

        LinearLayout pad=section(pages.get("Controles"),"Control de mando · USB y Bluetooth");
        controllerLiveStatus=MobileUi.text(pad,game.controllerStatusText(),14);controllerLiveStatus.setTextColor(MobileUi.ACCENT);setStartIcon(controllerLiveStatus,R.drawable.ic_tab_controller,MobileUi.ACCENT);
        MobileUi.text(pad,"Guía visual del mando",14).setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        LinearLayout controllerGuide=new LinearLayout(game);controllerGuide.setOrientation(LinearLayout.HORIZONTAL);controllerGuide.setGravity(Gravity.CENTER);pad.addView(controllerGuide,new LinearLayout.LayoutParams(-1,-2));
        TextView directionKeys=MobileUi.text(controllerGuide,"↑\n←  ↓  →",15);directionKeys.setGravity(Gravity.CENTER);directionKeys.setTextColor(MobileUi.TEXT);directionKeys.setBackground(MobileUi.panel(game,MobileUi.CARD));
        LinearLayout.LayoutParams directionLp=new LinearLayout.LayoutParams(0,MobileUi.dp(game,62),1);directionLp.setMargins(0,MobileUi.dp(game,4),MobileUi.dp(game,4),MobileUi.dp(game,4));directionKeys.setLayoutParams(directionLp);
        TextView shoulderOne=MobileUi.text(controllerGuide,"L1",17);shoulderOne.setGravity(Gravity.CENTER);shoulderOne.setTextColor(MobileUi.ACCENT);shoulderOne.setBackground(MobileUi.panel(game,MobileUi.CARD));
        LinearLayout.LayoutParams shoulderLp=new LinearLayout.LayoutParams(0,MobileUi.dp(game,62),1);shoulderLp.setMargins(MobileUi.dp(game,4),MobileUi.dp(game,4),MobileUi.dp(game,4),MobileUi.dp(game,4));shoulderOne.setLayoutParams(shoulderLp);
        TextView shoulderTwo=MobileUi.text(controllerGuide,"R1",17);shoulderTwo.setGravity(Gravity.CENTER);shoulderTwo.setTextColor(MobileUi.ACCENT);shoulderTwo.setBackground(MobileUi.panel(game,MobileUi.CARD));
        LinearLayout.LayoutParams shoulderTwoLp=new LinearLayout.LayoutParams(0,MobileUi.dp(game,62),1);shoulderTwoLp.setMargins(MobileUi.dp(game,4),MobileUi.dp(game,4),0,MobileUi.dp(game,4));shoulderTwo.setLayoutParams(shoulderTwoLp);
        MobileUi.text(pad,"L1 ◀ / R1 ▶: cambia de pestaña en esta configuración. Botón central: abrir o cerrar este menú. La cruceta mantiene la navegación del juego.",12).setTextColor(MobileUi.MUTED);
        MobileUi.text(pad,"Si el estado no cambia, vuelve a conectar el mando por USB o Bluetooth y abre de nuevo este apartado.",12).setTextColor(MobileUi.MUTED);
        MobileUi.text(pad,"Indicador del mando en pantalla",14);
        Spinner badgeSpinner=new Spinner(game);badgeSpinner.setAdapter(MobileUi.choices(game,new String[]{"Automático · ocultar tras 3 segundos","Fijo · icono discreto","Oculto"}));
        int initialControllerBadge=Math.max(0,Math.min(2,prefs.number("controllerBadge",0)));
        badgeSpinner.setSelection(initialControllerBadge);pad.addView(badgeSpinner);
        badgeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int position,long id){if(position!=prefs.number("controllerBadge",0)){prefs.put("controllerBadge",position);game.savePrefs();game.applyMobile();markLocalSettingsChanged();}}
        });
        MobileUi.text(pad,"La vibración se envía exclusivamente al mando. Depende del soporte que Android exponga para ese dispositivo y su conexión.",13);
        MobileUi.button(pad,"Probar vibración del mando",() -> {game.testControllerRumble();});
        LinearLayout sound=section(pages.get("Sonido"),"Protección de audio");
        toggle(sound,"Limitador de picos de audio","limiter",true);
        MobileUi.text(sound,"Reduce picos de salida. No modifica el volumen del sistema.",13);
        Map<String,String[]> schema=new LinkedHashMap<>();
        for(String row:GameActivity.nativeSettings().split("\n")) {String[] parts=row.split("\t",-1);if(parts.length==6)schema.put(parts[0],parts);}
        // Keep the lightweight profile's texture defaults, without exposing texture controls.
        for(String key:new String[]{"Video.AnisotropicFiltering","Video.Mipmaps"}) {
            String[] value=schema.get(key);
            if(value!=null) {
                initial.put(key,value[5]);
                fields.put(key,()->hiddenNativeValues.getOrDefault(key,initial.get(key)));
                setters.put(key,next->{hiddenNativeValues.put(key,next);refreshNativeChangeActions();});
            }
        }
        ArrayList<SettingsCatalog.Entry> sorted=new ArrayList<>(SettingsCatalog.ALL);
        final java.text.Collator collator=java.text.Collator.getInstance(new Locale("es"));
        Collections.sort(sorted,(x,y) -> {int c=collator.compare(x.section,y.section);return c!=0?c:collator.compare(x.title,y.title);});
        LinearLayout group=null;
        for(SettingsCatalog.Entry entry:sorted) {
            if(entry.name.equals("Content.BonusRacers"))continue; // rendered once in the native Tricks panel below
            String[] value=schema.get(entry.name);if(value==null)continue;
            String page=entry.name.equals("Content.BonusRacers")?"Trucos":entry.name.equals("Content.PacksEnabled")?"Mods y texturas":entry.name.startsWith("Video.")?"Pantalla":entry.name.startsWith("Input.")?"Controles":entry.name.startsWith("Audio.")?"Sonido":"General";
            String groupKey=page+"/"+entry.section;
            group=groups.get(groupKey);if(group==null){group=section(pages.get(page),entry.section);groups.put(groupKey,group);}
            addNative(group,entry,value);
        }
        buildContentPacksPage();
        buildMultiplayerVisibilityPage();
        LinearLayout tricks=MobileUi.card(game);pages.get("Trucos").addView(tricks,new LinearLayout.LayoutParams(-1,-2));
        TextView tricksTitle=MobileUi.text(tricks,"Trucos nativos · solo local",19);tricksTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));setStartIcon(tricksTitle,R.drawable.ic_tab_tricks,MobileUi.ACCENT);
        MobileUi.text(tricks,"Los interruptores envían flags reales del menú nativo DKR y se guardan en la persistencia de códigos mágicos. Solo se bloquean durante una carrera online activa; una conexión P2P configurada no afecta las partidas locales.",13);
        boolean onlineTricksBlocked=activeOnlineMatch();
        if(onlineTricksBlocked)MobileUi.text(tricks,"Hay una carrera online activa: los trucos locales se mantienen bloqueados durante esa carrera. Tener P2P configurado no desactiva los trucos en una partida local.",12).setTextColor(MobileUi.MUTED);

        // Subpestañas locales: los controles quedan ordenados aquí; el selector
        // de formas vive dentro del menú nativo del juego, nunca en este diálogo.
        LinearLayout trickTabBar=new LinearLayout(game);trickTabBar.setOrientation(LinearLayout.HORIZONTAL);
        trickTabBar.setGravity(Gravity.CENTER);tricks.addView(trickTabBar,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,42)));
        LinearLayout characterTricks=MobileUi.column(game);characterTricks.setPadding(0,MobileUi.dp(game,4),0,0);tricks.addView(characterTricks,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout powerTricks=MobileUi.column(game);powerTricks.setPadding(0,MobileUi.dp(game,4),0,0);powerTricks.setVisibility(View.GONE);tricks.addView(powerTricks,new LinearLayout.LayoutParams(-1,-2));
        /* Keep the local tricks UI compact: character unlocks/forms stay in
         * Personajes; retail codes, balloon types, boost levels and rocket FX
         * share Poderes. These aliases preserve the existing content/order. */
        LinearLayout generalTricks=powerTricks;
        LinearLayout rocketTricks=powerTricks;
        LinearLayout[] trickPanels={characterTricks,powerTricks};
        String[] trickTabNames={"Personajes","Poderes"};
        Button[] trickTabButtons=new Button[trickTabNames.length];
        for(int ti=0;ti<trickTabNames.length;ti++){
            final int tabIndex=ti;
            Button tabButton=new Button(game);tabButton.setText(trickTabNames[ti]);tabButton.setAllCaps(false);tabButton.setTextSize(11);tabButton.setTextColor(MobileUi.TEXT);tabButton.setMinWidth(0);tabButton.setMinimumWidth(0);tabButton.setPadding(MobileUi.dp(game,3),0,MobileUi.dp(game,3),0);tabButton.setStateListAnimator(null);tabButton.setBackground(MobileUi.rounded(ti==0?MobileUi.ACCENT:MobileUi.CARD));MobileUi.pressable(tabButton);
            trickTabBar.addView(tabButton,new LinearLayout.LayoutParams(0,MobileUi.dp(game,38),1f));trickTabButtons[ti]=tabButton;
            tabButton.setOnClickListener(v->{for(int j=0;j<trickPanels.length;j++){trickPanels[j].setVisibility(j==tabIndex?View.VISIBLE:View.GONE);trickTabButtons[j].setBackground(MobileUi.rounded(j==tabIndex?MobileUi.ACCENT:MobileUi.CARD));trickTabButtons[j].setTextColor(j==tabIndex?MobileUi.BACK:MobileUi.TEXT);}});
        }
        addMagicCheat(generalTricks,0,"T.T. · acceso nativo al personaje","Activa el flag original de control/acceso de T.T. en la selección. La disponibilidad depende del flujo nativo del modo.",onlineTricksBlocked);
        addMagicCheat(generalTricks,1,"Drumstick · acceso nativo al personaje","Activa el flag original de Drumstick en la selección sin modificar los archivos de progreso.",onlineTricksBlocked);
        addMagicCheat(generalTricks,2,"Pistas espejo","Invierte la ruta de carrera cuando el modo de juego lo permite.",onlineTricksBlocked);
        addMagicCheat(generalTricks,4,"ARNOLD · personajes grandes","Aumenta el tamaño de los personajes.",onlineTricksBlocked);
        addMagicCheat(generalTricks,5,"TEENYWEENIES · personajes pequeños","Reduce el tamaño de los personajes.",onlineTricksBlocked);
        addMagicCheat(generalTricks,6,"JUKEBOX · música del menú","Activa la selección musical del menú.",onlineTricksBlocked);
        addMagicCheat(generalTricks,7,"FREEFRUIT · 10 bananas al iniciar","Empieza con diez bananas.",onlineTricksBlocked);
        addMagicCheat(generalTricks,8,"BLABBERMOUTH · bocina","Cambia el efecto de sonido de la bocina; Wizpig y Terry conservan su respuesta de personaje cuando corresponda.",onlineTricksBlocked);
        addMagicCheat(generalTricks,11,"BYEBYEBALLOONS · sin armas","Desactiva armas y globos de ataque.",onlineTricksBlocked);
        addMagicCheat(generalTricks,12,"NOYELLOWSTUFF · sin bananas","Quita las bananas de la carrera.",onlineTricksBlocked);
        addMagicCheat(generalTricks,13,"BOGUSBANANAS · bananas lentas","Las bananas reducen la velocidad.",onlineTricksBlocked);
        addMagicCheat(generalTricks,14,"VITAMINB · bananas ilimitadas","Permite acumular bananas sin el límite habitual.",onlineTricksBlocked);
        addMagicCheat(generalTricks,15,"BOMBSAWAY · globos rojos","Fija el tipo de globo en rojo.",onlineTricksBlocked);
        addMagicCheat(generalTricks,16,"TOXICOFFENDER · globos verdes","Fija el tipo de globo en verde.",onlineTricksBlocked);
        addMagicCheat(generalTricks,17,"ROCKETFUEL · globos azules","Usa globos azules de turbo; no es vuelo libre.",onlineTricksBlocked);
        addMagicCheat(generalTricks,18,"BODYARMOR · globos amarillos","Fija el tipo de globo en amarillo.",onlineTricksBlocked);
        addMagicCheat(generalTricks,19,"OPPOSITESATTRACT · globos arcoíris","Activa globos multicolor.",onlineTricksBlocked);
        addMagicCheat(generalTricks,20,"FREEFORALL · potencia máxima","Activa el nivel máximo de potenciadores.",onlineTricksBlocked);
        addMagicCheat(generalTricks,21,"ZAPTHEZIPPERS · sin zippers","Desactiva las zonas de aceleración.",onlineTricksBlocked);
        addMagicCheat(generalTricks,22,"DOUBLEVISION · mismo personaje","Permite seleccionar el mismo personaje.",onlineTricksBlocked);
        addMagicCheat(generalTricks,23,"OFFROAD · tracción total","Aplica el efecto nativo de cuatro ruedas fuera de pista.",onlineTricksBlocked);
        addMagicCheat(generalTricks,24,"JOINTVENTURE · aventura 2 jugadores","Activa el flag nativo de aventura para dos jugadores.",onlineTricksBlocked);
        addMagicCheat(generalTricks,25,"TIMETOLOSE · IA más difícil","Activa la IA más exigente.",onlineTricksBlocked);
        Switch bosses=new Switch(game);localBossesSwitch=bosses;bosses.setText("Taj, Wizpig y Terry · corredores extra");bosses.setTextColor(MobileUi.TEXT);MobileUi.tintSwitch(bosses);bosses.setMinHeight(MobileUi.dp(game,48));bosses.setChecked(prefs.flag("localBossesEnabled",false));bosses.setEnabled(!onlineTricksBlocked);characterTricks.addView(bosses);
        MobileUi.text(characterTricks,"Muestra los corredores extra compatibles en la selección nativa. La opción es solo local y no cambia el progreso ni las reglas online.",12);
        bosses.setOnCheckedChangeListener((b,on)->{if(on&&activeOnlineMatch()){b.setChecked(false);b.setEnabled(false);status.setText("Los corredores extra se aplican solo a partidas locales; termina la carrera online y vuelve a abrir Ajustes.");return;}prefs.put("localBossesEnabled",on);GameActivity.nativeLocalBosses(on);markLocalSettingsChanged();try{prefs.save();}catch(java.io.IOException ex){status.setText("No se pudo guardar el ajuste de corredores: "+ex.getMessage());}});
        Switch formsEnabled=new Switch(game);localRacerFormsSwitch=formsEnabled;formsEnabled.setText("Formas de jefes en selección · L1 / R1");formsEnabled.setTextColor(MobileUi.TEXT);MobileUi.tintSwitch(formsEnabled);formsEnabled.setMinHeight(MobileUi.dp(game,48));formsEnabled.setChecked(prefs.flag("racerFormsEnabled",false));formsEnabled.setEnabled(!onlineTricksBlocked);characterTricks.addView(formsEnabled);
        MobileUi.text(characterTricks,"Activa una ayuda pequeña en el menú nativo de personajes: L1 ◀ forma anterior y R1 forma siguiente ▶. Solo aparece al pasar por un corredor compatible; el aviso se desvanece y no tapa la carrera.",12);
        formsEnabled.setOnCheckedChangeListener((b,on)->{if(on&&activeOnlineMatch()){b.setChecked(false);b.setEnabled(false);status.setText("Las formas de jefes solo se aplican en carreras locales; termina la carrera online y vuelve a abrir Ajustes.");return;}prefs.put("racerFormsEnabled",on);GameActivity.nativeRacerFormsEnabled(on);markLocalSettingsChanged();try{prefs.save();}catch(java.io.IOException ex){status.setText("No se pudo guardar Formas de jefes: "+ex.getMessage());}});

        TextView rocketTitle=MobileUi.text(rocketTricks,"WIZPIG STRIKES BACK · FASE COHETE",16);rocketTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));setStartIcon(rocketTitle,R.drawable.ic_tab_tricks,MobileUi.ACCENT);
        MobileUi.text(rocketTricks,"La forma Cohete reutiliza el modelo WIZPIGROCKET y el movimiento nativo de la fase del jefe. Se elige en la pantalla de personajes mediante L1/R1, si el interruptor Formas de jefes está habilitado. No se muestra como botón aparte en Ajustes.",12);
        MobileUi.button(rocketTricks,"Habilitar corredores y formas",()->{if(onlineTricksBlocked){status.setText("Desactiva P2P antes de habilitar formas locales.");return;}if(!bosses.isChecked())bosses.setChecked(true);if(!formsEnabled.isChecked())formsEnabled.setChecked(true);trickTabButtons[1].performClick();status.setText("Listo: entra en la selección nativa y usa L1/R1 sobre Wizpig o Terry.");});
        MobileUi.text(rocketTricks,"El destello de arranque se añade al wrapper de fase cohete reutilizando el efecto BOOST original del motor, en lugar de dibujar un duplicado de la nave.",12);

        MobileUi.text(powerTricks,"Taj · aceleración y dash de derrape. Wizpig · perfil de aceleración/velocidad y formas Clásico y Cohete. Terry · perfil de aceleración/velocidad y fase Vuelo.",12);
        MobileUi.text(powerTricks,"Los botones de selección no inventan un banco de voces: la bocina de Wizpig usa sus muestras originales y Terry usa un efecto original existente porque el banco no contiene voz propia para él. Los trucos clásicos mantienen los efectos nativos del juego.",12);
        MobileUi.text(powerTricks,"El código fuente también contiene modelos de jefes como Tricky, pero no están registrados como corredores completos compatibles en esta versión. No los presentaré como jugables hasta integrar sus controles, animaciones, físicas y guardado de identidad.",12);
        LinearLayout update=section(pages.get("Update"),"Actualizaciones de la aplicación");
        MobileUi.text(update,"Busca Releases nuevas de GitHub sin salir de esta interfaz. Si existe una release nueva, descarga y verifica el APK; Android pedirá confirmación para instalar.",14);
        TextView updateStatus=MobileUi.text(update,UpdateManager.prefs(game).getString("status","Listo para buscar actualizaciones."),13);
        ProgressBar updateProgress=new ProgressBar(game,null,android.R.attr.progressBarStyleHorizontal);updateProgress.setMax(100);update.addView(updateProgress);
        Button updateCheck=MobileUi.button(update,"Buscar actualización",()->{});
        Button updateInstall=MobileUi.button(update,"Instalar actualización descargada",()->{try{UpdateManager.install(game);}catch(Exception e){updateStatus.setText(e.getMessage());}});
        updateInstall.setEnabled(UpdateManager.apk(game).isFile());
        updateCheck.setOnClickListener(v->{updateCheck.setEnabled(false);updateInstall.setEnabled(false);new Thread(()->{try{UpdateManager.check(game.getApplicationContext(),true,(text,pct)->handler.post(()->{updateStatus.setText(text);updateProgress.setIndeterminate(pct<0);if(pct>=0)updateProgress.setProgress(pct);}));}catch(Exception e){handler.post(()->updateStatus.setText(e.getMessage()));}finally{handler.post(()->{updateCheck.setEnabled(true);updateInstall.setEnabled(UpdateManager.apk(game).isFile());updateProgress.setIndeterminate(false);});}},"GB-inline-update").start();});
        MobileUi.text(update,"Para actualizaciones sin error de paquete, cada APK publicado debe mantener package/firma y aumentar GB_VERSION_CODE. La descarga se valida antes de abrir el instalador.",12);
        LinearLayout quick=section(pages.get("Guardado rápido"),"Guardado rápido de progreso");
        MobileUi.text(quick,"Crea checkpoints del Save Data persistente sin capturar RAM ni bloquear el render. Solo copia cuando los archivos cambian y permanecen estables entre comprobaciones.",13);
        Switch quickEnabled=new Switch(game);quickEnabled.setText("Habilitar guardado rápido");quickEnabled.setTextColor(MobileUi.TEXT);MobileUi.tintSwitch(quickEnabled);quickEnabled.setChecked(prefs.flag("quickSaveEnabled",false));quick.addView(quickEnabled);
        MobileUi.text(quick,"Intervalo de comprobación",13);
        String[] quickLabels={"15 s","30 s","60 s","120 s","300 s"};int[] quickValues={15,30,60,120,300};
        Spinner quickInterval=new Spinner(game);quickInterval.setAdapter(MobileUi.choices(game,quickLabels));int savedInterval=prefs.number("quickSaveInterval",30),quickIndex=1;for(int i=0;i<quickValues.length;i++)if(quickValues[i]==savedInterval)quickIndex=i;quickInterval.setSelection(quickIndex);quick.addView(quickInterval);
        quickEnabled.setOnCheckedChangeListener((b,on)->{prefs.put("quickSaveEnabled",on);game.savePrefs();game.applyMobile();markLocalSettingsChanged();});
        quickInterval.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int pos,long id){int next=quickValues[Math.max(0,Math.min(quickValues.length-1,pos))];if(next!=prefs.number("quickSaveInterval",30)){prefs.put("quickSaveInterval",next);game.savePrefs();game.applyMobile();markLocalSettingsChanged();}}});
        MobileUi.button(quick,"Guardar punto ahora",game::quickSaveNow);
        MobileUi.button(quick,"Restaurar último guardado rápido",game::restoreQuickSave);
        LinearLayout saveData=section(pages.get("Guardado rápido"),"Save Data · importar y exportar");
        MobileUi.text(saveData,"Exporta una copia ZIP de tus archivos de progreso o importa una copia anterior. No incluye ROM ni recursos del juego.",13);
        MobileUi.button(saveData,"Exportar Save Data",game::exportSaveData);
        MobileUi.button(saveData,"Importar Save Data",game::importSaveData);

        LinearLayout appearance=section(pages.get("General"),"Apariencia");
        MobileUi.button(appearance,"Personalizar colores",() -> openThemeDialog(root,status));
        LinearLayout compatibility=section(pages.get("General"),"Compatibilidad");
        MobileUi.text(compatibility,"Android 8 o posterior · ARM64 y ARMv7 · OpenGL ES 3.0 o superior. El perfil ligero reduce la carga en dispositivos modestos. La compatibilidad real depende del controlador gráfico.",13);
        MobileUi.button(compatibility,"Volver al inicio",() -> {if(!pending){dialog.dismiss();game.quitGame();}});
        LinearLayout credits=section(pages.get("General"),"Créditos");
        MobileUi.text(credits,"Port Android · Cristhiantey",18);
        MobileUi.button(credits,"TikTok  @cristhiantey",() -> openLink("https://www.tiktok.com/@cristhiantey"));
        MobileUi.button(credits,"YouTube  @cristhiantey",() -> openLink("https://youtube.com/@cristhiantey"));
        MobileUi.text(credits,"Basado en Golden Balloon y en el trabajo de la comunidad de decompilación. Adaptación con ayuda de inteligencia artificial. Port experimental no oficial, sin afiliación con Nintendo, Rare ni Microsoft. No incluye ROMs ni recursos del juego.",12);
        applyFooter=new LinearLayout(game);((LinearLayout)applyFooter).setPadding(0,MobileUi.dp(game,8),0,0);root.addView(applyFooter);
        LinearLayout footer=(LinearLayout)applyFooter;
        apply=MobileUi.button(footer,"Aplicar",() -> apply(false));
        resume=MobileUi.button(footer,"Volver al juego",() -> apply(true));
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,MobileUi.dp(game,48),1);left.setMarginEnd(MobileUi.dp(game,5));apply.setLayoutParams(left);
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,MobileUi.dp(game,48),1);right.setMarginStart(MobileUi.dp(game,5));resume.setLayoutParams(right);
        applyFooter.setVisibility(View.GONE);
        TextView signature=MobileUi.text(root,"Cristhiantey · Desarrollo del port Android",11);signature.setGravity(Gravity.CENTER);signature.setPadding(0,MobileUi.dp(game,4),0,0);signature.setTextColor(MobileUi.MUTED);
        signature.setOnClickListener(v -> {selectTab("General");((ScrollView)pages.get("General").getParent()).post(() -> ((ScrollView)pages.get("General").getParent()).fullScroll(View.FOCUS_DOWN));});
        LinearLayout repository=pages.get("Repositorio");
        LinearLayout repoHead=section(repository," Headhut · Cristhiantey");
        MobileUi.text(repoHead,"Repositorio oficial · goldenballoon-android-arm64",15);
        MobileUi.button(repoHead,"Copiar enlace del repositorio",()->{
            android.content.ClipboardManager cm=(android.content.ClipboardManager)game.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if(cm!=null){cm.setPrimaryClip(android.content.ClipData.newPlainText("Golden Balloon repository","https://github.com/cristhiantey/goldenballoon-android-arm64.git"));Toast.makeText(game,"Enlace del repositorio copiado.",Toast.LENGTH_SHORT).show();}
        });
        LinearLayout release=section(repository," Última actualización en GitHub");
        TextView releaseTitle=MobileUi.text(release,"Consultando la última release…",16);
        TextView releaseBody=MobileUi.text(release,"Las notas aparecerán aquí automáticamente si hay conexión a Internet.",12);releaseBody.setTextColor(MobileUi.MUTED);releaseBody.setMaxLines(12);
        new Thread(()->{
            HttpURLConnection connection=null;
            try{
                connection=(HttpURLConnection)new URL("https://api.github.com/repos/cristhiantey/goldenballoon-android-arm64/releases/latest").openConnection();
                connection.setRequestMethod("GET");connection.setConnectTimeout(5000);connection.setReadTimeout(6000);connection.setRequestProperty("Accept","application/vnd.github+json");connection.setRequestProperty("User-Agent","GoldenBalloon-Android-V4.7");
                int code=connection.getResponseCode();if(code<200||code>=300)throw new java.io.IOException("GitHub HTTP "+code);
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=connection.getInputStream()){byte[] buf=new byte[2048];int n;while((n=in.read(buf))!=-1){if(bytes.size()+n>256*1024)throw new java.io.IOException("Release demasiado grande");bytes.write(buf,0,n);}}
                JSONObject obj=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
                String heading=obj.optString("name",obj.optString("tag_name","Release"))+"  ·  "+obj.optString("tag_name","");
                String body=obj.optString("body","Esta release no contiene notas publicadas.");
                game.runOnUiThread(()->{releaseTitle.setText(heading);releaseBody.setText(body);});
            }catch(Exception ex){game.runOnUiThread(()->{releaseTitle.setText("No se pudo consultar GitHub");releaseBody.setText("Comprueba la conexión y vuelve a abrir Repositorio. "+(ex.getMessage()==null?"":ex.getMessage()));});}
            finally{if(connection!=null)connection.disconnect();}
        },"GB-release-notes").start();
        WebView web=new WebView(game);web.setBackgroundColor(MobileUi.CARD);web.setLayerType(View.LAYER_TYPE_HARDWARE,null);
        WebSettings webSettings=web.getSettings();webSettings.setJavaScriptEnabled(true);webSettings.setDomStorageEnabled(true);webSettings.setAllowFileAccess(false);webSettings.setAllowContentAccess(false);webSettings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient(){
            private boolean allowed(String url){try{android.net.Uri u=android.net.Uri.parse(url);String host=u.getHost();return "https".equalsIgnoreCase(u.getScheme())&&host!=null&&(host.equals("github.com")||host.equals("raw.githubusercontent.com")||host.equals("objects.githubusercontent.com")||host.equals("githubassets.com")||host.endsWith(".githubassets.com")||host.equals("githubusercontent.com")||host.endsWith(".githubusercontent.com"));}catch(Exception e){return false;}}
            @Override public boolean shouldOverrideUrlLoading(WebView view,String url){if(allowed(url))return false;Toast.makeText(game,"Solo se permiten páginas HTTPS del repositorio oficial.",Toast.LENGTH_SHORT).show();return true;}
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){return !allowed(request.getUrl().toString());}
        });
        web.loadUrl("https://github.com/cristhiantey/goldenballoon-android-arm64/releases/latest");
        LinearLayout browser=section(repository," Navegador integrado · Releases y código");browser.addView(web,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,340)));
        MobileUi.text(browser,"GitHub se muestra dentro de Golden Balloon. Solo HTTPS y hosts oficiales del repositorio; archivos locales y contenido HTTP mixto permanecen bloqueados.",11);
        selectTab(selected);
        FrameLayout overlay=new FrameLayout(game);
        overlay.addView(root,new FrameLayout.LayoutParams(-1,-1));
        floatingBar=new LinearLayout(game);floatingBar.setOrientation(LinearLayout.VERTICAL);
        floatingBar.setBackground(GoldUi.surface(game,true));
        floatingBar.setElevation(MobileUi.dp(game,10));
        floatingBar.setPadding(MobileUi.dp(game,14),MobileUi.dp(game,7),MobileUi.dp(game,14),MobileUi.dp(game,8));
        floatingBar.setVisibility(View.GONE);
        LinearLayout floatingRow=new LinearLayout(game);floatingRow.setOrientation(LinearLayout.HORIZONTAL);
        floatingRow.setGravity(Gravity.CENTER_VERTICAL);
        floatingName=new TextView(game);floatingName.setText("Mod");floatingName.setTextColor(0xffffffff);
        floatingName.setTextSize(12);floatingName.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        floatingName.setSingleLine(true);floatingName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        setStartIcon(floatingName,R.drawable.ic_tab_mods,0xffffffff);
        floatingRow.addView(floatingName,new LinearLayout.LayoutParams(0,-2,1f));
        floatingStage=new TextView(game);floatingStage.setText("");floatingStage.setTextColor(0xffe9d5ff);
        floatingStage.setTextSize(10);floatingStage.setSingleLine(true);
        floatingStage.setEllipsize(android.text.TextUtils.TruncateAt.END);
        floatingRow.addView(floatingStage,new LinearLayout.LayoutParams(-2,-2));
        floatingBar.addView(floatingRow,new LinearLayout.LayoutParams(-1,-2));
        floatingProgress=new ProgressBar(game,null,android.R.attr.progressBarStyleHorizontal);
        floatingProgress.setMax(1000);floatingProgress.setProgress(0);
        LinearLayout.LayoutParams floatingProgressLp=new LinearLayout.LayoutParams(-1,MobileUi.dp(game,4));
        floatingProgressLp.topMargin=MobileUi.dp(game,5);
        floatingBar.addView(floatingProgress,floatingProgressLp);
        FrameLayout.LayoutParams floatingLp=new FrameLayout.LayoutParams(
            Math.min(MobileUi.dp(game,460),game.getResources().getDisplayMetrics().widthPixels-MobileUi.dp(game,32)),-2,
            Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        floatingLp.topMargin=MobileUi.dp(game,6);
        overlay.addView(floatingBar,floatingLp);
        dialog.setContentView(overlay);dialog.setCanceledOnTouchOutside(false);
        refreshNativeChangeActions();
        dialog.setOnKeyListener((d,keyCode,event) -> {
            if (keyCode != android.view.KeyEvent.KEYCODE_BUTTON_MODE &&
                keyCode != android.view.KeyEvent.KEYCODE_BUTTON_L1 &&
                keyCode != android.view.KeyEvent.KEYCODE_BUTTON_R1) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_UP && event.getRepeatCount() == 0) {
                if (keyCode == android.view.KeyEvent.KEYCODE_BUTTON_MODE) {
                    if (!pending) dialog.dismiss();
                } else if (keyCode == android.view.KeyEvent.KEYCODE_BUTTON_L1) {
                    moveTabFromController(-1);
                } else {
                    moveTabFromController(1);
                }
            }
            return true;
        });
        dialog.setOnDismissListener(d -> {
            dismissed=true;
            prefs.put("settingsApplyPending",localSettingsPending||contentRestartPending);
            prefs.put("contentRestartPending",contentRestartPending);
            handler.removeCallbacksAndMessages(null);networkExecutor.shutdownNow();lobbyExecutor.shutdownNow();contentExecutor.shutdownNow();game.stopControllerRumble();game.savePrefs();closed.run();
        });
        dialog.show();
        controllerWatch=new Runnable(){public void run(){
            if(!dialog.isShowing()||controllerLiveStatus==null)return;
            String next=game.controllerStatusText();
            if(!next.contentEquals(controllerLiveStatus.getText())){controllerLiveStatus.setText(next);controllerLiveStatus.setAlpha(.65f);controllerLiveStatus.animate().alpha(1f).setDuration(180).start();}
            handler.postDelayed(this,900);
        }};
        handler.postDelayed(controllerWatch,450);
        handler.post(()->{
            selectTab(initialTab);
            if(initialOnlineAction==1 && quickMatchButton!=null) quickMatchButton.performClick();
            // Legacy private-room action IDs are intentionally ignored. The UI
            // no longer emits them, and must not display stale PATCH18/19 notices.
        });
        Window w=dialog.getWindow();
        if(w!=null) {
            w.setBackgroundDrawable(MobileUi.rounded(0));w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams p=w.getAttributes();p.dimAmount=.65f;
            if(Build.VERSION.SDK_INT>=31 && game.allowUiBlur()){p.flags|=WindowManager.LayoutParams.FLAG_BLUR_BEHIND;w.setBackgroundBlurRadius(MobileUi.dp(game,16));}
            w.setAttributes(p);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();game.getWindowManager().getDefaultDisplay().getMetrics(metrics);
            w.setGravity(Gravity.CENTER);
            w.setLayout(Math.min(metrics.widthPixels-MobileUi.dp(game,28),MobileUi.dp(game,1120)),Math.min(metrics.heightPixels-MobileUi.dp(game,28),MobileUi.dp(game,900)));
        }
    }
    private LinearLayout section(LinearLayout parent,String title) {
        return GoldUi.disclosure(parent,title);
    }
    /** Always-visible card used by the redesigned Mods / Textures workspace (not an accordion). */
    private LinearLayout contentSection(LinearLayout parent,String title,int iconResource) {
        LinearLayout card=MobileUi.card(game);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=MobileUi.dp(game,8);
        parent.addView(card,lp);
        TextView heading=MobileUi.text(card,title,15);
        heading.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        heading.setPadding(0,MobileUi.dp(game,2),0,MobileUi.dp(game,7));
        setStartIcon(heading,iconResource,MobileUi.ACCENT);
        return card;
    }
    // Parche V4.9: la pestaña Multijugador solo decide si el menú nativo
    // aparece en el juego. Todo lo demás (nombre, región, servidor, salas) es
    // automático dentro del propio menú del motor, sin configuración aquí.
    private void buildMultiplayerVisibilityPage() {
        LinearLayout box=section(pages.get("Multijugador"),"Multijugador en el juego");
        Switch enabled=new Switch(game);enabled.setText("Habilitar menú multijugador nativo");enabled.setTextColor(MobileUi.TEXT);MobileUi.tintSwitch(enabled);enabled.setMinHeight(MobileUi.dp(game,48));enabled.setChecked(prefs.flag("multiplayerEnabled",true));
        enabled.setOnCheckedChangeListener((button,checked)->{prefs.put("multiplayerEnabled",checked);if(game.savePrefs())game.applyMobile();});
        box.addView(enabled);
        TextView hint=new TextView(game);hint.setText("Activado: la opción MULTIJUGADOR aparece en la pantalla de título del juego. Desactivado: desaparece del motor. La partida rápida, las salas y el juego local se usan desde ese menú; no hay nada más que configurar.");hint.setTextColor(MobileUi.MUTED);hint.setTextSize(13);box.addView(hint);
        LinearLayout statusBox=section(pages.get("Multijugador"),"Sala local");
        localRoomStatusView=new TextView(game);localRoomStatusView.setText("Sin sala local activa.");localRoomStatusView.setTextColor(MobileUi.MUTED);statusBox.addView(localRoomStatusView);
    }

    private void buildMultiplayerPage() {
        LinearLayout page=pages.get("Multijugador");
        LinearLayout header=MobileUi.card(game);
        page.addView(header,new LinearLayout.LayoutParams(-1,-2));
        TextView heading=MobileUi.text(header,"P2P directo · Internet",20);
        heading.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        setStartIcon(heading,R.drawable.ic_tab_network,MobileUi.ACCENT);
        MobileUi.text(header,"La carrera prioriza UDP directo entre teléfonos (STUN y mapeo UPnP opcional del router). La señalización descubre a los jugadores; el relay solo queda como respaldo de control o para redes con NAT restrictivo/CGNAT.",13);
        Switch multiplayerEnabled=new Switch(game);
        multiplayerEnabled.setText("Habilitar menú multijugador nativo");
        multiplayerEnabled.setTextColor(MobileUi.TEXT);MobileUi.tintSwitch(multiplayerEnabled);
        boolean initialMultiplayerEnabled=prefs.flag("multiplayerEnabled",false);
        multiplayerEnabled.setChecked(initialMultiplayerEnabled);header.addView(multiplayerEnabled);
        multiplayerEnabled.setOnCheckedChangeListener((b,on)->{prefs.put("multiplayerEnabled",on);game.savePrefs();game.applyMobile();if(on!=initialMultiplayerEnabled)markLocalSettingsChanged();});

        LinearLayout internet=MobileUi.card(game);
        page.addView(internet,new LinearLayout.LayoutParams(-1,-2));
        MobileUi.text(internet,"PARTIDAS POR INTERNET",12).setTextColor(MobileUi.ACCENT);
        MobileUi.text(internet,"Busca jugadores de todo el mundo por nombre visible. La región es solo una preferencia de ruta: no limita el emparejamiento. Se exige la misma versión, aforo seleccionado y huella SHA-256 de la ROM.",13);
        quickMatchPlayerCount=Math.max(2,Math.min(4,prefs.number("p2pPlayerCount",2)));
        MobileUi.text(internet,"Nombre visible en la lista",12).setTextColor(MobileUi.MUTED);
        playerNameInput=new EditText(game);playerNameInput.setSingleLine(true);playerNameInput.setTextSize(14);playerNameInput.setTextColor(MobileUi.TEXT);playerNameInput.setHintTextColor(MobileUi.MUTED);playerNameInput.setHint("Tu nombre de jugador");playerNameInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});playerNameInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);playerNameInput.setText(prefs.data.optString("p2pPlayerName",prefs.data.optString("onlineName","Jugador")));playerNameInput.setBackground(MobileUi.panel(game,MobileUi.BACK));playerNameInput.setPadding(MobileUi.dp(game,12),0,MobileUi.dp(game,12),0);internet.addView(playerNameInput,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,46)));
        playerNameInput.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){if(playerNameInput.hasFocus())markLocalSettingsChanged();}public void afterTextChanged(android.text.Editable e){}});
        MobileUi.text(internet,"Jugadores por partida",12).setTextColor(MobileUi.MUTED);
        LinearLayout playerCountRow=new LinearLayout(game);playerCountRow.setOrientation(LinearLayout.HORIZONTAL);playerCountRow.setGravity(Gravity.CENTER);internet.addView(playerCountRow,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,46)));
        for(int count=2;count<=4;count++){
            final int selectedCount=count;Button option=new Button(game);option.setText(count+" jugadores");option.setAllCaps(false);option.setTextSize(11);option.setMinWidth(0);option.setMinimumWidth(0);option.setMinHeight(0);option.setPadding(MobileUi.dp(game,4),0,MobileUi.dp(game,4),0);option.setElevation(0);LinearLayout.LayoutParams optionLp=new LinearLayout.LayoutParams(0,-1,1);optionLp.leftMargin=MobileUi.dp(game,3);optionLp.rightMargin=MobileUi.dp(game,3);playerCountRow.addView(option,optionLp);playerCountButtons[count-2]=option;MobileUi.pressable(option);
            option.setOnClickListener(v->{boolean changed=quickMatchPlayerCount!=selectedCount;quickMatchPlayerCount=selectedCount;prefs.put("p2pPlayerCount",selectedCount);game.savePrefs();stylePlayerCountButtons();if(changed)markLocalSettingsChanged();if(refreshLobbiesButton!=null)refreshLobbiesButton.performClick();});
        }
        stylePlayerCountButtons();
        MobileUi.text(internet,"Región preferida · la búsqueda sigue siendo global",12).setTextColor(MobileUi.MUTED);
        regionInput=new Spinner(game);String[] visibleRegions={"AUTO · Global / todas las regiones","BR · Brasil","SA · Sudamérica","US · Norteamérica y México","EU · Europa","ASIA · Asia (incluye China)","CN · China","IN · India","JP · Japón","KR · Corea","MENA · Oriente medio","AF · África","OC · Oceanía"};regionInput.setAdapter(MobileUi.choices(game,visibleRegions));String initialRegion=prefs.data.optString("p2pRegion","AUTO").toUpperCase(java.util.Locale.ROOT);regionInput.setSelection(regionPosition(initialRegion));internet.addView(regionInput,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,46)));
        regionInput.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int position,long id){if(!regionCode(position).equalsIgnoreCase(prefs.data.optString("p2pRegion","AUTO")))markLocalSettingsChanged();}});

        // The playable online search is owned by the native engine menu; this page keeps its
        // shared service diagnostics and public lobby scan without a second input owner.
        quickMatchButton=MobileUi.button(internet,"Buscar partida rápida",()->{});
        setStartIcon(quickMatchButton,R.drawable.ic_tab_network,MobileUi.BACK);
        // Online matchmaking is rendered by the native game engine, not this Android settings dialog.
        quickMatchButton.setVisibility(View.GONE);
        MobileUi.text(internet,"Partida rápida y sus opciones están en el menú nativo: MULTIJUGADOR → P2P DIRECTO → PARTIDA RÁPIDA. La búsqueda dura hasta 60 segundos y muestra el resultado dentro del juego.",12).setTextColor(MobileUi.MUTED);
        openRoomButton=MobileUi.button(internet,"Iniciar partida encontrada",()->{});setStartIcon(openRoomButton,R.drawable.ic_tab_controller,MobileUi.BACK);openRoomButton.setEnabled(false);

        LinearLayout progressRow=new LinearLayout(game);progressRow.setGravity(Gravity.CENTER);progressRow.setPadding(0,MobileUi.dp(game,4),0,MobileUi.dp(game,4));
        ProgressBar quickProgress=new ProgressBar(game);quickProgress.setIndeterminate(true);quickProgress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(MobileUi.ACCENT));
        progressRow.addView(quickProgress,new LinearLayout.LayoutParams(MobileUi.dp(game,28),MobileUi.dp(game,28)));
        progressRow.setVisibility(View.GONE);internet.addView(progressRow,new LinearLayout.LayoutParams(-1,-2));
        Button cancelSearchButton=MobileUi.button(internet,"Cancelar búsqueda",()->{});setStartIcon(cancelSearchButton,R.drawable.ic_exit_launcher,MobileUi.MUTED);cancelSearchButton.setVisibility(View.GONE);
        onlineStatus=MobileUi.text(internet,"Listo · UDP directo prioritario; el relay queda como respaldo cuando la red no permite conexión directa.",13);
        onlineStatus.setTextColor(MobileUi.ACCENT);
        MobileUi.text(internet,"JUGADORES DISPONIBLES · GLOBAL",12).setTextColor(MobileUi.ACCENT);
        lobbySearchInput=new EditText(game);lobbySearchInput.setSingleLine(true);lobbySearchInput.setTextSize(13);lobbySearchInput.setTextColor(MobileUi.TEXT);lobbySearchInput.setHintTextColor(MobileUi.MUTED);lobbySearchInput.setHint("Buscar por nombre de jugador (opcional)");lobbySearchInput.setBackground(MobileUi.panel(game,MobileUi.BACK));lobbySearchInput.setPadding(MobileUi.dp(game,12),0,MobileUi.dp(game,12),0);internet.addView(lobbySearchInput,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,44)));
        refreshLobbiesButton=MobileUi.button(internet,"Escanear jugadores globales",()->{});setStartIcon(refreshLobbiesButton,R.drawable.ic_tab_network,MobileUi.BACK);
        publicLobbiesSummary=MobileUi.text(internet,"La lista global aparecerá cuando configures el servidor HTTPS de señalización.",12);publicLobbiesSummary.setTextColor(MobileUi.MUTED);
        publicLobbiesList=MobileUi.column(game);publicLobbiesList.setPadding(0,MobileUi.dp(game,3),0,0);internet.addView(publicLobbiesList,new LinearLayout.LayoutParams(-1,-2));

        // Advanced REST signalling options are intentionally collapsed by default.
        LinearLayout advanced=section(internet,"Servidor personalizado · opciones avanzadas");
        MobileUi.text(advanced,"Se usa GB_SIGNALING_URL como valor predeterminado de compilación; esta caja lo sobrescribe. Render Free puede tardar hasta 60 s en despertar: la app espera a /health. Para Internet debe existir un servicio HTTPS compartido; abajo hay un modo LAN sin servidor para teléfonos de la misma red.",12);
        serverUrlInput=new EditText(game);EditText serverUrl=serverUrlInput;serverUrl.setSingleLine(true);serverUrl.setTextSize(14);serverUrl.setTextColor(MobileUi.TEXT);serverUrl.setHintTextColor(MobileUi.MUTED);
        serverUrl.setHint("URL HTTPS del servidor de señalización");
        String savedServer = prefs.data.optString("p2pServerUrl", "");
        serverUrl.setText(savedServer.trim().isEmpty() ? BuildFeatures.SIGNALING_URL : savedServer);
        serverUrl.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        serverUrl.setBackground(MobileUi.panel(game,MobileUi.BACK));serverUrl.setPadding(MobileUi.dp(game,12),0,MobileUi.dp(game,12),0);
        advanced.addView(serverUrl,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,46)));
        final String initialServerUrl=serverUrl.getText().toString().trim();
        serverUrl.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){if(!s.toString().trim().equals(initialServerUrl))markLocalSettingsChanged();}public void afterTextChanged(android.text.Editable e){}});
        MobileUi.text(advanced,"Alcance de la búsqueda",13);
        MobileUi.text(advanced,"La región elegida solo se usa como preferencia de relay; no se filtran jugadores por país. Las salas de la lista deben coincidir en versión, aforo y huella de ROM.",12).setTextColor(MobileUi.MUTED);
        java.util.function.Supplier<String> selectedRegion=()->regionCode(regionInput==null?0:regionInput.getSelectedItemPosition());
        Runnable saveServer=()->{String selectedName=selectedPlayerName();prefs.put("p2pServerUrl",serverUrl.getText().toString().trim());prefs.put("p2pPlayerCount",selectedPlayerCount());prefs.put("p2pRegion",selectedRegion.get());prefs.put("p2pPlayerName",selectedName);prefs.put("onlineName",selectedName);game.savePrefs();};
        final Runnable refreshGlobalLobbies=()->{
            if(dismissed||publicLobbiesSummary==null||publicLobbiesList==null)return;
            String base=InternetRoomApi.resolveBase(serverUrl.getText().toString());String nameQuery=lobbySearchInput==null?"":lobbySearchInput.getText().toString().trim();int capacity=selectedPlayerCount();
            if(base.isEmpty()){
                publicLobbiesSummary.setText("Servidor requerido · abre ‘Servidor personalizado’, configura una URL HTTPS compartida y vuelve a escanear. No se crea ninguna sala automáticamente.");publicLobbiesList.removeAllViews();return;
            }
            publicLobbiesSummary.setText("Buscando jugadores en todas las regiones · aforo "+capacity+" · ROM compatible…");refreshLobbiesButton.setEnabled(false);
            lobbyExecutor.execute(()->{
                try{
                    String fingerprint=game.multiplayerRomFingerprint();if(fingerprint.isEmpty())throw new java.io.IOException("No se pudo verificar la ROM activa.");
                    String path="/v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers="+capacity+"&romFingerprint="+fingerprint+"&name="+android.net.Uri.encode(nameQuery);
                    InternetRoomApi.awaitHealthy(base, message -> game.runOnUiThread(() -> { if(!dismissed) publicLobbiesSummary.setText(message); }));
                    org.json.JSONObject found=InternetRoomApi.get(base,path);org.json.JSONArray lobbies=found.optJSONArray("lobbies");
                    game.runOnUiThread(()->{
                        if(dismissed)return;refreshLobbiesButton.setEnabled(true);publicLobbiesList.removeAllViews();int count=lobbies==null?0:lobbies.length();
                        publicLobbiesSummary.setText(count==0?"No hay salas rápidas esperando para "+capacity+" jugadores con esta ROM en ninguna región.":count+" sala(s) compatible(s) · búsqueda mundial sin filtro de país.");
                        if(count==0){TextView empty=MobileUi.text(publicLobbiesList,"Puedes iniciar ‘Buscar partida rápida’: te quedarás en la cola global y otra persona que seleccione "+capacity+" se unirá a la misma sala.",12);empty.setTextColor(MobileUi.MUTED);return;}
                        for(int i=0;i<count;i++){
                            org.json.JSONObject lobby=lobbies.optJSONObject(i);if(lobby==null)continue;String code=InternetRoomApi.extractCode(lobby.optString("code",""));if(code.length()!=4)continue;
                            LinearLayout card=MobileUi.card(game);card.setPadding(MobileUi.dp(game,12),MobileUi.dp(game,8),MobileUi.dp(game,12),MobileUi.dp(game,8));card.setBackground(MobileUi.panel(game,MobileUi.CARD));LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(-1,-2);cardLp.bottomMargin=MobileUi.dp(game,6);publicLobbiesList.addView(card,cardLp);
                            org.json.JSONArray roomPlayers=lobby.optJSONArray("roomPlayers");StringBuilder names=new StringBuilder();if(roomPlayers!=null)for(int j=0;j<roomPlayers.length();j++){org.json.JSONObject member=roomPlayers.optJSONObject(j);if(member==null)continue;if(names.length()>0)names.append(" · ");names.append(member.optString("name","Jugador"));}
                            MobileUi.text(card,names.length()==0?"Jugador":names.toString(),14).setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
                            MobileUi.text(card,"Región: "+lobby.optString("region","AUTO")+" · "+lobby.optInt("players",1)+" / "+lobby.optInt("maxPlayers",capacity)+" jugadores · ROM compatible",11).setTextColor(MobileUi.ACCENT);
                            TextView enter=MobileUi.text(card,"Para emparejarte, usa el menú nativo: Multijugador → P2P directo → Partida rápida.",10);enter.setTextColor(MobileUi.MUTED);
                        }
                    });
                }catch(Exception ex){String message=InternetRoomApi.conciseError(ex);game.runOnUiThread(()->{if(dismissed)return;refreshLobbiesButton.setEnabled(true);publicLobbiesSummary.setText("No se pudo escanear la lista global: "+message);publicLobbiesList.removeAllViews();});}
            });
        };
        refreshLobbiesButton.setOnClickListener(v->{saveServer.run();refreshGlobalLobbies.run();});
        final Runnable[] lobbyPoller={null};lobbyPoller[0]=new Runnable(){public void run(){if(dismissed||!dialog.isShowing())return;if("Multijugador".equals(selected)&&!p2pQuickSearchActive){refreshGlobalLobbies.run();}handler.postDelayed(this,6500);}};
        handler.postDelayed(lobbyPoller[0],1200);

        final boolean[] searching={false};final int[] animationFrame={0};final Runnable[] searchAnimator={null};
        searchAnimator[0]=new Runnable(){public void run(){
            if(!searching[0]||!dialog.isShowing())return;
            String[] dots={"",".","..","..."};
            onlineStatus.setText("Buscando jugadores compatibles"+dots[animationFrame[0]++%dots.length]+"\nVerificando sala y relay…");
            handler.postDelayed(this,360);
        }};
        final java.util.concurrent.atomic.AtomicBoolean cancelRequested=new java.util.concurrent.atomic.AtomicBoolean(false);
        Runnable stopSearch=()->{searching[0]=false;p2pQuickSearchActive=false;if(searchAnimator[0]!=null)handler.removeCallbacks(searchAnimator[0]);progressRow.setVisibility(View.GONE);cancelSearchButton.setVisibility(View.GONE);quickMatchButton.setEnabled(true);};
        cancelSearchButton.setOnClickListener(v->{if(searching[0]){cancelRequested.set(true);cancelSearchButton.setEnabled(false);onlineStatus.setText("Cancelando búsqueda y liberando la reserva temporal…");}});
        quickMatchButton.setOnClickListener(v->{
            saveServer.run();String base=InternetRoomApi.resolveBase(serverUrl.getText().toString());int capacity=selectedPlayerCount();
            if(base.isEmpty()){
                revealDisclosure(advanced);
                onlineStatus.setText("Búsqueda global no iniciada: configura una URL HTTPS de señalización compartida. No se creará una sala local ni se mostrará como encontrado un jugador que no existe.");
                if(publicLobbiesSummary!=null)publicLobbiesSummary.setText("Servidor requerido para descubrir jugadores en todo el mundo.");
                return;
            }
            final String matchName=selectedPlayerName();final String matchRegion=selectedRegion.get();
            searching[0]=true;p2pQuickSearchActive=true;cancelRequested.set(false);cancelSearchButton.setEnabled(true);cancelSearchButton.setVisibility(View.VISIBLE);animationFrame[0]=0;progressRow.setVisibility(View.VISIBLE);quickMatchButton.setEnabled(false);
            onlineStatus.setText("Buscando jugadores con la misma ROM…");handler.post(searchAnimator[0]);
            networkExecutor.execute(()->{String heldCode="",heldToken="";try{
                InternetRoomApi.awaitHealthy(base, message -> game.runOnUiThread(() -> { if(!dismissed) onlineStatus.setText(message); }));
                String romFingerprint=game.multiplayerRomFingerprint();
                if(romFingerprint.isEmpty())throw new java.io.IOException("No se pudo verificar la ROM activa. Reinicia el juego con una ROM compatible antes de buscar partida.");
                JSONObject request=InternetRoomApi.object("build","4.8","mode","race","region",matchRegion,"maxPlayers",String.valueOf(capacity),"romFingerprint",romFingerprint,"playerName",matchName);
                request.put("relayLatencies",InternetRoomApi.measureRelayLatencies(base));
                JSONObject result=InternetRoomApi.post(base,"/v1/matchmaking/quick",request);String tok=result.optString("token","");heldToken=tok;heldCode=InternetRoomApi.extractCode(result.optString("code",""));
                for(int attempt=0;attempt<50;attempt++){
                    if(cancelRequested.get())throw new java.io.IOException("Búsqueda cancelada.");
                    if("matched".equals(result.optString("status"))||result.optInt("players",1)>=result.optInt("maxPlayers",capacity))break;
                    Thread.sleep(Math.max(800,result.optLong("pollAfterMs",1200)));
                    if(cancelRequested.get())throw new java.io.IOException("Búsqueda cancelada.");
                    JSONObject poll=InternetRoomApi.object("build","4.8","mode","race","region",matchRegion,"maxPlayers",String.valueOf(capacity),"token",tok,"romFingerprint",romFingerprint,"playerName",matchName);
                    result=InternetRoomApi.post(base,"/v1/matchmaking/quick",poll);
                }
                if(cancelRequested.get())throw new java.io.IOException("Búsqueda cancelada.");
                if(!"matched".equals(result.optString("status"))&&result.optInt("players",1)<result.optInt("maxPlayers",capacity))throw new java.io.IOException("No hubo suficientes jugadores dentro del tiempo de búsqueda.");
                final JSONObject matched=result;String code=InternetRoomApi.extractCode(matched.optString("code",""));String relay=matched.optString("relayHost","");int port=matched.optInt("relayPort",27312);
                if(code.length()!=4||relay.isEmpty()||port<1||port>65535)throw new java.io.IOException("La señalización encontró una respuesta incompleta: falta código de cuatro caracteres o relay válido.");
                if(!romFingerprint.equals(matched.optString("romFingerprint","").toLowerCase(java.util.Locale.ROOT)))throw new java.io.IOException("El servidor no confirmó la misma huella de ROM. Actualiza el servidor de señalización.");
                game.runOnUiThread(()->{
                    stopSearch.run();
                    if(!game.configureInternetRoom(code,matched.optString("token",tok),matched.optString("role","guest"),relay,port,matched.optInt("maxPlayers",capacity))){onlineStatus.setText("Encontré una sala, pero el motor nativo no pudo activar el código.");return;}
                    preparedOnlineRoomCode=code;
                    p2pRoomPrepared=true;openRoomButton.setEnabled(true);onlineStatus.setText("Partida encontrada · "+matched.optInt("players",capacity)+" jugadores · UDP directo primero; respaldo configurado: "+relay+".");
                    if(fromNativeMultiplayer){game.requestNativeP2pLaunch();dialog.dismiss();}
                });
            }catch(Exception ex){
                if(!heldCode.isEmpty()&&!heldToken.isEmpty())try{InternetRoomApi.post(base,"/v1/rooms/"+heldCode+"/leave",InternetRoomApi.object("token",heldToken));}catch(Exception ignored){}
                final String message=ex.getMessage()==null?"error de conexión":ex.getMessage();
                game.runOnUiThread(()->{stopSearch.run();onlineStatus.setText("Búsqueda finalizada: "+message);});
            }});
        });

        openRoomButton.setOnClickListener(v->{
            if(!p2pRoomPrepared||preparedOnlineRoomCode.length()!=4){onlineStatus.setText("No hay una partida rápida confirmada para iniciar.");return;}
            if(!fromNativeMultiplayer){onlineStatus.setText("La partida fue encontrada. Abre Multijugador → P2P directo desde el menú nativo para entrar al motor.");return;}
            game.requestNativeP2pLaunch();dialog.dismiss();
        });

        LinearLayout local=section(page,"Multijugador local · dispositivos cercanos");
        MobileUi.text(local,"Modo solo para teléfonos próximos. Wi-Fi Direct y Bluetooth no son la conexión online.",13);
        localRoomStatusView=MobileUi.text(local,game.localRoomStatus(),14);localRoomStatusView.setTextColor(MobileUi.ACCENT);
        MobileUi.text(local,"LAN directo funciona sin el servidor cuando ambos teléfonos están en la misma Wi-Fi/hotspot. Se usa la sesión nativa local de 2 jugadores y un código GBLAN://IP:PUERTO real; no es un código global de Internet.",12).setTextColor(MobileUi.MUTED);
        LinearLayout roomActions=MobileUi.column(game);local.addView(roomActions);
        MobileUi.button(roomActions,"Crear sala · LAN / hotspot sin servidor",()->game.startLanRoom(true, ""));
        MobileUi.button(roomActions,"Copiar código de la sala LAN",()->{
            String invite=game.localRoomInviteCode();
            if(invite==null||invite.isEmpty()){localRoomStatusView.setText("Primero crea la sala LAN; el código aparece cuando la escucha TCP está abierta.");return;}
            android.content.ClipboardManager cm=(android.content.ClipboardManager)game.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if(cm!=null){cm.setPrimaryClip(android.content.ClipData.newPlainText("Código LAN Golden Balloon",invite));localRoomStatusView.setText("Código LAN copiado: "+invite);}
        });
        MobileUi.button(roomActions,"Unirse · pegar código/IP LAN",()->{
            EditText invite=new EditText(game);invite.setSingleLine(true);invite.setTextSize(16);invite.setHint("GBLAN://192.168.1.20:37233");
            new AlertDialog.Builder(game).setTitle("Conexión LAN directa").setMessage("Pega el código que muestra el anfitrión. Ambos teléfonos deben estar en la misma Wi-Fi o hotspot.").setView(invite).setNegativeButton("Cancelar",null).setPositiveButton("Conectar",(d,w)->game.startLanRoom(false,invite.getText().toString().trim())).show();
        });
        MobileUi.button(roomActions,"Crear sala · Wi-Fi Direct",()->game.openNativeMultiplayerLink(0));
        MobileUi.button(roomActions,"Unirse · Wi-Fi Direct",()->game.openNativeMultiplayerLink(1));
        MobileUi.button(roomActions,"Crear sala · Bluetooth",()->game.openNativeMultiplayerLink(2));
        MobileUi.button(roomActions,"Entrar · Bluetooth",()->game.openNativeMultiplayerLink(3));
        MobileUi.button(roomActions,"Cerrar sala local",()->game.openNativeMultiplayerLink(4));

        LinearLayout graphics=section(page,"Imagen de este teléfono");
        MobileUi.text(graphics,"El perfil afecta solo al renderizado local. Super Lite reduce carga gráfica, pero no arregla la latencia de red.",13);
        MobileUi.button(graphics,"Aplicar Super Lite",()->{
            String[][] values={{"Video.RenderScale","0.5"},{"Video.MSAA","0"},{"Video.AnisotropicFiltering","1"},{"Video.Mipmaps","0"},{"Video.RemasterFX","0"},{"Video.WorldShadows","off"},{"Video.FrameLimit","30"}};
            for(String[] pair:values)if(setters.containsKey(pair[0]))setters.get(pair[0]).accept(pair[1]);
            status.setText("Super Lite preparado: escala 0,5×, MSAA apagado, efectos reducidos, límite de 30 FPS. Pulsa Aplicar.");
        });
        MobileUi.button(graphics,"Aplicar Gráficos para gama baja",()->{
            String[][] values={{"Video.RenderScale","0.5"},{"Video.MSAA","0"},{"Video.AnisotropicFiltering","1"},{"Video.Mipmaps","0"},{"Video.RemasterFX","0"},{"Video.WorldShadows","off"},{"Video.FrameLimit","30"},{"Video.MotionSmoothing","off"},{"Video.Mode","pure"},{"Video.HighResolutionText","0"},{"Enhancements.LodBias","0"},{"Enhancements.DrawDistance","70"},{"Video.Aspect","4:3"},{"Video.WidescreenHUD","0"}};
            for(String[] pair:values)if(setters.containsKey(pair[0]))setters.get(pair[0]).accept(pair[1]);
            status.setText("Gráficos para gama baja preparado: pixelado al mínimo, sin efectos, 30 FPS. Pulsa Aplicar.");
        });
    }
    private boolean activeOnlineMatch() {
        try { return GameActivity.nativeOnlineRaceActive(); }
        catch (UnsatisfiedLinkError | RuntimeException ex) { return false; }
    }

    void updateLocalRoomStatus(String message) {
        if(localRoomStatusView!=null)game.runOnUiThread(()->localRoomStatusView.setText(message==null?"":message));
    }
    private void buildContentPacksPage() {
        LinearLayout page=pages.get("Mods y texturas");

        // Ordered segmented tab bar first, at the very top of the interface:
        // Tienda · Instalados · Texturas · Pistas · Legacy
        LinearLayout navBar=MobileUi.card(game);
        navBar.setPadding(MobileUi.dp(game,6),MobileUi.dp(game,6),MobileUi.dp(game,6),MobileUi.dp(game,6));
        LinearLayout.LayoutParams navLp=new LinearLayout.LayoutParams(-1,-2);
        navLp.bottomMargin=MobileUi.dp(game,8);
        page.addView(navBar,navLp);
        LinearLayout tabsRow=new LinearLayout(game);tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);
        navBar.addView(tabsRow,new LinearLayout.LayoutParams(-1,-2));
        String[] names={"Tienda","Instalados","Texturas","Pistas","Legacy"};
        int[] icons={R.drawable.ic_tab_store,R.drawable.ic_tab_mods,R.drawable.ic_tab_textures,R.drawable.ic_tab_tracks,R.drawable.ic_tab_legacy};
        contentSubIcons=icons;
        contentSubTabs=new Button[names.length];
        for(int i=0;i<names.length;i++){
            final int index=i;Button tab=new Button(game);tab.setAllCaps(false);tab.setText(names[i]);tab.setTextSize(11);
            tab.setMinWidth(0);tab.setMinimumWidth(0);tab.setMinHeight(0);
            tab.setPadding(MobileUi.dp(game,4),0,MobileUi.dp(game,4),0);tab.setGravity(Gravity.CENTER);tab.setElevation(0);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,MobileUi.dp(game,44),1);
            lp.leftMargin=MobileUi.dp(game,2);lp.rightMargin=MobileUi.dp(game,2);
            tab.setLayoutParams(lp);contentSubTabs[i]=tab;tabsRow.addView(tab);
            MobileUi.pressable(tab);
            tab.setOnClickListener(v->showContentSubpage(index));
        }

        // Hero: one universal install button + the three main actions.
        LinearLayout intro=contentSection(page,"Gestor de mods",R.drawable.ic_tab_mods);
        TextView title=MobileUi.text(intro,"MODS · TIENDA · TEXTURAS",18);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-black",0));
        setStartIcon(title,R.drawable.ic_tab_mods,MobileUi.ACCENT);
        MobileUi.text(intro,"Instala mods, texturas, pistas y parches Legacy desde la tienda, desde un archivo o escaneando tu carpeta de mods. Todo se monta como capas de solo lectura: tu ROM original nunca se sobrescribe.",13);
        Button install=GoldUi.button(intro,"＋  Instalar mod",true,game::installAnyMod);
        install.setTextSize(17);install.setMinHeight(MobileUi.dp(game,58));
        MobileUi.text(intro,"Un solo botón para cualquier tipo de mod: el motor detecta automáticamente si es un paquete nativo, texturas, una pista o un parche Legacy.",11).setTextColor(MobileUi.MUTED);
        LinearLayout actions=new LinearLayout(game);actions.setOrientation(LinearLayout.HORIZONTAL);actions.setGravity(Gravity.CENTER_VERTICAL);
        intro.addView(actions,new LinearLayout.LayoutParams(-1,-2));
        Button store=MobileUi.button(actions,"🛒  Tienda",()->showContentSubpage(0));
        Button scan=MobileUi.button(actions,"🔎  Escanear carpeta",this::scanExternalModsFolder);
        Button restart=MobileUi.button(actions,"↻  Reiniciar y aplicar",game::restartForContentPacks);
        for(Button b:new Button[]{store,scan,restart}){
            b.setTextSize(11);b.setMinWidth(0);b.setMinimumWidth(0);
            b.setPadding(MobileUi.dp(game,4),0,MobileUi.dp(game,4),0);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,MobileUi.dp(game,46),1);
            lp.leftMargin=MobileUi.dp(game,3);lp.rightMargin=MobileUi.dp(game,3);b.setLayoutParams(lp);
        }
        contentImportStatus=MobileUi.text(intro,"Listo. El progreso de descargas e instalaciones aparecerá aquí.",11);contentImportStatus.setTextColor(MobileUi.MUTED);
        contentImportProgress=new ProgressBar(game,null,android.R.attr.progressBarStyleHorizontal);contentImportProgress.setMax(1000);contentImportProgress.setProgress(0);contentImportProgress.setVisibility(View.GONE);intro.addView(contentImportProgress,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,5)));
        LinearLayout formats=GoldUi.disclosure(intro,"Formatos y compatibilidad");
        MobileUi.text(formats,"Formatos nativos: pack.ini y texturas Rice/GLideN64 (sección Texturas, aparte). Legacy XDelta exige una base limpia US 1.0 o US 1.1 de 12 MiB y se procesa en una ROM de trabajo privada; los ZIP sin rom-base.json usan la revisión de tu ROM importada tras verificar su huella. US 1.0 no está habilitada para el fingerprint de partidas online. Los paquetes .dkrmap se validan y quedan en el catálogo de pistas, pendientes del runtime de carreras.",12).setTextColor(MobileUi.MUTED);

        LinearLayout storePanel=MobileUi.column(game);storePanel.setPadding(0,MobileUi.dp(game,4),0,0);storePanel.setVisibility(View.GONE);page.addView(storePanel,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout modsPanel=MobileUi.column(game);modsPanel.setPadding(0,MobileUi.dp(game,4),0,0);page.addView(modsPanel,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout texturesPanel=MobileUi.column(game);texturesPanel.setPadding(0,MobileUi.dp(game,4),0,0);texturesPanel.setVisibility(View.GONE);page.addView(texturesPanel,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout tracksPanel=MobileUi.column(game);tracksPanel.setPadding(0,MobileUi.dp(game,4),0,0);tracksPanel.setVisibility(View.GONE);page.addView(tracksPanel,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout legacyPanel=MobileUi.column(game);legacyPanel.setPadding(0,MobileUi.dp(game,4),0,0);legacyPanel.setVisibility(View.GONE);page.addView(legacyPanel,new LinearLayout.LayoutParams(-1,-2));
        contentPanels=new LinearLayout[]{storePanel,modsPanel,texturesPanel,tracksPanel,legacyPanel};

        buildStorePanel(storePanel);

        // Scan results card (appears after scanning a folder).
        scanCard=contentSection(modsPanel,"Carpeta de mods escaneada",R.drawable.ic_tab_repository);
        scanCard.setVisibility(View.GONE);
        scanSummary=MobileUi.text(scanCard,"",12);scanSummary.setTextColor(MobileUi.MUTED);
        scanResultsList=MobileUi.column(game);scanCard.addView(scanResultsList,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout scanActions=new LinearLayout(game);scanActions.setOrientation(LinearLayout.HORIZONTAL);
        scanCard.addView(scanActions,new LinearLayout.LayoutParams(-1,-2));
        Button installAll=MobileUi.button(scanActions,"Instalar todos",()->game.installScannedMods(new ArrayList<>(lastScan)));
        Button chooseFolder=MobileUi.button(scanActions,"Elegir otra carpeta…",game::scanModsFolder);
        for(Button b:new Button[]{installAll,chooseFolder}){
            b.setTextSize(11);b.setMinWidth(0);b.setMinimumWidth(0);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,MobileUi.dp(game,44),1);
            lp.leftMargin=MobileUi.dp(game,3);lp.rightMargin=MobileUi.dp(game,3);b.setLayoutParams(lp);
        }

        LinearLayout modsHeader=contentSection(modsPanel,"Mods instalados",R.drawable.ic_tab_mods);
        MobileUi.text(modsHeader,"Activa o desactiva capas con comprobaciones de integridad, dependencias y conflictos. El orden usa pack.priority.",12);
        Button restore=MobileUi.button(modsHeader,"♻  Restaurar último paquete retirado",this::restoreLatestRemovedPack);
        restore.setTextSize(11);
        modsSummary=MobileUi.text(modsHeader,"Buscando paquetes…",12);modsSummary.setTextColor(MobileUi.MUTED);
        installedModsList=MobileUi.column(game);modsPanel.addView(installedModsList,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout texturesHeader=contentSection(texturesPanel,"Texturas instaladas",R.drawable.ic_tab_textures);
        MobileUi.text(texturesHeader,"Sección aparte para packs de texturas Rice/GLideN64: tamaño, entradas y avisos de cada paquete. Para añadir uno nuevo usa el botón «＋ Instalar mod» de arriba; se clasifica solo.",12);
        texturesSummary=MobileUi.text(texturesHeader,"Buscando texturas…",12);texturesSummary.setTextColor(MobileUi.MUTED);
        installedTexturesList=MobileUi.column(game);texturesPanel.addView(installedTexturesList,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout tracksHeader=contentSection(tracksPanel,"Pistas personalizadas",R.drawable.ic_tab_tracks);
        MobileUi.text(tracksHeader,"Paquetes DKR-R .dkrmap/ZIP validados (manifiesto, música y vínculo textureDigest). Quedan en el catálogo privado como pendientes de runtime hasta integrar el cargador nativo de carreras.",12);
        tracksSummary=MobileUi.text(tracksHeader,"Buscando pistas…",12);tracksSummary.setTextColor(MobileUi.MUTED);
        installedTracksList=MobileUi.column(game);tracksPanel.addView(installedTracksList,new LinearLayout.LayoutParams(-1,-2));

        buildLegacyPanel(legacyPanel);
        showContentSubpage(1);
        refreshContentPacks();refreshLegacyMods();
    }

    private int[] contentSubIcons;

    private void showContentSubpage(int selectedIndex){
        if(contentPanels==null)return;
        contentSubIndex=selectedIndex;
        for(int i=0;i<contentPanels.length;i++){
            boolean active=i==selectedIndex;
            LinearLayout panel=contentPanels[i];
            if(active&&panel.getVisibility()!=View.VISIBLE){
                panel.setVisibility(View.VISIBLE);
                panel.setAlpha(0f);panel.setTranslationY(MobileUi.dp(game,10));
                panel.animate().alpha(1f).translationY(0f).setDuration(230)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }else if(!active){
                panel.setVisibility(View.GONE);
            }
            Button tab=contentSubTabs[i];
            tab.setBackground(MobileUi.rounded(active?MobileUi.ACCENT:MobileUi.CARD));
            tab.setTextColor(active?MobileUi.BACK:MobileUi.TEXT);
            setStartIcon(tab,contentSubIcons[i],active?MobileUi.BACK:MobileUi.TEXT);
            if(active){tab.animate().cancel();tab.setScaleX(.94f);tab.setScaleY(.94f);
                tab.animate().scaleX(1f).scaleY(1f).setDuration(210)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.8f)).start();}
        }
        if(selectedIndex==0)ensureStoreLoaded();
        if(selectedIndex==4)status.setText("Legacy: ROM limpia US 1.0 o US 1.1 verificada. Los ZIP sin rom-base.json usan automáticamente la ROM importada; si incluyen manifiesto, la base debe coincidir. La ROM original permanece intacta.");
    }

    // ---------- Tienda de mods ----------

    private void buildStorePanel(LinearLayout panel){
        LinearLayout head=contentSection(panel,"Tienda de mods",R.drawable.ic_tab_store);
        MobileUi.text(head,"Catálogo de la comunidad DKR-R. Pulsa «Instalar» y el mod se descarga, se verifica su huella SHA-256 y se instala directamente en la sección que le corresponda.",12);
        storeSearch=new EditText(game);
        storeSearch.setHint("Buscar mods, autores…");
        storeSearch.setTextColor(MobileUi.TEXT);storeSearch.setHintTextColor(MobileUi.MUTED);
        storeSearch.setTextSize(13);storeSearch.setSingleLine(true);
        storeSearch.setBackground(MobileUi.panel(game,MobileUi.BACK));
        storeSearch.setPadding(MobileUi.dp(game,12),MobileUi.dp(game,9),MobileUi.dp(game,12),MobileUi.dp(game,9));
        head.addView(storeSearch,new LinearLayout.LayoutParams(-1,-2));
        storeSearch.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){renderStore();}
            public void afterTextChanged(android.text.Editable s){}
        });
        LinearLayout chips=new LinearLayout(game);chips.setOrientation(LinearLayout.HORIZONTAL);chips.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(chips,new LinearLayout.LayoutParams(-1,-2));
        for(String filter:new String[]{"Todos","Mods","Texturas","Pistas","Legacy"}){
            Button chip=new Button(game);chip.setAllCaps(false);chip.setText(filter);chip.setTextSize(11);
            chip.setMinWidth(0);chip.setMinimumWidth(0);chip.setMinHeight(0);chip.setElevation(0);
            chip.setPadding(MobileUi.dp(game,6),0,MobileUi.dp(game,6),0);chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,MobileUi.dp(game,36),1);
            lp.leftMargin=MobileUi.dp(game,2);lp.rightMargin=MobileUi.dp(game,2);chip.setLayoutParams(lp);
            chip.setTag("store-chip:"+filter);
            MobileUi.pressable(chip);
            chip.setOnClickListener(v->{storeFilter=filter;styleStoreChips(chips);renderStore();});
            chips.addView(chip);
        }
        styleStoreChips(chips);
        storeSummary=MobileUi.text(head,"Abre la tienda para cargar el catálogo.",12);storeSummary.setTextColor(MobileUi.MUTED);
        Button reload=MobileUi.button(head,"↻  Actualizar catálogo",()->{storeLoaded=false;ensureStoreLoaded();});
        reload.setTextSize(11);
        storeList=MobileUi.column(game);panel.addView(storeList,new LinearLayout.LayoutParams(-1,-2));
    }

    private void styleStoreChips(LinearLayout chips){
        for(int i=0;i<chips.getChildCount();i++){
            View child=chips.getChildAt(i);
            if(child instanceof Button&&child.getTag()!=null){
                boolean active=("store-chip:"+storeFilter).equals(child.getTag());
                ((Button)child).setBackground(MobileUi.rounded(active?MobileUi.ACCENT:MobileUi.CARD));
                ((Button)child).setTextColor(active?MobileUi.BACK:MobileUi.TEXT);
            }
        }
    }

    private void ensureStoreLoaded(){
        if(storeLoaded||storeLoading||dismissed)return;
        storeLoading=true;
        if(storeSummary!=null)storeSummary.setText("Cargando catálogo de la tienda…");
        networkExecutor.execute(()->{
            try{
                List<ModStoreClient.Item> items=ModStoreClient.fetchCatalogue();
                handler.post(()->{
                    storeLoading=false;storeLoaded=true;storeItems=items;
                    if(!dismissed)renderStore();
                });
            }catch(Exception ex){
                String message=ex.getMessage()==null?"Sin conexión con la tienda.":ex.getMessage();
                handler.post(()->{
                    storeLoading=false;
                    if(!dismissed&&storeSummary!=null)
                        storeSummary.setText("No se pudo cargar la tienda: "+message+" Comprueba tu conexión y pulsa «Actualizar catálogo».");
                });
            }
        });
    }

    private String storeBucket(ModStoreClient.Item item){
        String cat=item.category==null?"":item.category;
        if(cat.contains("texture"))return "Texturas";
        if(cat.contains("track")||".dkrmap".equals(item.extension))return "Pistas";
        if(cat.contains("legacy")||".xdelta".equals(item.extension))return "Legacy";
        return "Mods";
    }

    private void renderStore(){
        if(storeList==null||dismissed)return;
        storeList.removeAllViews();
        if(storeItems==null){
            if(storeSummary!=null&&!storeLoading)storeSummary.setText("Abre la tienda para cargar el catálogo.");
            return;
        }
        String query=storeSearch==null?"":storeSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<ModStoreClient.Item> visible=new ArrayList<>();
        for(ModStoreClient.Item item:storeItems){
            if(!"Todos".equals(storeFilter)&&!storeFilter.equals(storeBucket(item)))continue;
            if(!query.isEmpty()&&!(item.title+" "+item.author+" "+item.summary).toLowerCase(Locale.ROOT).contains(query))continue;
            visible.add(item);
        }
        Collections.sort(visible,(a,b)->{
            int byLevel=Integer.compare(b.compatibilityLevel(),a.compatibilityLevel());
            return byLevel!=0?byLevel:a.title.compareToIgnoreCase(b.title);
        });
        Set<String> installedNames=new HashSet<>();
        for(InstalledPack pack:contentPacksSnapshot)installedNames.add(pack.file.getName().toLowerCase(Locale.ROOT));
        if(storeSummary!=null)storeSummary.setText("Catálogo: "+storeItems.size()+" elemento(s) · mostrando "+visible.size()
            +("Todos".equals(storeFilter)?"":" en "+storeFilter)+".");
        int shown=0;
        for(ModStoreClient.Item item:visible){
            if(shown>=60){
                MobileUi.text(storeList,"…y "+(visible.size()-shown)+" más. Usa el buscador o los filtros para acotar.",12).setTextColor(MobileUi.MUTED);
                break;
            }
            addStoreRow(item,installedNames,shown++);
        }
        if(visible.isEmpty())MobileUi.text(storeList,"Nada coincide con ese filtro o búsqueda.",12).setTextColor(MobileUi.MUTED);
    }

    private void addStoreRow(ModStoreClient.Item item,Set<String> installedNames,int index){
        LinearLayout card=MobileUi.card(game);
        LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(-1,-2);
        cardLp.bottomMargin=MobileUi.dp(game,8);
        storeList.addView(card,cardLp);
        LinearLayout row=new LinearLayout(game);row.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(row,new LinearLayout.LayoutParams(-1,-2));
        ImageView cover=new ImageView(game);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(MobileUi.panel(game,MobileUi.BACK));
        LinearLayout.LayoutParams coverLp=new LinearLayout.LayoutParams(MobileUi.dp(game,84),MobileUi.dp(game,84));
        coverLp.rightMargin=MobileUi.dp(game,10);
        row.addView(cover,coverLp);
        if(item.coverImageUrl!=null&&!item.coverImageUrl.isEmpty()){
            final String url=item.coverImageUrl;
            cover.setTag(url);
            android.graphics.Bitmap cached=ModStoreClient.cachedCoverImage(url);
            if(cached!=null)cover.setImageBitmap(cached);
            else contentExecutor.execute(()->{
                android.graphics.Bitmap bitmap=ModStoreClient.fetchCoverImage(game,url,MobileUi.dp(game,168),MobileUi.dp(game,168));
                if(bitmap!=null)handler.post(()->{if(!dismissed&&url.equals(cover.getTag()))cover.setImageBitmap(bitmap);});
            });
        }
        LinearLayout details=MobileUi.column(game);details.setPadding(0,0,MobileUi.dp(game,8),0);
        row.addView(details,new LinearLayout.LayoutParams(0,-2,1f));
        TextView name=MobileUi.text(details,item.title,14);
        name.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        String meta=storeBucket(item)+" · por "+item.author+(item.version==null||item.version.isEmpty()?"":" · v"+item.version)+(item.downloads>0?" · ⬇ "+item.downloads:"");
        MobileUi.text(details,meta,11).setTextColor(MobileUi.ACCENT);
        TextView summary=MobileUi.text(details,item.summary,11);summary.setTextColor(MobileUi.MUTED);summary.setMaxLines(3);
        TextView compat=MobileUi.text(details,item.compatibilityLabel(),10);
        compat.setTextColor(item.compatibilityLevel()==2?0xff86efac:item.compatibilityLevel()==1?0xffffc27a:0xffffb4b4);
        LinearLayout actions=new LinearLayout(game);actions.setOrientation(LinearLayout.VERTICAL);
        row.addView(actions,new LinearLayout.LayoutParams(MobileUi.dp(game,104),-2));
        boolean already=installedNames.contains((item.title+".zip").toLowerCase(Locale.ROOT));
        Button install=MobileUi.button(actions,already?"Reinstalar":"Instalar",()->installStoreItem(item));
        styleContentAction(install,item.canInstall());
        if(!item.canInstall()){
            install.setEnabled(false);install.setText("No instalable");
            String reason=item.unsupportedReason();
            if(reason!=null&&!reason.isEmpty())MobileUi.text(details,reason,10).setTextColor(MobileUi.MUTED);
        }
        MobileUi.enter(card,index);
    }

    private void installStoreItem(ModStoreClient.Item item){
        // Game-owned background thread: leaving settings and playing on
        // does not cancel the download or the install.
        showContentSubpage(storeBucket(item).equals("Texturas")?2:storeBucket(item).equals("Pistas")?3:storeBucket(item).equals("Legacy")?4:1);
        game.downloadAndInstallStoreItem(item);
    }

    // ---------- Escaneo de carpeta de mods ----------

    private void scanExternalModsFolder(){
        File dir=game.externalModsDir();
        List<GameActivity.ScannedMod> found=new ArrayList<>();
        if(dir!=null){
            File[] files=dir.listFiles();
            if(files!=null){
                Arrays.sort(files,(a,b)->a.getName().compareToIgnoreCase(b.getName()));
                for(File file:files){
                    if(!file.isFile())continue;
                    String lower=file.getName().toLowerCase(Locale.ROOT);
                    if(lower.endsWith(".zip")||lower.endsWith(".dkrmap")||lower.endsWith(".xdelta")||lower.endsWith(".vcdiff"))
                        found.add(new GameActivity.ScannedMod(file));
                }
            }
        }
        String where=dir==null?"carpeta de mods no disponible":dir.getAbsolutePath();
        renderScanResults(found,"Carpeta de mods de la app:\n"+where
            +"\nCopia ahí tus archivos con el explorador del teléfono y vuelve a escanear, o elige otra carpeta.");
    }

    /** Results from the folder picker (GameActivity walk). */
    void showScannedMods(List<GameActivity.ScannedMod> found){
        renderScanResults(found==null?new ArrayList<>():found,"Carpeta elegida por ti.");
    }

    private void renderScanResults(List<GameActivity.ScannedMod> found,String sourceLabel){
        if(scanCard==null||dismissed)return;
        lastScan=new ArrayList<>(found);
        scanCard.setVisibility(View.VISIBLE);
        scanSummary.setText(sourceLabel+"\nEncontrados: "+found.size()+" archivo(s) instalable(s).");
        scanResultsList.removeAllViews();
        int index=0;
        for(GameActivity.ScannedMod mod:found){
            LinearLayout row=new LinearLayout(game);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);
            scanResultsList.addView(row,new LinearLayout.LayoutParams(-1,-2));
            LinearLayout details=MobileUi.column(game);details.setPadding(0,0,MobileUi.dp(game,8),0);
            row.addView(details,new LinearLayout.LayoutParams(0,-2,1f));
            TextView name=MobileUi.text(details,mod.name,13);
            name.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
            String lower=mod.name.toLowerCase(Locale.ROOT);
            String kind=lower.endsWith(".xdelta")||lower.endsWith(".vcdiff")?"Parche Legacy"
                :lower.endsWith(".dkrmap")?"Pista DKR-R":"Paquete ZIP (mod o texturas)";
            String size=mod.size>0?" · "+android.text.format.Formatter.formatShortFileSize(game,mod.size):"";
            MobileUi.text(details,kind+size,11).setTextColor(MobileUi.MUTED);
            Button install=MobileUi.button(row,"Instalar",()->{setFloatingTitle(mod.name);game.installScannedMod(mod);});
            styleContentAction(install,true);
            install.setLayoutParams(new LinearLayout.LayoutParams(MobileUi.dp(game,104),MobileUi.dp(game,40)));
            MobileUi.enter(row,index++);
        }
        if(found.isEmpty())
            MobileUi.text(scanResultsList,"No hay archivos .zip, .dkrmap ni .xdelta en esa carpeta todavía.",12).setTextColor(MobileUi.MUTED);
        showContentSubpage(1);
        MobileUi.enter(scanCard,0);
    }

    /** Lifecycle hooks retained for GameActivity compatibility; there is no in-game store view. */
    void onHostPause(){ }
    void onHostResume(){ }
    void onMemoryPressure(){ }

    private void buildLegacyPanel(LinearLayout panel){
        LinearLayout head=contentSection(panel,"Legacy / ROM hacks",R.drawable.ic_tab_legacy);
        MobileUi.text(head,"Detector automático XDelta/VCDIFF ARM64/ARMv7. Analiza el contenido del archivo o ZIP, detecta parches aunque cambien de extensión y muestra cantidad/tamaño antes de aplicar. Admite VCDIFF estándar xdelta3 con compresión none, DJW, FGK o LZMA; distingue variantes independientes de cadenas con manifiesto. La compatibilidad DKR solo se confirma después de decodificar y validar la ROM resultante, su revisión y la tabla de recursos. Otros juegos, bases incorrectas, formatos no compatibles o ROMs expandidas se rechazan sin alterar la ROM original.",12);
        TextView rom=MobileUi.text(head,LegacyModManager.requirementDetails(),11);rom.setTextColor(0xffffc27a);
        legacyImportStatus=MobileUi.text(head,pendingLegacyStatus.isEmpty()?"ESTADO XDELTA · pendiente de verificar. La base y la salida se confirmarán al importar.":pendingLegacyStatus,12);
        legacyImportStatus.setPadding(MobileUi.dp(game,9),MobileUi.dp(game,7),MobileUi.dp(game,9),MobileUi.dp(game,7));
        applyLegacyStatusStyle();
        MobileUi.text(head,"Para añadir un parche usa el botón «＋ Instalar mod» de arriba: detecta el XDelta automáticamente.",11).setTextColor(MobileUi.MUTED);
        MobileUi.button(head,"↩  Desactivar Legacy y volver a ROM original",()->confirmDeactivateLegacy());
        legacySummary=MobileUi.text(head,"Buscando ROMs de trabajo Legacy…",12);legacySummary.setTextColor(MobileUi.MUTED);
        legacyModsList=MobileUi.column(game);panel.addView(legacyModsList,new LinearLayout.LayoutParams(-1,-2));
    }

    void updateLegacyImportStatus(String message,int state){
        Runnable update=()->{
            pendingLegacyStatus=message==null?"":message;
            pendingLegacyStatusState=Math.max(0,Math.min(2,state));
            if(legacyImportStatus!=null){legacyImportStatus.setText(pendingLegacyStatus);applyLegacyStatusStyle();}
        };
        if(Looper.myLooper()==Looper.getMainLooper())update.run();else handler.post(update);
    }

    private void applyLegacyStatusStyle(){
        if(legacyImportStatus==null)return;
        if(pendingLegacyStatusState==1){
            legacyImportStatus.setTextColor(0xff86efac);
            legacyImportStatus.setBackground(MobileUi.rounded(0xdd14532d));
        }else if(pendingLegacyStatusState==2){
            legacyImportStatus.setTextColor(0xffffcaca);
            legacyImportStatus.setBackground(MobileUi.rounded(0xdd7f1d1d));
        }else{
            legacyImportStatus.setTextColor(MobileUi.TEXT);
            legacyImportStatus.setBackground(MobileUi.rounded(0xdd334155));
        }
    }


    void refreshLegacyMods(){
        if(legacyModsList==null||dismissed)return;legacySummary.setText("Verificando manifiestos y huellas Legacy…");
        contentExecutor.execute(()->{List<LegacyModManager.Installed> installed=LegacyModManager.list(game);boolean active=LegacyModManager.activeRom(game)!=null;handler.post(()->{if(dismissed||legacyModsList==null)return;renderLegacyMods(installed,active);});});
    }
    private void renderLegacyMods(List<LegacyModManager.Installed> installed,boolean active){
        legacyModsList.removeAllViews();legacySummary.setText(installed.size()+" mods Legacy preparados · "+(active?"un parche activo":"ROM original activa"));
        if(installed.isEmpty()){MobileUi.text(legacyModsList,"Todavía no hay parches Legacy preparados. Importa un archivo .xdelta o un paquete Legacy desde el almacenamiento local.",12).setTextColor(MobileUi.MUTED);return;}
        for(LegacyModManager.Installed mod:installed){
            LinearLayout card=MobileUi.column(game);card.setPadding(MobileUi.dp(game,8),MobileUi.dp(game,8),MobileUi.dp(game,8),MobileUi.dp(game,8));card.setBackground(MobileUi.panel(game,MobileUi.CARD));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=MobileUi.dp(game,6);legacyModsList.addView(card,lp);
            TextView title=MobileUi.text(card,"Legacy · "+mod.title,13);title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));setStartIcon(title,R.drawable.ic_tab_legacy,MobileUi.ACCENT);
            String baseLabel=LegacyModManager.BUILD_US10.equals(mod.baseBuild)?"Diddy Kong Racing US 1.0 (us.v77)":"Diddy Kong Racing US 1.1 (us.v80)";
            String outputSize=String.format(java.util.Locale.ROOT,"%.2f MiB",mod.output.length()/(1024.0*1024.0));
            MobileUi.text(card,"Versión "+(mod.version.isEmpty()?"local":mod.version)+" · salida "+outputSize+" · SHA-256 verificado",10).setTextColor(MobileUi.MUTED);
            TextView compatibility=MobileUi.text(card,"✓ MOD COMPATIBLE · base "+baseLabel+" verificada",11);
            compatibility.setTextColor(0xff86efac);compatibility.setBackground(MobileUi.rounded(0xdd14532d));
            compatibility.setPadding(MobileUi.dp(game,7),MobileUi.dp(game,4),MobileUi.dp(game,7),MobileUi.dp(game,4));
            LinearLayout actions=new LinearLayout(game);actions.setOrientation(LinearLayout.HORIZONTAL);card.addView(actions,new LinearLayout.LayoutParams(-1,MobileUi.dp(game,36)));
            boolean isActive=LegacyModManager.isActive(game,mod.id);Button play=MobileUi.button(actions,isActive?"Activo":"▶ Jugar",()->confirmActivateLegacy(mod));play.setLayoutParams(new LinearLayout.LayoutParams(0,-1,1));play.setTextSize(10);play.setEnabled(!isActive);
            Button remove=MobileUi.button(actions,"Eliminar",()->new AlertDialog.Builder(game).setTitle("Eliminar Legacy").setMessage("Se moverán el parche, la ROM temporal y el manifiesto a una copia privada. La ROM original no se toca."+(isActive?" El parche activo se desactivará y el juego volverá a la ROM original al reiniciar.":"" )).setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(d,w)->{try{LegacyModManager.remove(game,mod);refreshLegacyMods();if(isActive)game.restartAfterContentSettingsApplied();else status.setText("Mod Legacy retirado y respaldado.");}catch(Exception ex){status.setText("No se pudo retirar Legacy: "+ex.getMessage());}}).show());remove.setLayoutParams(new LinearLayout.LayoutParams(0,-1,1));remove.setTextSize(10);
        }
    }
    private void confirmActivateLegacy(LegacyModManager.Installed mod){
        new AlertDialog.Builder(game).setTitle("Jugar con Legacy").setMessage("Se reiniciará GoldenBalloon usando la ROM temporal de «"+mod.title+"». La ROM original "+(LegacyModManager.BUILD_US10.equals(mod.baseBuild)?"US 1.0":"US 1.1 con huella verificada")+" seguirá intacta. Los cambios de código de N64 no garantizan alterar lógica recompilada del motor.").setNegativeButton("Cancelar",null).setPositiveButton("Activar y reiniciar",(d,w)->{try{LegacyModManager.activate(game,mod);game.restartAfterContentSettingsApplied();}catch(Exception ex){new AlertDialog.Builder(game).setTitle("No se pudo activar").setMessage(ex.getMessage()).setPositiveButton("Cerrar",null).show();}}).show();
    }
    private void confirmDeactivateLegacy(){
        new AlertDialog.Builder(game).setTitle("Volver a la ROM original").setMessage("Se eliminará el selector de ROM temporal, no el parche instalado. El próximo arranque utilizará game.rom sin modificar.").setNegativeButton("Cancelar",null).setPositiveButton("Desactivar y reiniciar",(d,w)->{try{LegacyModManager.deactivate(game);game.restartAfterContentSettingsApplied();}catch(Exception ex){status.setText("No se pudo desactivar Legacy: "+ex.getMessage());}}).show();
    }

    void refreshContentPacks() {
        if (installedModsList==null || installedTexturesList==null || installedTracksList==null) return;
        final int generation = ++contentRefreshGeneration;
        if(modsSummary!=null)modsSummary.setText("Analizando ZIP instalados…");
        if(texturesSummary!=null)texturesSummary.setText("Analizando texturas…");
        if(tracksSummary!=null)tracksSummary.setText("Analizando pistas…");
        contentExecutor.execute(() -> {
            File root=ContentPackManager.directory(game);
            File[] archives=root.listFiles((dir,name)->name.toLowerCase(Locale.ROOT).endsWith(".zip"));
            if(archives==null)archives=new File[0];
            Arrays.sort(archives,(a,b)->a.getName().compareToIgnoreCase(b.getName()));
            List<InstalledPack> inspected=new ArrayList<>();
            int mods=0, textures=0, riceTextures=0;
            for(File archive:archives){
                try {
                    ContentPackManager.Inspection info=ContentPackManager.inspect(archive);
                    String integrityError=ContentPackManager.verifyOrRecordInstalledFingerprint(game,archive,info.sha256);
                    inspected.add(new InstalledPack(archive,info,integrityError));
                    if(integrityError==null && (info.kinds&ContentPackManager.KIND_TRACK)==0 && (info.kinds&ContentPackManager.KIND_MOD)!=0)mods++;
                    if(integrityError==null && (info.kinds&ContentPackManager.KIND_TRACK)==0 && (info.kinds&ContentPackManager.KIND_TEXTURE)!=0){textures++;riceTextures+=info.riceTextures;}
                } catch(Exception ex) {
                    inspected.add(new InstalledPack(archive,null,ex.getMessage()==null?"No se pudo inspeccionar el ZIP.":ex.getMessage()));
                }
            }
            List<DkrTrackPackManager.TrackInfo> tracks=DkrTrackPackManager.listTracks(game);
            final int modCount=mods, textureCount=textures, riceCount=riceTextures, allArchives=archives.length;
            handler.post(() -> {
                if(dismissed || generation!=contentRefreshGeneration || installedModsList==null || installedTexturesList==null || installedTracksList==null)return;
                installedModsList.removeAllViews();installedTexturesList.removeAllViews();installedTracksList.removeAllViews();
                contentPacksSnapshot.clear();contentPacksSnapshot.addAll(inspected);
                for(InstalledPack pack:inspected){
                    ContentPackManager.Inspection info=pack.inspection;
                    if(info==null){addContentPackRow(installedModsList,pack.file,"ZIP con errores de lectura",null,pack.error);continue;}
                    boolean isTrack=(info.kinds&ContentPackManager.KIND_TRACK)!=0;
                    if(!isTrack && (info.kinds&ContentPackManager.KIND_MOD)!=0)addContentPackRow(installedModsList,pack.file,(info.kinds&ContentPackManager.KIND_TEXTURE)!=0?"Mod + texturas":"Mod nativo",info,pack.error);
                    else if(!isTrack && (info.kinds&ContentPackManager.KIND_TEXTURE)==0)addContentPackRow(installedModsList,pack.file,info.hasRt64Database?"RT64 · no aplicado por este motor":"Formato no reconocido",info,pack.error!=null?pack.error:"No se detectó pack.ini ni una textura Rice que el cargador nativo pueda usar.");
                    if(!isTrack && (info.kinds&ContentPackManager.KIND_TEXTURE)!=0)addContentPackRow(installedTexturesList,pack.file,"Rice / GLideN64",info,pack.error);
                }
                for(DkrTrackPackManager.TrackInfo track:tracks)addTrackRow(track);
                if(modsSummary!=null)modsSummary.setText("ZIP inspeccionados: "+allArchives+" · mods compatibles: "+modCount);
                if(texturesSummary!=null)texturesSummary.setText("Paquetes de texturas: "+textureCount+" · PNG Rice reconocidos: "+riceCount);
                if(tracksSummary!=null)tracksSummary.setText("Pistas instaladas: "+tracks.size());
                if(installedModsList.getChildCount()==0)MobileUi.text(installedModsList,"Todavía no hay mods instalados. Pulsa «＋ Instalar mod», entra en la Tienda o escanea tu carpeta de mods.",12).setTextColor(MobileUi.MUTED);
                if(installedTexturesList.getChildCount()==0)MobileUi.text(installedTexturesList,"Todavía no hay texturas Rice / GLideN64 instaladas. Instala un pack con «＋ Instalar mod» o desde la Tienda → Texturas.",12).setTextColor(MobileUi.MUTED);
                if(tracks.isEmpty())MobileUi.text(installedTracksList,"Todavía no hay pistas DKR-R instaladas. Instala una con «＋ Instalar mod» o desde la Tienda → Pistas.",12).setTextColor(MobileUi.MUTED);
            });
        });
    }

    private void addTrackRow(DkrTrackPackManager.TrackInfo track) {
        LinearLayout card=MobileUi.card(game);installedTracksList.addView(card,new LinearLayout.LayoutParams(-1,-2));MobileUi.enter(card,installedTracksList.getChildCount());
        LinearLayout row=new LinearLayout(game);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);card.addView(row,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout details=MobileUi.column(game);details.setPadding(0,0,MobileUi.dp(game,8),0);row.addView(details,new LinearLayout.LayoutParams(0,-2,1f));
        TextView name=MobileUi.text(details,track.name,14);name.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        String author=track.author.isEmpty()?"Autor no indicado":("Por "+track.author);
        String state=track.schemaVersion+" · "+track.customTextureCount+" texturas 3D"+(track.hasMusic?" · música verificada":" · sin música");
        if(track.declaresHdPack)state+=track.hdPackInstalled?" · HD vinculado":" · falta ZIP HD";
        MobileUi.text(details,author+"\n"+state+"\nImportada y validada; todavía no está disponible en la selección de carrera de V4.7 porque falta conectar el runtime nativo.",11).setTextColor(MobileUi.MUTED);
        LinearLayout actions=new LinearLayout(game);actions.setOrientation(LinearLayout.VERTICAL);row.addView(actions,new LinearLayout.LayoutParams(MobileUi.dp(game,94),-2));
        Button remove=MobileUi.button(actions,"Eliminar",()->new AlertDialog.Builder(game).setTitle("Eliminar pista")
            .setMessage("Se eliminará "+track.name+" y el ZIP HD administrado por esta pista, si existe. Los paquetes instalados por separado no se tocarán.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(d,w)->{
                try{DkrTrackPackManager.removeTrack(game,track);refreshContentPacks();markContentChangesPending();status.setText("Pista eliminada del catálogo privado. Pulsa «Reiniciar y aplicar» para reconstruir el contenido.");}
                catch(Exception ex){status.setText("No se pudo eliminar la pista: "+ex.getMessage());}
            }).show());
        styleContentAction(remove, false);
    }

    private void addContentPackRow(LinearLayout destination,File archive,String kindLabel,ContentPackManager.Inspection inspection,String error) {
        LinearLayout card=MobileUi.card(game);destination.addView(card,new LinearLayout.LayoutParams(-1,-2));MobileUi.enter(card,destination.getChildCount());
        LinearLayout row=new LinearLayout(game);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);card.addView(row,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout details=MobileUi.column(game);details.setPadding(0,0,MobileUi.dp(game,8),0);row.addView(details,new LinearLayout.LayoutParams(0,-2,1f));
        TextView name=MobileUi.text(details,archive.getName(),13);name.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        String fileInfo=kindLabel+" · "+android.text.format.Formatter.formatShortFileSize(game,archive.length());
        if(inspection!=null)fileInfo+=" · "+inspection.entryCount+" entradas · expande aprox. "+android.text.format.Formatter.formatShortFileSize(game,inspection.declaredExpandedBytes);
        MobileUi.text(details,fileInfo,11).setTextColor(MobileUi.MUTED);
        String report=inspection==null?"Error: "+error:inspection.compatibilitySummary();
        if(inspection!=null && error==null)report+="\nIntegridad local: SHA-256 verificado contra el registro privado.";
        if(inspection!=null && error!=null)report+="\nAviso: "+error;
        TextView compatibility=MobileUi.text(details,report,11);compatibility.setTextColor(inspection!=null && inspection.kinds!=0?MobileUi.MUTED:0xffffb4b4);
        LinearLayout actions=new LinearLayout(game);actions.setOrientation(LinearLayout.VERTICAL);row.addView(actions,new LinearLayout.LayoutParams(MobileUi.dp(game,102),-2));
        boolean applicable=inspection!=null && error==null && ((inspection.kinds&(ContentPackManager.KIND_MOD|ContentPackManager.KIND_TEXTURE))!=0)
            && (inspection.kinds&ContentPackManager.KIND_TRACK)==0;
        String identity=inspection==null?archive.getName():inspection.manifestName;
        if(applicable) {
            boolean disabled=isPackDisabledByPlayer(identity);
            String activationProblem=disabled?activationProblem(archive,inspection):null;
            Button toggle=MobileUi.button(actions,disabled?"Activar":"Desactivar",()->togglePackLayer(archive,inspection,!disabled));
            styleContentAction(toggle,!disabled);
            if(!inspection.manifestEnabled) {
                toggle.setText("Fijo OFF");toggle.setEnabled(false);
                TextView authored=MobileUi.text(details,"No se puede activar desde la interfaz: pack.ini declara enabled=0. Cambia el manifiesto e importa de nuevo.",11);authored.setTextColor(0xffffc27a);
            } else if(identity.indexOf(',')>=0) {
                toggle.setEnabled(false);MobileUi.text(details,"Nombre con coma: el ajuste nativo no puede desambiguar esta capa.",11).setTextColor(0xffffc27a);
            } else if(disabled && activationProblem!=null) {
                toggle.setEnabled(false);MobileUi.text(details,"No se puede activar: "+activationProblem,11).setTextColor(0xffffc27a);
            } else if(!disabled) {
                String effectiveProblem=activationProblem(archive,inspection);
                if(effectiveProblem!=null)MobileUi.text(details,"Estado efectivo: no se cargará hasta corregir «"+effectiveProblem+"». Puedes desactivarlo para dejar guardada la intención.",11).setTextColor(0xffffc27a);
            }
        } else {
            final String reportFinal=report;
            Button unsupported=MobileUi.button(actions,"Solo ver",()->new AlertDialog.Builder(game).setTitle("Compatibilidad del paquete").setMessage(reportFinal).setPositiveButton("Cerrar",null).show());
            styleContentAction(unsupported,false);unsupported.setEnabled(inspection!=null);
        }
        Button restart=MobileUi.button(actions,"Reiniciar",game::restartForContentPacks);styleContentAction(restart,true);
        restart.setEnabled(applicable);
        Button remove=MobileUi.button(actions,"Eliminar",()->new AlertDialog.Builder(game).setTitle("Eliminar paquete")
            .setMessage("El paquete se moverá a una copia de seguridad privada, no se borrará definitivamente. La ROM original permanece intacta. Pulsa «Reiniciar y aplicar» después para reconstruir las capas.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(d,w)->removePackWithBackup(archive,identity)).show());
        styleContentAction(remove,false);
    }

    private String nativeSettingValue(String key) {
        try {
            String snapshot=GameActivity.nativeSettings();
            if(snapshot==null)return "";
            for(String row:snapshot.split("\n")) {
                String[] parts=row.split("\t",-1);
                if(parts.length==6 && key.equals(parts[0]))return parts[5];
            }
        } catch(RuntimeException ex) { android.util.Log.w("GoldenBalloon","No se pudo leer ajuste nativo "+key,ex); }
        return "";
    }

    private boolean isPackDisabledByPlayer(String identity) {
        if(identity==null || identity.isEmpty())return false;
        String raw=nativeSettingValue("Content.PackDisabled");
        for(String item:raw.split(","))if(identity.equalsIgnoreCase(item.trim()))return true;
        return false;
    }

    private String activationProblem(File archive, ContentPackManager.Inspection inspection) {
        if(inspection==null)return "no se pudo inspeccionar el paquete";
        String identity=inspection.manifestName;
        for(InstalledPack other:contentPacksSnapshot) {
            if(other.file.equals(archive) || other.inspection==null)continue;
            if(identity.equalsIgnoreCase(other.inspection.manifestName))return "nombre duplicado; renombra uno de los packs";
        }
        for(String required:inspection.requires) {
            InstalledPack found=null;
            for(InstalledPack other:contentPacksSnapshot)if(other.inspection!=null && required.equalsIgnoreCase(other.inspection.manifestName)){found=other;break;}
            if(found==null)return "falta dependencia «"+required+"»";
            if(!found.inspection.manifestEnabled || isPackDisabledByPlayer(found.inspection.manifestName))
                return "activa primero la dependencia «"+required+"»";
        }
        for(InstalledPack other:contentPacksSnapshot) {
            if(other.file.equals(archive) || other.inspection==null || !other.inspection.manifestEnabled || isPackDisabledByPlayer(other.inspection.manifestName))continue;
            if(containsIgnoreCase(inspection.conflicts,other.inspection.manifestName) || containsIgnoreCase(other.inspection.conflicts,identity))
                return "conflicto con «"+other.inspection.manifestName+"»; desactiva ese pack primero";
        }
        return null;
    }

    private boolean containsIgnoreCase(List<String> values,String candidate) {
        for(String value:values)if(value.equalsIgnoreCase(candidate))return true;
        return false;
    }

    private String buildDisabledList(String current,String identity,boolean shouldDisable) {
        if(identity==null || identity.trim().isEmpty() || identity.indexOf(',')>=0)return null;
        LinkedHashMap<String,String> names=new LinkedHashMap<>();
        if(current!=null)for(String name:current.split(",")){String trimmed=name.trim();if(!trimmed.isEmpty())names.put(trimmed.toLowerCase(Locale.ROOT),trimmed);}
        String key=identity.toLowerCase(Locale.ROOT);
        if(shouldDisable)names.put(key,identity);else names.remove(key);
        StringBuilder out=new StringBuilder();
        for(String name:names.values()){if(out.length()>0)out.append(',');out.append(name);}
        if(out.length()>1023)return null;
        return out.toString();
    }

    private void togglePackLayer(File archive,ContentPackManager.Inspection inspection,boolean enable) {
        if(contentManagerPending)return;
        String identity=inspection.manifestName;
        if(enable) {
            String problem=activationProblem(archive,inspection);
            if(problem!=null){status.setText("No se puede activar «"+identity+"»: "+problem+".");return;}
        }
        String title=enable?"Activar mod":"Desactivar mod";
        String message=(enable?"Se habilitará ":"Se deshabilitará ")+identity+". El cambio se guarda mediante la configuración nativa; después pulsa «Reiniciar y aplicar» para volver a montar las capas. La ROM original no se modifica.";
        if(!enable) {
            for(InstalledPack other:contentPacksSnapshot)if(other.inspection!=null && !other.file.equals(archive) && other.inspection.manifestEnabled &&
                !isPackDisabledByPlayer(other.inspection.manifestName) && containsIgnoreCase(other.inspection.requires,identity)) {
                message+="\n\nAviso: «"+other.inspection.manifestName+"» depende de este pack y también quedará desactivado por validación nativa si falta su requisito.";
                break;
            }
        }
        new AlertDialog.Builder(game).setTitle(title).setMessage(message).setNegativeButton("Cancelar",null)
            .setPositiveButton(enable?"Activar":"Desactivar",(d,w)->applyPackLayerChange(identity,!enable))
            .show();
    }

    private void applyPackLayerChange(String identity,boolean shouldDisable) {
        String current=nativeSettingValue("Content.PackDisabled");
        String updated=buildDisabledList(current,identity,shouldDisable);
        if(updated==null){status.setText("No se pudo cambiar la capa: identidad inválida o Content.PackDisabled supera 1023 caracteres.");return;}
        if(updated.equals(current)){status.setText("El estado de la capa ya coincide con la configuración nativa.");return;}
        if(!GameActivity.nativeApply(new String[]{"Content.PackDisabled"},new String[]{updated})) {
            status.setText("El motor está ocupado o rechazó el cambio. No se activó ninguna capa; vuelve a intentarlo.");return;
        }
        contentManagerPending=true;MobileUi.enableTree(pageHost,false);if(apply!=null)apply.setEnabled(false);if(resume!=null)resume.setEnabled(false);
        status.setText("Validando dependencias y guardando el nuevo registro de capas…");
        handler.postDelayed(new Runnable(){
            @Override public void run(){
                int result=GameActivity.nativeApplyResult();
                if(result==-1 && !dismissed){handler.postDelayed(this,80);return;}
                contentManagerPending=false;MobileUi.enableTree(pageHost,true);if(apply!=null)apply.setEnabled(true);if(resume!=null)resume.setEnabled(true);
                if(result==1 || result==2) {
                    markContentChangesPending();
                    status.setText("Configuración nativa guardada. Pulsa «Reiniciar y aplicar» para cargar la capa en orden de prioridad.");
                } else if(result==5) {
                    status.setText("El motor aplicó el valor, pero no confirmó la escritura duradera. No se reiniciará: vuelve a guardar antes de intentarlo otra vez.");
                } else {
                    status.setText(result==3?"El motor bloqueó el cambio por una regla de inicio.":"No se pudo guardar la capa (código "+result+"). El juego no se reiniciará.");
                }
            }
        },80);
    }

    private void removePackWithBackup(File archive,String identity) {
        File root=ContentPackManager.directory(game);
        File backupDir=new File(root,".gb-backups");
        File backup=null;
        try {
            if(!archive.getCanonicalFile().getParentFile().equals(root.getCanonicalFile()) || !archive.getName().toLowerCase(Locale.ROOT).endsWith(".zip"))
                throw new java.io.IOException("Ruta de paquete no válida.");
            if(!backupDir.isDirectory() && !backupDir.mkdirs() && !backupDir.isDirectory())throw new java.io.IOException("No se pudo crear la carpeta privada de copias.");
            backup=new File(backupDir,archive.getName()+"."+System.currentTimeMillis()+".bak");
            if(!archive.renameTo(backup))throw new java.io.IOException("No se pudo mover el paquete a la copia de seguridad.");
            String old=nativeSettingValue("Content.PackDisabled");
            String updated=buildDisabledList(old,identity,false);
            if(updated==null){if(!backup.renameTo(archive))status.setText("No se pudo procesar el ajuste. Copia guardada en "+backup.getAbsolutePath());else status.setText("No se pudo construir el ajuste; paquete restaurado.");return;}
            boolean mustApply=!updated.equals(old);
            if(mustApply && !GameActivity.nativeApply(new String[]{"Content.PackDisabled"},new String[]{updated})) {
                if(!backup.renameTo(archive))status.setText("El motor está ocupado; la copia está en "+backup.getAbsolutePath());else status.setText("El motor está ocupado; se restauró el paquete y no se eliminó.");
                return;
            }
            refreshContentPacks();
            if(!mustApply) {
                markContentChangesPending();
                status.setText("Paquete movido a copia de seguridad. Pulsa «Reiniciar y aplicar» para reconstruir las capas.");
            } else {
                contentManagerPending=true;MobileUi.enableTree(pageHost,false);
                final File backupFinal=backup;
                handler.postDelayed(new Runnable(){public void run(){int result=GameActivity.nativeApplyResult();if(result==-1){handler.postDelayed(this,80);return;}
                    contentManagerPending=false;MobileUi.enableTree(pageHost,true);
                    if(result==1 || result==2){markContentChangesPending();status.setText("Paquete respaldado y retirado. Pulsa «Reiniciar y aplicar» para reconstruir las capas.");}
                    else {if(backupFinal.exists() && !archive.exists())backupFinal.renameTo(archive);status.setText("No se confirmó el cambio; se intentó restaurar el paquete (código "+result+").");refreshContentPacks();}
                }},80);
            }
        } catch(Exception ex) {
            if(backup!=null && backup.exists() && !archive.exists())backup.renameTo(archive);
            status.setText("No se pudo retirar el paquete: "+ex.getMessage());
        }
    }

    private void restoreLatestRemovedPack() {
        File root=ContentPackManager.directory(game), backups=new File(root,".gb-backups");
        File[] files=backups.listFiles((dir,name)->name.toLowerCase(Locale.ROOT).endsWith(".bak"));
        if(files==null || files.length==0){status.setText("No hay paquetes respaldados para restaurar.");return;}
        Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
        File backup=files[0];String backupName=backup.getName();int dot=backupName.lastIndexOf('.');if(dot<0){status.setText("Nombre de copia no válido.");return;}
        String beforeTimestamp=backupName.substring(0,dot);int stampDot=beforeTimestamp.lastIndexOf('.');if(stampDot<0){status.setText("Nombre de copia no válido.");return;}
        String originalName=beforeTimestamp.substring(0,stampDot);File target=new File(root,originalName);int suffix=1;
        while(target.exists()){String stem=originalName.toLowerCase(Locale.ROOT).endsWith(".zip")?originalName.substring(0,originalName.length()-4):originalName;target=new File(root,stem+"_restored_"+suffix+++".zip");}
        if(!backup.renameTo(target)){status.setText("No se pudo restaurar el paquete desde la copia privada.");return;}
        refreshContentPacks();status.setText("Paquete restaurado como "+target.getName()+". Revisa dependencias y pulsa Reiniciar para reconstruir las capas.");
    }

    /** Name shown in the floating download/install bar. */
    void setFloatingTitle(String name){
        if(name!=null&&!name.trim().isEmpty())floatingTitle=name.trim();
        if(floatingName!=null)floatingName.setText(floatingTitle);
    }

    private void showFloatingBar(String stage,long current,long total){
        if(floatingBar==null||dismissed)return;
        handler.removeCallbacks(hideFloatingBar);
        floatingName.setText(floatingTitle);
        String detail=stage==null?"":stage;
        if(total>0)detail=detail+" · "+(int)Math.max(0,Math.min(100,(current/(double)total)*100.0))+" %";
        floatingStage.setText(detail);
        if(total<=0){floatingProgress.setIndeterminate(true);}
        else{floatingProgress.setIndeterminate(false);
            floatingProgress.setProgress((int)Math.max(0,Math.min(1000,(current/(double)total)*1000.0)));}
        if(floatingBar.getVisibility()!=View.VISIBLE){
            floatingBar.setVisibility(View.VISIBLE);
            floatingBar.setAlpha(0f);floatingBar.setTranslationY(-MobileUi.dp(game,46));
            floatingBar.animate().cancel();
            floatingBar.animate().alpha(1f).translationY(0f).setDuration(260)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
        }
        String lower=detail.toLowerCase(Locale.ROOT);
        if(lower.startsWith("error")||lower.contains("terminada")||lower.contains("instalado")
                ||lower.contains("no se pudo")||lower.contains("no aplicado")||lower.contains("cancelada")
                ||lower.contains("falló")||lower.contains("incompatible"))
            handler.postDelayed(hideFloatingBar,2800);
    }

    /** Terminal state from the background installer: bar always closes. */
    void finishFloatingBar(boolean success,String message){
        if(dismissed)return;
        showFloatingBar(success?"Instalación terminada":"No se instaló",1,1);
        handler.removeCallbacks(hideFloatingBar);
        handler.postDelayed(hideFloatingBar,success?2200:3200);
        if(contentImportStatus!=null)
            contentImportStatus.setText(success?"Instalación terminada. Pulsa «Reiniciar y aplicar» para cargarlo."
                :"No se instaló: "+message);
        if(contentImportProgress!=null){contentImportProgress.setIndeterminate(false);
            contentImportProgress.setProgress(success?1000:0);}
    }

    void updateContentImportProgress(String stage,long current,long total) {
        if(dismissed)return;
        showFloatingBar(stage,current,total);
        if(contentImportStatus==null || contentImportProgress==null)return;
        contentImportStatus.setText(stage + (total>0?" · "+android.text.format.Formatter.formatShortFileSize(game,current)+" / "+android.text.format.Formatter.formatShortFileSize(game,total):" · "+android.text.format.Formatter.formatShortFileSize(game,Math.max(0L,current))));
        contentImportProgress.setVisibility(View.VISIBLE);
        int cardValue=total<=0?-1:(current>=total?1000:(int)Math.max(0,Math.min(1000,(current/(double)total)*1000.0)));
        if(total<=0){contentImportProgress.setIndeterminate(true);}else{contentImportProgress.setIndeterminate(false);contentImportProgress.setProgress(cardValue);}
    }

    private void styleContentAction(Button button, boolean primary) {
        button.setTextSize(11);button.setMinWidth(0);button.setMinimumWidth(0);
        button.setLayoutParams(new LinearLayout.LayoutParams(-1,MobileUi.dp(game,38)));
        if(!primary){button.setBackground(MobileUi.rounded(MobileUi.CARD));button.setTextColor(MobileUi.MUTED);}
    }

    private void setStartIcon(TextView view,int resourceId,int tint) {
        try {
            android.graphics.drawable.Drawable icon=game.getDrawable(resourceId).mutate();
            icon.setTint(tint);int size=MobileUi.dp(game,20);icon.setBounds(0,0,size,size);
            view.setCompoundDrawables(icon,null,null,null);view.setCompoundDrawablePadding(MobileUi.dp(game,8));
        } catch(RuntimeException ignored) { /* Text remains accessible if a vector resource is unavailable. */ }
    }
    private final Map<Integer,Switch> magicSwitches=new HashMap<>();
    private void addMagicCheat(LinearLayout box,int bit,String label,String description,boolean onlineBlocked) {
        Switch sw=new Switch(game);sw.setText(label);sw.setTextColor(MobileUi.TEXT);MobileUi.tintSwitch(sw);
        sw.setMinHeight(MobileUi.dp(game,46));sw.setChecked(prefs.flag("magicCheat_"+bit,false));sw.setEnabled(!onlineBlocked);box.addView(sw);magicSwitches.put(bit,sw);
        TextView help=MobileUi.text(box,description,12);help.setTextColor(MobileUi.MUTED);
        sw.setOnCheckedChangeListener((button,enabled)->{
            if(activeOnlineMatch()){
                button.setChecked(!enabled);button.setEnabled(false);
                status.setText("Los trucos nativos están bloqueados durante la carrera online activa; P2P configurado no bloquea el modo local.");return;
            }
            if(enabled){
                int[] conflicts;
                if(bit==4)conflicts=new int[]{5};
                else if(bit==5)conflicts=new int[]{4};
                else if(bit==12)conflicts=new int[]{7,13,14};
                else if(bit==7||bit==13||bit==14)conflicts=new int[]{12};
                else if(bit>=15&&bit<=20)conflicts=new int[]{11,15,16,17,18,19,20};
                else if(bit==11)conflicts=new int[]{15,16,17,18,19,20};
                else conflicts=new int[0];
                for(int other:conflicts){if(other==bit)continue;Switch prior=magicSwitches.get(other);if(prior!=null&&prior.isChecked())prior.setChecked(false);}
            }
            prefs.put("magicCheat_"+bit,enabled);game.savePrefs();GameActivity.nativeMagicCheat(bit,enabled);markLocalSettingsChanged();
            status.setText("Solicitud de truco enviada: "+label+". Se aplicará en el siguiente límite seguro del motor. Pulsa Aplicar para confirmar la configuración.");
        });
    }
    private int selectedPlayerCount(){return Math.max(2,Math.min(4,quickMatchPlayerCount));}
    private String selectedPlayerName(){
        String value=playerNameInput==null?prefs.data.optString("p2pPlayerName",prefs.data.optString("onlineName","Jugador")):playerNameInput.getText().toString();
        value=value==null?"":value.replaceAll("[\\p{Cntrl}]"," ").trim().replaceAll("\\s+"," ");
        if(value.isEmpty())value="Jugador";return value.length()>24?value.substring(0,24):value;
    }
    private int regionPosition(String region){String r=region==null?"AUTO":region.toUpperCase(java.util.Locale.ROOT);switch(r){case "BR":return 1;case "SA":return 2;case "US":return 3;case "EU":return 4;case "ASIA":return 5;case "CN":return 6;case "IN":return 7;case "JP":return 8;case "KR":return 9;case "MENA":return 10;case "AF":return 11;case "OC":return 12;default:return 0;}}
    private String regionCode(int position){String[] values={"AUTO","BR","SA","US","EU","ASIA","CN","IN","JP","KR","MENA","AF","OC"};return values[Math.max(0,Math.min(values.length-1,position))];}
    private void stylePlayerCountButtons(){
        for(int i=0;i<playerCountButtons.length;i++){Button b=playerCountButtons[i];if(b==null)continue;boolean active=(i+2)==quickMatchPlayerCount;b.setBackground(MobileUi.panel(game,active?MobileUi.ACCENT:MobileUi.CARD));b.setTextColor(active?MobileUi.BACK:MobileUi.TEXT);b.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));}
    }
    void dismissFromController() {
        if (!pending && dialog.isShowing()) dialog.dismiss();
    }
    void moveTabFromController(int direction) {
        if (tabs.isEmpty()) return;
        ArrayList<String> names = new ArrayList<>(tabs.keySet());
        int index = names.indexOf(selected);
        if (index < 0) index = 0;
        index = (index + (direction < 0 ? -1 : 1) + names.size()) % names.size();
        String next = names.get(index);
        selectTab(next);
        Button target = tabs.get(next);
        if (target != null) target.setContentDescription("Pestaña " + next + " seleccionada");
    }
    private void selectTab(String name) {
        if(!pages.containsKey(name))name="Pantalla";
        boolean changed=!name.equals(selected);selected=name;
        // The in-game store/catalogue is not part of the settings UI.
        for(String key:pages.keySet()) {
            View page=(View)pages.get(key).getParent();boolean active=key.equals(name);
            page.animate().cancel();
            if(active){page.setVisibility(View.VISIBLE);if(changed){page.setAlpha(0f);page.setTranslationX(MobileUi.dp(game,16));page.setScaleX(.992f);page.setScaleY(.992f);page.animate().alpha(1f).translationX(0).scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();}else{page.setAlpha(1f);page.setTranslationX(0);page.setScaleX(1f);page.setScaleY(1f);}}
            else{page.setVisibility(View.GONE);page.setAlpha(1f);page.setTranslationX(0);page.setScaleX(1f);page.setScaleY(1f);}
            Button tab=tabs.get(key);tab.animate().cancel();tab.setSelected(active);
            tab.setTextColor(active?MobileUi.TEXT:MobileUi.MUTED);Integer iconId=tabIconIds.get(key);if(iconId!=null)setStartIcon(tab,iconId,active?MobileUi.TEXT:MobileUi.MUTED);
            tab.setBackground(active?MobileUi.rounded(0xff35245f):MobileUi.rounded(MobileUi.CARD));
            tab.setElevation(active?MobileUi.dp(game,2):0);
            tab.animate().scaleX(active?1.03f:1f).scaleY(active?1.03f:1f).setDuration(200).setInterpolator(new android.view.animation.OvershootInterpolator(1.4f)).start();
        }
    }
    private void revealDisclosure(LinearLayout body) {
        if(body==null||body.getVisibility()==View.VISIBLE)return;
        if(body.getParent() instanceof ViewGroup){ViewGroup card=(ViewGroup)body.getParent();if(card.getChildCount()>0&&card.getChildAt(0) instanceof Button)((Button)card.getChildAt(0)).performClick();}
    }
    private void openLink(String url) {
        try{game.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)));}
        catch(android.content.ActivityNotFoundException ex){Toast.makeText(game,"No hay un navegador disponible.",Toast.LENGTH_SHORT).show();}
    }
    private void toggle(LinearLayout box,String label,String key,boolean fallback) {
        Switch s=new Switch(game); s.setText(label); s.setTextColor(MobileUi.TEXT);
        MobileUi.tintSwitch(s); s.setMinHeight(MobileUi.dp(game,48)); s.setPadding(0,MobileUi.dp(game,8),0,MobileUi.dp(game,8)); s.setChecked(prefs.flag(key,fallback));
        s.setOnCheckedChangeListener((b,value) -> { prefs.put(key,value); game.applyMobile(); markLocalSettingsChanged(); b.animate().cancel(); b.setScaleX(.97f); b.setScaleY(.97f); b.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start(); }); box.addView(s);
    }
    private void mobileSlider(LinearLayout box,String label,String key,int fallback,int min,int max) {
        TextView t=MobileUi.text(box,label+": "+prefs.number(key,fallback)+" %",15);
        SeekBar s=new SeekBar(game);s.setProgressTintList(android.content.res.ColorStateList.valueOf(MobileUi.ACCENT));s.setThumbTintList(android.content.res.ColorStateList.valueOf(MobileUi.ACCENT));s.setMax(max-min);s.setProgress(prefs.number(key,fallback)-min);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) { game.applyMobile(); }
            public void onProgressChanged(SeekBar b,int value,boolean user) {
                if(user) { prefs.put(key,value+min); t.setText(label+": "+(value+min)+" %"); markLocalSettingsChanged(); }
            }
        });box.addView(s);
    }
    private void scrollToSettingsGroup(View target) {
        if (target == null || dismissed) return;
        selectTab("Pantalla");
        LinearLayout page = pages.get("Pantalla");
        if (page == null) return;
        ViewParent parent = page.getParent();
        if (!(parent instanceof ScrollView)) return;
        ScrollView host = (ScrollView) parent;
        host.post(() -> {
            if (dismissed || target.getParent() == null) return;
            int[] targetOnScreen = new int[2];
            int[] pageOnScreen = new int[2];
            target.getLocationOnScreen(targetOnScreen);
            page.getLocationOnScreen(pageOnScreen);
            int contentY = targetOnScreen[1] - pageOnScreen[1] + host.getScrollY();
            int topInset = MobileUi.dp(game, 8);
            int maxScroll = Math.max(0, page.getHeight() - host.getHeight());
            host.smoothScrollTo(0, Math.min(maxScroll, Math.max(0, contentY - topInset)));
            target.requestFocus();
        });
    }

    private boolean hasNativeChanges() {
        for(Map.Entry<String,Value> entry:fields.entrySet()) {
            String base=initial.get(entry.getKey());
            String value=entry.getValue().get();
            if(base!=null&&!base.equals(value))return true;
        }
        return false;
    }

    void markLocalSettingsChanged() {
        localSettingsPending=true;
        refreshNativeChangeActions();
    }

    void markContentChangesPending() {
        contentRestartPending=true;
        localSettingsPending=true;
        prefs.put("settingsApplyPending",true);
        prefs.put("contentRestartPending",true);
        game.savePrefs();
        refreshNativeChangeActions();
    }

    private void refreshNativeChangeActions() {
        boolean visible=hasNativeChanges() || localSettingsPending || contentRestartPending;
        if(apply!=null)apply.setText(contentRestartPending?"Reiniciar y aplicar":"Aplicar");
        if(resume!=null)resume.setText(contentRestartPending?"Aplicar y volver al juego":"Volver al juego");
        if(applyFooter!=null)applyFooter.setVisibility(visible?View.VISIBLE:View.GONE);
    }

    private void resetRecentNativeChanges() {
        for(Map.Entry<String,java.util.function.Consumer<String>> entry:setters.entrySet()) {
            String snapshot=initial.get(entry.getKey());
            if(snapshot!=null)entry.getValue().accept(snapshot);
        }
        status.setText("Cambios recientes descartados. Se conserva la configuración guardada antes de abrir esta pantalla.");
        refreshNativeChangeActions();
    }

    private void confirmResetAllNativeSettings() {
        new AlertDialog.Builder(game).setTitle("Restablecer toda la configuración")
            .setMessage("Se restaurarán los ajustes conocidos del motor: imagen, resolución, FPS/interpolación, controles, audio y juego. No se borran Save Data, progreso, ROM, paquetes instalados ni partidas guardadas. Los ajustes visuales del launcher se mantienen.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Restablecer",(d,w)->resetAllNativeSettings()).show();
    }

    private void resetAllNativeSettings() {
        Map<String,String> defaults=new LinkedHashMap<>();
        defaults.put("Video.Mode","restored");defaults.put("Video.FrameLimit","original");defaults.put("Video.MotionSmoothing","off");
        defaults.put("Video.Aspect","auto");defaults.put("Video.RenderScale","0.75");defaults.put("Video.GameplayFOV","authored");
        defaults.put("Video.RemasterFX","0");defaults.put("Video.MSAA","0");defaults.put("Video.HighResolutionText","1");
        defaults.put("Video.WidescreenHUD","0");defaults.put("Video.WorldShadows","off");defaults.put("Video.AllowTearing","0");
        defaults.put("Video.AnisotropicFiltering","1");defaults.put("Video.Mipmaps","0");
        defaults.put("Audio.MasterVolume","100");defaults.put("Audio.MusicVolume","100");defaults.put("Audio.EffectsVolume","100");
        defaults.put("Input.RumbleEnabled","1");defaults.put("Input.RumbleProfile","strong");
        defaults.put("Input.ControllerA","a");defaults.put("Input.ControllerB","b");defaults.put("Input.ControllerX","b");defaults.put("Input.ControllerY","c_up");
        defaults.put("Input.ControllerStart","start");defaults.put("Input.ControllerLeftStick","none");defaults.put("Input.ControllerRightStick","none");
        defaults.put("Input.ControllerLeftShoulder","l");defaults.put("Input.ControllerRightShoulder","r");
        defaults.put("Input.ControllerDpadUp","dpad_up");defaults.put("Input.ControllerDpadDown","dpad_down");
        defaults.put("Input.ControllerDpadLeft","dpad_left");defaults.put("Input.ControllerDpadRight","dpad_right");
        defaults.put("Input.ControllerLeftTrigger","z");defaults.put("Input.ControllerRightTrigger","z");
        defaults.put("Input.ControllerRightStickUp","c_up");defaults.put("Input.ControllerRightStickDown","c_down");
        defaults.put("Input.ControllerRightStickLeft","c_left");defaults.put("Input.ControllerRightStickRight","c_right");
        defaults.put("Camera.Obstruction","observe");defaults.put("Camera.Comfort","authored");
        defaults.put("Gameplay.SimulationCadence","original");defaults.put("Gameplay.MenuLanguages","all");
        defaults.put("Enhancements.Speedometer","0");defaults.put("Enhancements.DrawDistance","100");defaults.put("Enhancements.LodBias","0");
        defaults.put("Enhancements.AIDifficulty","original");defaults.put("Enhancements.AdventureParty","0");defaults.put("Content.BonusRacers","0");
        for(Map.Entry<String,String> entry:defaults.entrySet()) {
            java.util.function.Consumer<String> setter=setters.get(entry.getKey());
            if(setter!=null)setter.accept(entry.getValue());
        }
        if(localBossesSwitch!=null && localBossesSwitch.isChecked())localBossesSwitch.setChecked(false);
        if(localRacerFormsSwitch!=null && localRacerFormsSwitch.isChecked())localRacerFormsSwitch.setChecked(false);
        prefs.put("localBossesEnabled",false);GameActivity.nativeLocalBosses(false);
        prefs.put("racerFormsEnabled",false);GameActivity.nativeRacerFormsEnabled(false);
        try { prefs.save(); } catch(java.io.IOException ex) { status.setText("Los valores se prepararon, pero no se pudieron guardar las preferencias: "+ex.getMessage()); }
        status.setText("Configuración predeterminada preparada. Pulsa Aplicar para aplicarla; Save Data, progreso y contenido instalado se conservan.");
        refreshNativeChangeActions();
    }

    private void addNative(LinearLayout box,SettingsCatalog.Entry e,String[] s) {
        int type=Integer.parseInt(s[1]), scope=Integer.parseInt(s[2]);
        String current = "Content.BonusRacers".equals(e.name)
                ? (prefs.flag("localBossesEnabled", false) ? "1" : "0") : s[5];
        initial.put(e.name,current);
        String scopeLabel = "Content.BonusRacers".equals(e.name) ? "Local · en vivo"
                : (scope==0?"En vivo":scope==1?"Próxima carrera":"Reiniciar juego");
        TextView settingAnchor=MobileUi.text(box,e.title+" · "+scopeLabel,17);
        nativeSettingAnchors.put(e.name,settingAnchor);
        settingAnchor.setFocusable(true);
        MobileUi.text(box,e.help,13);
        if(e.choices!=null) {
            ArrayList<String> labels=new ArrayList<>(), values=new ArrayList<>();
            for(String choice:e.choices) {
                int split=choice.indexOf('|'); values.add(choice.substring(0,split)); labels.add(choice.substring(split+1));
            }
            if(!values.contains(current)) { values.add(current);labels.add("Valor actual: "+current); }
            Spinner spinner=new Spinner(game);
            spinner.setAdapter(MobileUi.choices(game,labels));
            spinner.setSelection(values.indexOf(current));box.addView(spinner);
            fields.put(e.name,() -> values.get(Math.max(0,Math.min(values.size()-1,spinner.getSelectedItemPosition()))));
            spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(AdapterView<?> parent) {}
                public void onItemSelected(AdapterView<?> parent,View view,int position,long id) { refreshNativeChangeActions(); }
            });
            setters.put(e.name,value -> {int index=values.indexOf(value);if(index>=0)spinner.setSelection(index);refreshNativeChangeActions();});
        } else if(type==0 && s[3].equals("0") && s[4].equals("1")) {
            Switch sw=new Switch(game);MobileUi.tintSwitch(sw);sw.setMinHeight(MobileUi.dp(game,48));
            sw.setText("Content.BonusRacers".equals(e.name)?"Habilitar bosses / corredores extra (solo local)":"Activado");
            sw.setTextColor(MobileUi.TEXT);sw.setChecked(current.equals("1"));box.addView(sw);
            fields.put(e.name,() -> sw.isChecked()?"1":"0");
            setters.put(e.name,value -> {sw.setChecked(value.equals("1"));refreshNativeChangeActions();});
            sw.setOnCheckedChangeListener((button,enabled)->{
                refreshNativeChangeActions();
                if("Content.BonusRacers".equals(e.name)) {
                    prefs.put("localBossesEnabled",enabled);GameActivity.nativeLocalBosses(enabled);
                    try{prefs.save();}catch(java.io.IOException ex){status.setText("No se pudo guardar el ajuste de corredores: "+ex.getMessage());}
                    status.setText(enabled?"Corredores extra solicitados al motor; estarán visibles en la siguiente actualización segura del menú.":"Corredores extra desactivados. El progreso desbloqueado se conserva.");
                }
            });
        } else {
            EditText edit=new EditText(game); edit.setTextColor(MobileUi.TEXT);
            edit.setSingleLine(true); edit.setText(s[5]);
            edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
            edit.setHint("Entre "+s[3]+" y "+s[4]);box.addView(edit);
            MobileUi.text(box,"Intervalo permitido: "+s[3]+" — "+s[4],12);
            fields.put(e.name,() -> edit.getText().toString().trim().replace(',','.'));
            edit.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence text,int start,int count,int after) {}
                public void onTextChanged(CharSequence text,int start,int before,int count) { refreshNativeChangeActions(); }
                public void afterTextChanged(android.text.Editable text) {}
            });
            setters.put(e.name,value -> {edit.setText(value);refreshNativeChangeActions();});
        }
    }
    private void persistConfigurationInputs() {
        if (playerNameInput != null) {
            String name = selectedPlayerName();
            prefs.put("p2pPlayerName", name);
            prefs.put("onlineName", name);
        }
        if (serverUrlInput != null) prefs.put("p2pServerUrl", serverUrlInput.getText().toString().trim());
        if (regionInput != null) prefs.put("p2pRegion", regionCode(regionInput.getSelectedItemPosition()));
        prefs.put("p2pPlayerCount", selectedPlayerCount());
    }

    private void apply(boolean close) {
        if(pending) return;
        persistConfigurationInputs();
        LinkedHashMap<String,String> changed=new LinkedHashMap<>();
        for(Map.Entry<String,Value> entry:fields.entrySet()) {
            String value=entry.getValue().get(); if(!value.equals(initial.get(entry.getKey()))) changed.put(entry.getKey(),value);
        }
        if(!game.savePrefs()) {status.setText("No se guardaron los ajustes del teléfono. Revisa el almacenamiento.");return;}
        game.applyMobile();
        if(changed.isEmpty()) {
            boolean restartContent=contentRestartPending;
            localSettingsPending=false;
            prefs.put("settingsApplyPending",false);
            prefs.put("contentRestartPending",false);
            game.savePrefs();
            if(restartContent){contentRestartPending=false;status.setText("Cambios confirmados. Reiniciando para cargar mods y texturas…");refreshNativeChangeActions();dialog.dismiss();handler.postDelayed(()->game.restartAfterContentSettingsApplied(),80);return;}
            status.setText("Ajustes del teléfono guardados y aplicados.");refreshNativeChangeActions();if(close) dialog.dismiss();return;
        }
        if(!GameActivity.nativeApply(changed.keySet().toArray(new String[0]),changed.values().toArray(new String[0]))) {
            status.setText("El motor está ocupado. Espera un momento y vuelve a aplicar.");return;
        }
        pending=true;MobileUi.enableTree(pageHost,false);apply.setEnabled(false);resume.setEnabled(false);dialog.setCancelable(false);
        status.setText("Aplicando en el siguiente fotograma seguro…");
        handler.postDelayed(new Runnable() {
            public void run() {
                int result=GameActivity.nativeApplyResult();
                if(result==-1) { handler.postDelayed(this,80);return; }
                pending=false;MobileUi.enableTree(pageHost,true);apply.setEnabled(true);resume.setEnabled(true);dialog.setCancelable(true);
                // RuntimeResult enum: LIVE=1, RESTART=2, SAVE_UNCONFIRMED=5.
                if(result==1 || result==2 || result==5) {
                    if(result!=5) initial.putAll(changed);
                    boolean restartContent=contentRestartPending && result!=5;
                    if(result!=5) {
                        localSettingsPending=false;
                        prefs.put("settingsApplyPending",false);
                        prefs.put("contentRestartPending",false);
                        game.savePrefs();
                    }
                    if(restartContent)contentRestartPending=false;
                    refreshNativeChangeActions();
                    status.setText(result==2?"Guardado. Los ajustes marcados «Reiniciar» se activan al volver a iniciar el juego.":
                        result==5?"Aplicado, pero no se confirmó la escritura duradera. Vuelve a guardar antes de apagar.":
                        "Guardado. Ajustes en vivo aplicados; los de cámara esperan a la próxima carrera.");
                    if(restartContent){
                        status.setText("Cambios guardados. Reiniciando para cargar mods y texturas…");
                        Toast.makeText(game,status.getText(),Toast.LENGTH_SHORT).show();dialog.dismiss();
                        handler.postDelayed(()->game.restartAfterContentSettingsApplied(),80);return;
                    }
                    if(close && result!=5) {
                        Toast.makeText(game,status.getText(),Toast.LENGTH_LONG).show();dialog.dismiss();
                    }
                } else status.setText(result==3?"Bloqueado por un argumento o variable de inicio.":"No se aplicaron los cambios (código "+result+"). Revisa valores y almacenamiento.");
            }
        },80);
    }

    private void openThemeDialog(LinearLayout root,TextView status) {
        final String[][] palettes={
            {"Violeta Golden", "#111827", "#1f2937", "#f9fafb", "#7c3aed", "#cbd5e1", "#a78bfa"},
            {"Oro suave", "#111318", "#2a2533", "#fff7e9", "#d6b56d", "#c9bda5", "#d6b56d"},
            {"Azul acero", "#0b1424", "#162945", "#eaf3ff", "#7c9bd4", "#a9c4df", "#9bd3ff"},
            {"Grafito", "#151923", "#252b36", "#f0f3f7", "#9aa8be", "#b0bbcb", "#c4cbd6"}
        };
        String[] labels=new String[palettes.length]; for(int i=0;i<palettes.length;i++) labels[i]=palettes[i][0];
        LinearLayout box=MobileUi.column(game); box.setBackground(MobileUi.rounded(MobileUi.BACK));
        MobileUi.text(box,"Paleta rápida",15);
        Spinner spinner=new Spinner(game); spinner.setAdapter(MobileUi.choices(game,labels)); box.addView(spinner);
        String currentPreset=prefs.data.optString("themePreset", "Violeta Golden");
        for(int i=0;i<labels.length;i++) if(labels[i].equalsIgnoreCase(currentPreset)){spinner.setSelection(i);break;}
        String[] keys={"themeBackground","themeCard","themeText","themeAccent","themeMuted","themeIcon"};
        String[] names={"Fondo","Tarjetas","Texto","Acento","Texto secundario","Iconos"};
        EditText[] fields=new EditText[keys.length];
        for(int i=0;i<keys.length;i++) fields[i]=themeField(box,names[i],prefs.data.optString(keys[i],palettes[0][i+1]));
        MobileUi.text(box,"Usa colores hexadecimales como #70E1BD o #AARRGGBB. Acento controla botones y FPS; iconos controla engranajes y el mando.",12);
        ScrollView scroll=new ScrollView(game); scroll.addView(box);
        AlertDialog d=new AlertDialog.Builder(game).setTitle("Colores e iconos de la interfaz").setView(scroll)
            .setNegativeButton("Cancelar",null).setPositiveButton("Aplicar",null).create();
        final boolean[] firstPresetCallback={true};
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(android.widget.AdapterView<?> p) {}
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id) {
                if(firstPresetCallback[0]) { firstPresetCallback[0]=false; return; }
                for(int i=0;i<fields.length;i++) fields[i].setText(palettes[position][i+1]);
            }
        });
        d.setOnShowListener(v -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w -> {
            try {
                for(int i=0;i<keys.length;i++) prefs.put(keys[i],normalizeColor(fields[i].getText().toString()));
                prefs.put("themePreset",labels[spinner.getSelectedItemPosition()]); MobileUi.applyTheme(prefs);
                root.setBackground(MobileUi.rounded(MobileUi.BACK)); MobileUi.recolor(root); MobileUi.recolor(box); selectTab(selected);game.applyMobile();markLocalSettingsChanged();
                status.setText("Paleta aplicada localmente. Pulsa Aplicar para confirmar la configuración."); d.dismiss();
            } catch(Exception ex) { Toast.makeText(game,"Color inválido. Usa #RRGGBB o #AARRGGBB.",Toast.LENGTH_LONG).show(); }
        }));
        d.show();
    }

    private EditText themeField(LinearLayout box,String name,String value) {
        TextView label=MobileUi.text(box,name,13); label.setTextColor(MobileUi.MUTED);
        EditText field=new EditText(game); field.setText(value); field.setTextColor(MobileUi.TEXT); field.setHintTextColor(MobileUi.MUTED);
        field.setSingleLine(true); field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); box.addView(field); return field;
    }

    private String normalizeColor(String raw) {
        String value=raw.trim(); if(!value.startsWith("#")) value="#"+value;
        int parsed=Color.parseColor(value); return MobileUi.hex(parsed);
    }
}
