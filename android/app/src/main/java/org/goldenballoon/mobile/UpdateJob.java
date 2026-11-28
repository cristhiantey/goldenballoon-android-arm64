package org.goldenballoon.mobile;
import android.app.job.*;
public final class UpdateJob extends JobService {
 private Thread worker;
 @Override public boolean onStartJob(JobParameters p){worker=new Thread(()->{boolean retry=false;try{if(UpdateManager.prefs(this).getBoolean("auto",false))UpdateManager.check(this,true,(s,n)->{});}catch(Exception e){retry=true;}finally{jobFinished(p,retry);}},"GB-update-job");worker.start();return true;}
 @Override public boolean onStopJob(JobParameters p){if(worker!=null)worker.interrupt();return true;}
}
