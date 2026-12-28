package org.violinmate;

import static org.violinmate.Lang.tr;
import android.content.ContentResolver;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import java.io.*;

final class Photo {
    static Bitmap read(ContentResolver resolver, Uri uri) throws IOException {
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inJustDecodeBounds=true;
        try(InputStream in=resolver.openInputStream(uri)){BitmapFactory.decodeStream(in,null,options);}
        int side=Math.max(options.outWidth,options.outHeight);
        if(side<=0)throw new IOException(tr("不支持该图片格式", "Unsupported image"));
        options.inJustDecodeBounds=false;
        options.inSampleSize=1;
        while(side/options.inSampleSize>3000)options.inSampleSize*=2;
        Bitmap bitmap;
        try(InputStream in=resolver.openInputStream(uri)){bitmap=BitmapFactory.decodeStream(in,null,options);}
        if(bitmap==null)throw new IOException(tr("无法解码照片", "Cannot decode photo"));
        int angle=0;
        try(InputStream in=resolver.openInputStream(uri)){
            int orientation=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
            if(orientation==6)angle=90;
            if(orientation==3)angle=180;
            if(orientation==8)angle=270;
        }catch(IOException ignored){}
        if(angle==0)return bitmap;
        Matrix rotation=new Matrix();rotation.postRotate(angle);
        return Bitmap.createBitmap(bitmap,0,0,bitmap.getWidth(),bitmap.getHeight(),rotation,true);
    }
}
