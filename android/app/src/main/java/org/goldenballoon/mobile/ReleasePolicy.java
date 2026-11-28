package org.goldenballoon.mobile;
import java.net.URI;
import java.util.regex.*;
final class ReleasePolicy {
 static final String REPO="cristhiantey/goldenballoon-android-arm64";
 static final String CURRENT="0.4.0";
 /* Last public release that predates the V4 line. GitHub release IDs are
  * monotonic, so a newly published V4 release is detectable even when its tag
  * is still 0.4.0 or uses a suffix. */
 static final long RELEASE_FLOOR_ID=396919479L;
 static long[] version(String tag){
  Matcher m=Pattern.compile("^v?(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?(?:\\.(\\d+))?(?:[-+].*)?$").matcher(tag==null?"":tag.trim());
  if(!m.matches())return null;long[] out=new long[4];try{for(int i=0;i<4;i++){String g=m.group(i+1);out[i]=g==null?0:Long.parseLong(g);}return out;}catch(NumberFormatException e){return null;}
 }
 static int compare(String a,String b){long[] x=version(a),y=version(b);if(x==null||y==null)return Integer.MIN_VALUE;for(int i=0;i<4;i++){int c=Long.compare(x[i],y[i]);if(c!=0)return c;}return 0;}
 static boolean releaseCanBeNew(long id,String tag,long installedId){
  if(id<=Math.max(RELEASE_FLOOR_ID,installedId))return false;
  int cmp=compare(tag,CURRENT);return cmp==Integer.MIN_VALUE || cmp>=0;
 }
 static boolean assetUrl(String s){try{URI u=new URI(s);return "https".equals(u.getScheme())&&"github.com".equals(u.getHost())&&u.getRawUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&u.getPath().startsWith("/"+REPO+"/releases/download/");}catch(Exception e){return false;}}
 static boolean transportUrl(String s){try{URI u=new URI(s);String h=u.getHost();return "https".equals(u.getScheme())&&u.getRawUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&("api.github.com".equals(h)||"github.com".equals(h)||"release-assets.githubusercontent.com".equals(h)||"objects.githubusercontent.com".equals(h)||"github-releases.githubusercontent.com".equals(h));}catch(Exception e){return false;}}
}
