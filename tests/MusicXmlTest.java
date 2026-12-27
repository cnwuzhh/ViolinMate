import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.violinmate.MusicXml;

/** Host-side interchange, format and limit tests. No Android runtime or test libraries. */
public final class MusicXmlTest {
    private static final String SCORE = "<score-partwise xmlns='http://www.musicxml.org/ns/musicxml'>"
            + "<movement-title>练习曲 &amp; Étude</movement-title><part id='P1'><measure number='1'>"
            + "<attributes><divisions>480</divisions><key><fifths>2</fifths></key>"
            + "<time><beats>6</beats><beat-type>8</beat-type></time></attributes>"
            + "<note><pitch><step>F</step><alter>1</alter><octave>4</octave></pitch><duration>160</duration>"
            + "<voice>1</voice><type>eighth</type><time-modification><actual-notes>3</actual-notes>"
            + "<normal-notes>2</normal-notes></time-modification><notations><slur number='2' type='start'/>"
            + "<technical><down-bow/><fingering>0</fingering></technical></notations></note>"
            + "<note><pitch><step>B</step><alter>-1</alter><octave>4</octave></pitch><duration>160</duration></note>"
            + "<note><pitch><step>A</step><octave>4</octave></pitch><duration>160</duration>"
            + "<notations><slur number='2' type='stop'/><technical><up-bow/><fingering>3</fingering></technical></notations></note>"
            + "<note><rest/><duration>960</duration></note></measure></part></score-partwise>";
    private static final String MANIFEST = "<container><rootfiles><rootfile full-path='scores/violin.musicxml'/></rootfiles></container>";

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
    private static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    private static MusicXml.Song read(byte[] data) throws IOException {
        return MusicXml.read(new ByteArrayInputStream(data));
    }
    private static void reject(byte[] data) {
        try { read(data); throw new AssertionError("accepted invalid XML/MXL"); }
        catch (IOException expected) { check(expected.getMessage() != null, "missing error description"); }
    }
    private static byte[] zip(String... entries) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(buffer)) {
            for (int i = 0; i < entries.length; i += 2) {
                zip.putNextEntry(new ZipEntry(entries[i]));
                zip.write(bytes(entries[i+1]));
                zip.closeEntry();
            }
        }
        return buffer.toByteArray();
    }
    private static void roundTrip() throws Exception {
        final String title = "弓法 <练习> & Étude 🎻";
        int[][] notes = {{55,4,1,0,1,1,6}, {63,4,0,2,1,7,5}, {96,4,-1,4,0,0,0}, {0,18,0,-1,0,0,0},
                {66,9,0,-1,1,0,1}, {65,12,0,1,0,1,2}, {71,2,0,-1,0,0,0}, {69,3,0,-1,0,0,0},
                {62,6,0,-1,0,0,0}, {64,8,0,-1,0,0,0}, {65,16,0,-1,0,0,0}, {71,24,0,-1,0,0,0},
                {68,32,0,-1,0,0,0}, {67,36,0,-1,0,0,0}, {60,48,0,-1,0,0,0}};
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        MusicXml.write(out, title, notes, 4, 4, -3);
        String xml = out.toString("UTF-8");
        check(xml.contains("<tuplet type=\"start\"/>") && xml.contains("<tuplet type=\"stop\"/>") &&
                xml.contains("<alter>-1</alter>") && xml.contains("<dot/>") && xml.contains("<rest/>") &&
                xml.contains("<slur type=\"stop\"/>") && xml.contains("<fingering>0</fingering>"), "notation missing");
        MusicXml.Song result = read(out.toByteArray());
        check(result.title.equals(title) && result.beats == 4 && result.unit == 4 && result.fifths == -3, "metadata");
        check(Arrays.deepEquals(result.notes, notes) && result.warning.isEmpty(), "round trip: " + result.warning);
        try { MusicXml.write(out, title, new int[][]{{1}}, 4, 4, 0); throw new AssertionError("invalid row"); }
        catch (IOException expected) { check(expected.getMessage().contains("1"), "row number"); }
    }

    public static void main(String[] args) throws Exception {
        roundTrip();
        String dtd = "<?xml version='1.0' encoding='UTF-8'?>\n<!DOCTYPE score-partwise PUBLIC "
                + "\"-//Recordare//DTD MusicXML 4.0 Partwise//EN\" \"http://www.musicxml.org/dtds/partwise.dtd\">\n";
        for (byte[] input : new byte[][]{bytes(dtd+SCORE), bytes("\ufeff"+SCORE), SCORE.getBytes(StandardCharsets.UTF_16),
                zip("wrong.xml", "<wrong/>", "scores/violin.musicxml", SCORE, "META-INF/container.xml", MANIFEST),
                zip("a.xml", SCORE)}) {
            MusicXml.Song song = read(input);
            check(song.warning.isEmpty() && song.title.equals("练习曲 & Étude"), "title or unexpected warning");
            check(song.fifths == 2 && song.beats == 6 && song.unit == 8, "meter/key");
            check(Arrays.deepEquals(song.notes, new int[][]{{66,4,1,0,1,0,0}, {70,4,0,-1,1,0,0},
                    {69,4,-1,3,0,0,0}, {0,24,0,-1,0,0,0}}), "triplet/technical data");
        }
        String poly = SCORE.replace("</measure>", "<note><chord/></note><note><grace/></note><backup/>"
                + "<note><rest/><duration>480</duration><voice>2</voice></note></measure>")
                .replace("</score-partwise>", "<part id='P2'/></score-partwise>");
        MusicXml.Song first = read(bytes(poly));
        check(first.notes.length == 4 && first.warning.contains("和弦") && first.warning.contains("多声部") &&
                first.warning.contains("倚音") && first.warning.contains("多乐器"), "unsupported content");
        reject(bytes("<!DOCTYPE score-partwise [<!ENTITY x SYSTEM 'file:///example'>]>" + SCORE));
        reject(bytes("<!DOCTYPE score-partwise [<!ENTITY x 'expanded'>]>" + SCORE));
        reject(bytes("<score-timewise/>"));
        reject(bytes("<score-partwise>"));
        reject(bytes(SCORE.replace("<divisions>480", "<divisions>0")));
        reject(bytes(SCORE.replace("<duration>960", "<duration>-1")));
        reject(zip("../a.xml", SCORE));
        reject(zip("META-INF/container.xml", MANIFEST, "a.xml", SCORE));
        reject(zip("META-INF/container.xml", "<!DOCTYPE container [<!ENTITY x 'abc'>]>" + MANIFEST));
        reject(new byte[4 * 1024 * 1024 + 1]);
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 70; i++) deep.append("<a>");
        reject(bytes(deep.toString()));
        StringBuilder longScore = new StringBuilder("<score-partwise><part><measure>");
        for (int i = 0; i < 4097; i++) longScore.append("<note><rest/><duration>1</duration></note>");
        reject(bytes(longScore + "</measure></part></score-partwise>"));
        System.out.println("MusicXmlTest passed");
    }
}
