package org.goldenballoon.mobile;
import android.content.*;
import android.content.pm.PackageInstaller;
public final class UpdateReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){String action=i.getAction();
  if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)){UpdateManager.cleanup(c);UpdateManager.schedule(c);return;}
  if(Intent.ACTION_BOOT_COMPLETED.equals(action)){UpdateManager.reconcile(c);UpdateManager.schedule(c);return;}
  if(!"org.goldenballoon.mobile.UPDATE_RESULT".equals(action))return;
  int status=i.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
  if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){Intent ask=i.getParcelableExtra(Intent.EXTRA_INTENT);if(ask!=null){if(UpdateActivity.visible!=null){try{UpdateActivity.visible.startActivity(ask);return;}catch(RuntimeException ignored){}}UpdateManager.notifyReady(c,"Toca para confirmar la instalación.",ask);}}
  else if(status==PackageInstaller.STATUS_SUCCESS)UpdateManager.cleanup(c);
  else {String text="Instalación no completada: "+i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);UpdateManager.prefs(c).edit().putString("status",text).remove("session").apply();UpdateManager.notifyReady(c,text,null);}
 }
}
