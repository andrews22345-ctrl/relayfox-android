package ru.andre.tgproxy;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
final class SecureDownload {
 static boolean allowed(URL url){String h=url.getHost();return "https".equals(url.getProtocol())&&url.getUserInfo()==null&&(url.getPort()==-1||url.getPort()==443)&&(h.equals("raw.githubusercontent.com")||h.equals("github.com")||h.equals("release-assets.githubusercontent.com")||h.equals("objects.githubusercontent.com")||h.equals("github-releases.githubusercontent.com"));}
 static byte[] read(String address,int limit)throws IOException{
  ByteArrayOutputStream out=new ByteArrayOutputStream();copy(address,out,limit);return out.toByteArray();
 }
 static void copy(String address,OutputStream output,int limit)throws IOException{
  URL url=new URL(address);
  for(int redirects=0;redirects<6;redirects++){
   if(!allowed(url))throw new IOException("Untrusted update host");
   HttpsURLConnection c=(HttpsURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(10000);c.setRequestProperty("User-Agent","AndreTelegramProxy");
   try{
    int status=c.getResponseCode();
    if(status==301||status==302||status==303||status==307||status==308){String next=c.getHeaderField("Location");if(next==null)throw new IOException("Missing redirect");url=new URL(url,next);continue;}
    if(status!=200)throw new IOException("Update HTTP "+status);
    if(c.getContentLengthLong()>limit)throw new IOException("Update too large");
    long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(90);int total=0;
    try(InputStream in=c.getInputStream()){byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1){total+=n;if(total>limit||System.nanoTime()>end)throw new IOException("Update limit exceeded");output.write(b,0,n);}}
    return;
   }finally{c.disconnect();}
  }
  throw new IOException("Too many redirects");
 }
}
