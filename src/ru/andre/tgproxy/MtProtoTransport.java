package ru.andre.tgproxy;
import java.io.*;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Frames the original obfuscated Telegram stream without changing its bytes. */
final class MtProtoTransport {
    private final Cipher inspect;
    private final int protocol;
    MtProtoTransport(byte[] init)throws IOException {
        try {
            inspect=Cipher.getInstance("AES/CTR/NoPadding");
            inspect.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(Arrays.copyOfRange(init,8,40),"AES"),new IvParameterSpec(Arrays.copyOfRange(init,40,56)));
            byte[] plain=inspect.update(init);
            protocol=little(plain,56);
            if(protocol!=0xefefefef&&protocol!=0xeeeeeeee&&protocol!=0xdddddddd)throw new IOException("Unsupported Telegram transport");
        }catch(IOException e){throw e;}catch(Exception e){throw new IOException("MTProto framing failed",e);}
    }
    static int little(byte[] b,int at){return (b[at]&255)|((b[at+1]&255)<<8)|((b[at+2]&255)<<16)|((b[at+3]&255)<<24);}
    void forward(InputStream source,ProxyCore.WebSocket ws)throws IOException {
        while(true) {
            int first=source.read();if(first<0)return;
            int headerSize=protocol==0xefefefef?1:4;
            byte[] header=new byte[headerSize];header[0]=(byte)first;
            if(headerSize>1)System.arraycopy(ProxyCore.bytes(source,3),0,header,1,3);
            byte[] plain=inspect.update(header);
            int length;
            if(protocol==0xefefefef) {
                int words=plain[0]&127;
                if(words==127) {
                    byte[] extra=ProxyCore.bytes(source,3),decoded=inspect.update(extra);
                    byte[] joined=new byte[4];joined[0]=header[0];System.arraycopy(extra,0,joined,1,3);header=joined;
                    words=(decoded[0]&255)|((decoded[1]&255)<<8)|((decoded[2]&255)<<16);
                }
                length=words*4;
            } else length=little(plain,0)&0x7fffffff;
            if(length<1||length>4*1024*1024)throw new IOException("Telegram packet size out of range");
            byte[] packet=new byte[header.length+length];System.arraycopy(header,0,packet,0,header.length);
            byte[] payload=ProxyCore.bytes(source,length);inspect.update(payload);System.arraycopy(payload,0,packet,header.length,length);
            ws.send(2,packet,packet.length);
        }
    }
}
