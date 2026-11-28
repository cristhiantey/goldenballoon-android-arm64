package org.goldenballoon.mobile;
import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
final class BootState {
 static void write(Context c,String phase,int progress,int pid,boolean ready) {
  AtomicFile f=new AtomicFile(new File(c.getFilesDir(),"boot-state.json")); FileOutputStream out=null;
  try { JSONObject j=new JSONObject();j.put("phase",phase);j.put("progress",progress);j.put("pid",pid);j.put("ready",ready);j.put("time",System.currentTimeMillis());
   out=f.startWrite();out.write(j.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(out);
  }catch(Exception e){if(out!=null)f.failWrite(out);android.util.Log.w("GoldenBalloon","Boot state",e);}
 }
 static JSONObject read(Context c) {
  try(FileInputStream in=new AtomicFile(new File(c.getFilesDir(),"boot-state.json")).openRead();ByteArrayOutputStream b=new ByteArrayOutputStream()) {
   byte[] v=new byte[1024];int n;while((n=in.read(v))!=-1&&b.size()<8192)b.write(v,0,n);return new JSONObject(b.toString("UTF-8"));
  }catch(Exception e){return new JSONObject();}
 }
 static boolean alive(Context c,int pid) {
  android.app.ActivityManager a=(android.app.ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
  java.util.List<android.app.ActivityManager.RunningAppProcessInfo> list=a.getRunningAppProcesses();
  if(list!=null)for(android.app.ActivityManager.RunningAppProcessInfo p:list)if(p.pid==pid&&p.processName.equals(c.getPackageName()+":game"))return true;
  return false;
 }
}
