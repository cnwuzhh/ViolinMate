package org.violinmate;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic ink: neither a row break nor a gap between beams implies a measure. */
public class BarReaderTest {
    private static final int W=900,H=510,G=16;
    private final byte[] pixels=new byte[W*H];
    private void ink(int x,int y){pixels[y*W+x]=20;}
    private void staff(int bottom){
        for(int x=34;x<W-30;x++)for(int j=0;j<5;j++){
            ink(x,bottom-j*G);ink(x,bottom-j*G+1);
        }
    }
    private void group(int first,int bottom,int count,int levels){
        for(int i=0;i<count;i++){
            int x=first+i*42;
            for(int u=-10;u<=10;u++)for(int v=-8;v<=8;v++)if(u*u/110.+v*v/61.<=1)ink(x+u,bottom+v);
            for(int y=bottom;y>=bottom-55;y--){ink(x+8,y);ink(x+9,y);}
        }
        for(int x=first+8;x<=first+(count-1)*42+8;x++)for(int j=0;j<levels;j++)for(int k=0;k<8;k++)ink(x,bottom-55+j*13+k);
    }
    private void bar(int x,int bottom){
        for(int y=0;y<=4*G;y++){
            int xx=x+Math.round((y-2*G)*.045f);ink(xx,bottom-y);ink(xx+1,bottom-y);
        }
    }
    @Test public void barInsidePickupAndUnconnectedGroupsUseActualInk(){
        Arrays.fill(pixels,(byte)235);staff(175);
        group(132,175,2,1);bar(211,175);
        group(248,175,4,1);group(416,175,4,2);bar(585,175);group(630,175,3,1);
        List<Scan.Head> found=new StaffReader(pixels,W,H,128).read(1.5f,1.25f);
        assertEquals(13,found.size());
        for(int i=0;i<found.size();i++){
            Scan.Head h=found.get(i);
            assertEquals("measure at "+i,i==2||i==10,h.barStart);
            assertEquals("beam at "+i,i==1||i==5||i==9||i==12?-1:1,h.join);
            assertEquals("duration at "+i,i>=6&&i<10?3:6,h.ticks);
        }
    }
    @Test public void markNextStaffOnlyWhenThePreviousStaffHasAClosingBar(){
        for(boolean closed:new boolean[]{false,true}){
            Arrays.fill(pixels,(byte)235);staff(168);staff(397);
            group(690,168,4,1);group(160,397,4,2);
            if(closed)bar(858,168);
            List<Scan.Head> found=new StaffReader(pixels,W,H,128).read(1,1);
            assertEquals(8,found.size());assertEquals(-1,found.get(3).join);
            for(int i=0;i<8;i++)assertEquals("boundary at "+i,closed&&i==4,found.get(i).barStart);
        }
    }
}
