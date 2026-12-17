package io.github.krotname.splittimezone;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.util.Base64;
import java.io.*;
import java.security.*;
import java.util.*;
import org.json.*;

// Only the original Chrome socket on this phone. No network listener or TCP debugging.
final class Chrome implements Closeable {
    static int uid;
    static final SecureRandom random=new SecureRandom();
    interface Transport {
        Closeable open(Chrome target) throws Exception;
        java.util.concurrent.Future<?> deadline(Chrome target);
    }
    static final class ResponseError extends IOException {
        final String reason;
        ResponseError(String reason) { super(reason); this.reason=reason; }
    }
    private final Transport transport;
    private Closeable channel;
    private java.util.concurrent.Future<?> timeout;
    private void begin() { if(transport!=null) timeout=transport.deadline(this); }
    private void end() { if(timeout!=null) timeout.cancel(false); }
    InputStream in;
    OutputStream out;
    int seq;
    final int limit=4096*1024;
    Chrome(String id,Transport transport) throws Exception {
        this.transport=transport;
        try {
            if(transport==null){
                LocalSocket sock=new LocalSocket();
                channel=sock;
                sock.connect(new LocalSocketAddress("chrome_devtools_remote",LocalSocketAddress.Namespace.ABSTRACT));
                sock.setSoTimeout(2400);
                if(uid<10000||uid>=100000||sock.getPeerCredentials().getUid()!=uid)throw new IOException("owner");
                in=new BufferedInputStream(sock.getInputStream());out=sock.getOutputStream();
            } else {
                channel=transport.open(this);
                begin();
            }
            if(id==null)return;
            if(!id.matches("[0-9]{1,12}"))throw new IOException("tab");
            byte[] nonce=new byte[16];random.nextBytes(nonce);
            String key=Base64.encodeToString(nonce,Base64.NO_WRAP);
            String answer=Base64.encodeToString(MessageDigest.getInstance("SHA-1").digest(
                (key+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes("US-ASCII")),Base64.NO_WRAP);
            Map<String,String> h=headers("/devtools/page/"+id,"Upgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: "+key+"\r\nSec-WebSocket-Version: 13\r\n",101);
            if(!answer.equals(h.get("sec-websocket-accept")))throw new IOException("upgrade");
            end();
        }catch(Exception e){close();throw e;}
    }
    public void close(){end();try{if(channel!=null)channel.close();}catch(IOException ignore){}}
    int one() throws IOException {int v=in.read();if(v<0)throw new EOFException();return v;}
    String line() throws IOException {
        StringBuilder b=new StringBuilder();
        while(b.length()<8192){int v=one();if(v==10)return b.toString();if(v!=13)b.append((char)v);}
        throw new IOException("header");
    }
    Map<String,String> headers(String path,String extra,int expected) throws IOException {
        out.write(("GET "+path+" HTTP/1.1\r\nHost: localhost\r\n"+extra+"\r\n").getBytes("US-ASCII"));
        out.flush();
        String status=line();
        if(!status.startsWith("HTTP/1.1 "+expected+" ")){
            String code=status.length()>=12?status.substring(9,12):"";
            throw new ResponseError(code.matches("[1-5][0-9]{2}")?"http"+code:"http");
        }
        Map<String,String> h=new HashMap<>();
        for(int i=0;i<80;i++){String s=line();if(s.isEmpty())return h;
            int k=s.indexOf(':');if(k>0)h.put(s.substring(0,k).toLowerCase(Locale.ROOT),s.substring(k+1).trim());}
        throw new IOException("headers");
    }
    static JSONArray list(Transport transport) throws Exception {
        try(Chrome c=new Chrome(null,transport)){
            Map<String,String> h=c.headers("/json/list",transport==null?"Connection: close\r\n":"Connection: keep-alive\r\n",200);
            int n=Integer.parseInt(h.get("content-length"));
            if(n<=0||n>c.limit)throw new IOException("size");
            byte[] b=new byte[n];new DataInputStream(c.in).readFully(b);return new JSONArray(new String(b,"UTF-8"));
        }
    }
    void send(int op,byte[] bytes) throws IOException {
        int n=bytes.length;if(n>=65536)throw new IOException("oversize");
        byte[] mask=new byte[4];random.nextBytes(mask);
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        b.write(128|op);
        if(n<126)b.write(128|n);else {b.write(254);b.write(n>>8);b.write(n);}
        b.write(mask);
        for(int i=0;i<n;i++)b.write(bytes[i]^mask[i&3]);
        out.write(b.toByteArray());out.flush();
    }
    JSONObject receive() throws Exception {
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        for(int frames=0;frames<256;frames++){
            int a=one(),b=one(),op=a&15,n=b&127;
            if((b&128)!=0||(a&112)!=0||op==8)throw new IOException("frame");
            if(n==126)n=(one()<<8)|one();else if(n==127){n=0;for(int i=0;i<8;i++){if(n>limit)throw new IOException("size");n=(n<<8)|one();}}
            if(n<0||n>limit-body.size())throw new IOException("size");
            byte[] data=new byte[n];new DataInputStream(in).readFully(data);
            if(op==9){send(10,data);continue;}if(op==10)continue;
            if(op!=0&&op!=1)throw new IOException("opcode");
            body.write(data);
            if((a&128)!=0)return new JSONObject(body.toString("UTF-8"));
        }
        throw new IOException("frame count");
    }
    JSONObject call(String method,JSONObject params) throws Exception {
        begin();
        try { return exchange(method,params); }
        finally { end(); }
    }
    private JSONObject exchange(String method,JSONObject params) throws Exception {
        send(1,new JSONObject().put("id",++seq).put("method",method).put("params",params).toString().getBytes("UTF-8"));
        for(int i=0;i<128;i++){
            JSONObject r=receive();if(r.optInt("id",-1)!=seq)continue;
            if(r.has("error"))throw new ResponseError("cdp"+r.getJSONObject("error").optInt("code"));
            return r.getJSONObject("result");
        }
        throw new IOException("timeout");
    }
    void set(String zone) throws Exception {
        call("Emulation.setTimezoneOverride",new JSONObject().put("timezoneId",zone));
    }
}
