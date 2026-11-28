package org.goldenballoon.mobile;
public final class TestDevicePolicy {
 static void check(boolean condition){if(!condition)throw new AssertionError();}
 public static void main(String[] args){
  long gb=1073741824L;
  check(DevicePolicy.tier(4*gb,gb,false,true,8,1600000,.1,"ums9230","Mali G57")==1);
  check(DevicePolicy.tier(8*gb,gb,false,true,8,3000000,.1,"high-end","GPU")==0);
  check(DevicePolicy.tier(8*gb,128*1048576L,false,true,8,3000000,.1,"CPU","GPU")==2);
  check(DevicePolicy.ceiling(0,8*gb,3000000,.2)==144);
  check(DevicePolicy.ceiling(0,8*gb,0,.2)==60);
  check(DevicePolicy.ceiling(1,8*gb,3000000,.2)==30);
  check(DevicePolicy.fps(60,144)==60);check(DevicePolicy.fps(90,144)==90);check(DevicePolicy.fps(120,144)==120);check(DevicePolicy.fps(144,144)==144);
  check(DevicePolicy.fps(90,60)==45);check(DevicePolicy.fps(120,30)==30);check(DevicePolicy.fps(Float.NaN,60)==60);
  check(Math.abs(DevicePolicy.scale(0,1920,1080)-1)<.001);
  check(DevicePolicy.scale(1,1920,1080)<.75);check(DevicePolicy.scale(2,3840,2160)==.5);
  check(DevicePolicy.scale(0,2400,1080)==DevicePolicy.scale(0,1080,2400));
  System.out.println("PASS: CPU/RAM/GPU policy, unknown frequency, display divisors, thermal ceiling inputs and proportional pixel budgets");
 }
}
