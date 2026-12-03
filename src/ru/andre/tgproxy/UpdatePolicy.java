package ru.andre.tgproxy;
import java.io.IOException;
import java.util.Set;
final class UpdatePolicy {
 static void verify(String packageName,String expectedPackage,long archiveCode,long installedCode,long advertisedCode,Set<String> installedSigners,Set<String> archiveSigners)throws IOException{
  if(!expectedPackage.equals(packageName)||archiveCode!=advertisedCode||archiveCode<=installedCode||installedSigners==null||installedSigners.isEmpty()||!installedSigners.equals(archiveSigners))throw new IOException("APK identity or signature mismatch");
 }
}
