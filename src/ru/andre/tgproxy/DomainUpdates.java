package ru.andre.tgproxy;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
final class DomainUpdates {
 static final String SOURCE="https://raw.githubusercontent.com/Flowseal/tg-ws-proxy/main/.github/cfproxy-domains.txt";
 interface Check{boolean works(String domain);}
 static volatile String status="Адреса: встроенный список";
 static volatile long lastSuccess;
 static final java.util.concurrent.atomic.AtomicBoolean busy=new java.util.concurrent.atomic.AtomicBoolean();
 static final int LIMIT=65536;
 static String decode(String s){
  if(!s.endsWith(".com"))return s;
  String p=s.substring(0,s.length()-4);int count=0;for(char c:p.toCharArray())if(c>='a'&&c<='z'||c>='A'&&c<='Z')count++;
  StringBuilder out=new StringBuilder();for(char c:p.toCharArray()){if(c>='a'&&c<='z')c=(char)('a'+(c-'a'-count%26+26)%26);else if(c>='A'&&c<='Z')c=(char)('A'+(c-'A'-count%26+26)%26);out.append(c);}return out+".co.uk";
 }
 static List<String> parse(byte[] data,boolean encoded)throws IOException{
  if(data.length>LIMIT)throw new IOException("Oversize domain list");
  LinkedHashSet<String> unique=new LinkedHashSet<>();
  for(String raw:new String(data,StandardCharsets.UTF_8).split("\\r?\\n")){
   String s=raw.trim();if(s.isEmpty()||s.startsWith("#"))continue;
   if(encoded)s=decode(s);s=s.toLowerCase(Locale.ROOT);
   if(s.length()>240||!s.matches("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+")||!s.matches(".*\\.[a-z]{2,63}"))throw new IOException("Invalid domain list");
   for(String label:s.split("\\."))if(label.length()>63)throw new IOException("Invalid label");
   unique.add(s);if(unique.size()>256)throw new IOException("Too many domains");
  }
  if(unique.size()<3)throw new IOException("Incomplete domain list");return new ArrayList<>(unique);
 }
 static void load(File file){
  try{
   if(file.length()>LIMIT)throw new IOException();byte[] data=Files.readAllBytes(file.toPath());if(data.length>LIMIT)throw new IOException();
   String text=new String(data,StandardCharsets.UTF_8);int line=text.indexOf('\n');
   long timestamp=Long.parseLong(text.substring(0,line));List<String> domains=parse(text.substring(line+1).getBytes(StandardCharsets.UTF_8),false);
   if(timestamp<0||timestamp>System.currentTimeMillis()+300000)throw new IOException();
   PublicDomains.replace(domains.toArray(new String[0]));lastSuccess=timestamp;status="Адреса: сохранённый список ("+domains.size()+")";
  }catch(Exception ignored){}
 }
 static synchronized boolean apply(File cache,byte[] content,Check check)throws IOException{
  List<String> domains=parse(content,true);String working=null;
  for(int i=0;i<Math.min(4,domains.size());i++)if(check.works(domains.get(i))){working=domains.remove(i);break;}
  if(working==null)throw new IOException("No reachable candidate");domains.add(0,working);
  long now=System.currentTimeMillis();StringBuilder text=new StringBuilder().append(now).append('\n');for(String d:domains)text.append(d).append('\n');
  File temp=new File(cache.getParentFile(),cache.getName()+".tmp");
  try{
   try(FileOutputStream out=new FileOutputStream(temp)){out.write(text.toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();}
   try{Files.move(temp.toPath(),cache.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp.toPath(),cache.toPath(),StandardCopyOption.REPLACE_EXISTING);}
  }finally{temp.delete();}
  PublicDomains.replace(domains.toArray(new String[0]));lastSuccess=now;status="Адреса обновлены: "+domains.size();return true;
 }
 static void refresh(File cache){
  if(!busy.compareAndSet(false,true))return;
  status="Проверка новых адресов…";
  try{apply(cache,SecureDownload.read(SOURCE,LIMIT),RouteCheck::works);}
  catch(Exception e){status="Адреса: сохранён прежний список. Повторим через час.";}
  finally{busy.set(false);}
 }
}
