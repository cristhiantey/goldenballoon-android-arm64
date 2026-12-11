package org.goldenballoon.mobile;
/** Conservative ceilings, not claims about a phone model. Pure logic is host-testable. */
final class DevicePolicy {
 static int tier(long ram,long available,boolean lowRam,boolean is64,int cores,long cpuKhz,double gpuMs,String hardware,String gpu){
  if(available<192L*1048576)return 2;
  String name=(hardware+" "+gpu).toLowerCase(java.util.Locale.ROOT);
  if(lowRam||ram<3L*1073741824||!is64||cores<=4||gpuMs>4||name.contains("ums9230")||name.contains("t606")||name.contains("powervr"))return 1;
  return 0;
 }
 static int ceiling(int tier,long ram,long cpuKhz,double gpuMs){
  if(tier>0)return 30;
  return ram>=6L*1073741824&&cpuKhz>=2400000&&gpuMs>0&&gpuMs<1.5?144:60;
 }
 // Choose an integer divisor of the active display rate, with an engine minimum of 20.
 static int fps(float hz,int ceiling){
  if(!Float.isFinite(hz)||hz<20||hz>1000)hz=60;
  for(int divisor=1;divisor<=16;divisor++){int rate=Math.round(hz/divisor);if(rate<=ceiling&&rate>=20)return rate;}
  return 20;
 }
 static float scale(int tier,int width,int height){
  // Tier 3 = "Gráficos para gama baja": real low-end (32-bit, 2 GB RAM,
  // weak GPU). ~200k pixels of surface (about 480x360 or less) and a hard
  // 0.35 ceiling: visibly pixelated, minimum fill-rate and memory.
  double budget=tier>=3?200000:tier==2?450000:tier==1?900000:2100000;
  float maximum=tier>=3?.35f:tier==2?.5f:tier==1?.75f:1f;
  float minimum=tier>=3?.25f:.5f;
  if(width<=0||height<=0)return maximum;
  return Math.max(minimum,Math.min(maximum,(float)Math.sqrt(budget/((double)width*height))));
 }
 static long cpuKhz(){
  long max=0;
  try{java.io.File[] policies=new java.io.File("/sys/devices/system/cpu/cpufreq").listFiles();
   if(policies!=null)for(java.io.File policy:policies)try(java.io.BufferedReader r=new java.io.BufferedReader(new java.io.FileReader(new java.io.File(policy,"cpuinfo_max_freq")))){max=Math.max(max,Long.parseLong(r.readLine().trim()));}catch(Exception ignored){}
  }catch(SecurityException ignored){}
  return max; // Missing sysfs is unknown, never a reason to reject a device.
 }
}
