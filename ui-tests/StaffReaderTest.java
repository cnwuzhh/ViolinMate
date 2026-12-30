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

    @Test public void isolatedFlagAndEighthRestRemainSeparateFromTheFollowingQuarter(){
        Arrays.fill(image,(byte)235);staff(0);
        note(175,-2,0,-1);note(512,6,0,1);
        int stem=175+8,tip=base(175,0)+G-54;
        for(int x=0;x<=16;x++)for(int thickness=-3;thickness<=3;thickness++)
            ink(stem+x,tip+6+x+thickness);
        for(int y=22;y<=36;y++)for(int x=15;x<=18;x++)ink(stem+x,tip+y);
        int center=base(305,0)-2*G;
        for(int x=-5;x<=5;x++)for(int y=-5;y<=5;y++)if(x*x+y*y<=25)ink(305+x,center-G/2+y);
        for(int x=0;x<11;x++)ink(305+x,center-G/2);
        for(int y=-10;y<=16;y++)for(int k=0;k<3;k++)ink(315-(y+10)*2/5+k,center+y);
        List<Scan.Head> out=new StaffReader(image,W,H,128).read(1,1);
        assertEquals(3,out.size());assertEquals(60,out.get(0).pitch);assertEquals(6,out.get(0).ticks);
        assertEquals(0,out.get(1).pitch);assertEquals(6,out.get(1).ticks);
        assertEquals(74,out.get(2).pitch);assertEquals(12,out.get(2).ticks);
    }
    @Test public void opposedCurvesKeepStaffOriginsAndBrokenStems(){
        Arrays.fill(image,(byte)230);staff(0);staff(1);
        int[] xs={142,270,430,536,705,795};
        for(int row=0;row<2;row++){
            for(int x:xs)note(x,4,row,-1);
            int stem=xs[3]+8;
            for(int k=0;k<=1;k++)for(int j=0;j<2;j++)image[(base(xs[3],row)-32-12+j)*W+stem+k]=(byte)230;
        }
        byte[] curved=new byte[image.length];Arrays.fill(curved,(byte)230);
        for(int y=0;y<H;y++)for(int x=0;x<W;x++)if((image[y*W+x]&255)<100){
            int shift=(int)Math.round(Math.max(0,x-W*.36)*(y<H/2?-.092:.065));
            curved[(y+shift)*W+x]=image[y*W+x];
        }
        List<Scan.Head> out=new StaffReader(curved,W,H,128).read(1.5f,1.25f);
        assertEquals(xs.length*2,out.size());
        for(int i=0;i<out.size();i++){
            Scan.Head n=out.get(i);assertEquals(i/xs.length,n.line);assertEquals(71,n.pitch);
            assertEquals(xs[i%xs.length]*1.5,n.x,3);
            if(i%xs.length==0)assertEquals(35,n.staffStart,1+W/52);
        }
    }
}
