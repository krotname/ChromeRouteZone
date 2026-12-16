package io.github.krotname.splittimezone;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.InflaterInputStream;
import org.json.*;

final class Route {
    private final JSONObject rules;
    private final RoutePolicy localRules;
    private final List<Match> ips, foreign, blocked;
    private final Map<String,Long> cache = new java.util.concurrent.ConcurrentHashMap<>();
    private interface Match { boolean contains(String v); }
    private static int count(DataInputStream in) throws IOException {
        int v=0;
        for(int off=0;off<32;off+=7) {
            int b=in.readUnsignedByte();
            v|=(b&127)<<off;
            if(b<128 && v>=0 && v<64000000) return v;
        }
        throw new IOException("count");
    }
    private static byte[] read(DataInputStream in,int n) throws IOException {
        if(n<0||n>64000000) throw new IOException("length");
        byte[] b=new byte[n];in.readFully(b);return b;
    }
    private static byte[] field(DataInputStream in) throws IOException {
        return read(in,in.readInt());
    }
    private static boolean bit(byte[] a,int pos) {
        return (a[(pos>>>3)^7] & (1<<(pos&7)))!=0;
    }
    private static final class Trie implements Match {
        final byte[] ends,links,letters;
        final int[] samples;
        Trie(DataInputStream in) throws IOException {
            in.readByte();
            ends=read(in,count(in)*8);links=read(in,count(in)*8);letters=read(in,count(in));
            samples=new int[letters.length/64+2];
            int n=0;
            for(int i=0;i<links.length*8;i++)
                if(bit(links,i)&& (++n&63)==0)samples[n/64]=i+1;
            if(n!=letters.length+1)throw new IOException("trie");
        }
        public boolean contains(String name){
            int node=0;
            for(int j=name.length()-1;j>=-1;j--){
                if(j==-1&&bit(ends,node))return true;
                int want=j==-1?-1:name.charAt(j),next=0,p=samples[node/64];
                for(int skip=node%64;skip>0;p++) if(bit(links,p))skip--;
                for(;!bit(links,p);p++){
                    int i=p-node,label=letters[i]&255;
                    if(label==13 || (label==10 && (want==46||want==-1)&&bit(ends,i+1)))return true;
                    if(label==want){next=i+1;break;}
                }
                if(next==0)return false;
                node=next;
            }
            return false;
        }
    }
    static long number(String ip) {
        long n=0;
        String[] parts=ip.split("\\.",-1);
        if(parts.length!=4)return -1;
        for(String s:parts) {
            if(s.length()==0 || s.length()>3)return -1;
            int part=0;
            for(int j=0;j<s.length();j++){
                int x=s.charAt(j)-48;if(x<0||x>9)return -1;
                part=part*10+x;
            }
            if(part>255)return -1;
            n=n*256+part;
        }
        return n;
    }
    static final class Ranges implements Match {
        int[] pairs; int size;
        Ranges(DataInputStream in) throws IOException {
            if(in.readUnsignedByte()!=1)throw new IOException("ip");
            long n=in.readLong();if(n<0||n>2000000)throw new IOException("spans");
            pairs=new int[2*(int)n];
            for(int i=0;i<n;i++){
                int len=count(in);
                if(len==4){
                    int a=in.readInt();if(count(in)!=4)throw new IOException("addr");
                    pairs[size++]=a;pairs[size++]=in.readInt();
                } else { read(in,len);read(in,count(in)); }
            }
        }
        public boolean contains(String ip) {
            long v=number(ip);int l=0,h=size/2;
            while(l<h){int m=(l+h)>>>1;if((pairs[2*m+1]&0xffffffffL)<v)l=m+1;else h=m;}
            return 2*l<size&&(pairs[2*l]&0xffffffffL)<=v;
        }
    }
    private static List<Match> decode(byte[] b) throws IOException {
        if(b.length<5||b[0]!='S'||b[1]!='R'||b[2]!='S'||b[3]!=2)throw new IOException("format");
        List<Match> tests=new ArrayList<>();
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new InflaterInputStream(new ByteArrayInputStream(b,4,b.length-4)),65536))){
            for(int j=count(in);j>0;j--){
                if(in.readByte()!=0)throw new IOException("kind");
                int tag;
                while((tag=in.readUnsignedByte())!=255){
                    if(tag==2)tests.add(new Trie(in));
                    else if(tag==6)tests.add(new Ranges(in));
                    else if(tag==3||tag==4){
                        for(int i=count(in);i>0;i--){
                            String s=new String(read(in,count(in)),"UTF-8");
                            if(tag==3)tests.add(h->h.contains(s));
                            else {Pattern p=Pattern.compile(s,Pattern.CASE_INSENSITIVE);tests.add(h->p.matcher(h).find());}
                        }
                    } else throw new IOException("tag");
                }
                if(in.readByte()!=0)throw new IOException("inverted");
            }
            if(in.read()!=-1||tests.isEmpty())throw new IOException("size");
        }
        return tests;
    }
    Route(String directory) throws Exception {
        File file = new File(directory, "policy.bin");
        if (!file.exists()) {
            rules = new JSONObject();
            for (String key : Arrays.asList("strictExact","strict","exact","direct","dpi","forced","proxy"))
                rules.put(key, new JSONArray());
            localRules=RoutePolicy.singleExit(Domains.parse(new String(java.nio.file.Files.readAllBytes(
                    new File(directory, "domains").toPath()), "UTF-8")));
            ips = foreign = blocked = Collections.emptyList();
            return;
        }
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
            localRules=null;
            rules=new JSONObject(new String(field(in),"UTF-8"));
            ips=decode(field(in));foreign=decode(field(in));blocked=decode(field(in));
            if(in.read()!=-1)throw new IOException("policy");
        }
    }
    private boolean has(String k,String h,boolean suffix){
        JSONArray a=rules.optJSONArray(k);
        for(int i=0;i<a.length();i++){
            String v=a.optString(i);
            if(k.equals("direct")&&v.startsWith("."))continue;
            if(h.equals(v)||(suffix&&h.endsWith(v.startsWith(".")?v:"."+v)))return true;
        }
        return false;
    }
    private static boolean matches(List<Match> sets,String s){
        for(Match m:sets)if(m.contains(s))return true;return false;
    }
    private boolean exit(String ip){
        long n=number(ip);
        JSONArray a=rules.optJSONArray("forced");
        for(int i=0;i<a.length();i++){
            String[] pair=a.optString(i).split("/");
            long start=number(pair[0]);if(start<0)continue;
            int shift=32-(pair.length<2?32:Integer.parseInt(pair[1]));
            if((n>>>shift)==(start>>>shift))return true;
        }
        return matches(ips,ip);
    }
    static boolean local(String ip){
        return ip.matches("^(127\\.|10\\.|0\\.|192\\.168\\.|172\\.(1[6-9]|2\\d|3[01])\\.|169\\.254\\.|100\\.(6[4-9]|[7-9]\\d|1[01]\\d|12[0-7])\\.).*");
    }
    boolean proxy(String h){
        if(h.length()>253||!h.contains(".")||h.contains(":")||h.matches(".*\\.(local|lan|internal|localhost|home\\.arpa|invalid|test)"))return false;
        if(localRules!=null){
            try { return !localRules.match(h).isEmpty(); }
            catch (IllegalArgumentException ignored) { return false; }
        }
        if(number(h)>=0)return !local(h)&&exit(h);
        if(has("strictExact",h,false))return true;
        if(has("exact",h,false))return false;
        if(has("strict",h,true))return true;
        if(has("dpi",h,true)||has("direct",h,true))return false;
        if (ips.isEmpty()) return has("proxy",h,true);
        boolean ru=h.matches(".*\\.(ru|su|xn--p1ai)");
        if(matches(blocked,h)||has("proxy",h,true)||(!ru&&matches(foreign,h)))return true;
        long now=android.os.SystemClock.elapsedRealtime();
        Long c=cache.get(h);if(c!=null&&Math.abs(c)>now)return c>0;
        boolean yes=false;
        try{
            for(InetAddress addr:InetAddress.getAllByName(h))if(addr instanceof Inet4Address){
                String ip=addr.getHostAddress();
                yes=!local(ip)&&(ip.startsWith("198.18.")||ip.startsWith("198.19.")?!ru:exit(ip));
                if(!yes)break;
            }
        }catch(Exception ex){yes=false;}
        if(cache.size()>1024)cache.clear();cache.put(h,(now+120000)*(yes?1:-1));return yes;
    }
}
