package org.goldenballoon.mobile;
public class ReleasePolicyTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  check(ReleasePolicy.compare("v0.3.3-android-experimental","0.3.2")>0);
  check(ReleasePolicy.compare("v0.3.1-android-experimental","0.3.2")<0);
  check(ReleasePolicy.compare("v0.3.2","0.3.2")==0);
  check(ReleasePolicy.compare("v0.10.0","0.9.99")>0);
  check(ReleasePolicy.compare("junk","0.3.1")<0);
  check(ReleasePolicy.version("v999999999999999999999999.1.2")==null);
  check(ReleasePolicy.assetUrl("https://github.com/cristhiantey/goldenballoon-android-arm64/releases/download/v0.3.2/Game.apk"));
  check(!ReleasePolicy.assetUrl("https://github.com/other/repo/releases/download/v0.3.2/Game.apk"));
  check(!ReleasePolicy.assetUrl("http://github.com/cristhiantey/goldenballoon-android-arm64/releases/download/a/b.apk"));
  check(!ReleasePolicy.transportUrl("https://github.com.evil.example/a"));
  check(!ReleasePolicy.transportUrl("https://user@github.com/a"));
  check(!ReleasePolicy.transportUrl("https://github.com:8443/a"));
  check(ReleasePolicy.transportUrl("https://release-assets.githubusercontent.com/asset"));
  System.out.println("PASS: numeric release ordering, downgrade/equality rejection, malformed tags and trusted HTTPS origins.");
 }
}
