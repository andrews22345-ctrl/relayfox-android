package ru.andre.tgproxy;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.*;

/** Local SOCKS5 CONNECT -> authenticated WSS -> Telegram TCP, port 443 only. */
public final class ProxyCore implements AutoCloseable {
    public interface Reporter { void report(String text); }
    public interface Dialer { Socket open(String host) throws IOException; }
    private final String host, token;
    private final boolean autoMode;
    private final Reporter reporter;
    private final Dialer dialer;
    private final ServerSocket listener;
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private final ExecutorService threads = Executors.newCachedThreadPool();
    private final Semaphore slots = new Semaphore(48);
    private final AtomicInteger active = new AtomicInteger();
    private volatile boolean closed;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicInteger DOMAIN_INDEX = new AtomicInteger();
    private static final String[] NETWORKS = {"91.108.56.0/22", "91.108.4.0/22", "91.108.8.0/22", "91.108.16.0/22", "91.108.12.0/22", "149.154.160.0/20", "91.105.192.0/23", "91.108.20.0/22", "185.76.151.0/24"};

    public ProxyCore(String host, String token, int port, Reporter reporter) throws IOException {
        this(host, token, port, reporter, ProxyCore::tls);
    }
    public ProxyCore(String host, String token, int port, Reporter reporter, Dialer dialer) throws IOException {
        autoMode=host==null;
        if (!autoMode && !host.matches("[a-z0-9][a-z0-9.-]{0,250}\\.workers\\.dev")) throw new IOException("Некорректный адрес Worker");
        if (!autoMode && (token.length() < 32 || !token.matches("[\\x21-\\x7e]+"))) throw new IOException("Ключ: от 32 латинских символов и цифр, без пробелов");
        this.host = host; this.token = token; this.reporter = reporter; this.dialer = dialer;
        listener = new ServerSocket();
        listener.setReuseAddress(true);
        listener.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 32);
    }
    public int port() { return listener.getLocalPort(); }
    public void start() {
        reporter.report("Прокси включён. Подключи его в Telegram.");
        threads.execute(() -> {
            while (!closed) {
                try {
                    Socket client = listener.accept();
                    if (!slots.tryAcquire()) { client.close(); continue; }
                    sockets.add(client);
                    threads.execute(() -> serve(client));
                } catch (IOException e) { if (!closed) reporter.report("Ошибка локального подключения"); }
            }
        });
    }
    static Socket tls(String host) throws IOException {
        InetAddress[] resolved = InetAddress.getAllByName(host);
        List<InetAddress> addresses = new ArrayList<>();
        for (InetAddress address : resolved) if (address instanceof Inet4Address) addresses.add(address);
        for (InetAddress address : resolved) if (!(address instanceof Inet4Address)) addresses.add(address);
        IOException last = new IOException("Worker address unavailable");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(18);
        for (InetAddress address : addresses) {
          Socket raw = new Socket();
          try {
            int remaining = (int)TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());
            if (remaining <= 0) break;
            raw.connect(new InetSocketAddress(address, 443), Math.min(5000, remaining));
            SSLSocket socket = (SSLSocket)((SSLSocketFactory)SSLSocketFactory.getDefault()).createSocket(raw, host, 443, true);
            SSLParameters params = socket.getSSLParameters();
            params.setEndpointIdentificationAlgorithm("HTTPS");
            socket.setSSLParameters(params);
            remaining = (int)TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());
            if (remaining <= 0) throw new SocketTimeoutException("TLS connect deadline");
            socket.setSoTimeout(Math.min(10000, remaining));
            socket.startHandshake();
            return socket;
          } catch (IOException e) { closeSocket(raw); last=e; }
        }
        throw last;
    }
    private void serve(Socket client) {
        Socket remote = null;
        boolean counted = false;
        try {
            client.setSoTimeout(15000); client.setTcpNoDelay(true);
            InputStream in = client.getInputStream(); OutputStream out = client.getOutputStream();
            if (read(in) != 5) throw new IOException("SOCKS version");
            int methods = read(in); boolean supported = false;
            for (int i = 0; i < methods; i++) if (read(in) == 0) supported = true;
            out.write(new byte[]{5, (byte)(supported ? 0 : 255)}); out.flush();
            if (!supported) return;
            if (read(in) != 5 || read(in) != 1 || read(in) != 0) { reply(out, 7); return; }
            int kind = read(in);
            String dst;
            if(kind==1)dst=InetAddress.getByAddress(bytes(in,4)).getHostAddress();
            else if(kind==3) {
                String name=new String(bytes(in,read(in)),StandardCharsets.US_ASCII);
                dst=null;
                for(InetAddress address:InetAddress.getAllByName(name)) {
                    String candidate=address instanceof Inet4Address?address.getHostAddress():ipv6Target(address.getAddress());
                    if(candidate!=null&&allowed(candidate)){dst=candidate;break;}
                }
                if(dst==null){reply(out,2);reporter.report("Адрес не относится к датацентрам Telegram");return;}
            } else if(kind==4) {
                dst=ipv6Target(bytes(in,16));
                if(dst==null){reply(out,8);reporter.report("Неизвестный IPv6-датацентр Telegram");return;}
            } else {reply(out,8);reporter.report("Неизвестный тип адреса SOCKS5: "+kind);return;}
            int port = (read(in)<<8)|read(in);
            if ((port != 443 && (!autoMode || port!=80)) || !allowed(dst)) { reply(out, 2); reporter.report("Разрешены только подключения Telegram"); return; }
            try {
                WebSocket ws;
                if(autoMode) {
                    AutoConnection connection=openAuto(dst);
                    remote=connection.socket; ws=connection.ws;
                } else {
                    remote = dialer.open(host);
                    remote.setSoTimeout(15000); remote.setTcpNoDelay(true);
                    ws = new WebSocket(remote, host, dst, token);
                }
                sockets.add(remote);
                if (closed) throw new IOException("closed");
                reply(out, 0); client.setSoTimeout(0); remote.setSoTimeout(0);
                final MtProtoTransport transport;
                if(autoMode) {
                    client.setSoTimeout(15000);
                    byte[] init=bytes(in,64);
                    transport=new MtProtoTransport(init);
                    ws.send(2,init,init.length);
                    client.setSoTimeout(0);
                } else transport=null;
                active.incrementAndGet(); counted = true;
                reporter.report("Соединений с Telegram: " + active.get());
                Socket remoteFinal = remote;
                threads.execute(() -> {
                    try {
                        if(transport!=null) transport.forward(in,ws);
                        else {
                            byte[] buffer = new byte[32768]; int n;
                            while ((n = in.read(buffer)) != -1) ws.send(2, buffer, n);
                        }
                    } catch (IOException ignored) {}
                    finally { closeSocket(client); closeSocket(remoteFinal); }
                });
                ws.receive(out);
            } catch (ProxyFailure e) {
                reporter.report(e.getMessage()); reply(out, 1);
            }
        } catch (IOException e) {
            if (!closed && !counted) {
                String message = e instanceof UnknownHostException ? "Не удалось найти адрес Worker (DNS)"
                    : e instanceof SSLException ? "Не удалось установить защищённое соединение с Worker (TLS)"
                    : e instanceof SocketTimeoutException ? "Worker не ответил вовремя"
                    : e instanceof ConnectException ? "Телефон не может подключиться к сети Worker"
                    : "Соединение с Worker прервано ("+e.getClass().getSimpleName()+")";
                reporter.report(message);
            }
        } finally {
            closeSocket(client); if (remote != null) closeSocket(remote);
            sockets.remove(client); if (remote != null) sockets.remove(remote);
            if (counted) active.decrementAndGet();
            slots.release();
        }
    }
    private static final class AutoConnection {
        final Socket socket; final WebSocket ws;
        AutoConnection(Socket s,WebSocket w){socket=s;ws=w;}
    }
    private static AutoConnection openAuto(String dst)throws IOException {
        int dc=dcFor(dst);
        if(dc==0)throw new ProxyFailure("Не удалось определить датацентр Telegram");
        String[] pool=PublicDomains.snapshot();
        int start=Math.floorMod(DOMAIN_INDEX.getAndIncrement(),pool.length);
        IOException last=new IOException("CF proxy unavailable");
        for(int i=0;i<Math.min(4,pool.length);i++) {
            String domain="kws"+dc+"."+pool[(start+i)%pool.length];
            Socket socket=new Socket();
            try {
                InetAddress ip=null;
                for(InetAddress address:InetAddress.getAllByName(domain))if(address instanceof Inet4Address){ip=address;break;}
                if(ip==null)throw new UnknownHostException(domain);
                socket.connect(new InetSocketAddress(ip,80),2500);
                socket.setSoTimeout(3500);socket.setTcpNoDelay(true);
                WebSocket ws=new WebSocket(socket,domain,"/apiws","Sec-WebSocket-Protocol: binary\r\n",true);
                return new AutoConnection(socket,ws);
            }catch(IOException e){closeSocket(socket);last=e;}
        }
        throw last;
    }
    static int dcFor(String ip) {
        if(ip.startsWith("91.105.192.")||ip.startsWith("91.105.193."))return 203;
        if(ip.equals("149.154.175.100")||ip.equals("149.154.175.117"))return 3;
        if(ip.equals("149.154.167.91")||ip.equals("149.154.167.92"))return 4;
        if(ip.startsWith("149.154.175."))return 1;
        if(ip.startsWith("149.154.167."))return 2;
        if(ip.startsWith("149.154.171."))return 5;
        if(ip.startsWith("91.108.")) {
            int part=Integer.parseInt(ip.split("\\.")[2]);
            if(part>=4&&part<8)return 1;if(part>=8&&part<12)return 2;
            if(part>=12&&part<16)return 3;if(part>=16&&part<20)return 4;
            if(part>=56&&part<60)return 5;
        }
        return 0;
    }
    static String ipv6Target(byte[] address) {
        if(address.length!=16)return null;
        boolean telegram=address[0]==0x20&&address[1]==1&&
            ((address[2]==0x0b&&address[3]==0x28&&address[4]==(byte)0xf2&&(address[5]==0x3c||address[5]==0x3d||address[5]==0x3f))||
             (address[2]==0x06&&address[3]==0x7c&&address[4]==0x04&&address[5]==(byte)0xe8));
        if(!telegram||address[6]!=(byte)0xf0)return null;
        switch(address[7]&255){case 1:return "149.154.175.50";case 2:return "149.154.167.51";case 3:return "149.154.175.100";case 4:return "149.154.167.91";case 5:return "149.154.171.5";default:return null;}
    }
    static boolean allowed(String ip) {
        long value = ipNumber(ip);
        if (value < 0) return false;
        for (String cidr : NETWORKS) {
            String[] parts = cidr.split("/");
            long mask = (0xffffffffL << (32-Integer.parseInt(parts[1]))) & 0xffffffffL;
            if ((value & mask) == (ipNumber(parts[0]) & mask)) return true;
        }
        return false;
    }
    private static long ipNumber(String ip) {
        String[] parts = ip.split("\\.", -1); if (parts.length != 4) return -1;
        long value = 0;
        try { for (String p : parts) { if (!p.matches("0|[1-9][0-9]{0,2}")) return -1; int n = Integer.parseInt(p); if (n>255) return -1; value=(value<<8)|n; } }
        catch (NumberFormatException e) { return -1; }
        return value;
    }
    private static void reply(OutputStream out, int code) throws IOException { out.write(new byte[]{5,(byte)code,0,1,127,0,0,1,0,0}); out.flush(); }
    static int read(InputStream in) throws IOException { int n=in.read(); if(n<0) throw new EOFException(); return n; }
    static byte[] bytes(InputStream in, int n) throws IOException { byte[] b=new byte[n]; int p=0; while(p<n) { int r=in.read(b,p,n-p); if(r<0) throw new EOFException(); p+=r; } return b; }
    static void closeSocket(Socket s) { try { s.close(); } catch(IOException ignored) {} }
    @Override public void close() {
        closed=true; try { listener.close(); } catch(IOException ignored) {}
        for(Socket s:sockets) closeSocket(s);
        threads.shutdownNow(); reporter.report("Прокси выключен");
    }
    static final class ProxyFailure extends IOException { ProxyFailure(String text) { super(text); } }
    static final class WebSocket {
        final InputStream in; final OutputStream out;
        WebSocket(Socket socket, String host, String dst, String token) throws IOException {
            this(socket,host,"/apiws?dst="+dst,"Authorization: Bearer "+token+"\r\n",true);
        }
        WebSocket(Socket socket, String host, String path, String extraHeaders, boolean explicitPath) throws IOException {
            in=socket.getInputStream(); out=socket.getOutputStream();
            byte[] nonce=new byte[16]; RANDOM.nextBytes(nonce);
            String key=Base64.getEncoder().encodeToString(nonce);
            String request="GET "+path+" HTTP/1.1\r\nHost: "+host+"\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: "+key+"\r\n"+extraHeaders+"\r\n";
            out.write(request.getBytes(StandardCharsets.US_ASCII)); out.flush();
            ByteArrayOutputStream header=new ByteArrayOutputStream(); int end=0;
            while(end!=0x0d0a0d0a) { int b=read(in); header.write(b); end=(end<<8)|b; if(header.size()>16384) throw new IOException("HTTP header too large"); }
            String[] lines=header.toString("US-ASCII").split("\r\n");
            if(!lines[0].matches("HTTP/1\\.[01] 101(?: .*)?")) {
                String[] status=lines[0].split(" ");
                String code=status.length>1 ? status[1] : "?";
                throw new ProxyFailure(code.equals("401") ? "Ключ доступа не принят (401)" : code.equals("503") ? "В Worker не настроен ACCESS_TOKEN (503)" : code.equals("502") ? "Worker не подключился к Telegram (502)" : "Worker вернул HTTP "+code);
            }
            Map<String,String> headers=new HashMap<>();
            for(int i=1;i<lines.length;i++) { int p=lines[i].indexOf(':'); if(p>0) headers.put(lines[i].substring(0,p).toLowerCase(Locale.ROOT),lines[i].substring(p+1).trim()); }
            try {
                String expected=Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
                if(!expected.equals(headers.get("sec-websocket-accept")) || !"websocket".equalsIgnoreCase(headers.get("upgrade")) || !Arrays.asList(headers.getOrDefault("connection", "").toLowerCase(Locale.ROOT).split("\\s*,\\s*")).contains("upgrade")) throw new IOException("Invalid WS handshake");
            } catch(NoSuchAlgorithmException e) { throw new IOException(e); }
        }
        synchronized void send(int opcode, byte[] data, int length) throws IOException {
            byte[] mask=new byte[4]; RANDOM.nextBytes(mask);
            out.write(0x80|opcode);
            if(length<126) out.write(0x80|length);
            else if(length<=65535) { out.write(0xfe); out.write(length>>>8); out.write(length); }
            else { out.write(0xff); for(int i=7;i>=0;i--) out.write((int)(((long)length) >>> (i*8))); }
            out.write(mask);
            byte[] payload=new byte[length]; for(int i=0;i<length;i++) payload[i]=(byte)(data[i]^mask[i%4]);
            out.write(payload); out.flush();
        }
        void receive(OutputStream target) throws IOException {
            boolean fragmented=false;
            while(true) {
                int first=read(in), second=read(in), opcode=first&15; boolean fin=(first&128)!=0;
                if((first&112)!=0 || (second&128)!=0) throw new IOException("Invalid WS frame");
                long length=second&127;
                if(length==126) length=(read(in)<<8)|read(in);
                else if(length==127) { length=0; for(int i=0;i<8;i++) { int b=read(in); if(i==0 && b!=0) throw new IOException("WS frame too large"); length=(length<<8)|b; } }
                if(length<0 || length>1024*1024 || (opcode>=8 && (!fin || length>125))) throw new IOException("Invalid WS length");
                byte[] payload=bytes(in,(int)length);
                if(opcode==8) return;
                if(opcode==9) { send(10,payload,payload.length); continue; }
                if(opcode==10) continue;
                if((opcode==2 && fragmented) || (opcode==0 && !fragmented) || (opcode!=0 && opcode!=2)) throw new IOException("Invalid WS opcode");
                fragmented=!fin; target.write(payload); target.flush();
            }
        }
    }
}
