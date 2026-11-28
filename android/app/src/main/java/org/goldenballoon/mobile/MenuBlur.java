package org.goldenballoon.mobile;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;
import java.util.function.Consumer;

/** One low-resolution GPU readback per menu open, never a per-frame blur pass. */
final class MenuBlur {
    static void capture(SurfaceView surface,Consumer<Bitmap> result) {
        if(surface==null || !surface.getHolder().getSurface().isValid()) return;
        int width=256,height=Math.max(1,Math.round(width*surface.getHeight()/(float)Math.max(1,surface.getWidth())));
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(surface,bitmap,status -> {
                if(status!=PixelCopy.SUCCESS) {bitmap.recycle();return;}
                new Thread(() -> {
                    int[] a=new int[width*height],b=new int[a.length];bitmap.getPixels(a,0,width,0,0,width,height);
                    for(int pass=0;pass<3;pass++) {
                        for(int y=0;y<height;y++) for(int x=0;x<width;x++) {
                            int r=0,g=0,bl=0;
                            for(int k=-3;k<=3;k++) {
                                int p=a[y*width+Math.max(0,Math.min(width-1,x+k))];
                                r+=(p>>16)&255;g+=(p>>8)&255;bl+=p&255;
                            }
                            b[y*width+x]=0xff000000|((r/7)<<16)|((g/7)<<8)|(bl/7);
                        }
                        for(int y=0;y<height;y++) for(int x=0;x<width;x++) {
                            int r=0,g=0,bl=0;
                            for(int k=-3;k<=3;k++) {
                                int p=b[Math.max(0,Math.min(height-1,y+k))*width+x];
                                r+=(p>>16)&255;g+=(p>>8)&255;bl+=p&255;
                            }
                            a[y*width+x]=0xff000000|((r/7)<<16)|((g/7)<<8)|(bl/7);
                        }
                    }
                    bitmap.setPixels(a,0,width,0,0,width,height);
                    new Handler(Looper.getMainLooper()).post(() -> result.accept(bitmap));
                },"GoldenBalloon-menu-blur").start();
            },new Handler(Looper.getMainLooper()));
        } catch(IllegalArgumentException ex) {bitmap.recycle();}
    }
}
