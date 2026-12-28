package org.violinmate;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.*;
import java.net.URI;
import java.net.URISyntaxException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.violinmate.Lang.tr;

/** Separate, non-backup account preferences. The key never leaves AndroidKeyStore. */
final class CloudAccount {
    private static final String STORE="AndroidKeyStore", ALIAS="org.violinmate.nextcloud.v1";
    private static final String AES="AES/GCM/NoPadding";
    final String server,user;
    private final String password;

    CloudAccount(String server,String user,String password) throws IOException {
        this.server=normalize(server);
        if(user==null || user.trim().isEmpty() || user.length()>512 || unsafe(user) || user.contains(":")
                || !UTF_8.newEncoder().canEncode(user))
            throw new IOException(tr("请输入有效的 Nextcloud 用户名","Enter a valid Nextcloud username"));
        if(password==null || password.trim().isEmpty() || password.length()>4096 || controls(password)
                || !UTF_8.newEncoder().canEncode(password))
            throw new IOException(tr("请输入 Nextcloud 应用专用密码","Enter the Nextcloud app password"));
        this.user=user;this.password=password;
    }
    private static boolean controls(String s){
        for(int i=0;i<s.length();i++)if(Character.isISOControl(s.charAt(i)))return true;
        return false;
    }
    private static boolean unsafe(String s){
        return s.equals(".")||s.equals("..")||s.contains("/")||s.contains("\\")||controls(s);
    }
    private static String normalize(String value)throws IOException{
        try{
            URI u=new URI(value==null?"":value.trim());
            boolean http="http".equalsIgnoreCase(u.getScheme());
            if((!http&&!"https".equalsIgnoreCase(u.getScheme())) || u.getHost()==null || u.getRawUserInfo()!=null
                    || u.getRawQuery()!=null || u.getRawFragment()!=null || u.getPort()==0 || u.getPort()>65535
                    || u.getRawAuthority().endsWith(":") || u.getRawAuthority().contains("%"))throw new IllegalArgumentException();
            String path=u.getPath();
            if(path.contains("\ufffd") || path.contains("//") || path.split("/",-1).length!=u.getRawPath().split("/",-1).length)
                throw new IllegalArgumentException();
            StringBuilder clean=new StringBuilder(http?"http://":"https://").append(u.getRawAuthority());
            for(String part:path.split("/")){
                if(unsafe(part))throw new IllegalArgumentException();
                if(!part.isEmpty())clean.append('/').append(segment(part));
            }
            if(clean.length()>4096)throw new IllegalArgumentException();
            return clean.toString();
        }catch(IllegalArgumentException|URISyntaxException e){
            throw new IOException(tr("请输入 HTTP 或 HTTPS 站点根地址，可包含 Nextcloud 子目录，不含账号、参数或片段",
                    "Enter the HTTP or HTTPS site root, optionally with a Nextcloud subfolder, without credentials, query or fragment"));
        }
    }
    // RFC 3986 path segment, not a form field: a space must be %20, never '+'.
    static String segment(String s){
        StringBuilder b=new StringBuilder();String hex="0123456789ABCDEF";
        for(byte v:s.getBytes(UTF_8)){
            int c=v&255;
            if(c>='a'&&c<='z'||c>='A'&&c<='Z'||c>='0'&&c<='9'||"-._~".indexOf(c)>=0)b.append((char)c);
            else b.append('%').append(hex.charAt(c>>4)).append(hex.charAt(c&15));
        }
        return b.toString();
    }
    String authorization(){
        byte[] credentials=(user+":"+password).getBytes(UTF_8);
        try{return "Basic "+Base64.getEncoder().encodeToString(credentials);}
        finally{Arrays.fill(credentials,(byte)0);}
    }
    static synchronized boolean exists(Context c){
        try(FileInputStream ignored=prefs(c).openRead()){return true;}
        catch(IOException e){return false;}
    }

    private static AtomicFile prefs(Context c){
        return new AtomicFile(new File(c.getNoBackupFilesDir(),"nextcloud.account"));
    }
    private static KeyStore store()throws GeneralSecurityException,IOException{
        KeyStore store=KeyStore.getInstance(STORE);store.load(null);return store;
    }
    private static SecretKey key(boolean create)throws GeneralSecurityException,IOException{
        SecretKey k=(SecretKey)store().getKey(ALIAS,null);
        if(k!=null)return k;
        if(!create)throw new GeneralSecurityException();
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,STORE);
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());
        return gen.generateKey();
    }
    void save(Context c)throws IOException{
        synchronized(CloudAccount.class){
            byte[] plain=null;
            try{
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                DataOutputStream data=new DataOutputStream(bytes);
                data.writeUTF(server);data.writeUTF(user);data.writeUTF(password);plain=bytes.toByteArray();
                Cipher cipher=Cipher.getInstance(AES);cipher.init(Cipher.ENCRYPT_MODE,key(true));
                cipher.updateAAD(ALIAS.getBytes(UTF_8));byte[] iv=cipher.getIV(),encrypted=cipher.doFinal(plain);
                if(iv.length!=12)throw new GeneralSecurityException();
                AtomicFile file=prefs(c);FileOutputStream out=file.startWrite();
                try{out.write(iv);out.write(encrypted);out.getFD().sync();file.finishWrite(out);}
                catch(IOException|RuntimeException e){file.failWrite(out);throw e;}
            }catch(GeneralSecurityException|IOException|RuntimeException e){
                throw new IOException(tr("无法安全保存账号，请检查系统密钥库和存储空间","Cannot save account securely. Check the system keystore and free space"));
            }finally{if(plain!=null)Arrays.fill(plain,(byte)0);}
        }
    }
    static synchronized CloudAccount load(Context c)throws IOException{
        byte[] plain=null;
        try{
            AtomicFile file=prefs(c);FileInputStream in;
            try{in=file.openRead();}catch(FileNotFoundException absent){if(!file.getBaseFile().exists())return null;throw absent;}
            byte[] iv=new byte[12],body;
            try(DataInputStream data=new DataInputStream(in)){
                long size=in.getChannel().size();if(size<28||size>32768)throw new IOException();
                body=new byte[(int)size-12];data.readFully(iv);data.readFully(body);
            }
            Cipher cipher=Cipher.getInstance(AES);cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,iv));
            cipher.updateAAD(ALIAS.getBytes(UTF_8));plain=cipher.doFinal(body);
            DataInputStream data=new DataInputStream(new ByteArrayInputStream(plain));
            return new CloudAccount(data.readUTF(),data.readUTF(),data.readUTF());
        }catch(GeneralSecurityException|IOException|RuntimeException e){
            throw new IOException(tr("无法解密 Nextcloud 账号，请清除后重新配置","Cannot decrypt Nextcloud account. Clear and configure it again"));
        }finally{if(plain!=null)Arrays.fill(plain,(byte)0);}
    }
    static synchronized void clear(Context c){
        prefs(c).delete();
        try{store().deleteEntry(ALIAS);}catch(GeneralSecurityException|IOException|RuntimeException ignored){/* No account file remains. */}
    }
}
