package org.goldenballoon.mobile;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import java.util.*;

/** Multi-pointer touch HUD with independently scalable/fadeable elements. */
final class TouchControls extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Map<Integer, PointF> pointers = new HashMap<>();
    private int buttons, stickId = -1;
    private float sx, sy, unit;
    interface Sink { void send(int buttons, int x, int y); }
    private Sink sink = GameActivity::nativeTouch;
    private boolean editing;
    private int dragging = -2;
    private float stickX=.16f, stickY=.70f, globalScale=1f;
    private static final int MAX_CONTROLS = 16;
    private static final int STICK_INDEX = MAX_CONTROLS;
    private static final int VALID_ACTION_MASK = 0x8000 | 0x4000 | 0x0010 | 0x2000 | 0x0020 |
            0x1000 | 0x0008 | 0x0004 | 0x0002 | 0x0001;
    private static final float[][] BASE_KEYS = {
        {.91f,.70f,0x8000}, {.80f,.83f,0x4000},
        {.91f,.36f,0x0010}, {.77f,.36f,0x2000},
        {.08f,.20f,0x0020}, {.50f,.12f,0x1000},
        {.68f,.56f,0x0008}, {.68f,.86f,0x0004},
        {.62f,.71f,0x0002}, {.74f,.71f,0x0001}
    };
    private static final String[] BASE_NAMES = {"A","B","R","Z","L","START","C↑","C↓","C←","C→"};
    private final float[] elementScale=new float[MAX_CONTROLS+1];
    private final float[] elementOpacity=new float[MAX_CONTROLS+1];
    private int visualStyle = 2, accentColor = 0xffa78bfa;
    private long pressPulseUntilMs;
    private float[][] defaults;
    private final float[][] keys = new float[MAX_CONTROLS][3];
    private final String[] names = new String[MAX_CONTROLS];
    private int keyCount=10;
    private int selectedEditElement=0;
    interface EditListener { void onSelected(int index, String name, int scale, int opacity); }
    private EditListener editListener;

    TouchControls(Context c) {
        super(c); setHapticFeedbackEnabled(false); setFocusable(false);
        setContentDescription("Controles táctiles del juego");
        Arrays.fill(elementScale,1f); Arrays.fill(elementOpacity,1f);
        for (int i=0;i<MAX_CONTROLS;i++) {
            if (i < BASE_KEYS.length) {
                keys[i] = BASE_KEYS[i].clone();
                names[i] = BASE_NAMES[i];
            } else {
                keys[i][0] = .50f; keys[i][1] = .50f; keys[i][2] = BASE_KEYS[i % BASE_KEYS.length][2];
                names[i] = "EXTRA " + (i - BASE_KEYS.length + 1);
            }
        }
    }
    void setSink(Sink value) { sink=value; }
    void setEditListener(EditListener listener) { editListener=listener; }
    int selectedEditElement() { return selectedEditElement; }
    void setEditing(boolean value) { reset(); editing=value; invalidate(); }
    private void ensureDefaults(){
        if(defaults==null){
            defaults=new float[MAX_CONTROLS][];
            for(int i=0;i<MAX_CONTROLS;i++)defaults[i]=keys[i].clone();
        }
    }
    private float bound(float n) { return Float.isNaN(n) ? .5f : Math.max(.07f,Math.min(.93f,n)); }
    private float clampScale(double v){return (float)Math.max(.45,Math.min(2.25,v));}
    private float clampOpacity(double v){return (float)Math.max(.10,Math.min(1.0,v));}
    private float stickRadius(){return unit*.14f*globalScale*elementScale[STICK_INDEX];}
    private float buttonRadius(int i){return unit*.057f*globalScale*elementScale[i];}
    private int maskFromJson(org.json.JSONObject item, int index) {
        Object raw=item.opt("actionMask");
        if(raw==null || raw==org.json.JSONObject.NULL) {
            if(index<BASE_KEYS.length)return (int)BASE_KEYS[index][2];
            throw new IllegalArgumentException("El control extra "+(index+1)+" necesita actionMask.");
        }
        int mask;
        if(raw instanceof String) {
            String value=((String)raw).trim();
            mask=value.startsWith("0x")||value.startsWith("0X") ? (int)Long.parseLong(value.substring(2),16) : Integer.parseInt(value);
        } else if(raw instanceof Number) mask=((Number)raw).intValue();
        else throw new IllegalArgumentException("actionMask debe ser un número o hexadecimal.");
        if(mask<=0 || (mask & ~VALID_ACTION_MASK)!=0)
            throw new IllegalArgumentException("actionMask contiene botones no compatibles con el motor.");
        return mask;
    }
    private void notifyEditSelection() {
        if(editListener!=null && editing) editListener.onSelected(selectedEditElement,
            selectedEditElement==keyCount?"PALANCA":names[Math.max(0,Math.min(keyCount-1,selectedEditElement))],
            elementScalePercent(selectedEditElement),elementOpacityPercent(selectedEditElement));
    }

    void configure(MobilePrefs prefs) {
        if (editing) return;
        ensureDefaults();
        /* One-time upgrade of the old 100% default to the newly requested 125%.
         * Explicit non-default sizes stay untouched; users can still tune this in Controls. */
        if (prefs.number("touchScaleMigrationV",0) < 1) {
            if (prefs.number("size",100) == 100) prefs.put("size",125);
            prefs.put("touchScaleMigrationV",1);
            try { prefs.save(); }
            catch (java.io.IOException ex) { android.util.Log.w("GoldenBalloon", "No se pudo persistir la escala táctil migrada.", ex); }
        }
        globalScale=Math.max(.75f,Math.min(1.5f,prefs.number("size",125)/100f));
        int savedAccent = prefs.number("hudColor",0xffa78bfa) | 0xff000000;
        boolean migrateLegacyYellow = savedAccent == 0xffffd15b;
        accentColor = migrateLegacyYellow ? 0xffa78bfa : savedAccent;
        visualStyle = Math.max(0, Math.min(4, prefs.number("hudStyle", 2)));
        // Old profiles used yellow as an implicit default. Migrate only that
        // legacy sentinel; explicitly chosen colors are preserved.
        if (migrateLegacyYellow && prefs.number("hudStyle", 0) == 0) visualStyle = 2;
        keyCount=Math.max(1,Math.min(MAX_CONTROLS,prefs.number("hudControlCount",10)));
        org.json.JSONArray storedNames=prefs.data.optJSONArray("hudControlNames");
        org.json.JSONArray storedMasks=prefs.data.optJSONArray("hudActionMasks");
        for(int i=0;i<MAX_CONTROLS;i++){
            keys[i][0]=defaults[i][0]; keys[i][1]=defaults[i][1]; keys[i][2]=defaults[i][2];
            names[i]=i<BASE_NAMES.length?BASE_NAMES[i]:"EXTRA "+(i-BASE_NAMES.length+1);
            if(storedNames!=null && i<storedNames.length()) {
                String saved=storedNames.optString(i,"").trim();
                if(!saved.isEmpty() && saved.length()<=24) names[i]=saved;
            }
            if(storedMasks!=null && i<storedMasks.length()) {
                int mask=storedMasks.optInt(i,(int)keys[i][2]);
                if(mask>0 && (mask & ~VALID_ACTION_MASK)==0) keys[i][2]=mask;
            }
        }
        org.json.JSONArray layout=prefs.data.optJSONArray("layout");
        if(layout!=null && layout.length()==keyCount*2+2){
            for(int i=0;i<keyCount;i++){keys[i][0]=bound((float)layout.optDouble(i*2,defaults[i][0]));keys[i][1]=bound((float)layout.optDouble(i*2+1,defaults[i][1]));}
            stickX=bound((float)layout.optDouble(keyCount*2,.16));stickY=bound((float)layout.optDouble(keyCount*2+1,.70));
        }else{
            for(int i=0;i<MAX_CONTROLS;i++){keys[i][0]=defaults[i][0];keys[i][1]=defaults[i][1];}
            stickX=.16f;stickY=.70f;
        }
        Arrays.fill(elementScale,1f);Arrays.fill(elementOpacity,1f);
        org.json.JSONArray scales=prefs.data.optJSONArray("hudElementScale"), alphas=prefs.data.optJSONArray("hudElementOpacity");
        if(scales!=null){
            if(scales.length()>=MAX_CONTROLS+1){for(int i=0;i<MAX_CONTROLS;i++)elementScale[i]=clampScale(scales.optDouble(i,1));elementScale[STICK_INDEX]=clampScale(scales.optDouble(STICK_INDEX,1));}
            else {for(int i=0;i<Math.min(BASE_KEYS.length,scales.length());i++)elementScale[i]=clampScale(scales.optDouble(i,1));if(scales.length()>BASE_KEYS.length)elementScale[STICK_INDEX]=clampScale(scales.optDouble(BASE_KEYS.length,1));}
        }
        if(alphas!=null){
            if(alphas.length()>=MAX_CONTROLS+1){for(int i=0;i<MAX_CONTROLS;i++)elementOpacity[i]=clampOpacity(alphas.optDouble(i,1));elementOpacity[STICK_INDEX]=clampOpacity(alphas.optDouble(STICK_INDEX,1));}
            else {for(int i=0;i<Math.min(BASE_KEYS.length,alphas.length());i++)elementOpacity[i]=clampOpacity(alphas.optDouble(i,1));if(alphas.length()>BASE_KEYS.length)elementOpacity[STICK_INDEX]=clampOpacity(alphas.optDouble(BASE_KEYS.length,1));}
        }
        selectedEditElement=Math.min(selectedEditElement,keyCount);
        invalidate();
    }

    void saveLayout(MobilePrefs prefs) {
        org.json.JSONArray a=new org.json.JSONArray(), scales=new org.json.JSONArray(), alphas=new org.json.JSONArray();
        org.json.JSONArray savedNames=new org.json.JSONArray(), savedMasks=new org.json.JSONArray();
        for(int i=0;i<keyCount;i++){
            a.put((Object)Float.valueOf(keys[i][0]));a.put((Object)Float.valueOf(keys[i][1]));
            savedNames.put(names[i]);savedMasks.put((int)keys[i][2]);
        }
        a.put((Object)Float.valueOf(stickX));a.put((Object)Float.valueOf(stickY));
        for(int i=0;i<MAX_CONTROLS;i++){scales.put((Object)Float.valueOf(elementScale[i]));alphas.put((Object)Float.valueOf(elementOpacity[i]));}
        scales.put((Object)Float.valueOf(elementScale[STICK_INDEX]));alphas.put((Object)Float.valueOf(elementOpacity[STICK_INDEX]));
        prefs.put("layout",a);prefs.put("hudElementScale",scales);prefs.put("hudElementOpacity",alphas);
        prefs.put("hudControlCount",keyCount);prefs.put("hudControlNames",savedNames);prefs.put("hudActionMasks",savedMasks);
        prefs.put("hudStyle",visualStyle);prefs.put("hudColor",accentColor);
    }
    int visualStyle(){return visualStyle;}
    int accentColor(){return accentColor;}
    void setVisualStyle(int style){visualStyle=Math.max(0,Math.min(4,style));invalidate();}
    void setAccentColor(int color){accentColor=color|0xff000000;invalidate();}
    void applyPreset(int preset){
        ensureDefaults();
        for(int i=0;i<keyCount;i++){keys[i][0]=defaults[i][0];keys[i][1]=defaults[i][1];}
        stickX=.16f;stickY=.70f;
        if(preset==1){for(int i=0;i<keyCount;i++)keys[i][0]=1f-defaults[i][0];stickX=.84f;}
        else if(preset==2){for(int i=0;i<keyCount;i++)keys[i][1]=bound(defaults[i][1]*.84f+.10f);stickY=.80f;}
        invalidate();
    }
    int profileScalePercent(){return Math.round(globalScale*100f);}
    int elementCount(){return keyCount+1;}
    String elementName(int i){return i>=keyCount?"PALANCA":names[Math.max(0,Math.min(keyCount-1,i))];}
    private int scaleSlot(int i){return i>=keyCount?STICK_INDEX:Math.max(0,Math.min(MAX_CONTROLS-1,i));}
    int elementScalePercent(int i){return Math.round(elementScale[scaleSlot(i)]*100f);}
    int elementOpacityPercent(int i){return Math.round(elementOpacity[scaleSlot(i)]*100f);}
    void setElementScalePercent(int i,int value){if(i<0||i>=elementCount())return;elementScale[scaleSlot(i)]=clampScale(value/100.0);invalidate();}
    void setElementOpacityPercent(int i,int value){if(i<0||i>=elementCount())return;elementOpacity[scaleSlot(i)]=clampOpacity(value/100.0);invalidate();}
    void newProfile(MobilePrefs prefs){
        ensureDefaults();keyCount=BASE_KEYS.length;
        for(int i=0;i<MAX_CONTROLS;i++){keys[i]=defaults[i].clone();names[i]=i<BASE_NAMES.length?BASE_NAMES[i]:"EXTRA "+(i-BASE_NAMES.length+1);}
        stickX=.16f;stickY=.70f;Arrays.fill(elementScale,1f);Arrays.fill(elementOpacity,1f);globalScale=1f;
        prefs.put("size",125);globalScale=1.25f;saveLayout(prefs);invalidate();
    }

    /** Export profile version 4; keeps V1–V3 layouts readable and allows up to 16 known engine inputs. */
    org.json.JSONObject exportProfile() {
        org.json.JSONObject root=new org.json.JSONObject();
        try{
            root.put("format","goldenballoon-hud");root.put("version",4);root.put("coordinateSpace","normalized");root.put("scale",globalScale);
            root.put("style",visualStyle);root.put("color",accentColor);root.put("controlCount",keyCount);
            org.json.JSONArray controls=new org.json.JSONArray();
            for(int i=0;i<keyCount;i++){
                controls.put(new org.json.JSONObject().put("id",names[i]).put("x",keys[i][0]).put("y",keys[i][1])
                    .put("actionMask",(int)keys[i][2]).put("scale",elementScale[i]).put("opacity",elementOpacity[i]));
            }
            root.put("controls",controls);
            root.put("stick",new org.json.JSONObject().put("x",stickX).put("y",stickY)
                .put("scale",elementScale[STICK_INDEX]).put("opacity",elementOpacity[STICK_INDEX]));
        }catch(org.json.JSONException ex){throw new IllegalStateException(ex);}return root;
    }

    String importProfile(String raw) {
        if(raw==null||raw.trim().isEmpty())return "El archivo HUD está vacío.";
        try{
            String text=raw.trim();
            float[] nx=new float[MAX_CONTROLS],ny=new float[MAX_CONTROLS],ns=elementScale.clone(),na=elementOpacity.clone();
            int[] masks=new int[MAX_CONTROLS];String[] ids=names.clone();
            for(int i=0;i<MAX_CONTROLS;i++){nx[i]=keys[i][0];ny[i]=keys[i][1];masks[i]=(int)keys[i][2];}
            float sx2=stickX,sy2=stickY,gs=globalScale;int style=visualStyle,color=accentColor,count=keyCount;
            if(text.startsWith("[")){
                org.json.JSONArray layout=new org.json.JSONArray(text);
                if(layout.length()!=22)return "El HUD de coordenadas antiguas debe contener 22 valores.";
                count=BASE_KEYS.length;
                for(int i=0;i<count;i++){nx[i]=coordinate(layout.optDouble(i*2,Double.NaN));ny[i]=coordinate(layout.optDouble(i*2+1,Double.NaN));masks[i]=(int)BASE_KEYS[i][2];}
                sx2=coordinate(layout.optDouble(20,Double.NaN));sy2=coordinate(layout.optDouble(21,Double.NaN));
            }else{
                org.json.JSONObject root=new org.json.JSONObject(text);
                org.json.JSONArray layout=root.optJSONArray("layout");
                org.json.JSONArray controls=root.optJSONArray("controls");
                if(controls==null)controls=root.optJSONArray("buttons");
                if(layout!=null){
                    if(layout.length()<4 || (layout.length()-2)%2!=0)return "El campo layout debe contener coordenadas de botones y palanca.";
                    count=(layout.length()-2)/2;
                    if(count<1||count>MAX_CONTROLS)return "Un HUD admite entre 1 y 16 controles.";
                    org.json.JSONArray actionMasks=root.optJSONArray("actionMasks");
                    for(int i=0;i<count;i++){
                        nx[i]=coordinate(layout.optDouble(i*2,Double.NaN));ny[i]=coordinate(layout.optDouble(i*2+1,Double.NaN));
                        if(actionMasks!=null&&i<actionMasks.length()){
                            int m=actionMasks.optInt(i,0);if(m<=0||(m&~VALID_ACTION_MASK)!=0)return "actionMasks contiene un botón no compatible.";masks[i]=m;
                        }else if(i<BASE_KEYS.length)masks[i]=(int)BASE_KEYS[i][2];
                        else return "Los controles extra necesitan un array actionMasks válido.";
                    }
                    sx2=coordinate(layout.optDouble(count*2,Double.NaN));sy2=coordinate(layout.optDouble(count*2+1,Double.NaN));
                }else if(controls!=null){
                    count=controls.length();if(count<1||count>MAX_CONTROLS)return "Un HUD admite entre 1 y 16 botones.";
                    for(int i=0;i<count;i++){
                        org.json.JSONObject item=controls.optJSONObject(i);if(item==null)return "Control HUD inválido.";
                        nx[i]=coordinate(item.optDouble("x",Double.NaN));ny[i]=coordinate(item.optDouble("y",Double.NaN));
                        masks[i]=maskFromJson(item,i);
                        String name=item.optString("id",item.optString("name",i<BASE_NAMES.length?BASE_NAMES[i]:"EXTRA "+(i-BASE_NAMES.length+1))).trim();
                        if(name.isEmpty()||name.length()>24)return "El nombre de un control debe tener entre 1 y 24 caracteres.";ids[i]=name;
                        if(item.has("scale"))ns[i]=clampScale(item.optDouble("scale",1));
                        if(item.has("opacity"))na[i]=clampOpacity(item.optDouble("opacity",1));
                    }
                }else return "Formato HUD no reconocido. Usa un JSON de Golden Balloon o una matriz HUD antigua.";
                org.json.JSONObject stick=root.optJSONObject("stick");
                if(stick!=null){
                    sx2=coordinate(stick.optDouble("x",Double.NaN));sy2=coordinate(stick.optDouble("y",Double.NaN));
                    if(stick.has("scale"))ns[STICK_INDEX]=clampScale(stick.optDouble("scale",1));
                    if(stick.has("opacity"))na[STICK_INDEX]=clampOpacity(stick.optDouble("opacity",1));
                }
                double candidate=root.optDouble("scale",globalScale);if(!Double.isNaN(candidate)&&!Double.isInfinite(candidate))gs=(float)Math.max(.75,Math.min(1.5,candidate));
                style=Math.max(0,Math.min(4,root.optInt("style",visualStyle)));color=root.optInt("color",accentColor)|0xff000000;
            }
            for(int i=0;i<count;i++){keys[i][0]=nx[i];keys[i][1]=ny[i];keys[i][2]=masks[i];names[i]=ids[i];}
            keyCount=count;stickX=sx2;stickY=sy2;globalScale=gs;visualStyle=style;accentColor=color;
            System.arraycopy(ns,0,elementScale,0,MAX_CONTROLS+1);System.arraycopy(na,0,elementOpacity,0,MAX_CONTROLS+1);
            selectedEditElement=Math.min(selectedEditElement,keyCount);invalidate();return null;
        }catch(Exception ex){return ex instanceof IllegalArgumentException?ex.getMessage():"No se pudo leer el perfil HUD: JSON inválido.";}
    }
    private float coordinate(double value){if(Double.isNaN(value)||Double.isInfinite(value)||value<0||value>1)throw new IllegalArgumentException("Las coordenadas HUD deben estar entre 0 y 1.");return bound((float)value);}

    void reset(){pointers.clear();stickId=-1;buttons=0;sx=sy=0;sink.send(0,0,0);invalidate();}
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){unit=Math.min(h,w*.56f);}
    @Override public boolean onTouchEvent(MotionEvent e){
        int action=e.getActionMasked(),changed=e.getActionIndex();
        if(editing){
            float px=e.getX(),py=e.getY();
            if(action==MotionEvent.ACTION_DOWN){
                dragging=-2;
                if(Math.hypot(px-getWidth()*stickX,py-getHeight()*stickY)<stickRadius()){
                    dragging=-1;selectedEditElement=keyCount;notifyEditSelection();
                }
                for(int i=0;i<keyCount;i++)if(Math.hypot(px-getWidth()*keys[i][0],py-getHeight()*keys[i][1])<buttonRadius(i)*1.25f){
                    dragging=i;selectedEditElement=i;notifyEditSelection();
                }
            }
            if(action==MotionEvent.ACTION_MOVE&&dragging!=-2){
                if(dragging==-1){stickX=bound(px/getWidth());stickY=bound(py/getHeight());}
                else{keys[dragging][0]=bound(px/getWidth());keys[dragging][1]=bound(py/getHeight());}
                invalidate();
            }
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)dragging=-2;return true;
        }
        if(action==MotionEvent.ACTION_CANCEL){reset();return true;}
        int buttonsBefore = buttons;
        pointers.clear();
        for(int i=0;i<e.getPointerCount();i++){if((action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP)&&i==changed){if(e.getPointerId(i)==stickId)stickId=-1;continue;}pointers.put(e.getPointerId(i),new PointF(e.getX(i),e.getY(i)));}
        buttons=0;sx=sy=0;float cx=getWidth()*stickX,cy=getHeight()*stickY,r=stickRadius();
        if(stickId<0&&(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN)
                &&Math.hypot(e.getX(changed)-cx,e.getY(changed)-cy)<r*1.25f) {
            stickId=e.getPointerId(changed);
        }
        for(Map.Entry<Integer,PointF> entry:pointers.entrySet()){
            PointF q=entry.getValue();
            if(entry.getKey()==stickId){float dx=(q.x-cx)/r,dy=(cy-q.y)/r,len=(float)Math.sqrt(dx*dx+dy*dy);if(len>.12f){sx=dx/Math.max(1,len);sy=dy/Math.max(1,len);}}
            else for(int i=0;i<keyCount;i++)if(Math.hypot(q.x-getWidth()*keys[i][0],q.y-getHeight()*keys[i][1])<buttonRadius(i)*1.15f)buttons|=(int)keys[i][2];
        }
        sink.send(buttons,Math.round(sx*80),Math.round(sy*80));
        if (buttonsBefore != buttons) pressPulseUntilMs = SystemClock.uptimeMillis() + 180L;
        invalidate();return true;
    }
    private int faded(int color,int alpha){return MobileUi.alpha(color,Math.max(0,Math.min(255,alpha)));}

    private void drawArrow(Canvas c,float x,float y,float size,int direction,int color,float stroke){
        c.save();c.translate(x,y);c.rotate(direction);
        paint.setShader(null);paint.setColor(color);paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeWidth(stroke);
        Path p=new Path();p.moveTo(0,size*.42f);p.lineTo(0,-size*.40f);
        p.moveTo(-size*.22f,-size*.16f);p.lineTo(0,-size*.42f);p.lineTo(size*.22f,-size*.16f);
        c.drawPath(p,paint);paint.setStyle(Paint.Style.FILL);c.restore();
    }

    /** Compact vector glyphs keep touch buttons legible at any screen density. */
    private void drawControlGlyph(Canvas c,int index,float x,float y,float r,int alpha){
        int fg=faded(MobileUi.TEXT,Math.max(60,alpha));
        paint.setShader(null);paint.setColor(fg);paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        if(index>=6&&index<=9){
            int degrees=index==6?0:index==7?180:index==8?270:90;
            drawArrow(c,x,y-r*.06f,r*.56f,degrees,fg,Math.max(2f,r*.085f));
            paint.setShader(null);paint.setColor(fg);paint.setTextSize(r*.34f);c.drawText("C",x,y+r*.60f,paint);
            return;
        }
        if(index==3){
            Path lightning=new Path();lightning.moveTo(x+r*.12f,y-r*.54f);lightning.lineTo(x-r*.22f,y+r*.02f);
            lightning.lineTo(x-r*.01f,y+r*.02f);lightning.lineTo(x-r*.12f,y+r*.50f);
            lightning.lineTo(x+r*.27f,y-r*.10f);lightning.lineTo(x+r*.06f,y-r*.10f);lightning.close();
            paint.setColor(faded(MobileUi.TEXT,alpha));c.drawPath(lightning,paint);
            paint.setTextSize(r*.24f);c.drawText("Z",x-r*.42f,y+r*.58f,paint);return;
        }
        if(index==5){
            paint.setColor(fg);c.drawRoundRect(x-r*.28f,y-r*.34f,x-r*.08f,y+r*.04f,r*.05f,r*.05f,paint);
            c.drawRoundRect(x+r*.08f,y-r*.34f,x+r*.28f,y+r*.04f,r*.05f,r*.05f,paint);
            paint.setTextSize(r*.29f);c.drawText("START",x,y+r*.53f,paint);return;
        }
        paint.setTextSize(index==2||index==4?r*.60f:r*.67f);
        c.drawText(names[index],x,y-(paint.ascent()+paint.descent())/2,paint);
    }

    private void drawStick(Canvas c,float cx,float cy,float r,int alpha){
        paint.setShader(null);paint.setStyle(Paint.Style.FILL);
        if(visualStyle==0){
            paint.setColor(faded(accentColor,Math.max(18,alpha/3)));c.drawCircle(cx,cy,r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2f,r*.035f));paint.setColor(faded(MobileUi.TEXT,alpha/2));c.drawCircle(cx,cy,r*.88f,paint);
        }else if(visualStyle==1){
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2f,r*.06f));paint.setColor(faded(accentColor,alpha));c.drawCircle(cx,cy,r*.94f,paint);
            paint.setStrokeWidth(Math.max(1.5f,r*.025f));paint.setColor(faded(MobileUi.TEXT,alpha/2));c.drawCircle(cx,cy,r*.73f,paint);
        }else if(visualStyle==2){
            paint.setShader(new RadialGradient(cx-r*.22f,cy-r*.30f,r*1.6f,new int[]{faded(0xffffffff,alpha),faded(accentColor,alpha),faded(0xff596778,alpha)},null,Shader.TileMode.CLAMP));
            c.drawCircle(cx,cy,r,paint);paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2f,r*.04f));paint.setColor(faded(MobileUi.TEXT,alpha/2));c.drawCircle(cx,cy,r*.90f,paint);
        }else if(visualStyle==3){
            paint.setColor(faded(0xff102338,Math.max(35,alpha*3/4)));c.drawCircle(cx,cy,r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2f,r*.045f));paint.setColor(faded(0xffffffff,alpha/2));c.drawCircle(cx,cy,r*.96f,paint);
            paint.setStrokeWidth(Math.max(2f,r*.025f));paint.setColor(faded(accentColor,alpha));c.drawCircle(cx,cy,r*.78f,paint);
        }else{
            paint.setColor(faded(0xff07101d,Math.max(55,alpha*4/5)));c.drawCircle(cx,cy,r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(3f,r*.075f));paint.setColor(faded(accentColor,alpha/2));c.drawCircle(cx,cy,r*.97f,paint);
            paint.setStrokeWidth(Math.max(1.5f,r*.028f));paint.setColor(faded(0xffffffff,alpha));c.drawCircle(cx,cy,r*.79f,paint);
        }
        /* Four soft chevrons communicate direction without the clock-face ticks. */
        paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeWidth(Math.max(1.8f,r*.034f));
        paint.setColor(faded(accentColor,Math.max(18,alpha/3)));
        for(int a=0;a<4;a++){
            c.save();c.rotate(a*90.0f,cx,cy);
            c.drawLine(cx-r*.075f,cy-r*.48f,cx,cy-r*.59f,paint);
            c.drawLine(cx+r*.075f,cy-r*.48f,cx,cy-r*.59f,paint);
            c.restore();
        }
        paint.setStyle(Paint.Style.FILL);
        float kx=cx+sx*r*.62f,ky=cy-sy*r*.62f,kr=r*.33f;
        if(visualStyle==3||visualStyle==4){
            paint.setColor(faded(accentColor,alpha/4));c.drawCircle(kx,ky,kr*1.18f,paint);
            paint.setShader(new RadialGradient(kx-kr*.30f,ky-kr*.38f,kr*1.6f,new int[]{faded(0xffffffff,alpha),faded(accentColor,alpha),faded(0xff173148,alpha)},null,Shader.TileMode.CLAMP));
        }else{
            paint.setShader(new RadialGradient(kx-kr*.30f,ky-kr*.38f,kr*1.6f,new int[]{faded(0xffffffff,alpha),faded(MobileUi.TEXT,alpha),faded(accentColor,alpha)},null,Shader.TileMode.CLAMP));
        }
        c.drawCircle(kx,ky,kr,paint);paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2f,kr*.07f));paint.setColor(faded(MobileUi.TEXT,alpha/2));c.drawCircle(kx,ky,kr*.95f,paint);paint.setStyle(Paint.Style.FILL);
        drawMonkeyEmblem(c,kx,ky,kr*.72f,alpha);
    }

    /* Original vector mascot mark: a friendly monkey face, designed for the
     * touch HUD. It is deliberately generic and keeps the action labels legible. */
    private void drawMonkeyEmblem(Canvas c,float x,float y,float r,int alpha){
        paint.setShader(null);paint.setStyle(Paint.Style.FILL);
        paint.setColor(faded(0xffd6b56d,alpha));
        c.drawCircle(x-r*.67f,y-r*.05f,r*.35f,paint);c.drawCircle(x+r*.67f,y-r*.05f,r*.35f,paint);
        paint.setColor(faded(0xff4a332a,alpha));c.drawOval(x-r*.66f,y-r*.74f,x+r*.66f,y+r*.70f,paint);
        paint.setColor(faded(0xffd9bd91,alpha));c.drawOval(x-r*.43f,y-r*.02f,x+r*.43f,y+r*.56f,paint);
        paint.setColor(faded(0xfff6e8c9,alpha));c.drawOval(x-r*.40f,y-r*.48f,x-r*.06f,y-r*.13f,paint);c.drawOval(x+r*.06f,y-r*.48f,x+r*.40f,y-r*.13f,paint);
        paint.setColor(faded(0xff1d1820,alpha));c.drawCircle(x-r*.22f,y-r*.31f,r*.075f,paint);c.drawCircle(x+r*.22f,y-r*.31f,r*.075f,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(Math.max(1.3f,r*.06f));paint.setColor(faded(0xff4a332a,alpha));
        c.drawArc(x-r*.19f,y+r*.13f,x+r*.19f,y+r*.44f,12,156,false,paint);paint.setStyle(Paint.Style.FILL);
    }

    private void drawButton(Canvas c,int index,float x,float y,float r,int alpha){
        int edge=faded(accentColor,alpha),white=faded(0xffffffff,alpha);
        paint.setShader(null);paint.setStyle(Paint.Style.FILL);
        if(visualStyle==0){
            paint.setColor(faded(accentColor,Math.max(22,alpha*3/5)));c.drawCircle(x,y,r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2f,r*.045f));paint.setColor(faded(MobileUi.TEXT,alpha/3));c.drawCircle(x,y,r*.93f,paint);
        }else if(visualStyle==1){
            paint.setColor(faded(accentColor,Math.max(12,alpha/9)));c.drawCircle(x,y,r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2f,r*.075f));paint.setColor(edge);c.drawCircle(x,y,r*.94f,paint);
        }else if(visualStyle==2){
            paint.setColor(faded(0xff000000,alpha/2));c.drawCircle(x+r*.10f,y+r*.16f,r,paint);
            paint.setShader(new RadialGradient(x-r*.30f,y-r*.38f,r*1.65f,new int[]{faded(0xffffffff,alpha),edge,faded(0xff596778,alpha)},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,r,paint);paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2f,r*.035f));paint.setColor(faded(MobileUi.TEXT,alpha/2));c.drawCircle(x,y,r*.93f,paint);
        }else if(visualStyle==3){
            paint.setColor(faded(0xff102338,Math.max(30,alpha*4/5)));c.drawCircle(x,y,r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(3f,r*.06f));paint.setColor(faded(accentColor,alpha));c.drawCircle(x,y,r*.96f,paint);
            paint.setStrokeWidth(Math.max(1.5f,r*.025f));paint.setColor(faded(0xffffffff,alpha/3));c.drawCircle(x,y,r*.79f,paint);
            paint.setStyle(Paint.Style.FILL);paint.setShader(new LinearGradient(x-r*.4f,y-r*.65f,x+r*.5f,y+r*.65f,faded(0xffffffff,alpha/4),faded(accentColor,alpha/15),Shader.TileMode.CLAMP));c.drawCircle(x,y,r*.83f,paint);paint.setShader(null);
        }else{
            paint.setColor(faded(0xff06111f,Math.max(35,alpha*4/5)));c.drawCircle(x,y,r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(4f,r*.085f));paint.setColor(faded(accentColor,alpha/2));c.drawCircle(x,y,r*.98f,paint);
            paint.setStrokeWidth(Math.max(1.5f,r*.03f));paint.setColor(white);c.drawCircle(x,y,r*.79f,paint);
            paint.setStyle(Paint.Style.FILL);paint.setShader(new RadialGradient(x-r*.2f,y-r*.25f,r*1.3f,new int[]{faded(accentColor,alpha/3),faded(0xff07101d,alpha*4/5)},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,r*.76f,paint);paint.setShader(null);
        }
        paint.setShader(null);paint.setStyle(Paint.Style.FILL);drawControlGlyph(c,index,x,y,r,alpha);
        paint.setShader(null);paint.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float cx=getWidth()*stickX,cy=getHeight()*stickY,r=stickRadius();
        drawStick(c,cx,cy,r,Math.round(175*elementOpacity[STICK_INDEX]));
        long now = SystemClock.uptimeMillis();
        boolean animatePressed = !editing && buttons != 0;
        float pulse = animatePressed ? (float)(0.5 + 0.5 * Math.sin(now / 75.0)) : 0f;
        if (animatePressed || now < pressPulseUntilMs) postInvalidateOnAnimation();
        for(int i=0;i<keyCount;i++){
            float[] k=keys[i];float x=getWidth()*k[0],y=getHeight()*k[1],br=buttonRadius(i);
            boolean pressed = !editing && (buttons & (int)k[2]) != 0;
            int alpha=Math.max(24,Math.round((editing?218:(pressed?238:170))*elementOpacity[i]));
            if (pressed) {
                c.save();
                float scale = 1.0f + .035f * pulse;
                c.scale(scale, scale, x, y);
                drawButton(c,i,x,y,br,alpha);
                c.restore();
            } else drawButton(c,i,x,y,br,alpha);
        }
    }

}
