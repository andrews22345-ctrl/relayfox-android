package ru.andre.tgproxy;
import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
final class AppUpdates {
 static final ExecutorService JOBS=Executors.newSingleThreadExecutor();
 static volatile String status=UpdateConfig.FEED.isEmpty()?"Обновления APK: источник GitHub ещё не настроен":"Обновления APK: ожидается проверка";
 static volatile long lastCheck,lastAttempt;
 static volatile boolean busy;
 static volatile Candidate available;
 static final class Candidate{
  final int code;final String version,url,hash;
  Candidate(JSONObject j)throws Exception{
   code=j.getInt("versionCode");version=j.getString("versionName");url=j.getString("apkUrl");hash=j.getString("sha256").toLowerCase(Locale.ROOT);
   if(code<1||version.length()>40||url.length()>4096||!hash.matches("[a-f0-9]{64}")||!SecureDownload.allowed(new java.net.URL(url)))throw new IOException("Invalid update metadata");
  }
 }
 static long code(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
 static long installed(Context c)throws Exception{return code(c.getPackageManager().getPackageInfo(c.getPackageName(),0));}
 static synchronized void check(Context context,boolean force){
  if(UpdateConfig.FEED.isEmpty()||busy)return;
  Context c=context.getApplicationContext();long now=System.currentTimeMillis();
  if(!force&&((now>=lastCheck&&now-lastCheck<86400000L)||(now>=lastAttempt&&now-lastAttempt<3600000L)))return;
  lastAttempt=now;
  busy=true;status="Проверка обновлений приложения…";
  JOBS.execute(()->{
   try{
    Candidate candidate=new Candidate(new JSONObject(new String(SecureDownload.read(UpdateConfig.FEED,65536),StandardCharsets.UTF_8)));
    if(candidate.code>installed(c)){available=candidate;status="Доступна версия "+candidate.version;}
    else{available=null;status="Установлена последняя версия";}
    lastCheck=System.currentTimeMillis();
   }catch(Exception e){status="Не удалось проверить APK. Можно повторить позже.";}
   finally{busy=false;}
  });
 }
 static String hash(File file)throws Exception{
  MessageDigest digest=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1)digest.update(b,0,n);}StringBuilder out=new StringBuilder();for(byte b:digest.digest())out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
 }
 private static Set<String> signers(PackageInfo p)throws Exception{
  android.content.pm.Signature[] signatures=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;
  if(signatures==null||signatures.length==0)throw new IOException("Missing signing certificate");
  Set<String> result=new HashSet<>();for(android.content.pm.Signature s:signatures)result.add(Base64.getEncoder().encodeToString(s.toByteArray()));return result;
 }
 static void verify(Context c,File apk,Candidate wanted)throws Exception{
  if(!wanted.hash.equals(hash(apk)))throw new IOException("APK hash mismatch");
  int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
  PackageInfo archive=c.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(),flags);
  PackageInfo local=c.getPackageManager().getPackageInfo(c.getPackageName(),flags);
  if(archive==null)throw new IOException("Invalid APK");
  UpdatePolicy.verify(archive.packageName,c.getPackageName(),code(archive),code(local),wanted.code,signers(local),signers(archive));
 }
 static synchronized void download(Activity activity){
  if(busy||available==null)return;Candidate wanted=available;busy=true;status="Загрузка и проверка APK…";
  JOBS.execute(()->{
   File partial=new File(activity.getCacheDir(),"update.part"),apk=new File(activity.getCacheDir(),"verified-update.apk");
   try{
    try(FileOutputStream out=new FileOutputStream(partial)){SecureDownload.copy(wanted.url,out,32*1024*1024);out.getFD().sync();}
    verify(activity,partial,wanted);
    java.nio.file.Files.move(partial.toPath(),apk.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    status="APK проверен. Подтверди установку в Android.";
    activity.runOnUiThread(()->{if(!activity.isFinishing()&&!activity.isDestroyed())install(activity);});
   }catch(Exception e){status="Обновление не установлено: файл не получен или не прошёл проверку.";}
   finally{partial.delete();busy=false;}
  });
 }
 private static void install(Activity activity){
  try{
   if(!activity.getPackageManager().canRequestPackageInstalls()){
    status="Разреши обновления из этого приложения, затем нажми «Установить обновление» ещё раз.";
    activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));return;
   }
   Uri uri=Uri.parse("content://ru.andre.tgproxy.updates/update.apk");
   activity.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
  }catch(Exception e){status="Не удалось открыть установщик Android.";}
 }
}
