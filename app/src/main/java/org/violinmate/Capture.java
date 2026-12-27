package org.violinmate;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;

/** Only the temporary camera output is grantable, never the user's library. */
public class Capture extends ContentProvider {
    static final Uri PHOTO = Uri.parse("content://org.violinmate.photo/capture.jpg");
    public boolean onCreate(){return true;}
    public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        if(!PHOTO.equals(uri)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(new File(getContext().getCacheDir(),"capture.jpg"), ParcelFileDescriptor.parseMode(mode));
    }
    public String getType(Uri u){return "image/jpeg";}
    public Cursor query(Uri u,String[] p,String s,String[] a,String o){return null;}
    public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
    public int delete(Uri u,String s,String[] a){return 0;}
}
