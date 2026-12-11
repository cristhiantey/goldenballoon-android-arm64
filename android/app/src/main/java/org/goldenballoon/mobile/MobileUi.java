package org.goldenballoon.mobile;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.*;
final class MobileUi {
    static final int DEFAULT_BACK = 0xff111827;
    static final int DEFAULT_CARD = 0xff1f2937;
    static final int DEFAULT_TEXT = 0xfff9fafb;
    static final int DEFAULT_ACCENT = 0xff7c3aed;
    static final int DEFAULT_MUTED = 0xffcbd5e1;
    static final int DEFAULT_ICON = 0xffa78bfa;
    static int BACK = DEFAULT_BACK, CARD = DEFAULT_CARD, TEXT = DEFAULT_TEXT,
            ACCENT = DEFAULT_ACCENT, MUTED = DEFAULT_MUTED, ICON = DEFAULT_ICON;

    static void applyTheme(MobilePrefs prefs) {
        if (prefs == null) return;
        if(prefs.number("orangeUiVersion",0)<1) {
            String[] keys={"themeBackground","themeCard","themeText","themeAccent","themeMuted","themeIcon"};
            int[] colors={DEFAULT_BACK,DEFAULT_CARD,DEFAULT_TEXT,DEFAULT_ACCENT,DEFAULT_MUTED,DEFAULT_ICON};
            for(int i=0;i<keys.length;i++)prefs.put(keys[i],hex(colors[i]));
            prefs.put("orangeUiVersion",1);prefs.put("vibration",false);prefs.put("touchFeedback",false);
            try{prefs.save();}catch(java.io.IOException ignored){}
        }
        if(prefs.number("goldUiVersion",0)<1){
            // Upgrade the old default accent; keep explicit custom palettes.
            for(String key:new String[]{"themeAccent","themeIcon"})if(prefs.data.optString(key,"").equalsIgnoreCase("#ffffad66"))prefs.put(key,"#ffe5c46c");
            prefs.put("goldUiVersion",1);try{prefs.save();}catch(java.io.IOException ignored){}
        }
        // Upgrade only the exact built-in V4.3/V4.4 gold palette. Explicit user palettes are retained.
        if (prefs.number("premiumUiVersion", 0) < 1) {
            String[] keys={"themeBackground","themeCard","themeText","themeAccent","themeMuted","themeIcon"};
            String[] old={"#ff17191f","#ff22252d","#fff6f3ef","#ffe5c46c","#ffbbc0cc","#ffe5c46c"};
            boolean isLegacy=true;
            for(int i=0;i<keys.length;i++) if(!prefs.data.optString(keys[i],"").equalsIgnoreCase(old[i])) { isLegacy=false; break; }
            if(isLegacy && !prefs.data.optString("themePreset","").toLowerCase(java.util.Locale.ROOT).contains("turquesa") && !prefs.data.optString("themePreset","").toLowerCase(java.util.Locale.ROOT).contains("azul")) {
                int[] colors={DEFAULT_BACK,DEFAULT_CARD,DEFAULT_TEXT,DEFAULT_ACCENT,DEFAULT_MUTED,DEFAULT_ICON};
                for(int i=0;i<keys.length;i++) prefs.put(keys[i],hex(colors[i]));
                prefs.put("themePreset","Violeta premium");
            }
            prefs.put("premiumUiVersion",1);
            try{prefs.save();}catch(java.io.IOException ignored){}
        }
        BACK = color(prefs.data.optString("themeBackground", hex(DEFAULT_BACK)), DEFAULT_BACK);
        CARD = color(prefs.data.optString("themeCard", hex(DEFAULT_CARD)), DEFAULT_CARD);
        TEXT = color(prefs.data.optString("themeText", hex(DEFAULT_TEXT)), DEFAULT_TEXT);
        ACCENT = color(prefs.data.optString("themeAccent", hex(DEFAULT_ACCENT)), DEFAULT_ACCENT);
        MUTED = color(prefs.data.optString("themeMuted", hex(DEFAULT_MUTED)), DEFAULT_MUTED);
        ICON = color(prefs.data.optString("themeIcon", hex(DEFAULT_ICON)), DEFAULT_ICON);
    }

    static int color(String value, int fallback) {
        try { return Color.parseColor(value); } catch (Exception ex) { return fallback; }
    }

    static String hex(int value) { return String.format("#%08x", value); }
    static int alpha(int color, int value) { return (color & 0x00ffffff) | ((Math.max(0,Math.min(255,value))) << 24); }

