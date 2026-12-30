package org.violinmate;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** No photographs, encoded score sequences or external fonts needed. */
public class SignatureReaderTest {
    private static Scan.Head note(int pitch,int duration,int accidental){
        Scan.Head h=new Scan.Head(pitch,280,120,160,20);h.ticks=duration;h.accidental=accidental;h.staffStart=50;return h;
    }
    @Test public void alterationsFollowOctavesRestsAndBarBoundaries(){
        List<Scan.Head> notes=Arrays.asList(note(65,6,0),note(77,6,99),note(0,6,99),note(65,6,99),note(65,12,99),note(65,12,-1),note(65,6,99));
        assertArrayEquals(new int[]{65,78,0,65,66,64,66},Scan.applyKey(notes,1,2,4));
        assertArrayEquals(new int[]{65,77,0,65,65,64,65},Scan.applyKey(notes,0,2,4));
        assertEquals(77,notes.get(1).pitch);
    }
    @Test public void flatAndSharpOrdersUseTheChosenKey(){
        List<Scan.Head> notes=Arrays.asList(note(71,12,99),note(64,12,99),note(65,12,99),note(60,12,99));
        assertArrayEquals(new int[]{70,63,65,60},Scan.applyKey(notes,-2,4,4));
        assertArrayEquals(new int[]{71,64,66,61},Scan.applyKey(notes,2,4,4));
        assertArrayEquals(new int[]{71,64,65,60},Scan.applyKey(notes,99,4,4));
    }
    private final byte[] pixels=new byte[400*210];
    private void dot(int x,int y,int w,int h){for(int i=y;i<y+h;i++)Arrays.fill(pixels,i*400+x,i*400+x+w,(byte)0);}
    private void staff(){Arrays.fill(pixels,(byte)235);for(int i=0;i<5;i++)dot(25,80+20*i,340,2);}
    private void four(int top){
        dot(207,top+8,8,30);dot(199,top+34,18,4);dot(192,top+25,27,4);
        for(int y=0;y<25;y++)dot(205-y*3/5,top+y,8,1);
    }
    private void two(int top){
        dot(195,top+1,18,5);dot(190,top+5,6,11);dot(211,top+5,7,12);
        for(int y=0;y<16;y++)dot(211-y*4/3,top+16+y,7,1);
        dot(190,top+30,28,6);
    }
    private Scan.Head read(){Scan.Head h=note(71,6,99);SignatureReader.read(pixels,400,210,120,Collections.singletonList(h),1,1);return h;}
    @Test public void noDigitsMeansUnknownNotFourFour(){staff();Scan.Head h=read();assertEquals(0,h.beats);assertEquals(0,h.unit);assertEquals(99,h.fifths);}
    @Test public void distinguishPrintedNumeratorsOnSameStaffGeometry(){
        staff();four(80);four(120);Scan.Head common=read();assertEquals(4,common.beats);assertEquals(4,common.unit);assertEquals(0,common.fifths);
        staff();two(80);four(120);dot(146,56,3,48);dot(155,56,3,48);
        for(int x=-10;x<=10;x++){dot(152+x,68-x*2/5,1,5);dot(152+x,88-x*2/5,1,5);}
        Scan.Head duple=read();assertEquals(2,duple.beats);assertEquals(4,duple.unit);assertEquals(1,duple.fifths);
    }
}
