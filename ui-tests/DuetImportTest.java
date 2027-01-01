package org.violinmate;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** No Android services, test account, or private score required. */
public class DuetImportTest {
    private static byte[] utf(String xml){return xml.getBytes(StandardCharsets.UTF_8);}
    private static final String HEAD="<part-list><score-part id='P'><part-name>Piano &amp; Keys</part-name></score-part>"
            +"<score-part id='V'><part-name>Violin</part-name></score-part></part-list>";
    private static final String META="<attributes><divisions>2</divisions><staves>2</staves></attributes><sound tempo='93'/>";
    private static final String FULL="<note><rest measure='yes'/><duration>4</duration></note>";
    private static final String TONE="<note><pitch><step>D</step><octave>4</octave></pitch><duration>4</duration></note>";
    private static final String BACK="<backup><duration>8</duration></backup>";
    private static final String LOW="<note><pitch><step>C</step><octave>2</octave></pitch><duration>8</duration><voice>5</voice><staff>2</staff></note>";
    private static final String HIGH="<note><pitch><step>F</step><alter>1</alter><octave>4</octave></pitch><duration>8</duration><staff>1</staff></note>";
    private static final String CHORD="<note><chord/><pitch><step>A</step><octave>4</octave></pitch><duration>8</duration><staff>1</staff></note>";
    private static String m(int i,String s){return "<measure number='"+i+"'>"+s+"</measure>";}
    private static String pair(String p,String v){return "<score-partwise>"+HEAD+"<part id='P'>"+p+"</part><part id='V'>"+v+"</part></score-partwise>";}
    private static String timewise(String bars){return "<score-timewise>"+HEAD+bars+"</score-timewise>";}
    private static String piano(String s){return "<part id='P'>"+s+"</part>";}
    private static String lead(String s){return "<part id='V'>"+s+"</part>";}
    private static void invalid(String input,String marker)throws Exception{
        try{MusicXml.readDuet(utf(input),-1);fail("Duet accepted invalid score");}
        catch(IOException expected){assertTrue(expected.getMessage(),expected.getMessage().contains(marker));}
    }
    @Test public void bundledMxlUsesTripleMeterAndTies()throws Exception{
        File f=new File("samples/Duet.mxl");if(!f.isFile())f=new File("../samples/Duet.mxl");
        byte[] original=Files.readAllBytes(f.toPath());Duet d=MusicXml.readDuet(original,-1);
        assertEquals(0,d.violin.partIndex);assertEquals(1,d.pianoIndex);assertEquals(84,d.violin.tempo);
        assertEquals("",d.violin.warning);assertFalse(MusicXml.readBytesScore(original,0).warning.isEmpty());
        assertEquals(3,d.beats);assertEquals(4,d.unit);assertEquals(1,d.fifths);
        assertArrayEquals(new int[]{0,36,72,108,144},d.bars);assertEquals(15,d.events.size());
        assertTrue(d.violin.ties[2]);assertEquals(11,d.violin.notes.length);
        assertTrue(d.events.get(1).slur);assertTrue(d.events.get(1).beam);assertTrue(d.events.get(3).tie);
        assertEquals(1,MusicXml.readBytesScore(MusicXml.pianoXml(original,1,true)).partNames.length);
    }
    @Test public void splitStaffChordAndTempoArePreserved()throws Exception{
        byte[] xml=utf(pair(m(1,META+HIGH+CHORD+BACK+LOW),m(1,TONE)));
        Duet d=MusicXml.readDuet(xml,-1);assertEquals(1,d.violin.partIndex);assertEquals(0,d.pianoIndex);
        assertEquals(93,d.violin.tempo);assertEquals(48,d.length());assertEquals(4,d.events.size());
        int i=0;for(Duet.Event e:d.events){assertEquals(0,e.tick);assertEquals(48,e.duration);assertEquals(new int[]{0,0,1,2}[i],e.staff);assertEquals(new int[]{66,69,36,62}[i++],e.pitch);}
        assertEquals(55,MusicXml.readBytesScore(utf(pair(m(1,LOW.replace("8","4")),m(1,TONE))),0).notes[0][0]);
        assertEquals(1,MusicXml.readBytesScore(xml,0).notes.length); // ordinary import stays monophonic
        assertEquals(1,MusicXml.readDuet(xml,1).violin.partIndex);
    }
    @Test public void pianoArchiveKeepsBothHandsAndDoesNotDuplicateMetadata()throws Exception{
        String privatePath="/private/hidden.pdf";
        byte[] data=utf(pair(m(1,META+HIGH+CHORD+BACK+LOW),m(1,TONE)).replace(HEAD,
                "<identification><creator type='composer'>Composer</creator><source>"+privatePath+"</source>"
                +"<miscellaneous><miscellaneous-field name='source-file'>"+privatePath+"</miscellaneous-field></miscellaneous></identification>"+HEAD));
        byte[] plain=MusicXml.pianoXml(data,0,false);String xml=new String(plain,StandardCharsets.UTF_8);
        for(String token:new String[]{"<staff>2</staff>","<backup>","<chord/>","<octave>2</octave>","Piano &amp; Keys"})assertTrue(token,xml.contains(token));
        assertFalse(xml.contains(privatePath));assertTrue(xml.contains("Composer"));assertTrue(new String(data,StandardCharsets.UTF_8).contains(privatePath));
        assertFalse(xml.contains("Violin"));assertFalse(xml.contains("id=\"V\""));
        byte[] zip=MusicXml.pianoXml(data,0,true);assertArrayEquals(plain,MusicXml.pianoXml(zip,0,false));
        assertArrayEquals(new String[]{"Piano & Keys"},MusicXml.readBytesScore(zip).partNames);
        try(ZipInputStream stream=new ZipInputStream(new ByteArrayInputStream(zip))){assertEquals("mimetype",stream.getNextEntry().getName());}
    }
    @Test public void timewiseAlignsByIdAndRejectsMissingPart()throws Exception{
        String first=m(1,lead(FULL)+piano(META+HIGH+BACK+LOW));
        String second=m(2,piano(HIGH+BACK+LOW)+lead(TONE));
        byte[] xml=utf(timewise(first+second));Duet d=MusicXml.readDuet(xml,-1);
        assertEquals(0,d.violin.partIndex);assertEquals(1,d.pianoIndex);assertEquals(96,d.length());
        assertEquals(0,d.violin.notes[0][0]);assertEquals(48,d.events.get(5).tick);
        assertEquals(2,MusicXml.readBytesScore(MusicXml.pianoXml(xml,1,false)).notes.length);
        invalid(timewise(first+m(2,piano(HIGH+BACK+LOW))+m(3,lead(TONE)+piano(HIGH+BACK+LOW))),"2");
    }
    @Test public void tiedChordTonesRemainIndependentAcrossBars()throws Exception{
        String top=HIGH.replace("<staff>","<tie type='start'/><staff>");
        String bass=LOW.replace("</note>","<notations><tied type='start'/></notations></note>");
        String bar=top+CHORD+BACK+bass;
        Duet d=MusicXml.readDuet(utf(pair(m(1,META+bar)+m(2,bar.replace("start","stop")),m(1,TONE)+m(2,TONE))),-1);
        assertTrue(d.events.get(0).tie);assertFalse(d.events.get(1).tie);assertTrue(d.events.get(2).tie);
        assertFalse(d.events.get(4).tie);assertFalse(d.events.get(6).tie);
        invalid(pair(m(1,META+bar),m(1,TONE)),"1");
    }
    @Test public void forwardRestAndDivisionChangesDoNotShiftLaterBars()throws Exception{
        String gap="<forward><duration>2</duration></forward>",shorter=TONE.replace(">4</duration>",">2</duration>");
        byte[] bytes=utf(pair(m(1,FULL)+m(2,META+HIGH+BACK+LOW),m(1,gap+shorter)+m(2,TONE)));
        Duet d=MusicXml.readDuet(bytes,-1);assertEquals(24,d.events.get(2).tick);assertEquals(48,d.events.get(3).tick);
        assertArrayEquals(new int[]{0,48,96},d.bars);assertEquals(0,d.violin.notes[0][0]);assertEquals(1,d.violin.boundaries[2]);
    }
    @Test public void emptyOverflowAndBackupsReportEveryAffectedBar()throws Exception{
        StringBuilder p=new StringBuilder(),v=new StringBuilder();
        for(int i=1;i<=48;i++){
            p.append(m(i,FULL));
            v.append(m(i,i==4?"":i==38?TONE+BACK:i==39?TONE+TONE:i==43?TONE.replace(">4</duration>",">3</duration>"):TONE));
        }
        invalid(pair(p.toString(),v.toString()),"4, 38, 39, 43");
        invalid(pair(m(1,FULL)+m(2,FULL),m(1,TONE)),"2");
        invalid(pair(m(1,META+HIGH+BACK+LOW.replace(">8</duration>",">4</duration>")),m(1,TONE)),"1");
        invalid(pair(m(1,FULL),m(1,TONE.replace(">4</duration>",">3.999</duration>"))),"1");
    }
    @Test public void onlyEligiblePairsAreOfferedAndLegacySelectionIsExplicit()throws Exception{
        assertNull(MusicXml.readDuet(utf("<score-partwise>"+lead(m(1,TONE))+"</score-partwise>"),-1));
        String xml=pair(m(1,TONE),m(1,TONE));
        assertNull(MusicXml.readDuet(utf(xml.replace("Piano","Guitar").replace("Violin","Flute")),-1));
        assertEquals(0,MusicXml.readDuet(utf(xml),0).violin.partIndex);
        assertEquals(1,MusicXml.readDuet(utf(pair(m(1,META+HIGH+BACK+LOW),m(1,TONE)).replace(HEAD,"")),-1).violin.partIndex);
        try{MusicXml.readDuet(utf(xml),2);fail();}catch(IOException expected){}
    }
    @Test public void meterCanBeSharedAndPickupMustBeExplicitlyAligned()throws Exception{
        String three="<attributes><time><beats>3</beats><beat-type>4</beat-type></time></attributes>";
        String shortTone=TONE.replace(">4</duration>",">3</duration>");
        String single=TONE.replace(">4</duration>",">1</duration>");
        String pickup=m(1,single).replace("number='1'","number='0' implicit='yes'");
        Duet d=MusicXml.readDuet(utf(pair(m(1,three+shortTone),m(1,"<note><rest measure='yes'/></note>"))),-1);
        assertEquals(3,d.beats);assertEquals(36,d.length());assertEquals(36,d.violin.notes[0][1]);
        assertArrayEquals(new int[]{0,12,60},MusicXml.readDuet(utf(pair(pickup+m(2,TONE),pickup+m(2,TONE))),-1).bars);
        invalid(pair(m(1,single),m(1,single)),"1");
        invalid(pair(pickup,pickup.replace(">1</duration>",">2</duration>")),"1");
    }
    @Test public void validateInputBeforeParsingOrExporting()throws Exception{
        for(byte[] input:new byte[][]{null,new byte[0],utf("<tag/>"),utf("<!DOCTYPE score-partwise [<!ENTITY x 'text'>]><score-partwise/>"),utf("PKbroken")}){
            try{MusicXml.readDuet(input,-1);fail();}catch(IOException expected){}
            try{MusicXml.pianoXml(input,0,true);fail();}catch(IOException expected){}
        }
    }
}
