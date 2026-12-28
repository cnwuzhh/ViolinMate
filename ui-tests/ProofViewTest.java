package org.violinmate;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.MotionEvent;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.List;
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
    private final File sample = new File("samples/Etude.png");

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

    @Test public void coordinatesMatchImportAfterInternalReduction() {
        Bitmap page = BitmapFactory.decodeFile(sample.getPath());
        assertNotNull(page);
        Bitmap doubled = Bitmap.createScaledBitmap(page,2880,1640,true);
        List<Scan.Head> found = Scan.locate(doubled);
        int[] notes = Scan.recognize(doubled);
        assertEquals(16,found.size());
        assertEquals(notes.length,found.size());
        for (int i=0;i<notes.length;i++) {
            Scan.Head h = found.get(i);
            assertEquals(notes[i],h.pitch);
            assertEquals(500+300*(i%8),h.x,5);
            assertEquals(i<8?600:1290,h.bottom,3);
            assertEquals(60,h.gap,2);
        }
        assertFalse(doubled.isRecycled());
        assertTrue(Scan.locate(null).isEmpty());
        page.recycle(); doubled.recycle();
    }

    @Test public void photoAndIndicesAreIndependentAndFallbackFitsPage() throws Exception {
        ProofView v=create();
        v.load(sample);
        v.locate(2,0,3);
        await(v);
        Bitmap image = (Bitmap)field(v,"image");
        assertNotNull(image);
        float zoom=(float)field(v,"scale");
        assertTrue(zoom>.5f);
        float dx=(float)field(v,"dx"), dy=(float)field(v,"dy");
        Bitmap rendered=draw(v);
        int current=rendered.getPixel(Math.round(550*zoom+dx),Math.round(270*zoom+dy));
        assertTrue(Color.green(current)>Color.red(current));
        int band=rendered.getPixel(Math.round(400*zoom+dx),Math.round(227*zoom+dy));
        assertTrue(Color.red(band)>Color.blue(band));
        v.locate(12,12,15);
        assertTrue((float)field(v,"dy")<dy);
        v.locate(7,6,9); // the inclusive span crosses a system break
        draw(v);
        v.locate(12,-1,-1);
        draw(v);
        v.locate(Integer.MAX_VALUE,-1,Integer.MAX_VALUE);
        assertEquals(.5f,(float)field(v,"scale"),.001f);
        v.locate(-1,-1,-1);
        assertEquals(.5f,(float)field(v,"scale"),.001f);
        v.release();
        assertFalse(image.isRecycled());
        assertNull(field(v,"image"));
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
        v.load(sample);v.locate(14,12,15);
        assertEquals(zoom,(float)field(v,"scale"),.001f);
        v.resetZoom();assertTrue((float)field(v,"scale")>zoom);
        v.release();
    }

    @Test public void blankLargePageAndOutdatedDecodes() throws Exception {
        ProofView v=create();File file=temp.newFile();
        Bitmap wide=Bitmap.createBitmap(7200,320,Bitmap.Config.RGB_565);wide.eraseColor(Color.WHITE);
        try(FileOutputStream out=new FileOutputStream(file)){assertTrue(wide.compress(Bitmap.CompressFormat.PNG,100,out));}
        wide.recycle();
        v.load(sample);v.load(file);v.locate(3,0,5);await(v);
        assertTrue(((Bitmap)field(v,"image")).getWidth()<=3000);
        assertTrue(((List<?>)field(v,"heads")).isEmpty());draw(v);
        v.load(temp.newFile());await(v);assertNull(field(v,"image"));draw(v);
        v.load(sample);v.release();v.release();await(v);assertNull(field(v,"image"));
        v.load(sample);await(v);assertNotNull(field(v,"image"));
        v.load(null);assertNull(field(v,"image"));
    }
}