    static int dp(Context c, int value) { return Math.round(value * c.getResources().getDisplayMetrics().density); }
    static GradientDrawable rounded(int color) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(24); return d;
    }
    static LinearLayout column(Context c) {
        LinearLayout box = new LinearLayout(c); box.setOrientation(1);
        box.setPadding(dp(c,20),dp(c,12),dp(c,20),dp(c,16)); return box;
    }
    static LinearLayout card(Context c) {
        LinearLayout box = column(c); box.setBackground(panel(c,CARD));
        box.setPadding(dp(c,16),dp(c,10),dp(c,16),dp(c,10)); return box;
    }
    static TextView text(LinearLayout box, String label, int size) {
        TextView t = new TextView(box.getContext()); t.setText(label); t.setTextSize(size); t.setTextColor(TEXT);
        t.setPadding(0,dp(box.getContext(),8),0,dp(box.getContext(),8)); box.addView(t); return t;
    }
    static Button button(LinearLayout box, String label, Runnable action) {
        Button b = new Button(box.getContext()); b.setText(label); b.setAllCaps(false); b.setTextColor(BACK);
        b.setTextSize(15); b.setMinHeight(dp(box.getContext(),48)); b.setStateListAnimator(null);
        b.setPadding(dp(box.getContext(),14),0,dp(box.getContext(),14),0);
        b.setBackground(rounded(ACCENT)); b.setOnClickListener(v -> action.run()); LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(box.getContext(),4);lp.bottomMargin=dp(box.getContext(),4);
        box.addView(b,lp);GoldUi.style(b,false);pressable(b);return b;
    }

    /**
     * Tactile press feedback for every tappable surface: the view dips while
     * the finger is down and springs back on release. The touch is never
     * consumed, so click handling and the ripple keep working as before.
     * Views that manage their own scale (the selected settings tab) opt out
     * by tagging themselves with {@link #NO_PRESS_SCALE}.
     */
    static final String NO_PRESS_SCALE = "gb-no-press-scale";
    static void pressable(final View v) {
        if (v == null) return;
        v.setOnTouchListener((view, event) -> {
            if (!view.isEnabled() || NO_PRESS_SCALE.equals(view.getTag())) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().cancel();
                    view.animate().scaleX(0.965f).scaleY(0.965f).setDuration(90)
                            .setInterpolator(new DecelerateInterpolator()).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f).setDuration(190)
                            .setInterpolator(new OvershootInterpolator(1.7f)).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /** Staggered card entrance: fade + gentle rise, capped so long lists stay snappy. */
    static void enter(View v, int index) {
        if (v == null) return;
        v.setAlpha(0f);
        v.setTranslationY(dp(v.getContext(), 14));
        v.animate().alpha(1f).translationY(0f)
                .setStartDelay(Math.min(index, 8) * 36L)
                .setDuration(240).setInterpolator(new DecelerateInterpolator()).start();
    }

    static GradientDrawable panel(Context c,int color) {
        GradientDrawable d=rounded(color);d.setCornerRadius(dp(c,12));d.setStroke(dp(c,1),alpha(MUTED,45));return d;
    }
    static void tintSwitch(Switch s) {
        int[][] states={{android.R.attr.state_checked},{}};
        s.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{ACCENT,MUTED}));
        s.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{alpha(ACCENT,110),alpha(MUTED,60)}));
    }
    static ArrayAdapter<String> choices(Context c,String[] labels) {return choices(c,java.util.Arrays.asList(labels));}
    static ArrayAdapter<String> choices(Context c,java.util.List<String> labels) {
        return new ArrayAdapter<String>(c,android.R.layout.simple_spinner_dropdown_item,labels) {
            private View style(View v,boolean popup) {TextView t=(TextView)v;t.setTextColor(TEXT);t.setTextSize(14);t.setMinHeight(dp(c,48));t.setPadding(dp(c,12),dp(c,8),dp(c,12),dp(c,8));t.setBackgroundColor(popup?CARD:BACK);return t;}
            @Override public View getView(int p,View v,ViewGroup parent){return style(super.getView(p,v,parent),false);}
            @Override public View getDropDownView(int p,View v,ViewGroup parent){return style(super.getDropDownView(p,v,parent),true);}
        };
    }
    static void enableTree(View v,boolean enabled) {
        v.setEnabled(enabled);if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)enableTree(g.getChildAt(i),enabled);}
    }
    static void recolor(View root) {
        if (root == null) return;
        if (root instanceof Button) {
            Button b = (Button)root; b.setTextColor(BACK); b.setBackground(rounded(ACCENT));
        } else if (root instanceof TextView) {
            ((TextView)root).setTextColor(TEXT);
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)root;
            for (int i=0;i<group.getChildCount();i++) recolor(group.getChildAt(i));
        }
    }
}
