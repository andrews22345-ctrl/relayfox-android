package ru.andre.tgproxy;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
/** Anonymous MTProto probe, never uses Telegram account credentials. */
final class RouteCheck {
 private static Cipher cipher(byte[] key,byte[] iv)throws Exception{Cipher c=Cipher.getInstance("AES/CTR/NoPadding");c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new IvParameterSpec(iv));return c;}
 static boolean works(String domain){
  try{String host="kws2."+domain;InetAddress ip=null;for(InetAddress a:InetAddress.getAllByName(host))if(a instanceof Inet4Address){ip=a;break;}if(ip==null)return false;
   try(Socket socket=new Socket()){
    socket.connect(new InetSocketAddress(ip,80),2500);socket.setSoTimeout(3500);
    ProxyCore.WebSocket ws=new ProxyCore.WebSocket(socket,host,"/apiws","Sec-WebSocket-Protocol: binary\r\n",true);
    SecureRandom random=new SecureRandom();byte[] init=new byte[64];do{random.nextBytes(init);}while(init[0]==(byte)0xef);
    Cipher up=cipher(Arrays.copyOfRange(init,8,40),Arrays.copyOfRange(init,40,56));byte[] reverse=new byte[48];for(int i=0;i<48;i++)reverse[i]=init[55-i];Cipher down=cipher(Arrays.copyOfRange(reverse,0,32),Arrays.copyOfRange(reverse,32,48));
    Arrays.fill(init,56,60,(byte)0xee);init[60]=2;init[61]=0;byte[] enc=up.update(init);System.arraycopy(enc,56,init,56,8);ws.send(2,init,64);
    byte[] nonce=new byte[16];random.nextBytes(nonce);ByteBuffer packet=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).putInt(40).putLong(0).putLong((System.currentTimeMillis()/1000L)<<32).putInt(20).putInt(0xbe7e8ef1).put(nonce);byte[] request=up.update(packet.array());ws.send(2,request,request.length);
    ByteArrayOutputStream response=new ByteArrayOutputStream();
    for(int count=0;count<10;count++){
     int op=ProxyCore.read(ws.in)&15,len=ProxyCore.read(ws.in);if((len&128)!=0)return false;len&=127;if(len==126)len=(ProxyCore.read(ws.in)<<8)|ProxyCore.read(ws.in);if(len==127||len>4096)return false;byte[] data=ProxyCore.bytes(ws.in,len);
     if(op==8)return false;if(op==9){ws.send(10,data,data.length);continue;}if(op!=0&&op!=2)continue;
     response.write(down.update(data));byte[] value=response.toByteArray();if(value.length>=44)return ByteBuffer.wrap(value,24,4).order(ByteOrder.LITTLE_ENDIAN).getInt()==0x05162463&&Arrays.equals(nonce,Arrays.copyOfRange(value,28,44));
    }
   }
  }catch(Exception ignored){}return false;
 }
}
