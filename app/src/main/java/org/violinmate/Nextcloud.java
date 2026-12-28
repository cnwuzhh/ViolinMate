package org.violinmate;

import java.io.*;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;
import javax.net.ssl.*;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.violinmate.Lang.tr;

/** Synchronous, for the caller's I/O worker. Never follows a redirect or a server-supplied href. */
final class Nextcloud {
    private static final Pattern NAME=Pattern.compile("vm-[0-9a-f]{32}-[0-9]{13}\\.zip");
    private static final int MAX_XML=8*1024*1024, MAX_ZIP=532*1024*1024;
    // Use platform trust anchors and OkHttp's standard hostname verification. No network on construction.
    private static final OkHttpClient CLIENT=new OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(15,TimeUnit.SECONDS).readTimeout(90,TimeUnit.SECONDS)
            .writeTimeout(90,TimeUnit.SECONDS).build();
    private static final byte[] PROPERTIES=("<?xml version=\"1.0\" encoding=\"utf-8\"?>"+
        "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:resourcetype/><d:getcontentlength/>"+
        "<d:getlastmodified/></d:prop></d:propfind>").getBytes(UTF_8);
    private final URI folder;
    private final CloudAccount account;
    private final Call.Factory calls;

    static final class Item {
        final String name;
        final long size,modified;
        Item(String name,long size,long modified){this.name=name;this.size=size;this.modified=modified;}
    }
    private static final class Reply {
        final int status;
        final byte[] body;
        Reply(int status,byte[] body){this.status=status;this.body=body;}
    }
    Nextcloud(CloudAccount account){this(account,CLIENT);}
    Nextcloud(CloudAccount account,Call.Factory calls){
        folder=URI.create(account.server+"/remote.php/dav/files/"+CloudAccount.segment(account.user)+"/ViolinMate/");
        this.account=account;this.calls=calls;
    }
    private URI backup(String name)throws IOException{
        if(name==null||!NAME.matcher(name).matches())throw new IOException(tr("备份文件名无效","Invalid backup filename"));
        return folder.resolve(name);
    }
    private Reply call(String method,URI target,int depth,URI destination,File file)throws IOException{
        // Do not propagate providers' messages: they may contain URLs, usernames or response bodies.
        try{
            Request.Builder req=new Request.Builder().url(target.toASCIIString())
                    .header("User-Agent","ViolinMate-Android").header("Authorization",account.authorization())
                    .header("Accept-Encoding","identity");
            RequestBody body=null;
            if(method.equals("PROPFIND")){
                body=RequestBody.create(MediaType.get("application/xml; charset=utf-8"),PROPERTIES);
                req.header("Depth",Integer.toString(depth));
            }else if(method.equals("PUT")){
                body=RequestBody.create(MediaType.get("application/zip"),file);
                req.header("If-None-Match","*");
            }else if(method.equals("MOVE")){
                req.header("Destination",destination.toASCIIString()).header("Overwrite","F");
            }
            try(Response response=calls.newCall(req.method(method,body).build()).execute()){
                int code=response.code();byte[] xml=null;
                if(method.equals("PROPFIND")&&code==207){
                    ByteArrayOutputStream data=new ByteArrayOutputStream();
                    copy(response.body(),data,MAX_XML);xml=data.toByteArray();
                }else if(method.equals("GET")&&code==200){
                    try(FileOutputStream out=new FileOutputStream(file)){
                        copy(response.body(),out,MAX_ZIP);out.getFD().sync();
                    }
                }
                return new Reply(code,xml);
            }
        }
        catch(TooLarge e){throw new IOException(tr("远端文件或目录列表过大","Remote backup or directory listing is too large"));}
        catch(SSLException e){throw new IOException(tr("HTTPS 验证失败，请检查服务器证书和域名","HTTPS verification failed. Check the certificate and hostname"));}
        catch(SocketTimeoutException e){throw new IOException(tr("Nextcloud 连接超时，请稍后再试","Nextcloud timed out. Please retry"));}
        catch(UnknownHostException|ConnectException e){throw new IOException(tr("无法连接 Nextcloud，请检查地址和网络","Cannot reach Nextcloud. Check the address and network"));}
        catch(InterruptedIOException e){throw new IOException(tr("传输已中断","Transfer interrupted"));}
        catch(IOException|RuntimeException e){throw new IOException(tr("传输失败，请检查网络和可用存储空间","Transfer failed. Check network and free space"));}
    }
    private static final class TooLarge extends IOException { }
    private static void copy(ResponseBody body,OutputStream out,long limit)throws IOException{
        long expected=body.contentLength(),total=0;if(expected>limit)throw new TooLarge();
        byte[] buffer=new byte[65536];
        try(InputStream in=body.byteStream()){
            int n;
            while((n=in.read(buffer))!=-1){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                if(n>limit-total)throw new TooLarge();
                out.write(buffer,0,n);total+=n;
            }
        }
        if(expected>=0&&expected!=total)throw new EOFException();
    }
    private static void require(Reply response,int... allowed)throws IOException{
        int code=response.status;for(int valid:allowed)if(code==valid)return;
        String reason;
        if(code>=300&&code<400)reason=tr("已阻止重定向，请填写最终站点根地址","Redirect blocked. Enter the final site root");
        else switch(code){
            case 401:reason=tr("验证失败，请检查用户名和应用专用密码","Check username and app password");break;
            case 403:reason=tr("没有访问权限，请检查账号授权","Access denied. Check account permissions");break;
            case 404:reason=tr("未找到目录或备份，请检查站点地址和用户 ID","Folder or backup not found. Check site URL and user ID");break;
            case 405:case 409:reason=tr("无法访问备份目录，请检查 WebDAV 配置","Cannot access backup folder. Check WebDAV configuration");break;
            case 412:reason=tr("同名备份已存在，未覆盖","A backup with this name already exists");break;
            case 413:reason=tr("超过服务器上传大小限制","Backup exceeds server upload limit");break;
            case 423:case 429:reason=tr("服务器正忙，请稍后再试","Server busy. Retry later");break;
            case 507:reason=tr("云端空间不足","Insufficient cloud storage");break;
            default:reason=tr("Nextcloud 请求失败","Nextcloud request failed");
        }
        throw new IOException(reason+" (HTTP "+code+")");
    }
    void connect()throws IOException{
        Reply r=call("PROPFIND",folder,0,null,null);
        if(r.status==404){
            // A concurrent creator may have won; only accept 405 if the recheck finds a collection.
            require(call("MKCOL",folder,0,null,null),201,405);
            r=call("PROPFIND",folder,0,null,null);
        }
        require(r,207);parse(r.body,true);
    }
    void upload(File zip,String filename)throws IOException{
        URI dest=backup(filename);
        if(zip==null||!zip.isFile()||!zip.canRead()||zip.length()==0)throw new IOException(tr("本地备份不可读或为空","Local backup is empty or unreadable"));
        URI staging=folder.resolve("vm-upload-"+UUID.randomUUID()+".tmp");
        boolean moved=false;
        try{
            require(call("PUT",staging,0,null,zip),200,201,204);
            require(call("MOVE",staging,0,dest,null),201,204);
            moved=true;
        }finally{
            if(!moved)try{call("DELETE",staging,0,null,null);}catch(IOException ignored){/* never listed */}
        }
    }
    List<Item> list()throws IOException{
        Reply r=call("PROPFIND",folder,1,null,null);require(r,207);return parse(r.body,false);
    }
    void download(String filename,File dest)throws IOException{
        URI remote=backup(filename);
        File part=File.createTempFile("vm-download-",".tmp",dest.getAbsoluteFile().getParentFile());
        try{
            require(call("GET",remote,0,null,part),200);
            if(part.length()==0)throw new IOException(tr("下载的备份为空","Downloaded backup is empty"));
            Files.move(part.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{if(part.exists())part.delete();}
    }
    void delete(String filename)throws IOException{require(call("DELETE",backup(filename),0,null,null),200,204,404);}

    private List<Item> parse(byte[] xml,boolean verify)throws IOException{
        Listing handler=new Listing();
        try{
            String text=new String(xml,UTF_8);
            if(text.contains("<!DOCTYPE")||text.contains("<!ENTITY")||text.indexOf('\0')>=0)throw new SAXException();
            SAXParserFactory f=SAXParserFactory.newInstance();f.setNamespaceAware(true);
            f.newSAXParser().parse(new InputSource(new StringReader(text)),handler);
            if(!handler.multi)throw new SAXException();
        }catch(Exception e){throw new IOException(tr("WebDAV 返回内容无效，请检查站点根地址","Invalid WebDAV response. Check the site root"));}
        if(verify&&!handler.directory)throw new IOException(tr("无法确认 ViolinMate 备份目录","Cannot verify ViolinMate backup folder"));
        List<Item> items=new ArrayList<>(handler.entries.values());
        items.sort(Comparator.comparingLong((Item i)->i.modified).reversed().thenComparing(i->i.name,Comparator.reverseOrder()));
        return items;
    }
    private final class Listing extends DefaultHandler {
        final Map<String,Item> entries=new HashMap<>();
        final StringBuilder text=new StringBuilder();
        boolean multi,directory,collection,success,found,folderFlag;
        String href,propLength,propDate,length,date;
        int depth;
        @Override public InputSource resolveEntity(String pub,String sys)throws SAXException{throw new SAXException();}
        @Override public void startElement(String ns,String name,String q,Attributes attrs)throws SAXException{
            if(++depth>40)throw new SAXException();text.setLength(0);
            if(!"DAV:".equals(ns))return;
            if(depth==1)multi=name.equals("multistatus");
            if(depth==2&&name.equals("response")){href=length=date=null;found=folderFlag=false;}
            if(depth==3&&name.equals("propstat")){propLength=propDate=null;success=collection=false;}
            if(depth==6&&name.equals("collection"))collection=true;
        }
        @Override public void characters(char[] ch,int start,int n){text.append(ch,start,n);}
        @Override public void endElement(String ns,String name,String q){
            int level=depth--;if(!"DAV:".equals(ns))return;
            if(level==3&&name.equals("href"))href=text.toString().trim();
            if(level==5&&name.equals("getcontentlength"))propLength=text.toString().trim();
            if(level==5&&name.equals("getlastmodified"))propDate=text.toString().trim();
            if(level==4&&name.equals("status"))success=text.toString().trim().matches("HTTP/\\S+\\s+200(?:\\s.*)?");
            if(level==3&&name.equals("propstat")&&success){
                found=true;folderFlag|=collection;
                if(propLength!=null)length=propLength;if(propDate!=null)date=propDate;
            }
            if(level==2&&name.equals("response")&&found&&href!=null)add();
        }
        private void add(){
            try{
                URI ref=new URI(href);
                if(ref.getRawQuery()!=null||ref.getRawFragment()!=null||ref.getRawUserInfo()!=null)return;
                String raw=ref.getRawPath();if(raw==null||raw.toLowerCase(Locale.ROOT).contains("%2f"))return;
                for(String part:ref.getPath().split("/"))if(part.equals(".")||part.equals(".."))return;
                URI u=folder.resolve(ref);
                if(!folder.getScheme().equalsIgnoreCase(u.getScheme())||!folder.getHost().equalsIgnoreCase(u.getHost())||port(u)!=port(folder))return;
                String path=u.getPath(),base=folder.getPath();
                if(folderFlag){if(path.equals(base)||path.equals(base.substring(0,base.length()-1)))directory=true;return;}
                if(!path.startsWith(base))return;
                String name=path.substring(base.length());if(!NAME.matcher(name).matches())return;
                long size=length==null?-1:Long.parseLong(length);
                long modified=Long.parseLong(name.substring(name.length()-17,name.length()-4));
                if(date!=null)try{modified=ZonedDateTime.parse(date,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();}
                catch(DateTimeParseException ignored){/* Timestamp in the validated filename. */}
                entries.put(name,new Item(name,size,modified));
            }catch(URISyntaxException|IllegalArgumentException ignored){/* unrelated or invalid entry */}
        }
    }
    private static int port(URI u){return u.getPort()>=0?u.getPort():("http".equalsIgnoreCase(u.getScheme())?80:443);}
}
