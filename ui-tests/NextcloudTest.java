package org.violinmate;

import okhttp3.*;
import okio.Buffer;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

/** Short-circuit every request before DNS/TLS. No live account, network, or device secrets. */
public class NextcloudTest {
    @Rule public final TemporaryFolder tmp=new TemporaryFolder();
    private static final String ROOT="https://dav.example.org:8443/nc%20server";
    private static final String USER="小提琴 +@";
    private static final String FOLDER="/nc%20server/remote.php/dav/files/%E5%B0%8F%E6%8F%90%E7%90%B4%20%2B%40/ViolinMate/";
    private static final String ORIGIN="https://dav.example.org:8443";
    private static final String A="vm-0123456789abcdef0123456789abcdef-1612345678000.zip";
    private static final String B="vm-00000000000000000000000000000000-1632345678000.zip";
    private final List<Request> seen=new ArrayList<>();
    private final Queue<Response.Builder> replies=new ArrayDeque<>();
    private Nextcloud mock()throws IOException{
        CloudAccount account=new CloudAccount(ROOT+"/",USER,"test-only");
        OkHttpClient client=new OkHttpClient.Builder().addInterceptor(chain->{
            Request r=chain.request();seen.add(r);assertTrue(r.url().isHttps());
            assertEquals(USER+":test-only",new String(Base64.getDecoder().decode(r.header("Authorization").substring(6)),UTF_8));
            assertTrue(r.url().encodedPath().startsWith(FOLDER));
            return replies.remove().request(r).build();
        }).build();
        return new Nextcloud(account,client);
    }
    private Response.Builder reply(int code,String text){
        Response.Builder b=new Response.Builder().protocol(Protocol.HTTP_1_1).code(code).message("mock")
                .body(ResponseBody.create(null,text.getBytes(UTF_8)));replies.add(b);return b;
    }
    private static String entry(String path,String properties){
        return "<d:response><d:href>"+path+"</d:href><d:propstat><d:prop>"+properties+
                "</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>";
    }
    private static String xml(String extra){
        return "<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\">"+
                entry(FOLDER,"<d:resourcetype><d:collection/></d:resourcetype>")+extra+"</d:multistatus>";
    }
    @Test public void accountValidationAndEncoding()throws Exception{
        CloudAccount a=new CloudAccount("https://dav.example.org:8443/琴谱/",USER,"test-only");
        assertEquals("https://dav.example.org:8443/%E7%90%B4%E8%B0%B1",a.server);
        assertEquals(a.server,new CloudAccount(a.server,a.user,"second").server);
        assertFalse(a.toString().contains("test-only"));
        for(String url:new String[]{"ftp://host.tld","http://user@host.tld","https://name:secret@host.tld",ROOT+"?pass=secret",ROOT+"#frag",
                ROOT+"/%2e%2e/data",ROOT+"/a%2Fb",ROOT+"/%0d%0A",ROOT+"/a\\b","https://example.org:65536"}){
            IOException ex=assertThrows(IOException.class,()->new CloudAccount(url,USER,"test-only"));
            assertFalse(ex.getMessage().contains("secret"));
        }
        for(String user:new String[]{"", "..", "a/b", "a:b", "a\\b", "a\nq"})
            assertThrows(IOException.class,()->new CloudAccount(ROOT,user,"test-only"));
        assertThrows(IOException.class,()->new CloudAccount(ROOT,USER,""));
    }
    @Test public void httpLanPortAndSubfolderPreservedAcrossTransfers()throws Exception{
        CloudAccount account=new CloudAccount("HTTP://192.168.1.10:8080/nc/",USER,"test-only");
        assertEquals("http://192.168.1.10:8080/nc",account.server);
        String path=FOLDER.replace("nc%20server","nc"),base="http://192.168.1.10:8080"+path;
        Nextcloud n=new Nextcloud(account,new OkHttpClient.Builder().addInterceptor(chain->{
            Request req=chain.request();assertTrue(req.url().toString().startsWith(base));seen.add(req);
            return replies.remove().request(req).build();
        }).build());
        reply(207,xml("").replace(FOLDER,path));n.connect();
        reply(207,xml(entry(base+A,"")+entry(base.replace("http:","https:")+B,"")).replace(FOLDER,path));
        List<Nextcloud.Item> files=n.list();assertEquals(1,files.size());assertEquals(A,files.get(0).name);
        File zip=tmp.newFile();Files.write(zip.toPath(),new byte[]{1});reply(201,"");reply(201,"");n.upload(zip,B);
        assertEquals(base+B,seen.get(3).header("Destination"));reply(200,"backup");n.download(A,zip);
        assertEquals("backup",new String(Files.readAllBytes(zip.toPath()),UTF_8));
    }
    @Test public void httpDefaultPortMatchesOnlyPort80()throws Exception{
        Nextcloud n=new Nextcloud(new CloudAccount("http://cloud.lan/nc%20server",USER,"test-only"),
            new OkHttpClient.Builder().addInterceptor(c->replies.remove().request(c.request()).build()).build());
        reply(207,xml(entry("http://cloud.lan:80"+FOLDER+A,"")+entry("http://cloud.lan:443"+FOLDER+B,"")));
        List<Nextcloud.Item> files=n.list();assertEquals(1,files.size());assertEquals(A,files.get(0).name);
    }
    @Test public void connectChecksAndCreatesFolder()throws Exception{
        Nextcloud n=mock();assertTrue(seen.isEmpty());
        reply(404,"");reply(201,"");reply(207,xml(""));n.connect();
        assertEquals(3,seen.size());assertEquals("PROPFIND",seen.get(0).method());assertEquals("0",seen.get(0).header("Depth"));
        assertEquals("MKCOL",seen.get(1).method());assertEquals(ORIGIN+FOLDER,seen.get(1).url().toString());
        reply(207,xml("").replace("<d:collection/>",""));assertThrows(IOException.class,n::connect);
    }
    @Test public void listsOnlyDirectFilesWithSuccessfulProperties()throws Exception{
        Nextcloud n=mock();String meta="<d:getcontentlength>5012345678</d:getcontentlength>"+
                "<d:getlastmodified>Wed, 01 Jan 2025 00:00:00 GMT</d:getlastmodified>";
        reply(207,xml(entry(FOLDER+B,"<d:getcontentlength>4</d:getcontentlength>")+
                entry(ORIGIN+FOLDER+A,meta)+entry(FOLDER+"tmp.zip",meta)+entry(FOLDER+"nested/"+A,meta)+
                entry("https://other.example.org"+FOLDER+A,meta)+entry(FOLDER+"../"+B,meta)+
                entry(FOLDER+A.replace("161","162"),"<d:resourcetype><d:collection/></d:resourcetype>")+
                entry(FOLDER+A.replace("161","167"),meta).replace("200 OK","404 Not Found")));
        List<Nextcloud.Item> list=n.list();assertEquals("1",seen.get(0).header("Depth"));assertEquals(2,list.size());
        assertEquals(A,list.get(0).name);assertEquals(5012345678L,list.get(0).size);
        assertEquals(Instant.parse("2025-01-01T00:00:00Z").toEpochMilli(),list.get(0).modified);
        assertEquals(B,list.get(1).name);assertEquals(1632345678000L,list.get(1).modified);
    }
    @Test public void publishesByMoveAndCleansOnlyItsStagingFile()throws Exception{
        Nextcloud n=mock();File local=tmp.newFile();Files.write(local.toPath(),new byte[]{1,2,3});
        reply(201,"");reply(201,"");n.upload(local,A);
        Request put=seen.get(0),move=seen.get(1);assertEquals("PUT",put.method());assertEquals("*",put.header("If-None-Match"));
        assertFalse(put.url().toString().endsWith(".zip"));assertEquals(3,put.body().contentLength());
        Buffer data=new Buffer();put.body().writeTo(data);assertArrayEquals(new byte[]{1,2,3},data.readByteArray());
        assertEquals("MOVE",move.method());assertEquals(put.url(),move.url());assertEquals("F",move.header("Overwrite"));
        assertEquals(ORIGIN+FOLDER+A,move.header("Destination"));
        reply(201,"");reply(412,"");reply(204,"");assertThrows(IOException.class,()->n.upload(local,B));
        assertNotEquals(put.url(),seen.get(2).url());assertEquals("DELETE",seen.get(4).method());assertEquals(seen.get(2).url(),seen.get(4).url());
    }
    @Test public void rejectsInvalidNamesBeforeAnyIo()throws Exception{
        Nextcloud n=mock();File local=tmp.newFile();
        for(String name:new String[]{null,"",A.toUpperCase(Locale.ROOT),"../"+A,A+"?x",A+"\n",A.replace("1612","1"),"file.zip","vm-upload-foo.tmp"}){
            assertThrows(IOException.class,()->n.delete(name));assertThrows(IOException.class,()->n.download(name,local));
            assertThrows(IOException.class,()->n.upload(local,name));
        }
        assertTrue(seen.isEmpty());reply(204,"");n.delete(A);reply(404,"");n.delete(A);assertEquals(ORIGIN+FOLDER+A,seen.get(0).url().toString());
    }
    @Test public void partialOrFailedDownloadPreservesPreviousFile()throws Exception{
        Nextcloud n=mock();File local=tmp.newFile();Files.write(local.toPath(),new byte[]{7});
        reply(200,"").body(ResponseBody.create(null,5000,new Buffer().writeUtf8("short")));
        assertThrows(IOException.class,()->n.download(A,local));assertArrayEquals(new byte[]{7},Files.readAllBytes(local.toPath()));
        reply(200,"").body(ResponseBody.create(null,532L*1024*1024+1,new Buffer()));assertThrows(IOException.class,()->n.download(A,local));
        reply(206,"partial");assertThrows(IOException.class,()->n.download(A,local));
        assertEquals(1,tmp.getRoot().list().length);
        reply(200,"ok");n.download(A,local);assertEquals("ok",new String(Files.readAllBytes(local.toPath()),UTF_8));
        assertEquals(1,tmp.getRoot().list().length);
    }
    @Test public void rejectsRedirectAndErrorBodyAndDtd()throws Exception{
        Nextcloud n=mock();reply(302,"test-only").header("Location","https://other.example.org");
        IOException e=assertThrows(IOException.class,n::connect);assertEquals(1,seen.size());assertTrue(e.getMessage().contains("302"));
        assertFalse(e.getMessage().contains("test-only"));
        reply(401,"test-only");assertFalse(assertThrows(IOException.class,n::list).getMessage().contains("test-only"));
        reply(207,"<!DOCTYPE root><root/>");assertThrows(IOException.class,n::list);
        reply(207,"<html/>");assertThrows(IOException.class,n::list);
        reply(207,"").body(ResponseBody.create(null,9000000,new Buffer()));assertThrows(IOException.class,n::list);
    }
}
