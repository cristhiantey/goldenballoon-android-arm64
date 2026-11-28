package org.goldenballoon.mobile;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;
final class UpdateManager {
 static final int JOB=3101,NOTICE=3102;static final String CHANNEL="updates";
 static final AtomicBoolean working=new AtomicBoolean();
 interface Progress{void update(String text,int percent);}
 static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("updates-v31",Context.MODE_PRIVATE);}
 static File apk(Context c){return new File(c.getFilesDir(),"updates/update.apk");}
 static void schedule(Context c){JobScheduler scheduler=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);if(!prefs(c).getBoolean("auto",false)){scheduler.cancel(JOB);return;}scheduler.schedule(new JobInfo.Builder(JOB,new ComponentName(c,UpdateJob.class)).setRequiredNetworkType(prefs(c).getBoolean("wifi",true)?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(24L*60*60*1000).build());}
 static void cleanup(Context c){File dir=apk(c).getParentFile();File[] files=dir.listFiles();if(files!=null)for(File f:files)if(f.isFile())f.delete();long rid=prefs(c).getLong("pendingReleaseId",0L);android.content.SharedPreferences.Editor e=prefs(c).edit().remove("pendingVersion").remove("pendingReleaseId").remove("session").putString("status","Actualización instalada. Descarga temporal eliminada.");if(rid>0)e.putLong("installedReleaseId",rid);e.apply();((NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(NOTICE);}
 static long code(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
 static void reconcile(Context c){try{long pending=prefs(c).getLong("pendingVersion",0);if(pending>0&&code(c.getPackageManager().getPackageInfo(c.getPackageName(),0))>=pending)cleanup(c);}catch(Exception ignored){}File part=new File(apk(c).getParentFile(),"update.part");if(!working.get()&&part.exists()&&System.currentTimeMillis()-part.lastModified()>86400000L)part.delete();}
 static HttpURLConnection connect(String url)throws IOException{
  for(int i=0;i<6;i++){
   if(!ReleasePolicy.transportUrl(url))throw new IOException("La descarga redirige fuera de GitHub.");
   HttpURLConnection h=(HttpURLConnection)new URL(url).openConnection();h.setInstanceFollowRedirects(false);h.setConnectTimeout(15000);h.setReadTimeout(20000);h.setRequestProperty("User-Agent","GoldenBalloon-Android/4.0");h.setRequestProperty("Accept",url.contains("api.github.com")?"application/vnd.github+json":"application/octet-stream");
   int status=h.getResponseCode();if(status>=300&&status<400){String next=h.getHeaderField("Location");h.disconnect();if(next==null)throw new IOException("Redirección sin destino");url=new URL(new URL(url),next).toString();continue;}
   if(status!=200){h.disconnect();throw new IOException(status==403||status==429?"Límite temporal de GitHub. Inténtalo más tarde.":"GitHub respondió HTTP "+status);}return h;
  }throw new IOException("Demasiadas redirecciones");
 }
 static byte[] readBounded(InputStream in,int max)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1){if(out.size()>max-n)throw new IOException("Respuesta demasiado grande");out.write(b,0,n);}return out.toByteArray();}
 static void check(Context c,boolean download,Progress ui)throws Exception{
  if(!working.compareAndSet(false,true))throw new IOException("Ya hay una comprobación en curso.");
  try{
   reconcile(c);ui.update("Buscando nuevas releases…",-1);boolean pre=prefs(c).getBoolean("prereleases",true);JSONArray list;
   HttpURLConnection h=connect("https://api.github.com/repos/"+ReleasePolicy.REPO+"/releases?per_page=100");try(InputStream in=h.getInputStream()){list=new JSONArray(new String(readBounded(in,4*1024*1024),java.nio.charset.StandardCharsets.UTF_8));}finally{h.disconnect();}
   JSONObject best=null;long installedRelease=prefs(c).getLong("installedReleaseId",ReleasePolicy.RELEASE_FLOOR_ID);
   for(int i=0;i<list.length();i++){JSONObject r=list.getJSONObject(i);if(r.optBoolean("draft")||(!pre&&r.optBoolean("prerelease")))continue;long rid=r.optLong("id",0L);String tag=r.optString("tag_name");if(!ReleasePolicy.releaseCanBeNew(rid,tag,installedRelease))continue;if(best==null||rid>best.optLong("id",0L))best=r;}
   prefs(c).edit().putLong("lastCheck",System.currentTimeMillis()).apply();
   if(best==null){String text="No hay una release nueva para esta instalación.";prefs(c).edit().putString("status",text).apply();ui.update(text,100);return;}
   JSONArray assets=best.optJSONArray("assets");JSONObject selected=null;int bestScore=-1;
   boolean arm64=Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a");
   if(assets!=null)for(int i=0;i<assets.length();i++){JSONObject a=assets.getJSONObject(i);String name=a.optString("name").toLowerCase(Locale.ROOT);if(!name.endsWith(".apk")||!ReleasePolicy.assetUrl(a.optString("browser_download_url")))continue;
    boolean a64=name.contains("arm64")||name.contains("aarch64"),a32=name.contains("armv7")||name.contains("armeabi");boolean universal=name.contains("universal")||name.contains("multiabi")||(!a64&&!a32);
    if(!arm64&&a64&&!universal)continue;int score=universal?3:((arm64&&a64)||(!arm64&&a32))?2:1;if(score>bestScore){bestScore=score;selected=a;}}
   if(selected==null)throw new IOException("La nueva release no publica un APK compatible identificable.");
   String tag=best.optString("tag_name");long releaseId=best.optLong("id",0L);prefs(c).edit().putLong("latestReleaseId",releaseId).apply();ui.update("Nueva release: "+tag,0);if(!download)return;
   long expected=selected.optLong("size",0),limit=192L*1024*1024;if(expected<=0||expected>limit)throw new IOException("Tamaño de APK no válido (máximo 192 MiB).");
   File target=apk(c),dir=target.getParentFile();if(!dir.exists()&&!dir.mkdirs())throw new IOException("No se pudo crear el directorio de actualización.");if(dir.getUsableSpace()<expected*2+32L*1024*1024)throw new IOException("Espacio insuficiente para descargar y preparar el APK.");
   File part=new File(dir,"update.part");MessageDigest hash=MessageDigest.getInstance("SHA-256");long total=0;h=connect(selected.getString("browser_download_url"));
   try(InputStream in=h.getInputStream();FileOutputStream out=new FileOutputStream(part)){byte[] b=new byte[65536];int n,last=-1;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("Descarga cancelada");total+=n;if(total>expected||total>limit)throw new IOException("La descarga supera el tamaño publicado.");out.write(b,0,n);hash.update(b,0,n);int pct=(int)(total*100/expected);if(pct!=last){last=pct;ui.update("Descargando "+tag+" · "+pct+" %",pct);}}out.getFD().sync();}
   catch(Exception e){part.delete();throw e;}finally{h.disconnect();}
   try{
    if(total!=expected)throw new IOException("Descarga incompleta.");String digest=selected.optString("digest","");StringBuilder hex=new StringBuilder();for(byte b:hash.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));if(!digest.isEmpty()&&!digest.equalsIgnoreCase("sha256:"+hex))throw new IOException("SHA-256 no coincide con GitHub.");
    PackageInfo info=validate(c,part);java.nio.file.Files.move(part.toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    String ready=tag+" descargada y verificada. Pulsa Instalar; Android solicitará confirmación.";prefs(c).edit().putLong("pendingVersion",code(info)).putLong("pendingReleaseId",releaseId).putString("sha256",hex.toString()).putString("status",ready).apply();ui.update(ready,100);notifyReady(c,ready,null);
   }catch(Exception e){part.delete();throw e;}
  }catch(Exception e){prefs(c).edit().putString("status",e.getMessage()).apply();throw e;}finally{working.set(false);}
 }
 @SuppressWarnings("deprecation") static Signature[] signers(PackageInfo p){return Build.VERSION.SDK_INT>=28&&p.signingInfo!=null?p.signingInfo.getApkContentsSigners():p.signatures;}
 @SuppressWarnings("deprecation") static PackageInfo validate(Context c,File file)throws Exception{
  int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;PackageManager pm=c.getPackageManager();PackageInfo fresh=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags),current=pm.getPackageInfo(c.getPackageName(),flags);
  if(fresh==null||!c.getPackageName().equals(fresh.packageName))throw new IOException("El APK no pertenece a Golden Balloon.");
  if(code(fresh)<=code(current))throw new IOException("La release es nueva, pero su APK usa versionCode "+code(fresh)+" y el instalado usa "+code(current)+". Publica la release con un versionCode mayor para actualizar sin error de paquete.");
  if(fresh.applicationInfo==null||fresh.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)throw new IOException("El APK requiere una versión de Android más reciente.");
  Signature[] a=signers(fresh),b=signers(current);if(a==null||b==null||a.length!=b.length||!new HashSet<>(Arrays.asList(a)).equals(new HashSet<>(Arrays.asList(b))))throw new IOException("La firma no coincide con la instalada. La actualización debe publicarse con la misma clave.");
  boolean compatible=false;try(ZipFile z=new ZipFile(file)){for(String abi:Build.SUPPORTED_ABIS){ZipEntry main=z.getEntry("lib/"+abi+"/libmain.so");if(main==null)continue;byte[] elf=new byte[20];try(InputStream in=z.getInputStream(main)){int off=0,n;while(off<elf.length&&(n=in.read(elf,off,elf.length-off))>0)off+=n;if(off<20)continue;}int machine=(elf[18]&255)|((elf[19]&255)<<8);if(elf[0]==127&&elf[1]=='E'&&elf[2]=='L'&&elf[3]=='F'&&((abi.equals("arm64-v8a")&&elf[4]==2&&machine==183)||(abi.equals("armeabi-v7a")&&elf[4]==1&&machine==40)))compatible=true;}}
  if(!compatible)throw new IOException("El APK no incluye bibliotecas para la arquitectura de este Android.");return fresh;
 }
 static void install(Activity a)throws Exception{
  if(working.get())throw new IOException("Espera a que termine la descarga.");File file=apk(a);if(!file.isFile())throw new IOException("Primero busca y descarga una actualización.");validate(a,file);
  if(!a.getPackageManager().canRequestPackageInstalls()){a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));return;}
  PackageInstaller installer=a.getPackageManager().getPackageInstaller();PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);params.setAppPackageName(a.getPackageName());params.setSize(file.length());if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
  int id=installer.createSession(params);boolean committed=false;
  try(PackageInstaller.Session session=installer.openSession(id);InputStream in=new FileInputStream(file);OutputStream out=session.openWrite("base.apk",0,file.length())){
   byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);session.fsync(out);out.close();
   Intent response=new Intent(a,UpdateReceiver.class).setAction("org.goldenballoon.mobile.UPDATE_RESULT");int flags=PendingIntent.FLAG_UPDATE_CURRENT;if(Build.VERSION.SDK_INT>=31)flags|=PendingIntent.FLAG_MUTABLE;
   prefs(a).edit().putInt("session",id).apply();session.commit(PendingIntent.getBroadcast(a,id,response,flags).getIntentSender());committed=true;
  }finally{if(!committed)installer.abandonSession(id);}
 }
 static void notifyReady(Context c,String text,Intent confirmation){
  NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Actualizaciones",NotificationManager.IMPORTANCE_DEFAULT));
  Intent open=confirmation!=null?confirmation:new Intent(c,UpdateActivity.class);open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);PendingIntent pi=PendingIntent.getActivity(c,NOTICE,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  try{nm.notify(NOTICE,new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("Golden Balloon · Update").setContentText(text).setContentIntent(pi).setAutoCancel(true).build());}catch(SecurityException ignored){}
 }
}
