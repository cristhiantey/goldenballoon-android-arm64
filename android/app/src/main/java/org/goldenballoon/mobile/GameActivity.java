package org.goldenballoon.mobile;

import android.content.*;
import android.app.AlertDialog;
import android.hardware.input.InputManager;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.libsdl.app.SDLActivity;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class GameActivity extends SDLActivity {
    private static final int PICK_HUD = 11;
    private static final int CREATE_HUD = 12;
    private static final int EXPORT_SAVE_DATA = 13;
    private static final int IMPORT_SAVE_DATA = 14;
    private static final int IMPORT_CONTENT_PACK = 15;
    private static final int IMPORT_LEGACY_PATCH = 16;
    private static final int IMPORT_ANY_MOD = 17;
    private static final int SCAN_MODS_FOLDER = 18;
    static native void nativeSetModifiedRomAllowed(boolean allowed);
    static native void nativeTouch(int buttons, int x, int y);
    static native String nativeSettings();
    static native boolean nativeApply(String[] keys, String[] values);
    static native int nativeApplyResult();
    static native boolean nativeRoomGraphics(String[] values);
    static native int nativeRoomGraphicsResult();
    static native void nativeRoomGraphicsReset();
    static native void nativeOptions(boolean menu, boolean hideHud, boolean haptics, boolean limiter);
    static native long nativeFrames();
    static native String nativeBootState();
    static native void nativeBootTier(int tier);
    static native void nativeBootGles(int minor,int depth);
    static native void nativeAutoPerformance(boolean enabled,int fps,float scale);
    private int targetFps,runtimeCeiling,slowSamples;
    private float targetScale=-1,runtimeScaleFactor=1;
    private boolean automaticProfile(){return getIntent().getBooleanExtra("automaticProfile",false);}
    /**
     * V3.0 fullscreen policy: the SDL SurfaceView always follows the Android
     * layout size. Compatibility/performance profiles may lower the engine's
     * internal render scale, but must never shrink the physical Surface buffer.
     * This also clears any stale fixed-size request after fullscreen/inset or
     * configuration changes.
     */
    private void restoreSurfaceLayoutSize(){
        if(mSurface==null)return;
        mSurface.getHolder().setSizeFromLayout();
    }
    private void updatePerformance(boolean boot){
        if(!automaticProfile())return;
        android.view.Display display=getWindowManager().getDefaultDisplay();float hz=display.getRefreshRate();
        int ceiling=getIntent().getIntExtra("fpsCeiling",30);if(runtimeCeiling>0)ceiling=Math.min(ceiling,runtimeCeiling);
        boolean hot=false;android.os.PowerManager power=(android.os.PowerManager)getSystemService(POWER_SERVICE);
        if(Build.VERSION.SDK_INT>=29&&power!=null)hot=power.getCurrentThermalStatus()>=android.os.PowerManager.THERMAL_STATUS_MODERATE;
        if(hot||power!=null&&power.isPowerSaveMode())ceiling=Math.min(ceiling,30);
        android.graphics.Point size=new android.graphics.Point();display.getRealSize(size);
        int width=mLayout!=null&&mLayout.getWidth()>0?mLayout.getWidth():(mSurface!=null&&mSurface.getWidth()>0?mSurface.getWidth():size.x);
        int height=mLayout!=null&&mLayout.getHeight()>0?mLayout.getHeight():(mSurface!=null&&mSurface.getHeight()>0?mSurface.getHeight():size.y);
        int tier=getIntent().getIntExtra("compatTier",0);float scale=DevicePolicy.scale(hot?Math.max(1,tier):tier,width,height);
        scale=Math.max(.5f,scale*runtimeScaleFactor);
        int fps=DevicePolicy.fps(hz,ceiling);
        if(boot||fps!=targetFps||Math.abs(scale-targetScale)>.015f){
            targetFps=fps;targetScale=scale;slowSamples=0;nativeAutoPerformance(true,fps,scale);
            if(!boot&&mSurface!=null&&mSurface.getHolder().getSurface().isValid()&&Build.VERSION.SDK_INT>=30)try{mSurface.getHolder().getSurface().setFrameRate(fps,Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);}catch(RuntimeException e){android.util.Log.w("GoldenBalloon","Display frame-rate hint unavailable",e);}
            android.util.Log.i("GoldenBalloon","AUTO displayHz="+hz+" FPS="+fps+" scale="+scale+" size="+width+"x"+height+" thermal="+hot);
        }
    }
    private LinearLayout bootOverlay;
    private TextView bootLabel;
    private TextView romVersionBadge;
    private String selectedRomBuild;
    private String selectedEngineLibrary = "main";
    private ProgressBar bootBar;
    private StartupPanel startup;
    boolean allowUiBlur(){return compatTier==0;}
    private String lastBoot="";
    private long bootStarted;
    private boolean firstFrame;
    private long lastCrashSample;
    private int compatTier;
    static native int nativeRumble();
    static native void nativeAutoFit(boolean enabled);
    static native void nativeRemote(int port, int buttons, int x, int y, boolean present);
    static native int nativeLocalViewports();
    static native void nativeMultiplayerConfig(boolean enabled);
    static native void nativeOnlineConfig(boolean enabled,String playerName,String host,String region,int port);
    static native boolean nativeOnlineRoomCode(String code);
    static native void nativeOnlineExpectedPlayers(int count);
    static native void nativeOnlineRomFingerprint(String fingerprint);
    static native void nativeQuickStart(boolean enabled);
    static native void nativeRequestP2pLaunch();
    static native void nativeQuickMatchUpdate(int state,int secondsRemaining,int players,int maxPlayers,String message);
    static native void nativeQuickMatchSettings(int players,int regionIndex);
    static native void nativeLocalBosses(boolean enabled);
    static native void nativeMagicCheat(int cheatId, boolean enabled);
    static native boolean nativeOnlineRaceActive();
    static native void nativeSetRacerForm(int racerIdentity, int form);
    static native void nativeRacerFormsEnabled(boolean enabled);
    static native String nativeOnlineNotice();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TouchControls controls;
    private TextView fpsView;
    private ImageButton gear;
    private HorizontalScrollView hudEditBar;
    private TextView hudEditSelection, hudEditSize, hudEditOpacity;
    private int hudEditElementIndex;
    private ControllerStatusView controllerStatus;
    private InputManager inputManager;
    private boolean controllerListenerRegistered;
    private MobilePrefs prefs;
    private SaveDataManager saveDataManager;
    private NativeQuickMatchService nativeQuickMatchService;
    private volatile boolean menu, foreground, editing;
    private GameSettings activeSettings;
    // Background install overlay: progress pill + apply prompt over the game,
    // so downloads/installs keep running while the player leaves settings.
    private LinearLayout installPill, applyBar;
    private TextView installPillName, installPillStage, applyBarText;
    private ProgressBar installPillProgress;
    private String installTitle="Mod";
    private boolean installRunning, applyPromptPending;
    private String applyPromptMessage="";
    private long sampleTime, sampleFrames;
    private TextView playerBadge;
    private volatile String localRoomStatus="Sin sala. Crea o busca una sala en Multijugador.";
    private volatile String localRoomInviteCode="";
    private int pendingLocalAction=-1;
    private ImageView blurred;
    private int blurGeneration;
    private final InputManager.InputDeviceListener controllerListener = new InputManager.InputDeviceListener() {
        @Override public void onInputDeviceAdded(int deviceId) { refreshControllerStatus(); }
        @Override public void onInputDeviceChanged(int deviceId) { refreshControllerStatus(); }
        @Override public void onInputDeviceRemoved(int deviceId) { refreshControllerStatus(); }
    };
    @Override protected String[] getLibraries() {
        selectedRomBuild = LegacyModManager.selectedRomBuild(this);
        selectedEngineLibrary = RomBuildInfo.engineLibrary(selectedRomBuild);
        android.util.Log.i("GoldenBalloon", "ROM build="+(selectedRomBuild==null?"unverified":selectedRomBuild)+"; native engine="+selectedEngineLibrary+"; "+RomBuildInfo.engineLabel(selectedRomBuild));
        return new String[]{"c++_shared", "SDL2", selectedEngineLibrary};
    }
    @Override public void loadLibraries() {
        android.util.Log.i("GoldenBalloon", "[ANDROID] Loading native libraries");
        try {
            for (String lib : getLibraries()) {
                org.libsdl.app.SDL.loadLibrary(lib, this);
                android.util.Log.i("GoldenBalloon", "[ANDROID] Loaded native library=" +
                    System.mapLibraryName(lib) + "; ROM base=" +
                    (selectedRomBuild == null ? "unverified" : selectedRomBuild) +
                    "; engine profile=" + RomBuildInfo.engineLabel(selectedRomBuild));
            }
        } catch (UnsatisfiedLinkError | SecurityException ex) {
            android.util.Log.e("GoldenBalloon", "[ANDROID] Native loading failed", ex);
            throw ex; // SDL handles the failure dialog; keep debuggerd untouched.
        }
    }
    @Override protected String[] getArguments() {
        // Do not pass --pure/--video-launch-set: those are authoritative
        // launcher values and would correctly lock the in-game editor. The
        // engine defaults and the player's video.ini remain editable.
        nativeBootGles(getIntent().getIntExtra("glesMinor",0),getIntent().getIntExtra("glesDepth",16));
        updatePerformance(true);
        nativeBootTier(Math.min(2,getIntent().getIntExtra("compatTier",0)));
        java.io.File patchedRom = LegacyModManager.activeRom(this);
        if (selectedRomBuild == null) {
            selectedRomBuild = LegacyModManager.selectedRomBuild(this);
            selectedEngineLibrary = RomBuildInfo.engineLibrary(selectedRomBuild);
        }
        nativeSetModifiedRomAllowed(patchedRom != null);
        java.io.File selectedRom = patchedRom != null ? patchedRom : new java.io.File(this.getFilesDir(), "game.rom");
        android.util.Log.i("GoldenBalloon", "ROM source=" + (patchedRom != null ? "verified-managed-Legacy-copy" : "original-read-only") + "; base="+(selectedRomBuild==null?"unverified":selectedRomBuild)+"; engine="+selectedEngineLibrary);
        return new String[]{"--rom", selectedRom.getAbsolutePath()};
    }
    String selectedNativeEngineLibrary() { return selectedEngineLibrary; }
    @Override protected void onCreate(Bundle state) {
        android.util.Log.i("GoldenBalloon", "[ANDROID] Starting game process; ABI=" +
            java.util.Arrays.toString(Build.SUPPORTED_ABIS) + " CPU=" + Build.HARDWARE +
            " process64=" + android.os.Process.is64Bit());
        CrashDiagnostics.begin(this,"Cargando bibliotecas nativas",getIntent().getStringExtra("probeSummary"));
        BootState.write(this,"Cargando bibliotecas nativas",50,android.os.Process.myPid(),false);
        super.onCreate(state);
        restoreSurfaceLayoutSize();
        if (mBrokenLibraries) {CrashDiagnostics.stage(this,"SDL no pudo cargar una biblioteca nativa");BootState.write(this,"Error al cargar bibliotecas nativas",50,android.os.Process.myPid(),false);return;}
        compatTier=getIntent().getIntExtra("compatTier",0);bootStarted=SystemClock.elapsedRealtime();
        prefs = new MobilePrefs(this);
        nativeQuickMatchService = new NativeQuickMatchService(this);
        nativeQuickMatchSettings(Math.max(2,Math.min(4,prefs.number("p2pPlayerCount",2))), regionIndexForCode(prefs.data.optString("p2pRegion","AUTO")));
        if (prefs.wasRecovered()) CrashDiagnostics.stage(this, "Se recuperó mobile-settings.json desde la copia de seguridad");
        saveDataManager = new SaveDataManager(this);
        MobileUi.applyTheme(prefs);
        // Bonus racers and the native form selector remain opt-in across updates.
        // An upgrade without these preferences keeps the extra roster hidden.
        nativeLocalBosses(prefs.flag("localBossesEnabled", false));
        nativeRacerFormsEnabled(prefs.flag("racerFormsEnabled", false));
        // Preserve V4.6 form preferences only when the player explicitly enabled
        // the native in-game selector in V4.7. No selection controls live in Settings.
        if (prefs.flag("racerFormsEnabled", false)) {
            /* Legacy form 1 was the unsupported giant runner: migrate it to
             * classic. Keep form 2 as the rocket so existing V4.7 saves remain
             * compatible with the native form ABI. */
            int savedWizpigForm = prefs.number("racerForm_WIZPIG", 0);
            int migratedWizpigForm = savedWizpigForm == 2 ? 2 : 0;
            if (savedWizpigForm != migratedWizpigForm) {
                prefs.put("racerForm_WIZPIG", migratedWizpigForm);
                try { prefs.save(); } catch (java.io.IOException ex) {
                    android.util.Log.w("GoldenBalloon", "Could not migrate legacy Wizpig form", ex);
                }
            }
            nativeSetRacerForm(2, migratedWizpigForm);
            nativeSetRacerForm(3, Math.max(0, Math.min(1, prefs.number("racerForm_TERRY", 0))));
        }
        nativeMultiplayerConfig(prefs.flag("multiplayerEnabled", true)); // Parche V4.9: el menú nativo sigue a las opciones (activado por defecto; desactivado en Ajustes = desaparece del motor)
        // An Internet room is session-scoped: never reconnect to a stale room after
        // process restart. The user must create/join/match again from the P2P screen.
        // Keep the last relay metadata for diagnostics, but turn off the live session.
        if (prefs.flag("onlineEnabled", false)) {
            prefs.put("onlineEnabled", false);
            try { prefs.save(); } catch (java.io.IOException ex) {
                android.util.Log.w("GoldenBalloon", "Could not clear stale P2P session", ex);
            }
        }
        nativeOnlineConfig(false, prefs.data.optString("onlineName", "Jugador"), "", prefs.data.optString("p2pRegion", "AUTO"), 27312);
        nativeQuickStart(prefs.flag("quickStart", false));
        inputManager = (InputManager)getSystemService(INPUT_SERVICE);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (mLayout != null) {
            controls = new TouchControls(this); controls.configure(prefs);
            mLayout.addView(controls, new RelativeLayout.LayoutParams(-1,-1));
            fpsView = new TextView(this); fpsView.setTextColor(MobileUi.ACCENT);
            fpsView.setTextSize(12);fpsView.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
            fpsView.setFontFeatureSettings("tnum");fpsView.setIncludeFontPadding(false);
            fpsView.setShadowLayer(MobileUi.dp(this,2),0,MobileUi.dp(this,1),0xcc000000);
            fpsView.setPadding(MobileUi.dp(this,8),MobileUi.dp(this,4),MobileUi.dp(this,8),MobileUi.dp(this,4));
            fpsView.setBackground(HudIcons.background(this));fpsView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            fpsView.setId(View.generateViewId());
            RelativeLayout.LayoutParams f = new RelativeLayout.LayoutParams(-2,-2);
            f.leftMargin=MobileUi.dp(this,12); f.topMargin=MobileUi.dp(this,12);
            mLayout.addView(fpsView,f);
            controllerStatus = new ControllerStatusView(this);
            RelativeLayout.LayoutParams c = new RelativeLayout.LayoutParams(MobileUi.dp(this,32),MobileUi.dp(this,32));
            c.leftMargin=MobileUi.dp(this,8);c.addRule(RelativeLayout.RIGHT_OF,fpsView.getId());c.topMargin=MobileUi.dp(this,8);
            mLayout.addView(controllerStatus,c);
            playerBadge=new TextView(this);
            playerBadge.setTextColor(GoldUi.GOLD);playerBadge.setTextSize(17);
            playerBadge.setPadding(MobileUi.dp(this,12),MobileUi.dp(this,8),MobileUi.dp(this,12),MobileUi.dp(this,8));
            playerBadge.setBackground(HudIcons.background(this));
            playerBadge.setVisibility(View.GONE);
            RelativeLayout.LayoutParams bp=new RelativeLayout.LayoutParams(-2,-2);
            bp.addRule(RelativeLayout.CENTER_HORIZONTAL);bp.topMargin=MobileUi.dp(this,8);
            mLayout.addView(playerBadge,bp);
            gear=new ImageButton(this);gear.setImageDrawable(new HudIcons(false));gear.setBackground(HudIcons.background(this));
            gear.setContentDescription("Abrir configuración del juego");gear.setPadding(MobileUi.dp(this,12),MobileUi.dp(this,12),MobileUi.dp(this,12),MobileUi.dp(this,12));
            gear.setElevation(0);gear.setHapticFeedbackEnabled(false);gear.setAlpha(.78f);
            RelativeLayout.LayoutParams g = new RelativeLayout.LayoutParams(MobileUi.dp(this,48),MobileUi.dp(this,48));
            g.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);g.topMargin=MobileUi.dp(this,8);g.rightMargin=MobileUi.dp(this,12);
            mLayout.addView(gear,g); gear.setOnClickListener(v -> {
                if (editing) finishControlsEditing();
                else openSettings();
            });
            buildHudEditBar();
            controls.setEditListener((index,name,size,opacity)->{
                hudEditElementIndex=index;
                refreshHudEditPanel(name,size,opacity);
            });
        }
        if(mLayout!=null) {
            mLayout.setOnApplyWindowInsetsListener((v,insets) -> {layoutOverlay(insets);return insets;});
            mLayout.addOnLayoutChangeListener((v,l,t,rr,b,ol,ot,or,ob) -> {if(rr-l!=or-ol || b-t!=ob-ot)layoutOverlay(v.getRootWindowInsets());});
            mLayout.requestApplyInsets();
        }
        refreshControllerStatus();
        applyMobile();
        if(mLayout!=null){
            bootOverlay=MobileUi.column(this);bootOverlay.setBackgroundColor(MobileUi.BACK);bootOverlay.setGravity(Gravity.CENTER);bootOverlay.setClickable(true);
            GoldUi.backdrop(bootOverlay);
            android.view.View logo=GoldUi.logo(this);bootOverlay.addView(logo,new LinearLayout.LayoutParams(-1,MobileUi.dp(this,88)));
            startup=new StartupPanel(this);startup.update(50,"Iniciando el motor…");bootOverlay.addView(startup,new LinearLayout.LayoutParams(-1,-2));bootLabel=startup.phase;bootBar=startup.bar;
            GoldUi.button(bootOverlay,"Volver al inicio",false,this::finish);
            mLayout.addView(bootOverlay,new RelativeLayout.LayoutParams(-1,-1));
            // GameActivity is an SDLActivity, not a LinearLayout. Create the badge
            // directly and add it to mLayout below instead of passing the Activity
            // to MobileUi.text(LinearLayout, ...).
            romVersionBadge=new TextView(this);
            romVersionBadge.setText(RomBuildInfo.indicator(selectedRomBuild));
            romVersionBadge.setTextSize(11);
            romVersionBadge.setTextColor(RomBuildInfo.indicatorColor(selectedRomBuild));
            romVersionBadge.setBackgroundColor(RomBuildInfo.indicatorBackground(selectedRomBuild));
            int badgePad=MobileUi.dp(this,8);romVersionBadge.setPadding(badgePad,badgePad/2,badgePad,badgePad/2);
            RelativeLayout.LayoutParams badgeParams=new RelativeLayout.LayoutParams(-2,-2);
            badgeParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);badgeParams.addRule(RelativeLayout.ALIGN_PARENT_START);
            int badgeMargin=MobileUi.dp(this,8);badgeParams.setMargins(badgeMargin,badgeMargin,badgeMargin,0);
            romVersionBadge.setElevation(MobileUi.dp(this,8));mLayout.addView(romVersionBadge,badgeParams);
            /* Keep the boot identity visible just long enough to read, then fade
             * out without blocking the SDL surface or input. The authoritative
             * compiled-profile and validated-ROM lines are retained in session.log. */
            final TextView badge = romVersionBadge;
            badge.postDelayed(()->{
                if (badge.getParent() != mLayout) return;
                badge.animate().alpha(0f).setDuration(250L).withEndAction(()->{
                    if (romVersionBadge == badge && badge.getParent() == mLayout) {
                        mLayout.removeView(badge);
                        romVersionBadge = null;
                    }
                }).start();
            },1500L);
            // V3.0 behavior: SurfaceView output size is owned by Android layout.
            // Performance profiles reduce only the engine's internal target.
            if(mSurface!=null){
                restoreSurfaceLayoutSize();
                mSurface.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                    if(r-l!=or-ol || b-t!=ob-ot){restoreSurfaceLayoutSize();updatePerformance(false);}
                });
            }
        }
    }
    void applyMobile() {
        if (prefs == null || mBrokenLibraries) return;
        nativeAutoFit(automaticProfile()||prefs.flag("autoFit",true));
        nativeMultiplayerConfig(prefs.flag("multiplayerEnabled", true)); // Parche V4.9: el menú nativo sigue a las opciones (activado por defecto; desactivado en Ajustes = desaparece del motor)
        // Keep Internet P2P separate from local Wi-Fi Direct/Bluetooth. The native
        // AemuPostoffice client is active only after a room/match explicitly sets
        // onlineEnabled; applying unrelated settings must not disconnect that room.
        boolean onlineEnabled = prefs.flag("onlineEnabled", false);
        String relayHost = onlineEnabled ? prefs.data.optString("p2pRelayHost", "AUTO") : "";
        int relayPort = Math.max(1, Math.min(65535, prefs.number("p2pRelayPort", 27312)));
        nativeOnlineConfig(onlineEnabled, prefs.data.optString("onlineName", "Jugador"), relayHost, prefs.data.optString("p2pRegion", "AUTO"), relayPort);
        nativeQuickStart(prefs.flag("quickStart", false));
        boolean controllerConnected = ControllerStatusView.hasGamepad(this);
        nativeOptions(menu || editing || !foreground, prefs.flag("hideHud",false),
            false, prefs.flag("limiter",true));
        if (controls != null) {
            controls.configure(prefs);
            boolean showTouch = editing || prefs.flag("touch",true);
            if (!editing && controllerConnected && prefs.flag("hideTouchWhenController",true)) showTouch=false;
            controls.setVisibility(showTouch ? View.VISIBLE : View.GONE);
            controls.setAlpha(prefs.number("opacity",65)/100f);
        }
        if (fpsView != null) {
            fpsView.setTextColor(MobileUi.TEXT);
            fpsView.setBackground(HudIcons.background(this));
            fpsView.setVisibility(prefs.flag("fps",false) ? View.VISIBLE : View.GONE);
        }
        if (gear != null) {gear.setImageDrawable(new HudIcons(editing));gear.setBackground(HudIcons.background(this));gear.setAlpha(editing?1f:.78f);}
        if (hudEditBar != null) hudEditBar.setVisibility(editing ? View.VISIBLE : View.GONE);
        if (controllerStatus != null) {controllerStatus.configure(prefs.number("controllerBadge",0));controllerStatus.setStatus(ControllerStatusView.scan(this));}
        if(mLayout!=null)layoutOverlay(mLayout.getRootWindowInsets());
        getWindow().getDecorView().setSystemUiVisibility(prefs.flag("fullscreen",true) ? 5894 : View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        if(mSurface!=null)mSurface.post(this::restoreSurfaceLayoutSize);
        if(saveDataManager!=null) saveDataManager.configure(prefs.flag("quickSaveEnabled",false),prefs.number("quickSaveInterval",30));
    }

    private void layoutOverlay(WindowInsets insets) {
        if(gear==null || fpsView==null || controllerStatus==null)return;
        int left=0,right=0,top=0;
        if(insets!=null) {
            // Convert window insets to the actual SDL container coordinates, so
            // decor-fitted system bars are not counted twice.
            int[] location=new int[2];mLayout.getLocationInWindow(location);
            int insetLeft=insets.getSystemWindowInsetLeft(),insetRight=insets.getSystemWindowInsetRight(),insetTop=insets.getSystemWindowInsetTop();
            if(Build.VERSION.SDK_INT>=28 && insets.getDisplayCutout()!=null){DisplayCutout cut=insets.getDisplayCutout();insetLeft=Math.max(insetLeft,cut.getSafeInsetLeft());insetRight=Math.max(insetRight,cut.getSafeInsetRight());insetTop=Math.max(insetTop,cut.getSafeInsetTop());}
            left=Math.max(0,insetLeft-location[0]);top=Math.max(0,insetTop-location[1]);
            right=Math.max(0,insetRight-Math.max(0,getWindow().getDecorView().getWidth()-location[0]-mLayout.getWidth()));
        }
        RelativeLayout.LayoutParams g=(RelativeLayout.LayoutParams)gear.getLayoutParams();g.rightMargin=right+MobileUi.dp(this,8);g.topMargin=top+MobileUi.dp(this,8);gear.setLayoutParams(g);
        RelativeLayout.LayoutParams f=(RelativeLayout.LayoutParams)fpsView.getLayoutParams();f.leftMargin=left+MobileUi.dp(this,10);f.topMargin=top+MobileUi.dp(this,10);fpsView.setLayoutParams(f);
        RelativeLayout.LayoutParams c=(RelativeLayout.LayoutParams)controllerStatus.getLayoutParams();c.topMargin=top+MobileUi.dp(this,6);c.leftMargin=MobileUi.dp(this,6);
        if(fpsView.getVisibility()==View.VISIBLE){c.addRule(RelativeLayout.RIGHT_OF,fpsView.getId());}else{c.removeRule(RelativeLayout.RIGHT_OF);c.leftMargin=left+MobileUi.dp(this,10);}
        controllerStatus.setLayoutParams(c);
    }

    String controllerStatusText() { return ControllerStatusView.describe(this); }

    private void refreshControllerStatus() { stopControllerRumble(); if (controllerStatus != null) {controllerStatus.configure(prefs.number("controllerBadge",0));controllerStatus.setStatus(ControllerStatusView.scan(this));} applyMobile(); }

    private void registerControllerListener() {
        if (inputManager != null && !controllerListenerRegistered) {
            inputManager.registerInputDeviceListener(controllerListener, ui);
            controllerListenerRegistered=true;
        }
    }

    private void unregisterControllerListener() {
        if (inputManager != null && controllerListenerRegistered) {
            inputManager.unregisterInputDeviceListener(controllerListener);
            controllerListenerRegistered=false;
        }
    }
    boolean savePrefs() {
        try { prefs.save(); return true; } catch (Exception ex) { Toast.makeText(this,"No se pudieron guardar los ajustes: "+ex.getMessage(),Toast.LENGTH_LONG).show(); return false; }
    }
    private void openSettings() { openSettings("Pantalla", 0); }
    private void openSettings(String initialTab, int onlineAction) {
        if (menu || mBrokenLibraries) return;
        if (nativeSettings().isEmpty()) { Toast.makeText(this,"El motor está iniciando. Inténtalo en unos segundos.",Toast.LENGTH_SHORT).show(); return; }
        menu=true; controls.reset(); applyMobile(); stopControllerRumble();
        final int generation=++blurGeneration;
        if(allowUiBlur()) MenuBlur.capture(mSurface,bitmap -> {
            if(!menu || generation!=blurGeneration || isFinishing()) {bitmap.recycle();return;}
            blurred=new ImageView(this);blurred.setScaleType(ImageView.ScaleType.FIT_XY);
            blurred.setImageBitmap(bitmap);mLayout.addView(blurred,new RelativeLayout.LayoutParams(-1,-1));
        });
        activeSettings = new GameSettings(this,prefs,() -> {
            menu=false;activeSettings=null;++blurGeneration;
            if(applyPromptPending)showApplyBar(applyPromptMessage);
            else if(installRunning)reportInstallProgress("Instalando en segundo plano…",0,0);
            if(blurred!=null) {mLayout.removeView(blurred);blurred.setImageDrawable(null);blurred=null;}
            applyMobile();
        });
        activeSettings.show(initialTab, onlineAction);
    }
    void requestNativeP2pLaunch() { multiplayerRomFingerprint(); nativeRequestP2pLaunch(); }

    boolean configureInternetRoom(String code, String token, String role, String relayHost, int relayPort, int maxPlayers) {
        return configureInternetRoom(code, token, role, relayHost, relayPort, maxPlayers, true);
    }

    boolean configureInternetRoom(String code, String token, String role, String relayHost, int relayPort, int maxPlayers, boolean notifyUser) {
        String clean = InternetRoomApi.extractCode(code);
        if (clean.length()!=4 || relayHost==null || !relayHost.matches("[A-Za-z0-9.-]{1,127}")) return false;
        prefs.put("onlineEnabled", true); prefs.put("p2pRoomCode", clean);
        prefs.put("p2pRoomToken", token==null?"":token); prefs.put("p2pRoomRole", role==null?"guest":role);
        prefs.put("p2pRelayHost", relayHost); prefs.put("p2pRelayPort", Math.max(1,Math.min(65535,relayPort)));
        prefs.put("p2pPlayerCount", Math.max(2,Math.min(4,maxPlayers))); prefs.put("multiplayerEnabled", true);
        nativeMultiplayerConfig(prefs.flag("multiplayerEnabled", true)); // Parche V4.9: visibilidad según las opciones
        nativeOnlineConfig(true, prefs.data.optString("onlineName","Jugador"), relayHost, prefs.data.optString("p2pRegion","AUTO"), Math.max(1,Math.min(65535,relayPort)));
        nativeOnlineExpectedPlayers(Math.max(2,Math.min(4,maxPlayers)));
        boolean ok=nativeOnlineRoomCode(clean);
        if(!ok){prefs.put("onlineEnabled",false);nativeOnlineConfig(false,prefs.data.optString("onlineName","Jugador"),"","BR",27312);savePrefs();return false;}
        savePrefs();
        if(notifyUser) Toast.makeText(this,"P2P preparado · sala "+clean+" · relay "+relayHost+". Entra en MULTIJUGADOR → P2P DIRECTO.",Toast.LENGTH_LONG).show();
        return true;
    }

    MobilePrefs prefsForNativeQuickMatch() { return prefs; }

    /** Called by the native multiplayer menu; all drawing and countdown happen in the engine. */
    public void startNativeQuickMatch(int players, int regionIndex) {
        if (prefs == null) return;
        int count = Math.max(2, Math.min(4, players));
        int region = Math.max(0, Math.min(12, regionIndex));
        saveNativeQuickMatchSettings(count, region);
        if (nativeQuickMatchService == null) nativeQuickMatchService = new NativeQuickMatchService(this);
        nativeQuickMatchService.start(count, region);
    }

    public void cancelNativeQuickMatch() {
        if (nativeQuickMatchService != null) nativeQuickMatchService.cancel();
    }

    public void saveNativeQuickMatchSettings(int players, int regionIndex) {
        if (prefs == null) return;
        prefs.put("p2pPlayerCount", Math.max(2, Math.min(4, players)));
        prefs.put("p2pRegion", nativeRegionCode(regionIndex));
        savePrefs();
        nativeQuickMatchSettings(Math.max(2, Math.min(4, players)), Math.max(0, Math.min(12, regionIndex)));
    }

    void publishNativeQuickMatchUpdate(int state, int secondsRemaining, int players, int maxPlayers, String message) {
        nativeQuickMatchUpdate(state, secondsRemaining, players, maxPlayers, message == null ? "" : message);
    }

    private static int regionIndexForCode(String region) {
        String r = region == null ? "AUTO" : region.toUpperCase(Locale.ROOT);
        String[] values = {"AUTO", "BR", "SA", "US", "EU", "ASIA", "CN", "IN", "JP", "KR", "MENA", "AF", "OC"};
        for (int i = 0; i < values.length; i++) if (values[i].equals(r)) return i;
        return 0;
    }
    private static String nativeRegionCode(int index) {
        String[] values = {"AUTO", "BR", "SA", "US", "EU", "ASIA", "CN", "IN", "JP", "KR", "MENA", "AF", "OC"};
        return values[Math.max(0, Math.min(values.length - 1, index))];
    }
    void editControls() {
        if(controls==null)return;
        editing=true; controls.setVisibility(View.VISIBLE); controls.setEditing(true);
        hudEditElementIndex=0;
        if(hudEditBar!=null)hudEditBar.setVisibility(View.VISIBLE);
        refreshHudEditPanel(controls.elementName(0),controls.elementScalePercent(0),controls.elementOpacityPercent(0));
        gear.setImageDrawable(new HudIcons(true)); applyMobile();
        Toast.makeText(this,"Toca un botón para seleccionarlo; arrástralo o ajusta tamaño/opacidad en la barra superior.",Toast.LENGTH_LONG).show();
    }

    private void buildHudEditBar() {
        if(mLayout==null || hudEditBar!=null)return;
        hudEditBar=new HorizontalScrollView(this);
        hudEditBar.setHorizontalScrollBarEnabled(false);
        hudEditBar.setFillViewport(false);
        hudEditBar.setBackground(HudIcons.background(this));
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(MobileUi.dp(this,5),MobileUi.dp(this,3),MobileUi.dp(this,5),MobileUi.dp(this,3));
        hudEditSelection=smallHudEditorLabel("HUD: A");row.addView(hudEditSelection,new LinearLayout.LayoutParams(MobileUi.dp(this,94),MobileUi.dp(this,38)));
        hudEditSize=smallHudEditorLabel("Tamaño 100%");row.addView(hudEditSize,new LinearLayout.LayoutParams(MobileUi.dp(this,78),MobileUi.dp(this,38)));
        addHudEditorButton(row,"− TAMAÑO",()->adjustHudElement(-10,0));
        addHudEditorButton(row,"+ TAMAÑO",()->adjustHudElement(10,0));
        hudEditOpacity=smallHudEditorLabel("Opacidad 100%");row.addView(hudEditOpacity,new LinearLayout.LayoutParams(MobileUi.dp(this,86),MobileUi.dp(this,38)));
        addHudEditorButton(row,"− OPAC.",()->adjustHudElement(0,-5));
        addHudEditorButton(row,"+ OPAC.",()->adjustHudElement(0,5));
        addHudEditorButton(row,"✓ LISTO",this::finishControlsEditing);
        hudEditBar.addView(row,new HorizontalScrollView.LayoutParams(-2,-2));
        RelativeLayout.LayoutParams barLp=new RelativeLayout.LayoutParams(-1,MobileUi.dp(this,48));
        barLp.addRule(RelativeLayout.ALIGN_PARENT_TOP);barLp.leftMargin=MobileUi.dp(this,8);barLp.rightMargin=MobileUi.dp(this,64);barLp.topMargin=MobileUi.dp(this,60);
        hudEditBar.setElevation(MobileUi.dp(this,8));hudEditBar.setVisibility(View.GONE);mLayout.addView(hudEditBar,barLp);
    }

    private TextView smallHudEditorLabel(String text) {
        TextView v=new TextView(this);v.setText(text);v.setTextColor(MobileUi.TEXT);v.setTextSize(10);
        v.setGravity(Gravity.CENTER);v.setSingleLine(true);v.setPadding(MobileUi.dp(this,3),0,MobileUi.dp(this,3),0);
        return v;
    }

    private void addHudEditorButton(LinearLayout row,String title,Runnable action) {
        Button button=new Button(this);button.setText(title);button.setAllCaps(false);button.setTextSize(10);
        button.setMinWidth(0);button.setMinimumWidth(MobileUi.dp(this,54));button.setMinimumHeight(MobileUi.dp(this,36));
        button.setPadding(MobileUi.dp(this,4),0,MobileUi.dp(this,4),0);button.setTextColor(MobileUi.TEXT);
        button.setBackground(HudIcons.background(this));button.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,MobileUi.dp(this,36));lp.leftMargin=MobileUi.dp(this,2);lp.rightMargin=MobileUi.dp(this,2);row.addView(button,lp);
    }

    private void refreshHudEditPanel(String name,int size,int opacity) {
        if(hudEditSelection!=null)hudEditSelection.setText("HUD: "+name);
        if(hudEditSize!=null)hudEditSize.setText("Tamaño "+size+"%");
        if(hudEditOpacity!=null)hudEditOpacity.setText("Opac. "+opacity+"%");
    }

    private void adjustHudElement(int sizeDelta,int opacityDelta) {
        if(!editing||controls==null)return;
        int index=Math.max(0,Math.min(controls.elementCount()-1,hudEditElementIndex));
        if(sizeDelta!=0)controls.setElementScalePercent(index,controls.elementScalePercent(index)+sizeDelta);
        if(opacityDelta!=0)controls.setElementOpacityPercent(index,controls.elementOpacityPercent(index)+opacityDelta);
        refreshHudEditPanel(controls.elementName(index),controls.elementScalePercent(index),controls.elementOpacityPercent(index));
        controls.invalidate();
    }

    private void finishControlsEditing() {
        if(controls==null)return;
        controls.saveLayout(prefs);prefs.put("size",controls.profileScalePercent());prefs.put("settingsApplyPending",true);savePrefs();
        editing=false;controls.setEditing(false);if(hudEditBar!=null)hudEditBar.setVisibility(View.GONE);
        if(gear!=null)gear.setImageDrawable(new HudIcons(false));applyMobile();
    }

    void importHud() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_MIME_TYPES,
                new String[]{"application/json","text/json","text/plain","application/octet-stream"});
        startActivityForResult(pick, PICK_HUD);
    }

    void exportHud() {
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
            .putExtra(Intent.EXTRA_TITLE,"goldenballoon-hud.gbhud.json");
        startActivityForResult(create, CREATE_HUD);
    }

    int hudElementCount(){return controls==null?0:controls.elementCount();}
    String hudElementName(int i){return controls==null?"HUD":controls.elementName(i);}
    int hudElementScale(int i){return controls==null?100:controls.elementScalePercent(i);}
    int hudElementOpacity(int i){return controls==null?100:controls.elementOpacityPercent(i);}
    void setHudElementScale(int i,int value){if(controls!=null){controls.setElementScalePercent(i,value);controls.saveLayout(prefs);savePrefs();}}
    void setHudElementOpacity(int i,int value){if(controls!=null){controls.setElementOpacityPercent(i,value);controls.saveLayout(prefs);savePrefs();}}
    int hudStyle(){return controls==null?0:controls.visualStyle();}
    int hudColor(){return controls==null?0xffa78bfa:controls.accentColor();}
    void setHudStyle(int style){if(controls!=null){controls.setVisualStyle(style);controls.saveLayout(prefs);savePrefs();}}
    void setHudColor(int color){if(controls!=null){controls.setAccentColor(color);controls.saveLayout(prefs);savePrefs();}}
    void setHudPreset(int preset){if(controls!=null){controls.applyPreset(preset);controls.saveLayout(prefs);savePrefs();}}
    void newHudProfile(){if(controls!=null){controls.newProfile(prefs);savePrefs();applyMobile();editControls();}}

    void quickSaveNow(){
        if(saveDataManager==null)return;new Thread(()->{try{String m=saveDataManager.checkpointNow();runOnUiThread(()->Toast.makeText(this,m,Toast.LENGTH_LONG).show());}catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show());}},"GB-save-checkpoint").start();
    }
    void restoreQuickSave(){
        if(saveDataManager==null)return;new AlertDialog.Builder(this).setTitle("Restaurar guardado rápido")
            .setMessage("Se restaurará el Save Data persistente. Esto no es un snapshot de RAM. El juego se cerrará después para que la próxima carga use los datos restaurados.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Restaurar",(d,w)->new Thread(()->{try{saveDataManager.restoreLatest();runOnUiThread(()->{Toast.makeText(this,"Save Data restaurado. Reiniciando…",Toast.LENGTH_LONG).show();quitGame();});}catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show());}},"GB-save-restore").start()).show();
    }
    void exportSaveData(){Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").putExtra(Intent.EXTRA_TITLE,"GoldenBalloon-SaveData.zip");startActivityForResult(i,EXPORT_SAVE_DATA);}
    void importSaveData(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/octet-stream"});startActivityForResult(i,IMPORT_SAVE_DATA);}
    void importContentPack(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/x-zip-compressed","application/octet-stream"});
        try { startActivityForResult(i,IMPORT_CONTENT_PACK); }
        catch(android.content.ActivityNotFoundException ex) { Toast.makeText(this,"No hay un selector de archivos disponible.",Toast.LENGTH_LONG).show(); }
    }

    void importLegacyPatch(){
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/octet-stream","application/zip","application/x-xdelta","application/x-xdelta3","application/x-vcdiff","application/vnd.vcdiff"});
        try { startActivityForResult(i,IMPORT_LEGACY_PATCH); }
        catch(android.content.ActivityNotFoundException ex) { Toast.makeText(this,"No hay un selector de archivos disponible.",Toast.LENGTH_LONG).show(); }
    }
    /**
     * One-button universal mod installer: the player picks any file and the
     * engine routes it by content — native pack, texture pack or DKR-R
     * track to the content manager, ROM patch (xdelta/VCDIFF, raw or inside
     * a ZIP) to Legacy. No need to know which kind of mod it is.
     */
    void installAnyMod(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i,IMPORT_ANY_MOD); }
        catch(android.content.ActivityNotFoundException ex) { Toast.makeText(this,"No hay un selector de archivos disponible.",Toast.LENGTH_LONG).show(); }
    }

    /** Folder picker for the mods-folder scan; results land in GameSettings. */
    void scanModsFolder(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        try { startActivityForResult(i,SCAN_MODS_FOLDER); }
        catch(android.content.ActivityNotFoundException ex) { Toast.makeText(this,"No hay un selector de carpetas disponible.",Toast.LENGTH_LONG).show(); }
    }

    /** Player-visible mods folder (Android/data/<app>/files/mods) for drop-in files. */
    File externalModsDir(){
        File dir=getExternalFilesDir("mods");
        if(dir!=null && !dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    static final class ScannedMod {
        final String name; final Uri uri; final File file; final long size;
        ScannedMod(String name,Uri uri,long size){this.name=name;this.uri=uri;this.file=null;this.size=size;}
        ScannedMod(File file){this.name=file.getName();this.uri=null;this.file=file;this.size=file.length();}
    }

    private long queryPickedSize(Uri uri){
        try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.SIZE},null,null,null)){
            if(c!=null&&c.moveToFirst()){int col=c.getColumnIndex(android.provider.OpenableColumns.SIZE);if(col>=0&&!c.isNull(col))return c.getLong(col);}
        }catch(RuntimeException ignored){}
        return -1L;
    }

    /** Copy a picked document into cache staging; null when it exceeds the cap. */
    private File copyUriToStaging(Uri uri,long capBytes)throws IOException{
        File root=new File(getCacheDir(),"mod-import");
        if(!root.isDirectory()&&!root.mkdirs()&&!root.isDirectory())throw new IOException("No se pudo crear la carpeta temporal de mods.");
        File out=new File(root,"staged-"+System.nanoTime()+".bin");
        long total=0;
        try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream dst=new FileOutputStream(out)){
            if(in==null)throw new IOException("No se pudo abrir el archivo seleccionado.");
            byte[] buffer=new byte[64*1024];int n;
            while((n=in.read(buffer))!=-1){
                total+=n;
                if(capBytes>0&&total>capBytes){dst.close();out.delete();return null;}
                dst.write(buffer,0,n);
            }
            dst.flush();dst.getFD().sync();
        }catch(IOException ex){out.delete();throw ex;}
        return out;
    }

    void setInstallTitle(String name){
        if(name!=null&&!name.trim().isEmpty())installTitle=name.trim();
        runOnUiThread(()->{
            if(activeSettings!=null)activeSettings.setFloatingTitle(installTitle);
            if(installPillName!=null)installPillName.setText(installTitle);
        });
    }

    /** Progress for any download/install, wherever the player currently is. */
    void reportInstallProgress(String stage,long current,long total){
        runOnUiThread(()->{
            installRunning=true;
            if(activeSettings!=null){
                activeSettings.setFloatingTitle(installTitle);
                activeSettings.updateContentImportProgress(stage,current,total);
                if(installPill!=null)installPill.setVisibility(View.GONE);
                return;
            }
            ensureInstallOverlay();
            installPillName.setText(installTitle);
            String detail=stage==null?"":stage;
            if(total>0)detail=detail+" · "+(int)Math.max(0,Math.min(100,(current/(double)total)*100.0))+" %";
            installPillStage.setText(detail);
            if(total<=0)installPillProgress.setIndeterminate(true);
            else{installPillProgress.setIndeterminate(false);
                installPillProgress.setProgress((int)Math.max(0,Math.min(1000,(current/(double)total)*1000.0)));}
            if(installPill.getVisibility()!=View.VISIBLE){
                installPill.setVisibility(View.VISIBLE);
                installPill.setAlpha(0f);installPill.setTranslationY(-MobileUi.dp(this,46));
                installPill.animate().cancel();
                installPill.animate().alpha(1f).translationY(0f).setDuration(260)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
            }
        });
    }

    /** Terminal state: the bar always closes; success offers restart/apply. */
    void reportInstallFinished(boolean success,String message){
        runOnUiThread(()->{
            installRunning=false;
            if(activeSettings!=null){
                activeSettings.finishFloatingBar(success,message);
                activeSettings.refreshContentPacks();
                if(success)activeSettings.markContentChangesPending();
            }
            if(installPill!=null&&installPill.getVisibility()==View.VISIBLE){
                installPill.animate().cancel();
                installPill.animate().alpha(0f).translationY(-MobileUi.dp(this,46)).setDuration(220)
                    .withEndAction(()->installPill.setVisibility(View.GONE)).start();
            }
            if(success){
                prefs.put("contentRestartPending",true);savePrefs();
                applyPromptPending=true;applyPromptMessage=message;
                if(activeSettings==null)showApplyBar(message);
            }
        });
    }

    private void ensureInstallOverlay(){
        if(installPill!=null)return;
        FrameLayout decor=(FrameLayout)getWindow().getDecorView();
        installPill=new LinearLayout(this);installPill.setOrientation(LinearLayout.VERTICAL);
        installPill.setBackground(GoldUi.surface(this,true));
        installPill.setElevation(MobileUi.dp(this,10));
        installPill.setPadding(MobileUi.dp(this,14),MobileUi.dp(this,7),MobileUi.dp(this,14),MobileUi.dp(this,8));
        installPill.setVisibility(View.GONE);
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        installPillName=new TextView(this);installPillName.setText(installTitle);
        installPillName.setTextColor(0xffffffff);installPillName.setTextSize(12);
        installPillName.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        installPillName.setSingleLine(true);installPillName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(installPillName,new LinearLayout.LayoutParams(0,-2,1f));
        installPillStage=new TextView(this);installPillStage.setTextColor(0xffe9d5ff);
        installPillStage.setTextSize(10);installPillStage.setSingleLine(true);
        installPillStage.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(installPillStage,new LinearLayout.LayoutParams(-2,-2));
        installPill.addView(row,new LinearLayout.LayoutParams(-1,-2));
        installPillProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        installPillProgress.setMax(1000);
        LinearLayout.LayoutParams progressLp=new LinearLayout.LayoutParams(-1,MobileUi.dp(this,4));
        progressLp.topMargin=MobileUi.dp(this,5);
        installPill.addView(installPillProgress,progressLp);
        FrameLayout.LayoutParams pillLp=new FrameLayout.LayoutParams(
            Math.min(MobileUi.dp(this,460),getResources().getDisplayMetrics().widthPixels-MobileUi.dp(this,32)),-2,
            Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        pillLp.topMargin=MobileUi.dp(this,8);
        decor.addView(installPill,pillLp);

        applyBar=new LinearLayout(this);applyBar.setOrientation(LinearLayout.HORIZONTAL);
        applyBar.setGravity(Gravity.CENTER_VERTICAL);
        applyBar.setBackground(GoldUi.surface(this,false));
        applyBar.setElevation(MobileUi.dp(this,10));
        applyBar.setPadding(MobileUi.dp(this,14),MobileUi.dp(this,8),MobileUi.dp(this,8),MobileUi.dp(this,8));
        applyBar.setVisibility(View.GONE);
        applyBarText=new TextView(this);applyBarText.setTextColor(MobileUi.TEXT);
        applyBarText.setTextSize(12);applyBarText.setMaxLines(2);
        applyBarText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        applyBar.addView(applyBarText,new LinearLayout.LayoutParams(0,-2,1f));
        Button restart=GoldUi.button(applyBar,"↻ Reiniciar y aplicar",true,()->{
            applyPromptPending=false;hideApplyBar();restartForContentPacks();
        });
        restart.setTextSize(12);
        restart.setLayoutParams(new LinearLayout.LayoutParams(-2,MobileUi.dp(this,42)));
        Button later=GoldUi.button(applyBar,"Más tarde",false,()->{
            applyPromptPending=false;hideApplyBar();
            Toast.makeText(this,"Queda pendiente: pulsa «Reiniciar y aplicar» en Mods cuando quieras cargarlo.",Toast.LENGTH_LONG).show();
        });
        later.setTextSize(12);
        later.setLayoutParams(new LinearLayout.LayoutParams(-2,MobileUi.dp(this,42)));
        FrameLayout.LayoutParams applyLp=new FrameLayout.LayoutParams(
            Math.min(MobileUi.dp(this,560),getResources().getDisplayMetrics().widthPixels-MobileUi.dp(this,24)),-2,
            Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        applyLp.bottomMargin=MobileUi.dp(this,14);
        decor.addView(applyBar,applyLp);
    }

    private void showApplyBar(String message){
        ensureInstallOverlay();
        applyBarText.setText("✓ "+installTitle+" instalado. Reinicia para cargarlo.");
        if(applyBar.getVisibility()!=View.VISIBLE){
            applyBar.setVisibility(View.VISIBLE);
            applyBar.setAlpha(0f);applyBar.setTranslationY(MobileUi.dp(this,46));
            applyBar.animate().cancel();
            applyBar.animate().alpha(1f).translationY(0f).setDuration(280)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
        }
    }

    private void hideApplyBar(){
        if(applyBar==null)return;
        applyBar.animate().cancel();
        applyBar.animate().alpha(0f).translationY(MobileUi.dp(this,46)).setDuration(220)
            .withEndAction(()->applyBar.setVisibility(View.GONE)).start();
    }

    /** Store download + install on a game-owned thread: survives settings. */
    void downloadAndInstallStoreItem(ModStoreClient.Item item){
        setInstallTitle(item.title);
        reportInstallProgress("Descargando desde la tienda…",0,0);
        new Thread(()->{
            try{
                ModStoreClient.Downloaded downloaded=ModStoreClient.download(this,item,
                    (stage,current,total)->reportInstallProgress(stage,current,total));
                reportInstallProgress("Descarga verificada · instalando…",1,1);
                installModFile(downloaded.file,downloaded.fileName,true);
            }catch(Exception ex){
                String message=ex.getMessage()==null?"No se pudo descargar el mod.":ex.getMessage();
                reportInstallFinished(false,message);
                runOnUiThread(()->Toast.makeText(this,"Tienda: "+message,Toast.LENGTH_LONG).show());
            }
        },"GB-store-install").start();
    }

    private void beginUniversalImport(Uri uri){
        String name=queryPickedName(uri);
        String lower=name.toLowerCase(Locale.ROOT);
        if(lower.endsWith(".xdelta")||lower.endsWith(".vcdiff")){beginLegacyImport(uri);return;}
        setInstallTitle(name);reportInstallProgress("Analizando el archivo para detectar el tipo de mod…",0,0);
        new Thread(() -> {
            try{
                long size=queryPickedSize(uri);
                long legacyCap=256L*1024L*1024L;
                if(size>legacyCap){
                    // Too big to ever be a Legacy patch: stream it as content.
                    installContentUri(uri);
                    return;
                }
                File staged=copyUriToStaging(uri,legacyCap);
                if(staged==null){installContentUri(uri);return;}
                routeStagedMod(staged,name);
            }catch(Exception ex){
                String message=ex.getMessage()==null?"No se pudo importar el mod.":ex.getMessage();
                runOnUiThread(() -> {
                    reportInstallFinished(false,message);
                    Toast.makeText(this,message,Toast.LENGTH_LONG).show();
                });
            }
        },"GB-universal-import").start();
    }

    /**
     * Install a mod that already exists as a local file (store download or
     * scanned mods folder). With consume=false the source file is copied
     * first and never modified or deleted.
     */
    void installModFile(File source,String displayName,boolean consume){
        if(source==null)return;
        String name=displayName==null||displayName.isEmpty()?source.getName():displayName;
        setInstallTitle(name);reportInstallProgress("Analizando el archivo…",0,0);
        new Thread(() -> {
            try{
                File staged=source;
                if(!consume){
                    File root=new File(getCacheDir(),"mod-import");
                    if(!root.isDirectory()&&!root.mkdirs()&&!root.isDirectory())throw new IOException("No se pudo crear la carpeta temporal de mods.");
                    staged=new File(root,"staged-"+System.nanoTime()+".bin");
                    try(InputStream in=new FileInputStream(source);FileOutputStream dst=new FileOutputStream(staged)){
                        byte[] buffer=new byte[64*1024];int n;
                        while((n=in.read(buffer))!=-1)dst.write(buffer,0,n);
                        dst.flush();dst.getFD().sync();
                    }catch(IOException ex){staged.delete();throw ex;}
                }
                routeStagedMod(staged,name);
            }catch(Exception ex){
                String message=ex.getMessage()==null?"No se pudo instalar el mod.":ex.getMessage();
                runOnUiThread(() -> {
                    reportInstallFinished(false,message);
                    Toast.makeText(this,message,Toast.LENGTH_LONG).show();
                });
            }
        },"GB-mod-file-install").start();
    }

    /** Route a staged file by content. Takes ownership of the file. */
    private void routeStagedMod(File staged,String name){
        if(ContentPackManager.looksLikeRomPatch(staged)){
            if(staged.length()>256L*1024L*1024L){
                staged.delete();
                runOnUiThread(() -> showLegacyImportFailure("El parche supera el límite de importación Legacy de 256 MiB."));
                return;
            }
            runOnUiThread(() -> {
                if(activeSettings!=null)activeSettings.updateLegacyImportStatus("FORMATO DETECTADO · parche de ROM (Legacy). Comprobando la ROM limpia…",0);
            });
            beginLegacyImportFile(staged,name);
            return;
        }
        try{
            File installed=ContentPackManager.installStaged(this,staged,name,(stage,current,total)->runOnUiThread(()->{
                reportInstallProgress(stage,current,total);
            }));
            runOnUiThread(() -> {
                boolean trackPack=DkrTrackPackManager.isInstalledTrackDirectory(installed);
                String message = trackPack
                    ? "Pista validada y añadida al catálogo. Pulsa «Reiniciar y aplicar» para reconstruir el contenido."
                    : "Mod instalado y verificado: "+installed.getName()+". Pulsa «Reiniciar y aplicar» para cargarlo.";
                reportInstallFinished(true,message);
                Toast.makeText(this,message,Toast.LENGTH_LONG).show();
            });
        }catch(Exception ex){
            staged.delete();
            String message=ex.getMessage()==null?"No se pudo instalar el paquete.":ex.getMessage();
            runOnUiThread(() -> {
                reportInstallFinished(false,message);
                Toast.makeText(this,message,Toast.LENGTH_LONG).show();
            });
        }
    }

    /** Content-pack import straight from a document Uri (large texture packs). */
    private void installContentUri(Uri uri){
        try{
            File installed=ContentPackManager.importZip(this,uri,(stage,current,total)->runOnUiThread(()->{
                reportInstallProgress(stage,current,total);
            }));
            runOnUiThread(() -> {
                boolean trackPack=DkrTrackPackManager.isInstalledTrackDirectory(installed);
                reportInstallFinished(true,"Mod instalado y verificado: "+installed.getName());
                Toast.makeText(this,trackPack
                    ? "Pista validada y añadida al catálogo. Pulsa «Reiniciar y aplicar»."
                    : "Mod instalado y verificado: "+installed.getName()+". Pulsa «Reiniciar y aplicar» para cargarlo.",Toast.LENGTH_LONG).show();
            });
        }catch(Exception ex){
            String message=ex.getMessage()==null?"No se pudo importar el paquete ZIP.":ex.getMessage();
            runOnUiThread(() -> {
                reportInstallFinished(false,message);
                Toast.makeText(this,message,Toast.LENGTH_LONG).show();
            });
        }
    }

    /** Install one file found by the mods-folder scan. */
    void installScannedMod(ScannedMod mod){
        if(mod==null)return;
        if(mod.uri!=null)beginUniversalImport(mod.uri);
        else if(mod.file!=null)installModFile(mod.file,mod.name,false);
    }

    /**
     * Install every scanned content pack one after another (never in
     * parallel, so destination naming cannot race). Legacy patches are
     * skipped here on purpose: each one needs its own ROM-base check and
     * variant choice, so they install individually from the list.
     */
    void installScannedMods(java.util.List<ScannedMod> mods){
        if(mods==null||mods.isEmpty())return;
        new Thread(() -> {
            int installed=0,skippedLegacy=0,failed=0;
            for(ScannedMod mod:mods){
                File staged=null;
                try{
                    if(mod.uri!=null){
                        staged=copyUriToStaging(mod.uri,256L*1024L*1024L);
                        if(staged==null){installContentUri(mod.uri);installed++;continue;}
                    }else if(mod.file!=null){
                        File root=new File(getCacheDir(),"mod-import");
                        if(!root.isDirectory()&&!root.mkdirs()&&!root.isDirectory())throw new IOException("Sin carpeta temporal.");
                        staged=new File(root,"staged-"+System.nanoTime()+".bin");
                        try(InputStream in=new FileInputStream(mod.file);FileOutputStream dst=new FileOutputStream(staged)){
                            byte[] buffer=new byte[64*1024];int n;
                            while((n=in.read(buffer))!=-1)dst.write(buffer,0,n);
                        }
                    }
                    if(staged==null)continue;
                    if(ContentPackManager.looksLikeRomPatch(staged)){skippedLegacy++;staged.delete();continue;}
                    ContentPackManager.installStaged(this,staged,mod.name,(stage,current,total)->runOnUiThread(()->{
                        reportInstallProgress(stage,current,total);
                    }));
                    installed++;
                }catch(Exception ex){
                    failed++;
                    if(staged!=null)staged.delete();
                }
            }
            final int done=installed,legacy=skippedLegacy,errors=failed;
            runOnUiThread(() -> {
                String message="Instalados "+done+" mod(s) desde la carpeta."
                    +(legacy>0?" "+legacy+" parche(s) Legacy se instalan uno a uno desde la lista.":"")
                    +(errors>0?" "+errors+" no se pudieron instalar.":"")
                    +" Pulsa «Reiniciar y aplicar» para cargarlos.";
                Toast.makeText(this,message,Toast.LENGTH_LONG).show();
            });
        },"GB-mods-scan-install").start();
    }

    /** Walk a picked folder tree collecting installable mod files. */
    private void scanModsTree(Uri treeUri){
        new Thread(() -> {
            java.util.List<ScannedMod> found=new java.util.ArrayList<>();
            try{
                String rootId=android.provider.DocumentsContract.getTreeDocumentId(treeUri);
                scanDocumentChildren(treeUri,rootId,0,found);
            }catch(Exception ignored){}
            runOnUiThread(() -> {
                if(activeSettings!=null)activeSettings.showScannedMods(found);
                else Toast.makeText(this,"Mods encontrados: "+found.size(),Toast.LENGTH_LONG).show();
            });
        },"GB-mods-scan").start();
    }

    private void scanDocumentChildren(Uri treeUri,String parentId,int depth,java.util.List<ScannedMod> found){
        if(depth>4||found.size()>=200)return;
        Uri children=android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri,parentId);
        String[] columns={android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
            android.provider.DocumentsContract.Document.COLUMN_SIZE};
        try(android.database.Cursor c=getContentResolver().query(children,columns,null,null,null)){
            if(c==null)return;
            while(c.moveToNext()&&found.size()<200){
                String docId=c.getString(0);String name=c.getString(1);String mime=c.getString(2);
                long size=c.isNull(3)?-1L:c.getLong(3);
                if(docId==null||name==null)continue;
                if(android.provider.DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)){
                    scanDocumentChildren(treeUri,docId,depth+1,found);
                }else{
                    String lower=name.toLowerCase(Locale.ROOT);
                    if(lower.endsWith(".zip")||lower.endsWith(".dkrmap")||lower.endsWith(".xdelta")||lower.endsWith(".vcdiff")){
                        found.add(new ScannedMod(name,
                            android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri,docId),size));
                    }
                }
            }
        }catch(RuntimeException ignored){}
    }

    private String queryPickedName(Uri uri){
        try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()){int col=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);if(col>=0)return c.getString(col);}
        }catch(RuntimeException ignored){}
        String last=uri.getLastPathSegment();return last==null?"legacy-mod.xdelta":last;
    }
    private File copyLegacySelection(Uri uri)throws IOException{
        File root=new File(getCacheDir(),"legacy-import");
        if(!root.isDirectory()&&!root.mkdirs()&&!root.isDirectory())throw new IOException("No se pudo crear la carpeta temporal Legacy.");
        // Keep the original extension out of the decision: cloud providers often
        // rename selections. The package is classified by its ZIP/VCDIFF signature.
        File out=new File(root,"selection-"+System.nanoTime()+".bin");
        long limit=256L*1024L*1024L,total=0;
        try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream dst=new FileOutputStream(out)){
            if(in==null)throw new IOException("No se pudo abrir el archivo seleccionado.");
            byte[] buffer=new byte[64*1024];int n;
            while((n=in.read(buffer))!=-1){total+=n;if(total>limit)throw new IOException("Archivo demasiado grande para la importación local: máximo 256 MiB.");dst.write(buffer,0,n);}
            dst.flush();dst.getFD().sync();
        }catch(IOException ex){out.delete();throw ex;}
        try{
            // Automatic content-based inspection; provider-supplied extensions are ignored.
            LegacyModManager.describePackage(out,null);
        }catch(IOException ex){out.delete();throw ex;}
        return out;
    }

    private void beginLegacyImport(Uri uri){
        setInstallTitle(queryPickedName(uri));reportInstallProgress("Analizando el parche…",0,0);
        if(activeSettings!=null)activeSettings.updateLegacyImportStatus("ANALIZANDO · identificando VCDIFF, ROM base y compresión del parche…",0);
        new Thread(() -> {
            File picked=null;
            try{
                picked=copyLegacySelection(uri);
                String name=queryPickedName(uri);
                File archive=picked;picked=null;
                beginLegacyImportFile(archive,name);
            }catch(Exception ex){
                String message=ex.getMessage()==null?"No se pudo preparar el parche XDelta.":ex.getMessage();
                runOnUiThread(() -> showLegacyImportFailure(message));
            }finally{
                if(picked!=null)picked.delete();
            }
        },"GB-legacy-inspect").start();
    }

    /** Legacy import from an already-staged file; takes ownership of it. */
    private void beginLegacyImportFile(File pickedFile,String name){
        setInstallTitle(name);reportInstallProgress("Comprobando la ROM base del parche…",0,0);
        new Thread(() -> {
            File picked=pickedFile;
            try{
                String detected=LegacyModManager.describePackage(picked,null);
                if(activeSettings!=null)activeSettings.updateLegacyImportStatus("FORMATO DETECTADO · "+detected+". Comprobando la ROM limpia Diddy Kong Racing y la revisión requerida…",0);
                java.util.List<String> variants=LegacyModManager.listPatchOptions(picked);
                if(!variants.isEmpty()){
                    File archive=picked;picked=null;
                    runOnUiThread(() -> showLegacyPatchChoices(archive,name,variants));
                    return;
                }
                File candidate=picked;picked=null;
                prepareLegacyImport(candidate,name,null);
            }catch(Exception ex){
                String message=ex.getMessage()==null?"No se pudo preparar el parche XDelta.":ex.getMessage();
                runOnUiThread(() -> showLegacyImportFailure(message));
            }finally{
                if(picked!=null)picked.delete();
            }
        },"GB-legacy-inspect").start();
    }

    private void showLegacyPatchChoices(File archive,String archiveName,java.util.List<String> variants){
        String[] labels=new String[variants.size()];
        for(int i=0;i<variants.size();i++){
            String entry=variants.get(i);int slash=Math.max(entry.lastIndexOf('/'),entry.lastIndexOf('\\'));
            labels[i]=entry.substring(slash+1);
        }
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle("Este ZIP contiene variantes independientes")
            .setMessage("No se aplicarán una detrás de otra. Elige el parche que quieres instalar sobre tu ROM limpia verificada.")
            .setItems(labels,(d,which)->prepareLegacyImport(archive,archiveName,variants.get(which)))
            .setNegativeButton("Cancelar",(d,w)->cancelLegacyPatchChoices(archive))
            .create();
        dialog.setOnCancelListener(d->cancelLegacyPatchChoices(archive));
        dialog.show();
    }


    private void cancelLegacyPatchChoices(File archive){
        if(archive!=null)archive.delete();
        if(activeSettings!=null)activeSettings.updateLegacyImportStatus("IMPORTACIÓN CANCELADA · no se aplicó ningún parche; la ROM original permanece intacta.",0);
        reportInstallFinished(false,"Importación cancelada.");
    }

    private void prepareLegacyImport(File picked,String originalName,String selectedEntry){
        if(activeSettings!=null)activeSettings.updateLegacyImportStatus("VALIDANDO · comprobando huella de ROM y decodificando XDelta sobre una copia privada…",0);
        new Thread(() -> {
            try{
                String detected=LegacyModManager.describePackage(picked,selectedEntry);
                if(activeSettings!=null)activeSettings.updateLegacyImportStatus("PAQUETE VALIDADO · "+detected+". Ahora se comprobará que la base y el resultado pertenezcan a Diddy Kong Racing US 1.0/1.1…",0);
                String stem=originalName.replaceAll("\\.[^.]*$","").replaceAll("[^A-Za-z0-9_-]","_");
                if(stem.isEmpty())stem="local_legacy";
                String title=originalName;
                if(selectedEntry!=null){
                    int slash=Math.max(selectedEntry.lastIndexOf('/'),selectedEntry.lastIndexOf('\\'));
                    String variant=selectedEntry.substring(slash+1).replaceAll("\\.[^.]*$","");
                    stem=stem+"_"+variant;title=originalName+" · "+variant;
                }
                stem=stem.length()>82?stem.substring(0,82):stem;
                LegacyModManager.Installed prepared=LegacyModManager.prepare(this,picked,"local_"+stem,title,"Importado local",null,selectedEntry);
                String romLabel=LegacyModManager.BUILD_US10.equals(prepared.baseBuild)?"Diddy Kong Racing US 1.0 (us.v77)":"Diddy Kong Racing US 1.1 (us.v80)";
                runOnUiThread(() -> {
                    String outputSize=String.format(java.util.Locale.ROOT,"%.2f MiB",prepared.output.length()/(1024.0*1024.0));
                    String message="MOD COMPATIBLE · "+romLabel+" verificada · "+detected+". XDelta decodificado; salida "+outputSize+" y tabla maestra de recursos DKR validadas dentro del límite de 64 MiB. La ROM original permanece intacta.";
                    if(activeSettings!=null){activeSettings.updateLegacyImportStatus(message,1);activeSettings.refreshLegacyMods();}
                    reportInstallFinished(true,message);
                });
            }catch(Exception ex){
                String message=ex.getMessage()==null?"No se pudo preparar el parche XDelta.":ex.getMessage();
                runOnUiThread(() -> showLegacyImportFailure(message));
            }finally{picked.delete();}
        },"GB-legacy-import").start();
    }

    private void showLegacyImportFailure(String message){
        String status="NO APLICADO · compatibilidad no confirmada. "+message+" La ROM original permanece intacta.";
        if(activeSettings!=null)activeSettings.updateLegacyImportStatus(status,2);
        reportInstallFinished(false,message);
        if(activeSettings!=null){
            new AlertDialog.Builder(this).setTitle("Parche XDelta no compatible / no aplicado")
                .setMessage(message+"\n\nLa ROM original no se modificó.")
                .setPositiveButton("Cerrar",null).show();
        }else{
            Toast.makeText(this,"Parche no aplicado: "+message,Toast.LENGTH_LONG).show();
        }
    }

    private String readText(Uri uri) throws IOException {
        try (InputStream in=getContentResolver().openInputStream(uri); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            if (in==null) throw new IOException("No se pudo abrir el archivo HUD.");
            byte[] buffer=new byte[4096]; int n; int total=0;
            while((n=in.read(buffer))!=-1) { total+=n; if(total>131072) throw new IOException("El perfil HUD supera 128 KiB."); out.write(buffer,0,n); }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(resultCode!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri=data.getData();
        if(requestCode==PICK_HUD) {
            try {
                String error=controls==null ? "Los controles todavía no están listos." : controls.importProfile(readText(uri));
                if(error!=null) throw new IOException(error);
                prefs.put("size",controls.profileScalePercent()); controls.saveLayout(prefs); prefs.put("settingsApplyPending",true); savePrefs(); applyMobile();
                if(activeSettings!=null)activeSettings.markLocalSettingsChanged();
                Toast.makeText(this,"Perfil HUD cargado correctamente. Pulsa Aplicar en Configuración para confirmar.",Toast.LENGTH_LONG).show();
            } catch(Exception ex) { Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show(); }
        } else if(requestCode==CREATE_HUD) {
            try(OutputStream out=getContentResolver().openOutputStream(uri)) {
                if(out==null) throw new IOException("No se pudo guardar el perfil HUD.");
                out.write(controls.exportProfile().toString(2).getBytes(StandardCharsets.UTF_8)); out.flush();
                Toast.makeText(this,"Perfil HUD guardado.",Toast.LENGTH_LONG).show();
            } catch(Exception ex) { Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show(); }
        } else if(requestCode==EXPORT_SAVE_DATA) {
            try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("No se pudo crear el ZIP.");saveDataManager.exportZip(out);Toast.makeText(this,"Save Data exportado.",Toast.LENGTH_LONG).show();}catch(Exception ex){Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show();}
        } else if(requestCode==IMPORT_CONTENT_PACK) {
            Toast.makeText(this,"Importando y comprobando el ZIP en segundo plano…",Toast.LENGTH_LONG).show();
            new Thread(() -> installContentUri(uri),"GB-content-import").start();
        } else if(requestCode==IMPORT_LEGACY_PATCH) {
            beginLegacyImport(uri);
        } else if(requestCode==IMPORT_ANY_MOD) {
            beginUniversalImport(uri);
        } else if(requestCode==SCAN_MODS_FOLDER) {
            scanModsTree(uri);
        } else if(requestCode==IMPORT_SAVE_DATA) {
            try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("No se pudo abrir el ZIP.");String msg=saveDataManager.importZip(in);Toast.makeText(this,msg+" Reinicia el juego para cargarlo.",Toast.LENGTH_LONG).show();}catch(Exception ex){Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show();}
        }
    }
    String multiplayerRomFingerprint(){
        try {
            File selected=LegacyModManager.activeRom(this);
            if(selected==null)selected=new File(this.getFilesDir(),"game.rom");
            String fingerprint=NativeRoom.fingerprint(selected.getAbsolutePath());
            if(fingerprint==null)fingerprint="";
            nativeOnlineRomFingerprint(fingerprint);
            return fingerprint;
        } catch(Throwable ex) {
            android.util.Log.w("GoldenBalloon","No se pudo calcular la huella de ROM para matchmaking",ex);
            nativeOnlineRomFingerprint("");
            return "";
        }
    }
    String localRoomStatus(){return localRoomStatus;}
    String localRoomInviteCode(){return localRoomInviteCode;}
    void startLanRoom(boolean host,String invite){
        if(NativeRoom.current!=null){localRoomStatus="Cierra la sala actual antes de abrir una sala LAN.";if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);return;}
        try{
            NativeRoom room=new NativeRoom(this,new NativeRoom.Listener(){
                public void status(String message){localRoomStatus=message;if(activeSettings!=null)activeSettings.updateLocalRoomStatus(message);}
                public void peer(int seat){if(seat>=0)localRoomStatus="J"+(seat+1)+" conectado por LAN · entra en MULTIJUGADOR desde el título.";if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);}
            });
            if(host){localRoomInviteCode=room.hostLan();localRoomStatus="Esperando al jugador 2 · código: "+localRoomInviteCode;}
            else{localRoomInviteCode="";room.joinLan(invite);localRoomStatus="Conectando al host LAN…";}
            if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);
        }catch(Exception ex){if(NativeRoom.current!=null)NativeRoom.current.close();localRoomInviteCode="";localRoomStatus="No se pudo iniciar LAN: "+ex.getMessage();if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);}
    }
    boolean localRoomOpen(){return NativeRoom.current!=null;}
    boolean localRoomConnected(){return NativeRoom.current!=null && NativeRoom.current.seat()>=0;}
    void openLocalRoom(boolean host,boolean bluetooth){
        if(NativeRoom.current!=null){localRoomStatus="Cierra la sala actual para crear otra.";if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);return;}
        java.util.ArrayList<String> missing=new java.util.ArrayList<>();
        if(bluetooth && Build.VERSION.SDK_INT>=31){
            for(String permission:new String[]{"android.permission.BLUETOOTH_CONNECT",
                "android.permission.BLUETOOTH_SCAN","android.permission.BLUETOOTH_ADVERTISE"})
                if(checkSelfPermission(permission)!=android.content.pm.PackageManager.PERMISSION_GRANTED)missing.add(permission);
        }else if(!bluetooth){
            String permission=Build.VERSION.SDK_INT>=33?"android.permission.NEARBY_WIFI_DEVICES":
                "android.permission.ACCESS_FINE_LOCATION";
            if(checkSelfPermission(permission)!=android.content.pm.PackageManager.PERMISSION_GRANTED)missing.add(permission);
        }
        if(!missing.isEmpty()){
            pendingLocalAction=(host?0:1)+(bluetooth?2:0);
            localRoomStatus="Concede los permisos solicitados para continuar automáticamente.";
            if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);
            requestPermissions(missing.toArray(new String[0]),2033);return;
        }
        try{
            NativeRoom room=new NativeRoom(this,new NativeRoom.Listener(){
                public void status(String message){
                    localRoomStatus=message;
                    if(activeSettings!=null)activeSettings.updateLocalRoomStatus(message);
                }
                public void peer(int seat){
                    if(seat>=0)localRoomStatus="J"+(seat+1)+" conectado · entra en MULTIJUGADOR desde el título.";
                    if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);
                }
            });
            if(bluetooth){if(host)room.hostBluetooth();else room.joinBluetooth();}
            else{if(host)room.hostWifi();else room.joinWifi();}
        }catch(Exception ex){
            if(NativeRoom.current!=null)NativeRoom.current.close();
            localRoomStatus="No se pudo abrir la sala: "+ex.getMessage();
            if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);
        }
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){
        super.onRequestPermissionsResult(requestCode,permissions,grantResults);
        if(requestCode!=2033)return;
        int action=pendingLocalAction;pendingLocalAction=-1;
        boolean granted=grantResults.length>0;
        for(int result:grantResults)granted&=result==android.content.pm.PackageManager.PERMISSION_GRANTED;
        if(!granted){localRoomStatus="Permisos denegados. Actívalos en Ajustes de Android y vuelve a intentar.";if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);return;}
        if(action>=0){localRoomStatus="Permisos concedidos · iniciando conexión…";if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);switch(action){case 0:openLocalRoom(true,false);break;case 1:openLocalRoom(false,false);break;case 2:openLocalRoom(true,true);break;case 3:openLocalRoom(false,true);break;default:break;}}
    }
    void closeLocalRoom(){
        localRoomInviteCode="";
        if(NativeRoom.current!=null)NativeRoom.current.close();
        nativeRoomGraphicsReset();
        localRoomStatus="Sala cerrada.";
        if(activeSettings!=null)activeSettings.updateLocalRoomStatus(localRoomStatus);
    }
    public void openNativeMultiplayerLink(int action){
        runOnUiThread(()->{
            switch(action){
                case 0: openLocalRoom(true,false); break;
                case 1: openLocalRoom(false,false); break;
                case 2: openLocalRoom(true,true); break;
                case 3: openLocalRoom(false,true); break;
                case 4: closeLocalRoom(); break;
                case 5: openSettings("Multijugador", 0); break;
                case 6: startNativeQuickMatch(Math.max(2,Math.min(4,prefs.number("p2pPlayerCount",2))), regionIndexForCode(prefs.data.optString("p2pRegion","AUTO"))); break;
                case 7:
                case 8:
                    // Retired native-menu callbacks from older builds are ignored silently.
                    break;
                default: localRoomStatus="Acción multijugador desconocida."; break;
            }
        });
    }
    void restartForContentPacks() {
        // The button itself explicitly requests the restart. Avoid a second
        // confirmation dialog; settings changes are durable before this point.
        scheduleContentPackRestart();
    }

    /* Used only after the in-game content manager already obtained consent and
     * nativeApply confirmed durable settings. Keeps restart in the existing game
     * process; no companion app or external launcher is introduced. */
    void restartAfterContentSettingsApplied() {
        scheduleContentPackRestart();
    }

    private void scheduleContentPackRestart() {
        try {
            Intent launch = new Intent(this, LauncherActivity.class)
                .setAction("org.goldenballoon.mobile.RESTART_AFTER_CONTENT_CHANGE")
                .putExtra("restartAfterContentChange", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            Toast.makeText(this, "Reiniciando Golden Balloon para aplicar los paquetes…", Toast.LENGTH_SHORT).show();
            closeLocalRoom();
            SDLActivity.nativeSendQuit();
            // Start the launcher immediately. It waits for the :game process to
            // exit before revalidating and starting the game again; no 700 ms
            // alarm delay is needed and slow shutdowns remain bounded by polling.
            startActivity(launch);
        } catch (Exception ex) {
            Toast.makeText(this, "No se pudo reiniciar automáticamente. Cierra y abre el juego manualmente para aplicar los cambios.", Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onTrimMemory(int level){
        super.onTrimMemory(level);
        if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level==android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN){
            try{if(activeSettings!=null)activeSettings.onMemoryPressure();else ModStoreClient.trimCoverCache();}catch(Throwable ignored){}
            try{CrashDiagnostics.stage(this,"onTrimMemory level="+level+" pssKiB="+android.os.Debug.getPss());}catch(Throwable ignored){}
        }
    }
    @Override public void onLowMemory(){
        super.onLowMemory();
        try{if(activeSettings!=null)activeSettings.onMemoryPressure();else ModStoreClient.trimCoverCache();}catch(Throwable ignored){}
        try{CrashDiagnostics.stage(this,"onLowMemory · pssKiB="+android.os.Debug.getPss()+" · cubiertas de tienda liberadas");}catch(Throwable ignored){}
    }
    void quitGame() { closeLocalRoom(); SDLActivity.nativeSendQuit(); }
    private final java.util.concurrent.ConcurrentHashMap<Integer,Vibrator> activeMotors=new java.util.concurrent.ConcurrentHashMap<>();
    private Vibrator controllerMotor(int id) {
        InputDevice device=InputDevice.getDevice(id);
        if(device==null || device.isVirtual() || !(device.supportsSource(InputDevice.SOURCE_GAMEPAD) || device.supportsSource(InputDevice.SOURCE_JOYSTICK)))return null;
        Vibrator motor=Build.VERSION.SDK_INT>=31?device.getVibratorManager().getDefaultVibrator():device.getVibrator();
        return motor!=null && motor.hasVibrator()?motor:null;
    }
    // Called by the SDL Android joystick driver using its exact InputDevice ID.
    // Negative strength is a capability query. Never accesses the phone service.
    public boolean controllerRumble(int deviceId,int strength) {
        try {
            Vibrator motor=controllerMotor(deviceId);if(motor==null)return false;
            if(strength<0)return true;
            if(strength==0 || !foreground || menu || editing) {motor.cancel();activeMotors.remove(deviceId);return true;}
            activeMotors.put(deviceId,motor);
            int amplitude=motor.hasAmplitudeControl()?Math.max(1,Math.min(255,strength/257)):VibrationEffect.DEFAULT_AMPLITUDE;
            motor.vibrate(VibrationEffect.createOneShot(60000,amplitude));return true;
        }catch(RuntimeException ex){android.util.Log.w("GoldenBalloon","Controller vibration unavailable",ex);return false;}
    }
    void stopControllerRumble() {
        for(Vibrator motor:activeMotors.values())try{motor.cancel();}catch(RuntimeException ignored){}
        activeMotors.clear();
    }
    void testControllerRumble() {
        stopControllerRumble();int count=0;
        for(int id:InputDevice.getDeviceIds())try{
            Vibrator motor=controllerMotor(id);if(motor==null)continue;
            activeMotors.put(id,motor);motor.vibrate(VibrationEffect.createOneShot(250,VibrationEffect.DEFAULT_AMPLITUDE));count++;
        }catch(RuntimeException ignored){}
        Toast.makeText(this,count>0?"Pulso de prueba enviado al mando.":"Android no expone vibración para los mandos conectados.",Toast.LENGTH_SHORT).show();
    }
    private final Runnable telemetry = new Runnable() {
        @Override public void run() {
            if (!foreground) return;
            long now=SystemClock.elapsedRealtime(), frames=nativeFrames();
            if(now-lastCrashSample>=10000L){CrashDiagnostics.sample(GameActivity.this);lastCrashSample=now;}
            String onlineNotice=nativeOnlineNotice();
            if(onlineNotice!=null && !onlineNotice.isEmpty())
                Toast.makeText(GameActivity.this,onlineNotice,Toast.LENGTH_LONG).show();
            NativeRoom room=NativeRoom.current;
            if(room!=null){
                if(playerBadge!=null && room.seat()>=0){
                    playerBadge.setText("● J"+(room.seat()+1));
                    playerBadge.setVisibility(View.VISIBLE);
                }
            }else if(playerBadge!=null)playerBadge.setVisibility(View.GONE);
            if(!firstFrame&&bootOverlay!=null){
                if(frames>0){firstFrame=true;bootBar.setProgress(100);BootState.write(GameActivity.this,"Primera imagen presentada",100,android.os.Process.myPid(),true);mLayout.removeView(bootOverlay);bootOverlay=null;}
                else {String current=nativeBootState();if(!current.equals(lastBoot)){lastBoot=current;int sep=current.indexOf('|');int p=sep>0?Integer.parseInt(current.substring(0,sep)):50;String phase=sep>0?current.substring(sep+1):current;startup.update(p,phase);CrashDiagnostics.stage(GameActivity.this,phase);BootState.write(GameActivity.this,phase,p,android.os.Process.myPid(),false);}if(now-bootStarted>90000)bootLabel.setText(lastBoot+"\nEl inicio está tardando. Puedes volver al launcher y compartir los registros.");}
            }
            if (now-sampleTime >= 1000) {
                double measured=(frames-sampleFrames)*1000.0/Math.max(1,now-sampleTime);
                if(automaticProfile()&&firstFrame&&!menu&&!editing&&now-bootStarted>30000){
                    if(measured>0&&measured<targetFps*.75)slowSamples++;else slowSamples=0;
                    if(slowSamples>=8){if(targetFps>30)runtimeCeiling=Math.max(30,targetFps/2);else runtimeScaleFactor=Math.max(.5f,runtimeScaleFactor*.85f);slowSamples=0;}
                    updatePerformance(false);
                }
                if (fpsView != null && fpsView.getVisibility()==View.VISIBLE) fpsView.setText(String.format(Locale.forLanguageTag("es"),"%.1f FPS",
                    (frames-sampleFrames)*1000.0/Math.max(1,now-sampleTime)));
                sampleTime=now; sampleFrames=frames;
            }
            ui.postDelayed(this,250);
        }
    };
    @Override protected void onResume() {
        super.onResume(); restoreSurfaceLayoutSize(); if (mBrokenLibraries) return; CrashDiagnostics.stage(this,"Juego en primer plano");foreground=true;if(activeSettings!=null)activeSettings.onHostResume();updatePerformance(false); registerControllerListener(); refreshControllerStatus(); applyMobile();
        sampleTime=SystemClock.elapsedRealtime(); sampleFrames=nativeFrames(); ui.post(telemetry);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if(mSurface!=null)mSurface.post(()->{restoreSurfaceLayoutSize();updatePerformance(false);if(prefs!=null)applyMobile();});
    }
    @Override protected void onPause() {
        CrashDiagnostics.stage(this,"Juego en segundo plano / onPause");foreground=false;if(activeSettings!=null)activeSettings.onHostPause(); ui.removeCallbacks(telemetry); unregisterControllerListener(); if (controls != null) controls.reset();
        stopControllerRumble(); applyMobile(); super.onPause();
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        // Our modal owns focus, but the engine must keep servicing the settings
        // queue. Gameplay is paused by the overlay hook, not SDL's thread latch.
        // Real backgrounding still goes through onPause and SDL's lifecycle.
        if (!focus && menu && foreground) { if(controls!=null) controls.reset(); return; }
        super.onWindowFocusChanged(focus); if(!focus)stopControllerRumble(); if (!focus && controls != null) controls.reset(); if (focus) {restoreSurfaceLayoutSize();applyMobile();}
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (event.getAction() == KeyEvent.ACTION_UP && event.getRepeatCount() == 0) {
                if (menu && activeSettings != null) activeSettings.dismissFromController();
                else openSettings();
            }
            return true;
        }
        if (menu && activeSettings != null && event.getAction() == KeyEvent.ACTION_UP &&
            event.getRepeatCount() == 0) {
            if (key == KeyEvent.KEYCODE_BUTTON_L1) { activeSettings.moveTabFromController(-1); return true; }
            if (key == KeyEvent.KEYCODE_BUTTON_R1) { activeSettings.moveTabFromController(1); return true; }
        }
        return super.dispatchKeyEvent(event);
    }
    @Override public void onBackPressed() { if (editing) gear.performClick(); else openSettings(); }
    @Override protected void onDestroy() {
        CrashDiagnostics.finish(this,"GameActivity.onDestroy normal");
        ++blurGeneration;
        ui.removeCallbacksAndMessages(null); unregisterControllerListener(); closeLocalRoom(); stopControllerRumble();
        if(saveDataManager!=null)saveDataManager.shutdown();
        if(nativeQuickMatchService!=null){nativeQuickMatchService.shutdown();nativeQuickMatchService=null;}
        if (controls != null) controls.reset(); super.onDestroy();
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
