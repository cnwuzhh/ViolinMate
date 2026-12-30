package org.violinmate;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic ink only. No private photos or per-edition reference data. */
public class StaffReaderTest {
    private static final int W=960,H=530,G=16;
    private final byte[] image=new byte[W*H];
    private static int base(int x,int row){
        return 160+row*245+(int)Math.round(14*Math.sin(x*.005)+x*.018);
    }
    private void ink(int x,int y){image[y*W+x]=30;}
    private void staff(int row){
        for(int x=35;x<W-35;x++)for(int k=0;k<5;k++){
            int y=base(x,row)-k*G;ink(x,y);ink(x,y+1);
        }
    }
    private void note(int x,int step,int row,int dir){
        int y=base(x,row)-step*G/2;
        if(step< -1)for(int i=-14;i<=14;i++)ink(x+i,base(x,row)+G);
        for(int u=-10;u<=10;u++)for(int v=-8;v<=8;v++)
            if(u*u/110.+v*v/61.<=1)ink(x+u,y+v);
        int stem=x-dir*8;
        for(int d=0;d<=54;d++){ink(stem,y+dir*d);ink(stem+1,y+dir*d);}
    }
    private void beam(int x,int step,int row,int dir,int levels){
        int end=x+48;
        note(x,step,row,dir);note(end,step,row,dir);
        for(int u=x;u<=end;u++)for(int n=0;n<levels;n++)for(int v=0;v<8;v++){
            int y=base(x,row)+(base(end,row)-base(x,row))*(u-x)/48;
            ink(u-dir*8,y-step*G/2+dir*(54-v-n*13));
        }
    }
    @Test public void curvedStavesKeepTheLocalPitchAndDistinctBeamCounts(){
        Arrays.fill(image,(byte)225);staff(0);staff(1);
        for(int r=0;r<2;r++){
            beam(140,6,r,1,1);beam(345,-2,r,-1,2);
            note(590,4,r,1);note(810,1,r,-1);
        }
        List<Scan.Head> out=new StaffReader(image,W,H,128).read(1,1);
        int[] pitches={74,74,60,60,71,65},duration={6,6,3,3,12,12};
        assertEquals(12,out.size());assertEquals(0,Scan.suggestedLine(out));
        for(int i=0;i<out.size();i++){
            Scan.Head head=out.get(i);assertEquals(i/6,head.line);
            assertEquals("pitch at "+i,pitches[i%6],head.pitch);
            assertEquals("duration at "+i,duration[i%6],head.ticks);
            assertEquals(base(Math.round(head.x),head.line),head.bottom,2);
        }
    }
    @Test public void thinStavesAndBarLinesAloneAreNotNotes(){
        Arrays.fill(image,(byte)230);staff(0);
        for(int x=90;x<900;x+=82)for(int y=0;y<=4*G;y++)ink(x,base(x,0)-y);
        assertTrue(new StaffReader(image,W,H,128).read(1,1).isEmpty());
    }
}
