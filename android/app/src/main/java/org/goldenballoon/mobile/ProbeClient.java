package org.goldenballoon.mobile;
import android.app.Activity;
import android.content.*;
import android.os.*;
final class ProbeClient implements ServiceConnection {
 interface Listener {void stage(int p,String text);void done(Bundle data);void failed(String message);}
 private final Activity activity;private final Listener listener;private final Bundle args;private boolean bound,finished;private String lastStage="Conectando diagnóstico";private final Handler main=new Handler(Looper.getMainLooper());
 private final Messenger replies;
 ProbeClient(Activity a,Bundle input,Listener l){activity=a;args=input;listener=l;replies=new Messenger(new Handler(Looper.getMainLooper(),m->{if(finished)return true;if(m.what==DeviceProbe.STAGE){lastStage=m.getData().getString("message");listener.stage(m.arg1,lastStage);}else if(m.what==DeviceProbe.DONE){close();listener.done(m.getData());}else if(m.what==DeviceProbe.ERROR){close();listener.failed(m.getData().getString("message"));}return true;}));}
 void start(){try{bound=activity.bindService(new Intent(activity,DeviceProbe.class),this,Context.BIND_AUTO_CREATE);if(!bound){fail("No se pudo abrir el diagnóstico.");return;}main.postDelayed(()->fail("El diagnóstico no respondió en 90 segundos. No se inició el juego. Puedes cerrar otras aplicaciones y reintentar."),90000);}catch(RuntimeException e){fail(e.toString());}}
 private void fail(String message){if(finished)return;close();listener.failed(message+"\nÚltima etapa: "+lastStage);}
 void close(){if(finished)return;finished=true;main.removeCallbacksAndMessages(null);if(bound){bound=false;try{activity.unbindService(this);}catch(IllegalArgumentException ignored){}}}
 @Override public void onServiceConnected(ComponentName c,IBinder b){if(finished)return;try{Message m=Message.obtain(null,DeviceProbe.RUN);m.setData(args);m.replyTo=replies;new Messenger(b).send(m);}catch(RemoteException e){fail("El proceso de diagnóstico terminó inesperadamente.");}}
 @Override public void onServiceDisconnected(ComponentName c){fail("El driver o una biblioteca cerró el proceso de diagnóstico. El launcher sigue disponible. Comparte los registros.");}
 @Override public void onBindingDied(ComponentName c){fail("Se interrumpió el proceso de diagnóstico.");}
 @Override public void onNullBinding(ComponentName c){fail("El diagnóstico no está disponible.");}
}
