package org.violinmate;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Pure Java exchange checks. No local files, Android services or network. */
public class MusicXmlExchangeTest {
    private static byte[] utf(String xml){return xml.getBytes(StandardCharsets.UTF_8);}
    private static String score(String header,String music){
        return "<score-partwise version='4.0'>"+header+"<part id='P1'><measure number='1'>"+music+"</measure></part></score-partwise>";
    }
    private static String tone(String step,String signs){
        return "<note><pitch><step>"+step+"</step><octave>4</octave></pitch><duration>1</duration>"+signs+"</note>";
    }
    private static String metronome(String unit,int dots,String rate){
        return "<direction><direction-type><metronome><beat-unit>"+unit+"</beat-unit>"+
                (dots>0?"<beat-unit-dot/>":"")+(dots>1?"<beat-unit-dot/>":"")+"<per-minute>"+rate+
                "</per-minute></metronome></direction-type></direction>";
    }
    private static String readEntry(ZipInputStream zip)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[4096];
        for(int n;(n=zip.read(buffer))!=-1;)bytes.write(buffer,0,n);
        return bytes.toString("UTF-8");
    }
    private static final class Output extends ByteArrayOutputStream {
        boolean closed;
        public void close(){closed=true;}
    }
    private static byte[] save(MusicXml.Song s,boolean zip)throws IOException{
        Output out=new Output();
        MusicXml.write(out,s.title,s.notes,s.beats,s.unit,s.fifths,null,null,s,zip);
        assertFalse(out.closed);return out.toByteArray();
    }
    @Test public void metadataAndCompressedScoreHaveIdenticalXml()throws Exception{
        MusicXml.Song s=new MusicXml.Song();s.title="练习曲 <1> & Étude";s.movement="I. 春";
        s.opus="Op. 45 & 46";s.tempoText="Allegro <moderato>";s.tempo=113;s.composer="甲 & 乙";
        s.notes=new int[][]{{65,12,1,0,1,3,2},{65,12,0,-1,0,0,0},{0,24,0,-1,0,0,0}};
        s.ties=new boolean[]{true,false,false};
        byte[] plain=save(s,false),packed=save(s,true);
        String xml=new String(plain,StandardCharsets.UTF_8);
        assertTrue(xml.contains("<work-number>Op. 45 &amp; 46</work-number>"));
        assertTrue(xml.contains("<movement-title>I. 春</movement-title>"));
        assertTrue(xml.contains("<sound tempo=\"113\"/>"));assertTrue(xml.contains("<beat-unit>quarter</beat-unit>"));
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(packed))){
            ZipEntry mime=zip.getNextEntry();assertEquals("mimetype",mime.getName());assertEquals(ZipEntry.STORED,mime.getMethod());
            assertEquals("application/vnd.recordare.musicxml",readEntry(zip));
            assertEquals("META-INF/container.xml",zip.getNextEntry().getName());
            String manifest=readEntry(zip);assertTrue(manifest.contains("full-path=\"score.musicxml\""));
            assertTrue(manifest.contains("application/vnd.recordare.musicxml+xml"));
            assertEquals("score.musicxml",zip.getNextEntry().getName());assertEquals(xml,readEntry(zip));assertNull(zip.getNextEntry());
        }
        for(byte[] bytes:new byte[][]{plain,packed}){
            byte[] original=bytes.clone();MusicXml.Song copy=MusicXml.readBytesScore(bytes);
            assertArrayEquals(original,bytes);assertTrue(copy.warning,copy.warning.isEmpty());
            assertEquals(s.title,copy.title);assertEquals(s.composer,copy.composer);assertEquals(s.opus,copy.opus);
            assertEquals(s.movement,copy.movement);assertEquals(s.tempoText,copy.tempoText);assertEquals(s.tempo,copy.tempo);
            assertArrayEquals(s.notes,copy.notes);assertArrayEquals(s.ties,copy.ties);
        }
    }
    @Test public void soundTakesPriorityAndDotsScaleQuarterBpm()throws Exception{
        String note=tone("D","");
        String direction="<direction><direction-type><words>Allegro con brio</words></direction-type><sound tempo='107.7'/></direction>";
        MusicXml.Song s=MusicXml.readBytesScore(utf(score("",metronome("half",0,"61")+direction+note)));
        assertEquals(108,s.tempo);assertEquals("Allegro con brio",s.tempoText);assertFalse(s.warning.isEmpty());
        assertEquals(90,MusicXml.readBytesScore(utf(score("",metronome("quarter",1,"60")+note))).tempo);
        assertEquals(70,MusicXml.readBytesScore(utf(score("",metronome("eighth",2,"80")+note))).tempo);
        assertEquals(120,MusicXml.readBytesScore(utf(score("","<sound tempo='0'/>"+metronome("half",0,"60")+note))).tempo);
        assertEquals(0,MusicXml.readBytesScore(utf(score("",note))).tempo);
        assertEquals(0,MusicXml.readBytesScore(utf(score("","<sound tempo='NaN'/>"+note))).tempo);
    }
    @Test public void tiesFromSoundEngravingOrBothPreserveSeparateNoteRowsAndSlur()throws Exception{
        for(int i=1;i<=3;i++){
            String start=(i==2?"":"<tie type='start'/>")+"<notations>"+(i==1?"":"<tied type='start'/>")+"<slur type='start'/></notations>";
            String chain=(i==2?"":"<tie type='stop'/><tie type='start'/>")+"<notations>"+(i==1?"":"<tied type='stop'/><tied type='start'/>")+"<slur type='stop'/></notations>";
            String stop=(i==2?"":"<tie type='stop'/>")+(i==1?"":"<notations><tied type='stop'/></notations>");
            MusicXml.Song s=MusicXml.readBytesScore(utf(score("",tone("G",start)+"</measure><measure number='2'>"+tone("G",chain)+tone("G",stop)+tone("G",""))));
            assertTrue(s.warning,s.warning.isEmpty());assertArrayEquals(new boolean[]{true,true,false,false},s.ties);
            assertEquals(1,s.notes[0][4]);assertEquals(0,s.notes[1][4]);assertEquals(1,s.boundaries[1]);
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            MusicXml.write(out,"test",s.notes,4,4,0,new int[]{0,1,1,1},null,s,false);
            String xml=out.toString("UTF-8");
            assertTrue(xml.contains("<tie type=\"stop\"/><tie type=\"start\"/>"));
            assertTrue(xml.contains("<tied type=\"stop\"/><tied type=\"start\"/>"));
            MusicXml.Song again=MusicXml.readBytesScore(out.toByteArray());
            assertArrayEquals(s.ties,again.ties);assertArrayEquals(s.notes,again.notes);assertArrayEquals(s.boundaries,again.boundaries);
        }
    }
    @Test public void invalidTiesDoNotSustainRestsDifferentNotesOrUnrelatedRepeats()throws Exception{
        String start="<tie type='start'/>",stop="<tie type='stop'/>";
        String notes=tone("D",start)+tone("E",stop)+tone("F",start)+"<note><rest/><duration>1</duration></note>"+tone("F",stop)+tone("F",start);
        MusicXml.Song s=MusicXml.readBytesScore(utf(score("",notes)));assertFalse(s.warning.isEmpty());assertArrayEquals(new boolean[6],s.ties);
        s.ties[0]=true;assertThrows(IOException.class,()->save(s,false));s.ties[0]=false;
        s.ties[5]=true;assertThrows(IOException.class,()->save(s,true));s.ties=new boolean[2];assertThrows(IOException.class,()->save(s,false));
    }
    @Test public void clippedPitchesAndUnsupportedMarkingsDoNotSilentlyChangeMeaning()throws Exception{
        String notes=tone("C","<tie type='start'/>")+tone("D","<tie type='stop'/>");
        MusicXml.Song clipped=MusicXml.readBytesScore(utf(score("",notes.replace("<octave>4","<octave>2"))));
        assertFalse(clipped.warning.isEmpty());assertArrayEquals(new boolean[2],clipped.ties);
        for(String direction:new String[]{"<direction><direction-type><dynamics><ff/></dynamics></direction-type></direction>",
                "<barline><ending type='start' number='1'/></barline>","<harmony/>","<direction><sound dacapo='yes'/></direction>"}){
            assertFalse(MusicXml.readBytesScore(utf(score("",direction+tone("G","")))).warning.isEmpty());
        }
        for(String marking:new String[]{"<notations><ornaments><trill-mark/></ornaments></notations>",
                "<notations><articulations><staccato/></articulations></notations>","<lyric><text>play</text></lyric>"})
            assertFalse(MusicXml.readBytesScore(utf(score("",tone("E",marking)))).warning.isEmpty());
    }
    @Test public void timewisePreservesSelectedPartAcrossReorderingAndWarnsOnComplexContent()throws Exception{
        String xml=" \n<?xml version='1.0'?><score-timewise><movement-title>Dance</movement-title>"
            +"<credit><credit-type>composer</credit-type><credit-words>ABC</credit-words></credit>"
            +"<measure><part id='P1'><attributes><divisions>2.0</divisions></attributes>"+tone("e","<lyric><text>la</text></lyric>")
            +"</part><part id='P2'>"+tone("G","")+"</part></measure><measure><part id='P2'>"+tone("G","")+"</part>"
            +"<part id='P1'><direction><direction-type><wedge type='crescendo'/></direction-type></direction>"
            +tone("F","<accidental>sharp</accidental>").replace(">1</duration>",">0.5</duration>")+"</part></measure></score-timewise>";
        MusicXml.Song s=MusicXml.readBytesScore(utf(xml));assertFalse(s.warning.isEmpty());assertEquals("Dance",s.title);assertEquals("ABC",s.composer);
        assertEquals(2,s.notes.length);assertEquals(64,s.notes[0][0]);assertEquals(6,s.notes[0][1]);assertEquals(66,s.notes[1][0]);assertEquals(3,s.notes[1][1]);
        assertEquals(1,s.boundaries[1]);
    }
    private static String part(String id,String music){return "<part id='"+id+"'><measure>"+music+"</measure></part>";}
    @Test public void partNamesFollowRealPartsAndExplicitChoiceNeverFallsBack()throws Exception{
        String header="<score-partwise><part-list><score-part id='P3'><part-name>Violin</part-name></score-part>"
                +"<score-part id='P1'><part-name>Piano</part-name></score-part></part-list>";
        byte[] xml=utf(header+part("P1","<note><grace/></note>")+part("P2",tone("C",""))+part("P3",tone("F",""))+"</score-partwise>");
        MusicXml.Song auto=MusicXml.readBytesScore(xml);
        assertEquals(1,auto.partIndex);assertEquals(60,auto.notes[0][0]);assertFalse(auto.warning.isEmpty());
        assertArrayEquals(new String[]{"Piano","P2","Violin"},auto.partNames);
        MusicXml.Song violin=MusicXml.readBytesScore(xml,2);
        assertEquals(2,violin.partIndex);assertEquals(65,violin.notes[0][0]);assertArrayEquals(auto.partNames,violin.partNames);
        for(int index:new int[]{-1,0,3,999})assertThrows(IOException.class,()->MusicXml.readBytesScore(xml,index));
        byte[] rests=utf(header+part("P1","<note><rest/><duration>1</duration></note>")+part("P3",tone("G",""))+"</score-partwise>");
        assertEquals(1,MusicXml.readBytesScore(rests).partIndex);assertEquals(0,MusicXml.readBytesScore(rests,0).notes[0][0]);
        byte[] invalid=utf(header+part("P1","<note/>")+part("P3",tone("G",""))+"</score-partwise>");
        assertEquals(1,MusicXml.readBytesScore(invalid).partIndex);assertThrows(IOException.class,()->MusicXml.readBytesScore(invalid,0));
    }
    @Test public void timewiseChoiceFollowsPartIdAfterReordering()throws Exception{
        byte[] xml=utf("<score-timewise><measure><part id='A'>"+tone("D","")+"</part><part id='B'>"+tone("E","")
                +"</part></measure><measure><part id='B'>"+tone("F","")+"</part><part id='A'>"+tone("G","")
                +"</part></measure></score-timewise>");
        MusicXml.Song b=MusicXml.readBytesScore(xml,1);assertArrayEquals(new String[]{"A","B"},b.partNames);
        assertEquals(64,b.notes[0][0]);assertEquals(65,b.notes[1][0]);assertEquals(1,b.boundaries[1]);
    }
    @Test public void maximumPartCountIsEnforcedBeforeFallback()throws Exception{
        StringBuilder s=new StringBuilder("<score-partwise>");
        for(int i=0;i<64;i++)s.append(part("P"+i,i==63?tone("D",""):""));
        assertEquals(63,MusicXml.readBytesScore(utf(s+"</score-partwise>")).partIndex);
        s.append(part("P64",""));assertThrows(IOException.class,()->MusicXml.readBytesScore(utf(s+"</score-partwise>"),63));
    }
    @Test public void rawBytesAndMetadataRetainLimitsAndValidation()throws Exception{
        assertThrows(IOException.class,()->MusicXml.read(null));assertThrows(IOException.class,()->MusicXml.readBytesScore(null));
        assertThrows(IOException.class,()->MusicXml.readBytesScore(new byte[8*1024*1024+1]));
        assertThrows(IOException.class,()->MusicXml.readBytesScore(utf("<!DOCTYPE score-partwise [<!ENTITY x 'x'>]>"+score("",tone("F","")))));
        MusicXml.Song s=MusicXml.readBytesScore(utf(score("",tone("F",""))));s.composer="A\u0001B";
        assertThrows(IOException.class,()->save(s,true));s.composer="A";s.tempoText="\ud800";assertThrows(IOException.class,()->save(s,false));
    }
}
