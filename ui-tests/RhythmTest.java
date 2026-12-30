package org.violinmate;

import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34)
public class RhythmTest {
    @Test public void pickupAndDurationErrorResetAtPrintedBoundary(){
        int[] ticks={6,12,12,6,12,12,12,12};
        int[] lines={0,1,0,0,1,0,0,0};
        assertArrayEquals(new int[]{0,1,1,1,2,2,3,3},Rhythm.bars(ticks,lines,24));
    }
    @Test public void automaticBeamGroupsFollowMeterNotSlurs(){
        ScoreData score=new ScoreData();score.meter(6,8,0);
        for(int i=0;i<12;i++)score.notes.add(new ScoreData.Note(new int[]{65,6}));
        score.notes.get(2).slur=true;score.prepare();
        for(int i=0;i<12;i++)assertEquals(i%3!=2,score.notes.get(i).beamNext);
        assertTrue(score.notes.get(2).slur);score.notes.get(4).pitch=0;score.prepare();
        assertFalse(score.notes.get(3).beamNext);assertFalse(score.notes.get(4).beamNext);
        score.notes.get(5).join=1;score.prepare();assertFalse(score.notes.get(5).beamNext);
    }
    private static ScoreView load(String id){ScoreView v=new ScoreView(RuntimeEnvironment.getApplication());v.load(id,null);return v;}
    @Test public void photoGroupingSurvivesDraftReopenAndXml()throws Exception{
        int[][] rows=new int[10][];
        for(int i=0;i<10;i++)rows[i]=new int[]{65,3,0,25+i,i==2?1:0,i==1||i==4||i==9?-1:1};
        ScoreData legacy=new ScoreData();legacy.meter(2,4,0);
        for(int[] row:rows){ScoreData.Note n=new ScoreData.Note(row[0]);n.ticks=row[1];n.photo=row[2];n.source=row[3];n.boundary=row[4];n.join=row[5];legacy.notes.add(n);}
        RuntimeEnvironment.getApplication().getSharedPreferences("violin_score_v1",0).edit().putString("photo",legacy.encode()).apply();
        ScoreView v=load("photo");v.beginSession();v.select(4);
        v.meter(2,4,1,true,false,99,1);assertEquals(66,v.target());
        ScoreView recovered=load("photo");recovered.beginSession();assertEquals(66,recovered.target());
        recovered.edit("undo");assertEquals(65,recovered.target());assertEquals(1,recovered.barNumber(2));
        recovered.endSession(true);v=load("photo");assertEquals(25,v.sourceAt(0));
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();v.writeXml(bytes,"Duplicate title");
        String xml=bytes.toString("UTF-8");assertTrue(xml.contains("<beam number=\"2\">begin</beam>"));
        MusicXml.Song song=MusicXml.read(new ByteArrayInputStream(bytes.toByteArray()));
        assertEquals(1,song.boundaries[2]);assertEquals(-1,song.joins[4]);assertEquals(1,song.joins[5]);
        ScoreView copy=load("copy");copy.replace(song);assertEquals(1,copy.barNumber(9));
        assertArrayEquals(v.fullNotes(),copy.fullNotes());assertEquals(-1,copy.photoAt(0));
        copy.meter(2,4,0,false,true);assertEquals(0,copy.barNumber(2));assertEquals(1,copy.barNumber(8));
    }
    @Test public void removingBarDoesNotReappearOnExport(){
        ScoreView v=load("join");v.replace(new int[][]{{65,12},{65,12},{65,12},{65,12}},2,4,0);
        v.select(2);v.meter(2,4,0,false,false,-1,99);assertEquals(0,v.barNumber(3));
        try{
            ByteArrayOutputStream out=new ByteArrayOutputStream();v.writeXml(out,"Joined");
            ScoreView copy=load("joined-copy");copy.replace(MusicXml.read(new ByteArrayInputStream(out.toByteArray())));
            assertEquals(0,copy.barNumber(3));copy.select(2);copy.meter(2,4,0,false,false,0,99);assertEquals(1,copy.barNumber(3));
        }catch(IOException failure){throw new AssertionError(failure);}
    }
}
