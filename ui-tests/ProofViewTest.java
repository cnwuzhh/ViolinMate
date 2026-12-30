package org.violinmate;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.MotionEvent;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=34, qualifiers="mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ProofViewTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private File sample;
    @org.junit.Before public void reference()throws Exception{
        sample=temp.newFile("reference.png");
        Bitmap page=Bitmap.createBitmap(1440,820,Bitmap.Config.ARGB_8888);
        page.eraseColor(Color.WHITE);
        android.graphics.Paint pen=new android.graphics.Paint();pen.setColor(Color.BLACK);
        new Canvas(page).drawRect(350,150,600,350,pen);
        try(FileOutputStream out=new FileOutputStream(sample)){assertTrue(page.compress(Bitmap.CompressFormat.PNG,100,out));}
        page.recycle();
    }

    private static Object field(ProofView view, String name) throws Exception {
        Field f = ProofView.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(view);
    }
    private static void await(ProofView view) throws Exception {
        ((ExecutorService) field(view,"READER")).submit(() -> {}).get(10,TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private static ProofView create() {
        ProofView v = new ProofView(RuntimeEnvironment.getApplication());
        v.layout(0,0,720,410);
        return v;
    }
    private static Bitmap draw(ProofView v) {
        Bitmap pixels = Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(pixels));
        return pixels;
    }

    @Test public void originalPixelsFitAndCenterWithoutOverlays()throws Exception{
        ProofView v=create();v.load(sample);await(v);
        Bitmap image=(Bitmap)field(v,"image");assertNotNull(image);
        assertEquals(.5f,(float)field(v,"scale"),.001f);
        Bitmap rendered=draw(v);
        assertEquals(Color.BLACK,rendered.getPixel(220,100));
        assertEquals(Color.WHITE,rendered.getPixel(140,100));
        v.layout(0,0,360,410);
        assertEquals(.25f,(float)field(v,"scale"),.001f);
        assertEquals(102.5f,(float)field(v,"dy"),.001f);
        v.release();assertFalse(image.isRecycled());assertNull(field(v,"image"));
    }

    private static void touch(ProofView v,int action,int t,float... xs) {
        int[] ids=new int[xs.length];
        MotionEvent.PointerCoords[] points=new MotionEvent.PointerCoords[xs.length];
        for(int i=0;i<xs.length;i++) {
            ids[i]=i;
            points[i]=new MotionEvent.PointerCoords();
            points[i].x=xs[i]; points[i].y=180;
        }
        MotionEvent e=MotionEvent.obtain(0,t,action,xs.length,ids,points,0,1,1,0,0,0,0);
        v.onTouchEvent(e);e.recycle();
    }
    @Test public void manualPinchAndPanPersistUntilReset() throws Exception {
        ProofView v=create();v.load(sample);await(v);
        touch(v,MotionEvent.ACTION_DOWN,0,250);
        touch(v,MotionEvent.ACTION_POINTER_DOWN|(1<<8),10,250,470);
        touch(v,MotionEvent.ACTION_MOVE,20,160,560);
        touch(v,MotionEvent.ACTION_MOVE,30,60,660);
        touch(v,MotionEvent.ACTION_POINTER_UP|(1<<8),40,60,660);
        float zoom=(float)field(v,"scale"),dx=(float)field(v,"dx");
        assertTrue(zoom>.5f);
        touch(v,MotionEvent.ACTION_MOVE,50,150);
        touch(v,MotionEvent.ACTION_UP,60,150);
        assertTrue((float)field(v,"dx")>dx);
        v.load(sample);
        assertEquals(zoom,(float)field(v,"scale"),.001f);
        v.resetZoom();assertEquals(.5f,(float)field(v,"scale"),.001f);
        v.release();
    }

    @Test public void blankLargePageAndOutdatedDecodes() throws Exception {
        ProofView v=create();File file=temp.newFile();
        Bitmap wide=Bitmap.createBitmap(7200,320,Bitmap.Config.RGB_565);wide.eraseColor(Color.WHITE);
        try(FileOutputStream out=new FileOutputStream(file)){assertTrue(wide.compress(Bitmap.CompressFormat.PNG,100,out));}
        wide.recycle();
        v.load(sample);v.load(file);await(v);
        assertTrue(((Bitmap)field(v,"image")).getWidth()<=3000);
        assertEquals(Color.WHITE,draw(v).getPixel(360,205));
        v.load(temp.newFile());await(v);assertNull(field(v,"image"));draw(v);
        v.load(sample);v.release();v.release();await(v);assertNull(field(v,"image"));
        v.load(sample);await(v);assertNotNull(field(v,"image"));
        v.load(null);assertNull(field(v,"image"));
    }
}
