package org.goldenballoon.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.InputDevice;
import android.view.View;

/** Compact controller status badge with a drawn gamepad, independent of fonts/icons. */
final class ControllerStatusView extends View {
    static final class Info {
        final boolean connected;
        final String name;
        Info(boolean connected, String name) { this.connected = connected; this.name = name; }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private boolean connected;
    private String name = "Mando físico";

    ControllerStatusView(Context context) {
        super(context);
        setContentDescription("Estado del mando físico");
        setVisibility(GONE);
    }

    static Info scan(Context context) {
        String found = null;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (isPhysicalGamepad(device)) { found = device.getName(); break; }
        }
        return new Info(found != null, found == null ? "Mando físico" : found);
    }

    static boolean hasGamepad(Context context) { return scan(context).connected; }

    static String describe(Context context) {
        Info info = scan(context);
        return info.connected ? "Mando conectado · " + info.name : "Sin mando físico conectado";
    }

    private static boolean isPhysicalGamepad(InputDevice device) {
        if (device == null) return false;
        if (android.os.Build.VERSION.SDK_INT >= 29 && device.isVirtual()) return false;
        int sources = device.getSources();
        return (sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    private int mode;
    private final Runnable hide=() -> {if(mode==0)setVisibility(GONE);};
    void configure(int next) {
        if(mode!=next){mode=next;removeCallbacks(hide);if(connected && mode==0){setVisibility(VISIBLE);postDelayed(hide,3000);}}
        if(mode==2 || !connected)setVisibility(GONE);else if(mode==1)setVisibility(VISIBLE);
    }
    void setStatus(Info info) {
        boolean next=info!=null && info.connected;
        String nextName=info==null?"Mando físico":info.name;
        boolean changed=next!=connected || !name.equals(nextName);
        connected=next;name=nextName;
        setContentDescription(connected?"Mando conectado: "+name:"Sin mando físico");
        if(!connected || mode==2){removeCallbacks(hide);setVisibility(GONE);}
        else if(changed || mode==1){setVisibility(VISIBLE);removeCallbacks(hide);if(mode==0)postDelayed(hide,3000);}
        invalidate();
    }
    @Override protected void onDetachedFromWindow(){removeCallbacks(hide);super.onDetachedFromWindow();}
    @Override protected void onDraw(Canvas c) {
        if(!connected)return;
        float scale=Math.min(getWidth(),getHeight())/32f;
        c.save();c.scale(scale,scale);
        path.reset();path.moveTo(9,10);path.cubicTo(5,10,3,23,6,24);path.cubicTo(8,25,11,20,12,20);
        path.lineTo(20,20);path.cubicTo(21,20,24,25,26,24);path.cubicTo(29,23,27,10,23,10);path.close();
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0x99000000);paint.setStrokeWidth(3);c.drawPath(path,paint);
        paint.setColor(MobileUi.alpha(MobileUi.ICON,220));paint.setStrokeWidth(1.5f);c.drawPath(path,paint);
        c.drawLine(9,14,9,19,paint);c.drawLine(6.5f,16.5f,11.5f,16.5f,paint);
        paint.setStyle(Paint.Style.FILL);c.drawCircle(22,14,1.3f,paint);c.drawCircle(24,18,1.3f,paint);
        c.restore();
    }
}
