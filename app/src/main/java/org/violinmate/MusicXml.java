package org.violinmate;

import static org.violinmate.Lang.tr;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** A bounded, single-voice MusicXML exchange format. Neither public method closes the caller's stream. */
public final class MusicXml {
    private MusicXml() {}
    private static final int MB = 1024 * 1024, MAX_XML = 4 * MB, MAX_NOTES = 4096;
    private static final int[] LENGTH = {2,3,4,6,8,9,12,16,18,24,32,36,48};
    private static final String[] TYPE = {"16th","16th","eighth","eighth","quarter","eighth",
            "quarter","half","quarter","half","whole","half","whole"};
    private static final int[] NATURAL = {0,2,4,5,7,9,11};
    private static final String STEPS = "CDEFGAB";
    private static final String POSITION = "ViolinMate:position=", REGION = "ViolinMate:region=";

    public static final class Song {
        public String title = "", warning = "";
        public String composer = "", opus = "", movement = "", tempoText = "";
        /** Quarter notes per minute. Zero means unspecified. */
        public int tempo;
        /** Zero-based index into the actual parts, not the possibly stale part-list. */
        public String[] partNames = new String[0];
        public int partIndex;
        /** ties[i] sustains notes[i] into the next equal pitch, independently of slurs. */
        public boolean[] ties;
        public int beats = 4, unit = 4, fifths;
        /** midi (0 = rest), duration (quarter = 12), bow, finger, slur to next, position, region. */
        public int[][] notes;
        // Parallel arrays keep the public seven-column note contract stable.
        int[] boundaries,joins;
    }

    public static Song read(InputStream input) throws IOException {
        if (input == null) throw new IOException(tr("未提供乐谱输入流", "No score input stream was provided."));
        return readBytesScore(readBytes(input, 8 * MB));
    }

    /** Does not mutate or retain the caller's original XML/MXL bytes. */
    public static Song readBytesScore(byte[] bytes) throws IOException {
        return decodeScore(bytes,-1);
    }

    /** Explicit requests never silently switch to another instrument. */
    public static Song readBytesScore(byte[] bytes,int partIndex) throws IOException {
        if(partIndex<0)throw badPart();
        return decodeScore(bytes,partIndex);
    }
    private static IOException badPart(){return new IOException(tr("分谱编号超出范围", "Part index out of range."));}
    private static Node scoreRoot(byte[] bytes,boolean keepAttributes)throws IOException {
        if (bytes == null || bytes.length == 0) throw new IOException(tr("乐谱文件为空", "The score file is empty."));
        if (bytes.length > 8 * MB) throw new IOException(tr("乐谱文件超过大小限制", "The score exceeds the file size limit."));
        if (bytes.length >= 2 && bytes[0] == 'P' && bytes[1] == 'K') {
            try { bytes = unpack(bytes); }
            catch (IllegalArgumentException e) { throw new IOException(tr("MXL 压缩包格式错误", "Invalid MXL archive."), e); }
        }
        if (bytes.length > MAX_XML) throw new IOException(tr("乐谱 XML 不能超过 4 MiB", "Score XML cannot exceed 4 MiB."));
        Node root = parse(bytes,keepAttributes);
        if (!root.name.equals("score-partwise") && !root.name.equals("score-timewise"))
            throw new IOException(tr("需要 MusicXML 乐谱", "Expected a MusicXML score."));
        return root;
    }

    static Duet readDuet(byte[] bytes,int violinIndex)throws IOException {
        if(violinIndex < -1 || violinIndex > 1)throw badPart();
        Node root=scoreRoot(bytes,false);
        return DuetReader.read(root,new Parts(root),violinIndex);
    }

    /** Extract from the original, not the range-limited, single-voice practice score. */
    static byte[] pianoXml(byte[] bytes,int pianoIndex,boolean compressed)throws IOException {
        Node root=scoreRoot(bytes,true);
        Parts parts=new Parts(root);
        if(pianoIndex<0||pianoIndex>=parts.ids.size())throw badPart();
        String id=parts.ids.get(pianoIndex);
        if(Collections.frequency(parts.ids,id)!=1)throw badPart();
        List<Node> measures=parts.measures.get(pianoIndex);
        if(measures.isEmpty()||parts.timewiseCount>measures.size())throw badPart();
        boolean notes=false;
        for(Node m:measures)if(m.has("note")){notes=true;break;}
        if(!notes)throw badPart();
        // Keep a timewise score timewise; its parts can change column order per measure.
        if(root.name.equals("score-partwise"))filterParts(root,id);
        else for(Node m:root.children)if(m.name.equals("measure"))filterParts(m,id);
        // OMR tools may embed local filenames and absolute paths alongside the
        // score. Derived parts keep credits but never forward private source data.
        for(Node n:root.children)if(n.name.equals("identification")&&!n.children.isEmpty())
            n.children.removeIf(field->field.name.equals("source")||field.name.equals("miscellaneous"));
        Node list=root.child("part-list");
        if(!list.children.isEmpty())list.children.removeIf(n->n.name.equals("part-group")||
                (n.name.equals("score-part")&&!id.equals(n.id)));
        StringBuilder xml=new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        appendNode(xml,root);
        byte[] plain=xml.toString().getBytes(StandardCharsets.UTF_8);
        if(plain.length>MAX_XML)throw new IOException(tr("乐谱 XML 不能超过 4 MiB", "Score XML cannot exceed 4 MiB."));
        if(!compressed)return plain;
        ByteArrayOutputStream out=new ByteArrayOutputStream();writeArchive(out,plain);return out.toByteArray();
    }
    private static void filterParts(Node parent,String id)throws IOException {
        int column=0,found=0;
        for(Iterator<Node> it=parent.children.iterator();it.hasNext();){
            Node n=it.next();if(!n.name.equals("part"))continue;
            column++;
            if(id.equals(present(n.id)?n.id:"P"+column))found++;
            else it.remove();
        }
        if(found!=1)throw badPart();
    }
    private static void appendNode(StringBuilder xml,Node n)throws IOException {
        if(xml.length()>MAX_XML)throw new IOException(tr("乐谱 XML 不能超过 4 MiB", "Score XML cannot exceed 4 MiB."));
        xml.append('<').append(n.name);
        if(n.attributes!=null)xml.append(n.attributes);
        if(n.children.isEmpty()&&n.value.isEmpty()){xml.append("/>");return;}
        xml.append('>');
        if(n.children.isEmpty())xml.append(xmlText(n.value));
        else for(Node child:n.children)appendNode(xml,child);
        xml.append("</").append(n.name).append('>');
    }
    private static String xmlText(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");}

    private static Song decodeScore(byte[] bytes,int partIndex)throws IOException {
        Node root=scoreRoot(bytes,false);
        Parts parts=new Parts(root);
        if(partIndex>=parts.names.length)throw badPart();
        if(partIndex>=0)return new Importer().convert(root,parts,partIndex);
        // Reuse one SAX tree. Each candidate consumes only its own measures.
        // A rests-only score is still valid when no pitched part is available.
        Song rests=null;IOException failure=null;
        for(int i=0;i<parts.names.length;i++){
            try{
                Song song=new Importer().convert(root,parts,i);
                for(int[] note:song.notes)if(note[0]!=0)return song;
                if(rests==null)rests=song;
            }catch(IOException invalid){if(failure==null)failure=invalid;}
        }
        if(rests!=null)return rests;
        if(failure!=null)throw failure;
        throw new IOException(tr("乐谱缺少 part 声部", "The score has no part element."));
    }

    private static byte[] readBytes(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) != -1;) {
            if (n > limit - out.size()) throw new IOException(tr("乐谱文件超过大小限制", "The score exceeds the file size limit."));
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    // The manifest may come last. Validate the entire archive first; never extract to disk.
    private static byte[] unpack(byte[] archive) throws IOException {
        Set<String> paths = new HashSet<>();
        String target = null, fallback = null;
        int total = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            byte[] buffer = new byte[8192];
            for (ZipEntry e; (e = zip.getNextEntry()) != null;) {
                String path = e.getName();
                if (paths.size() >= 128) throw new IOException(tr("MXL 内文件超过 128 项", "The MXL archive contains more than 128 entries."));
                if (path.length() > 512 || path.startsWith("/") || path.contains("\\") ||
                        Arrays.asList(path.split("/")).contains("..") || !paths.add(path)) {
                    throw new IOException(tr("MXL 包含无效或重复路径", "The MXL archive contains an invalid or duplicate path."));
                }
                if (path.equals("META-INF/container.xml")) {
                    byte[] manifest = readBytes(zip, 64 * 1024);
                    total += manifest.length;
                    Node file = parse(manifest).child("rootfiles").child("rootfile");
                    target = file.path;
                    if (target == null || target.isEmpty()) throw new IOException(tr("MXL 缺少主乐谱路径", "The MXL archive does not specify the score path."));
                } else {
                    String name = path.toLowerCase(Locale.ROOT);
                    if (!e.isDirectory() && !name.startsWith("meta-inf/") && fallback == null &&
                            (name.endsWith(".xml") || name.endsWith(".musicxml"))) fallback = path;
                    for (int n; (n = zip.read(buffer)) != -1;) {
                        total += n;
                        if (total > 16 * MB) throw new IOException(tr("MXL 解压总量超过 16 MiB", "The uncompressed MXL archive exceeds 16 MiB."));
                    }
                }
                if (total > 16 * MB) throw new IOException(tr("MXL 解压总量超过 16 MiB", "The uncompressed MXL archive exceeds 16 MiB."));
            }
        }
        if (target == null) target = fallback;
        if (target != null && paths.contains(target)) {
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
                for (ZipEntry e; (e = zip.getNextEntry()) != null;) {
                    if (target.equals(e.getName())) return readBytes(zip, MAX_XML);
                }
            }
        }
        throw new IOException(tr("MXL 中找不到主乐谱文件", "The score was not found in the MXL archive."));
    }

    // Android's SAX implementations do not all support disallow-doctype-decl. Decode once,
    // strip only conventional MusicXML external declarations, and reject any remaining DTD.
    private static final Pattern EXTERNAL = Pattern.compile(
            "<!DOCTYPE\\s+(?:score-partwise|score-timewise|container)\\s+" +
            "(?:PUBLIC\\s+(?:\"[^\"<>]*\"|'[^'<>]*')\\s+|SYSTEM\\s+)" +
            "(?:\"[^\"<>]*\"|'[^'<>]*')\\s*>");

    private static Node parse(byte[] bytes)throws IOException{return parse(bytes,false);}
    private static Node parse(byte[] bytes,boolean keepAttributes) throws IOException {
        Charset encoding = StandardCharsets.UTF_8;
        if (bytes.length >= 2) {
            int prefix = ((bytes[0] & 255) << 8) | (bytes[1] & 255);
            if (prefix == 0xfeff || prefix == 0xfffe) encoding = StandardCharsets.UTF_16;
            if (prefix == 0x3c00) encoding = StandardCharsets.UTF_16LE;
            if (prefix == 0x003c) encoding = StandardCharsets.UTF_16BE;
        }
        String xml;
        try { xml = encoding.newDecoder().decode(ByteBuffer.wrap(bytes)).toString(); }
        catch (CharacterCodingException e) { throw new IOException(tr("乐谱请保存为 UTF-8 或 UTF-16", "Save the score as UTF-8 or UTF-16."), e); }
        if (xml.startsWith("\ufeff")) xml = xml.substring(1);
        xml=xml.trim(); // Some generators indent the XML declaration.
        if (xml.isEmpty()) throw new IOException(tr("乐谱文件为空", "The score file is empty."));
        int decl = xml.indexOf("<!DOCTYPE");
        if (decl >= 0) {
            Matcher m = EXTERNAL.matcher(xml).region(decl, xml.length());
            if (m.lookingAt()) xml = xml.substring(0, decl) + xml.substring(m.end());
        }
        if (xml.contains("<!DOCTYPE") || xml.contains("<!ENTITY") || xml.indexOf(0) >= 0)
            throw new IOException(tr("禁止自定义 DTD 或实体声明", "Custom DTDs and entity declarations are not allowed."));
        Tree tree = new Tree(keepAttributes);
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setValidating(false);
            factory.newSAXParser().parse(new InputSource(new StringReader(xml)), tree);
        } catch (SAXParseException e) {
            throw new IOException(tr("XML 格式错误，行 ", "Malformed XML at line ") + e.getLineNumber() + tr("，列 ", ", column ") + e.getColumnNumber(), e);
        } catch (SAXException | ParserConfigurationException e) {
            throw new IOException(tr("无法读取 XML：", "Cannot read XML: ") + e.getMessage(), e);
        }
        return tree.root;
    }

    static final class Node {
        final String name;
        String type, number, path, id, tempo, value = "";
        boolean extraSound,implicit;
        String attributes;
        int ordinal;
        List<Node> children = Collections.emptyList();
        Node(String name) { this.name = name; }
        Node child(String key) {
            for (Node node : children) if (key.equals(node.name)) return node;
            return EMPTY;
        }
        boolean has(String key) { return child(key) != EMPTY; }
        String text(String key) { return child(key).value; }
        int integer(String key, int fallback) throws IOException {
            return has(key) ? number(text(key), key) : fallback;
        }
    }
    private static final Node EMPTY = new Node("");
    private static final class Tree extends DefaultHandler {
        final ArrayDeque<Node> stack = new ArrayDeque<>();
        final StringBuilder text = new StringBuilder();
        Node root;
        int count;
        final boolean keepAttributes;
        Tree(boolean keepAttributes){this.keepAttributes=keepAttributes;}
        @Override public InputSource resolveEntity(String publicId, String systemId) throws SAXException {
            throw new SAXException(tr("禁止外部实体", "External entities are not allowed."));
        }
        @Override public void startElement(String uri, String local, String qName, Attributes a) throws SAXException {
            if (++count > 100000 || stack.size() >= 64 || a.getLength() > 64)
                throw new SAXException(tr("乐谱结构过于复杂", "The score structure is too complex."));
            Node n = new Node(local.isEmpty() ? qName : local);
            n.implicit="yes".equals(a.getValue("implicit"));
            if(keepAttributes){
                StringBuilder attrs=new StringBuilder();
                if(stack.isEmpty())attrs.append(" xmlns:xlink=\"http://www.w3.org/1999/xlink\"");
                for(int i=0;i<a.getLength();i++){
                    String ns=a.getURI(i),key=a.getLocalName(i);
                    if(key.isEmpty())key=a.getQName(i);
                    if("http://www.w3.org/1999/xlink".equals(ns))key="xlink:"+key;
                    else if("http://www.w3.org/XML/1998/namespace".equals(ns))key="xml:"+key;
                    else if(!ns.isEmpty())continue;
                    attrs.append(' ').append(key).append("=\"").append(xmlText(a.getValue(i)).replace("\"","&quot;")).append('"');
                }
                if(attrs.length()!=0)n.attributes=attrs.toString();
            }
            n.type = a.getValue("type");
            n.number = a.getValue("number");
            n.path = a.getValue("full-path");
            if(n.name.equals("part")||n.name.equals("score-part"))n.id=a.getValue("id");
            if(n.name.equals("sound")){
                n.tempo=a.getValue("tempo");
                n.extraSound=a.getLength()>(n.tempo==null?0:1);
            }
            if (stack.isEmpty()) root = n;
            else {
                Node parent = stack.peek();
                if (parent.children.isEmpty()) parent.children = new ArrayList<>(2);
                parent.children.add(n);
            }
            stack.push(n);
            text.setLength(0);
        }
        @Override public void characters(char[] ch, int start, int length) throws SAXException {
            if (text.length() + length > 65536) throw new SAXException(tr("单项文本过长", "A text field is too long."));
            text.append(ch, start, length);
        }
        @Override public void endElement(String uri, String local, String qName) {
            Node n = stack.pop();
            if (n.children.isEmpty()) n.value = text.toString().trim();
            text.setLength(0);
        }
    }

    private static int number(String text, String field) throws IOException {
        try { return Integer.parseInt(text); }
        catch (NumberFormatException e) { throw new IOException(tr("无效的数字：", "Invalid number: ") + field, e); }
    }
    static boolean meter(int beats, int unit) {
        return beats >= 1 && beats <= 12 && (unit == 2 || unit == 4 || unit == 8 || unit == 16);
    }
    private static boolean triplet(int ticks) { return ticks % 3 != 0; }
    private static boolean dotted(int ticks) { return ticks == 9 || ticks == 18 || ticks == 36; }

    /** Write one violin part. Irregular measures stay implicit rather than splitting an edited note. */
    public static void write(OutputStream out, String title, int[][] notes, int beats, int unit, int fifths)
            throws IOException {
        write(out,title,notes,beats,unit,fifths,null,null);
    }
    static void write(OutputStream out,String title,int[][] notes,int beats,int unit,int fifths,
                      int[] bars,boolean[] links)throws IOException {
        write(out,title,notes,beats,unit,fifths,bars,links,null,false);
    }
    static void write(OutputStream out,String title,int[][] notes,int beats,int unit,int fifths,
                      int[] bars,boolean[] links,Song metadata,boolean compressed)throws IOException {
        if (out == null) throw new IOException(tr("未提供输出流", "No output stream was provided."));
        if (title == null) title = "";
        if (title.length() > 512) throw new IOException(tr("曲名超过 512 字符", "The title exceeds 512 characters."));
        if (!meter(beats, unit) || fifths < -7 || fifths > 7) throw new IOException(tr("无效拍号或调号", "Invalid time or key signature."));
        if (notes == null || notes.length == 0 || notes.length > MAX_NOTES)
            throw new IOException(tr("音符数量应为 1–", "The note count must be 1–") + MAX_NOTES);
        Song info=metadata==null?new Song():metadata;
        boolean[] ties=info.ties;
        if ((ties!=null && ties.length!=notes.length) || (bars!=null && bars.length!=notes.length) ||
                (links!=null && links.length!=notes.length))
            throw new IOException(tr("延音线、小节或符梁数量与乐谱不符", "Tie, measure or beam count differs from the score."));
        if (info.tempo<0) throw new IOException(tr("无效速度", "Invalid tempo."));
        for (int i = 0; i < notes.length; i++) {
            int[] n = notes[i];
            if (n == null || n.length < 7 || (n[0] != 0 && (n[0] < 55 || n[0] > 96)) ||
                    Arrays.binarySearch(LENGTH, n[1]) < 0 || n[2] < -1 || n[2] > 1 || n[3] < -1 || n[3] > 4 ||
                    n[4] < 0 || n[4] > 1 || n[5] < 0 || n[5] > 7 || n[6] < 0 || n[6] > 6)
                throw new IOException(tr("第 ", "Note ") + (i+1) + tr(" 音的音高、时值或标注不受支持", ": unsupported pitch, duration or marking."));
            if(ties!=null && ((i>0 && ties[i-1] && (n[0]==0 || notes[i-1][0]!=n[0])) ||
                    (i+1==notes.length && ties[i])))
                throw new IOException(tr("延音线只能连接相邻同音", "A tie must connect consecutive notes of the same pitch."));
        }
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<score-partwise version=\"4.0\">\n");
        xml.append("<work>");
        if (present(info.opus)) xml.append("<work-number>").append(escape(info.opus)).append("</work-number>");
        xml.append("<work-title>").append(escape(title)).append("</work-title></work>\n");
        if (present(info.movement)) xml.append("<movement-title>").append(escape(info.movement)).append("</movement-title>\n");
        if (present(info.composer)) xml.append("<identification><creator type=\"composer\">")
                .append(escape(info.composer)).append("</creator></identification>\n");
        xml.append("<part-list><score-part id=\"P1\"><part-name>Violin</part-name>")
                .append("</score-part></part-list>\n<part id=\"P1\">\n");
        int bar = beats * 48 / unit, measure = 1;
        if(bars==null){
            int[] times=new int[notes.length];
            for(int i=0;i<notes.length;i++)times[i]=notes[i][1];
            bars=Rhythm.bars(times,new int[times.length],bar);
        }
        if(links==null){
            links=new boolean[notes.length];long offset=0;
            for(int i=0;i+1<notes.length;i++){
                if(i>0&&bars[i-1]!=bars[i])offset=0;
                links[i]=notes[i][0]!=0&&notes[i+1][0]!=0&&bars[i]==bars[i+1]
                        &&Rhythm.connect(beats,unit,offset,notes[i][1],notes[i+1][1],0);
                offset+=notes[i][1];
            }
        }
        for (int begin = 0; begin < notes.length;) {
            int end = begin, used = 0;
            while (end < notes.length && bars[end]==bars[begin]) used += notes[end++][1];
            xml.append("<measure number=\"").append(measure++).append(used == bar ? "\">\n" : "\" implicit=\"yes\">\n");
            if (begin == 0) {
                xml.append("<attributes><divisions>12</divisions><key><fifths>").append(fifths)
                        .append("</fifths></key><time><beats>").append(beats).append("</beats><beat-type>")
                        .append(unit).append("</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>\n");
                if (present(info.tempoText) || info.tempo>0) {
                    xml.append("<direction placement=\"above\">");
                    if (present(info.tempoText)) xml.append("<direction-type><words>").append(escape(info.tempoText))
                            .append("</words></direction-type>");
                    if (info.tempo>0) xml.append("<direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>")
                            .append(info.tempo).append("</per-minute></metronome></direction-type><sound tempo=\"")
                            .append(info.tempo).append("\"/>");
                    xml.append("</direction>\n");
                }
            }
            int groupEnd = -1;
            for (int i = begin; i < end; i++) {
                int[] n = notes[i];
                int ticks = n[1];
                boolean startTriplet = triplet(ticks) && i > groupEnd && i + 2 < end &&
                        notes[i+1][1] == ticks && notes[i+2][1] == ticks;
                if (startTriplet) groupEnd = i + 2;
                boolean before = i > 0 && notes[i-1][4] == 1, after = i+1 < notes.length && n[4] == 1;
                xml.append("<note>");
                if (n[0] == 0) xml.append("<rest/>");
                else {
                    int pc = n[0] % 12, step = 0;
                    while (step < 6 && NATURAL[step+1] <= pc) step++;
                    if (fifths < 0 && NATURAL[step] != pc) step++;
                    int alter = pc - NATURAL[step];
                    xml.append("<pitch><step>").append(STEPS.charAt(step)).append("</step>");
                    if (alter != 0) xml.append("<alter>").append(alter).append("</alter>");
                    xml.append("<octave>").append(n[0]/12-1).append("</octave></pitch>");
                }
                boolean tieIn=ties!=null&&i>0&&ties[i-1],tieOut=ties!=null&&ties[i];
                xml.append("<duration>").append(ticks).append("</duration>");
                if(tieIn)xml.append("<tie type=\"stop\"/>");
                if(tieOut)xml.append("<tie type=\"start\"/>");
                xml.append("<type>")
                        .append(TYPE[Arrays.binarySearch(LENGTH,ticks)]).append("</type>");
                if (dotted(ticks)) xml.append("<dot/>");
                if (triplet(ticks)) xml.append("<time-modification><actual-notes>3</actual-notes><normal-notes>2</normal-notes></time-modification>");
                boolean left=i>begin&&links[i-1],right=i+1<end&&links[i];
                if(left||right){
                    beam(xml,1,left,right);
                    if(ticks<=3){
                        boolean left2=left&&notes[i-1][1]<=3,right2=right&&notes[i+1][1]<=3;
                        if(left2||right2)beam(xml,2,left2,right2);
                        else xml.append("<beam number=\"2\">").append(left?"backward hook":"forward hook").append("</beam>");
                    }
                }
                boolean tech = n[2] != 0 || n[3] >= 0 || n[5] != 0 || n[6] != 0;
                if (tech || before != after || startTriplet || i == groupEnd || tieIn || tieOut) {
                    xml.append("<notations>");
                    if(tieIn)xml.append("<tied type=\"stop\"/>");
                    if(tieOut)xml.append("<tied type=\"start\"/>");
                    if (before != after) xml.append(after ? "<slur type=\"start\"/>" : "<slur type=\"stop\"/>");
                    if (startTriplet || i == groupEnd) xml.append(startTriplet ? "<tuplet type=\"start\"/>" : "<tuplet type=\"stop\"/>");
                    if (tech) {
                        xml.append("<technical>");
                        if (n[2] != 0) xml.append(n[2] == 1 ? "<down-bow/>" : "<up-bow/>");
                        if (n[3] >= 0) xml.append("<fingering>").append(n[3]).append("</fingering>");
                        if (n[5] != 0) xml.append("<other-technical>").append(POSITION).append(n[5]).append("</other-technical>");
                        if (n[6] != 0) xml.append("<other-technical>").append(REGION).append(n[6]).append("</other-technical>");
                        xml.append("</technical>");
                    }
                    xml.append("</notations>");
                }
                xml.append("</note>\n");
            }
            xml.append("</measure>\n");
            begin = end;
        }
        xml.append("</part></score-partwise>\n");
        byte[] bytes=xml.toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>MAX_XML)throw new IOException(tr("乐谱 XML 不能超过 4 MiB", "Score XML cannot exceed 4 MiB."));
        if(compressed)writeArchive(out,bytes);else out.write(bytes);
        out.flush();
    }

    private static boolean present(String s){return s!=null&&!s.isEmpty();}
    private static String escape(String text)throws IOException{
        if(text.length()>512)throw new IOException(tr("乐谱资料单项超过 512 字符", "A score metadata field exceeds 512 characters."));
        for(int i=0;i<text.length();){
            int ch=text.codePointAt(i);
            if((ch<32&&ch!=9&&ch!=10&&ch!=13)||(ch>=0xd800&&ch<=0xdfff)||ch==0xfffe||ch==0xffff)
                throw new IOException(tr("乐谱资料包含无效 XML 字符", "Score metadata contains invalid XML characters."));
            i+=Character.charCount(ch);
        }
        return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");
    }

    private static void writeArchive(OutputStream out,byte[] score)throws IOException{
        // MXL 4: the first member is an uncompressed, BOM-free media type.
        // Closing the ZIP must release its deflater without closing the caller's stream.
        try(ZipOutputStream zip=new ZipOutputStream(new FilterOutputStream(out){
            @Override public void write(byte[] b,int off,int length)throws IOException{out.write(b,off,length);}
            @Override public void close()throws IOException{flush();}
        })){
            byte[] media="application/vnd.recordare.musicxml".getBytes(StandardCharsets.US_ASCII);
            CRC32 crc=new CRC32();crc.update(media);
            ZipEntry mime=new ZipEntry("mimetype");mime.setMethod(ZipEntry.STORED);
            mime.setSize(media.length);mime.setCompressedSize(media.length);mime.setCrc(crc.getValue());
            zip.putNextEntry(mime);zip.write(media);zip.closeEntry();
            String manifest="<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<container><rootfiles>"
                    +"<rootfile full-path=\"score.musicxml\" media-type=\"application/vnd.recordare.musicxml+xml\"/>"
                    +"</rootfiles></container>";
            zip.putNextEntry(new ZipEntry("META-INF/container.xml"));
            zip.write(manifest.getBytes(StandardCharsets.UTF_8));zip.closeEntry();
            zip.putNextEntry(new ZipEntry("score.musicxml"));zip.write(score);zip.closeEntry();
        }
    }

    private static void beam(StringBuilder xml,int level,boolean left,boolean right){
        xml.append("<beam number=\"").append(level).append("\">")
            .append(left?(right?"continue":"end"):"begin").append("</beam>");
    }

    static final class Parts {
        final List<String> ids=new ArrayList<>();
        final List<List<Node>> measures=new ArrayList<>();
        final String[] names;
        int timewiseCount;
        private static void checkCount(int count)throws IOException{
            if(count>64)throw new IOException(tr("乐谱最多支持 64 个分谱", "Scores with more than 64 parts are unsupported."));
        }
        Parts(Node root)throws IOException{
            Map<String,String> labels=new HashMap<>();
            int declarations=0;
            for(Node n:root.child("part-list").children)if(n.name.equals("score-part")){
                checkCount(++declarations);
                if(present(n.id)&&present(n.text("part-name")))labels.put(n.id,n.text("part-name"));
            }
            if(root.name.equals("score-partwise")){
                for(Node p:root.children)if(p.name.equals("part")){
                    checkCount(ids.size()+1);
                    ids.add(present(p.id)?p.id:"P"+(ids.size()+1));measures.add(p.children);
                }
            }else{
                // A timewise score can change the order of its parts at each
                // measure. Use their IDs rather than joining by column index.
                Map<String,Integer> indices=new HashMap<>();
                for(Node m:root.children)if(m.name.equals("measure")){
                    timewiseCount++;int column=0;
                    for(Node p:m.children)if(p.name.equals("part")){
                        checkCount(++column);
                        String id=present(p.id)?p.id:"P"+column;
                        Integer index=indices.get(id);
                        if(index==null){
                            index=ids.size();checkCount(index+1);ids.add(id);indices.put(id,index);
                            measures.add(new ArrayList<>());
                        }
                        Node bar=new Node("measure");bar.children=p.children;bar.number=m.number;bar.implicit=m.implicit;bar.ordinal=timewiseCount;
                        measures.get(index).add(bar);
                    }
                }
            }
            names=new String[ids.size()];
            for(int i=0;i<names.length;i++){
                String id=ids.get(i),label=labels.getOrDefault(id,id);
                names[i]=label.length()<=512?label:label.substring(0,Character.isHighSurrogate(label.charAt(511))?511:512);
            }
        }
    }

    static final class Importer {
        final Song song = new Song();
        final ArrayList<int[]> rows = new ArrayList<>();
        final Set<String> warnings = new LinkedHashSet<>(), slurs = new HashSet<>();
        final int[] boundaries=new int[MAX_NOTES],joins=new int[MAX_NOTES];
        final boolean[] ties=new boolean[MAX_NOTES];
        boolean tieOpen;
        double originalPitch,tiePitch;
        double divisions=1;
        int soundTempo,metronomeTempo;
        String voice = "", staff = "";
        boolean backedUp;

        private String metadata(String s){
            if(s.length()<=512)return s;
            warnings.add(tr("过长的谱头文字已截短", "Long score metadata was shortened"));
            return s.substring(0,Character.isHighSurrogate(s.charAt(511))?511:512);
        }
        private void header(Node root)throws IOException{
            Node work=root.child("work");
            song.title=work.text("work-title");song.opus=metadata(work.text("work-number"));
            song.movement=metadata(root.text("movement-title"));
            if(song.title.isEmpty())song.title=root.text("movement-title");
            String unnamed="";
            for(Node n:root.child("identification").children)if(n.name.equals("creator")&&present(n.value)){
                if("composer".equalsIgnoreCase(n.type)){
                    if(song.composer.isEmpty())song.composer=metadata(n.value);
                    else warnings.add(tr("仅保留第一位作曲家","Only the first composer was retained"));
                }else if(!present(n.type)&&unnamed.isEmpty())unnamed=n.value;
                else warnings.add(tr("部分署名未导入","Some credits were omitted"));
            }
            for(Node n:root.children)if(n.name.equals("credit")){
                String type=n.text("credit-type"),words=n.text("credit-words");
                if("title".equalsIgnoreCase(type)&&song.title.isEmpty())song.title=words;
                if("composer".equalsIgnoreCase(type)&&song.composer.isEmpty())song.composer=metadata(words);
            }
            if(song.composer.isEmpty())song.composer=metadata(unnamed);
            if (song.title.length() > 512) throw new IOException(tr("曲名超过 512 字符", "The title exceeds 512 characters."));
            if(root.has("movement-number")||work.has("opus"))warnings.add(tr("乐章编号或外部作品链接未导入", "Movement number or external opus link omitted"));
        }
        private void tempoLoss(){warnings.add(tr("多处速度标记仅保留一个速度", "Multiple tempo markings reduced to a single tempo"));}
        private void expressionLoss(){warnings.add(tr("部分力度、表情或演奏指示未导入", "Some dynamics, expressions or directions were omitted"));}
        private void tempo(String text,double factor,boolean sound){
            double bpm=0;
            try{if(present(text))bpm=Double.parseDouble(text)*factor;}catch(NumberFormatException ignored){}
            if(!(bpm>=.5&&bpm<=Integer.MAX_VALUE)){
                warnings.add(tr("无法换算的速度标记已忽略", "An unsupported tempo marking was ignored"));return;
            }
            int value=(int)Math.round(bpm);
            if((soundTempo>0&&value!=soundTempo)||(metronomeTempo>0&&value!=metronomeTempo))tempoLoss();
            if(sound&&soundTempo==0)soundTempo=value;
            if(!sound&&metronomeTempo==0)metronomeTempo=value;
        }
        void sound(Node n){
            if(n.tempo!=null)tempo(n.tempo,1,true);
            if(n.extraSound||!n.children.isEmpty())expressionLoss();
        }
        private void metronome(Node n){
            double factor;
            switch(n.text("beat-unit")){
                case "breve":factor=8;break;
                case "whole":factor=4;break;
                case "half":factor=2;break;
                case "quarter":factor=1;break;
                case "eighth":factor=.5;break;
                case "16th":factor=.25;break;
                case "32nd":factor=.125;break;
                case "64th":factor=.0625;break;
                default:factor=0;
            }
            double dot=factor;
            for(Node child:n.children)if(child.name.equals("beat-unit-dot")){dot*=.5;factor+=dot;}
            tempo(n.text("per-minute"),factor,false);
        }
        void direction(Node n){
            for(Node item:n.children){
                if(item.name.equals("sound"))sound(item);
                if(!item.name.equals("direction-type"))continue;
                for(Node mark:item.children)switch(mark.name){
                    case "metronome":metronome(mark);break;
                    case "words":
                        if(!present(mark.value))break;
                        if(song.tempoText.isEmpty()&&(rows.isEmpty()||n.child("sound").tempo!=null||item.has("metronome")))
                            song.tempoText=metadata(mark.value);
                        else if(!song.tempoText.equals(mark.value))expressionLoss();
                        break;
                    default:expressionLoss();
                }
            }
        }
        Song convert(Node root,Parts parts,int index) throws IOException {
            return convert(root,parts,index,false);
        }
        Song convert(Node root,Parts parts,int index,boolean duet) throws IOException {
            song.partIndex=index;song.partNames=parts.names;
            if(!duet&&parts.names.length>1)warnings.add(tr("多乐器：仅导入第 "+(index+1)+" 个分谱", "Multiple instruments: only part "+(index+1)+" imported"));
            List<Node> selected=parts.measures.get(index);
            if(parts.timewiseCount>selected.size())warnings.add(tr("部分小节缺失所选分谱", "Some measures lack the selected part"));
            header(root);
            for(Node measure:selected)if(measure.name.equals("measure")){
                int measureStart=rows.size();
                backedUp = false;
                for (Node item : measure.children) {
                    switch (item.name) {
                        case "attributes": attributes(item); break;
                        case "backup": backedUp = true; warnings.add(tr("多声部仅取首声部", "Only the first voice was imported")); break;
                        case "forward":
                        case "note": note(item); break;
                        case "sound": sound(item);break;
                        case "direction": direction(item);break;
                        case "barline":
                            if(item.has("repeat")||item.has("ending"))warnings.add(tr("未展开反复记号", "Repeats were not expanded"));
                            if(item.has("fermata")||item.has("segno")||item.has("coda"))expressionLoss();
                            break;
                        case "print":break; // reflowed according to the screen width
                        default: expressionLoss();
                    }
                }
                if(measureStart>0&&measureStart<rows.size())boundaries[measureStart]=1;
                // Preserve intentionally merged / overfull measures; a later
                // explicit rebuild in the editor can restore metric divisions.
                int length=song.beats*48/song.unit,used=0;
                for(int j=measureStart;j<rows.size();j++){
                    if(used>=length){boundaries[j]=-1;used%=length;}
                    used+=rows.get(j)[1];
                }
            }
            if (rows.isEmpty()) throw new IOException(tr("所选分谱没有可导入的单音或休止符", "No supported notes or rests were found in the selected part."));
            if (!slurs.isEmpty()) warnings.add(tr("连弓未闭合", "Unclosed slur"));
            rows.get(rows.size()-1)[4] = 0;
            if(tieOpen)tieLoss();
            song.ties=Arrays.copyOf(ties,rows.size());
            song.tempo=soundTempo>0?soundTempo:metronomeTempo;
            song.boundaries=Arrays.copyOf(boundaries,rows.size());
            song.joins=Arrays.copyOf(joins,rows.size());
            song.notes = rows.toArray(new int[rows.size()][]);
            song.warning = String.join(tr("；", "; "), warnings);
            return song;
        }

        void attributes(Node a) throws IOException {
            if(a.has("divisions"))divisions=positive(a.text("divisions"),"divisions");
            if(a.has("clef")&&(!a.child("clef").text("sign").equals("G")||a.child("clef").has("clef-octave-change")
                    ||(a.child("clef").has("line")&&!a.child("clef").text("line").equals("2"))))
                warnings.add(tr("已改用高音谱号", "Notation converted to treble clef"));
            if(a.has("measure-style")||a.has("staff-details"))expressionLoss();
            if (a.has("transpose")) warnings.add(tr("移调乐器按记谱音导入", "Transposing instruments use written pitch"));
            if (a.has("key")) {
                Node key = a.child("key");
                int fifths = key.integer("fifths", 0);
                if (!key.has("fifths") || Math.abs((long)fifths) > 7) warnings.add(tr("不支持该调号，保留原调号", "Unsupported key signature; kept the previous key"));
                else if (rows.isEmpty()) song.fifths = fifths;
                else if (song.fifths != fifths) warnings.add(tr("中途变调仅保留初始调号", "Only the initial key signature was kept"));
            }
            if (a.has("time")) {
                Node t = a.child("time");
                int groups=0;for(Node child:t.children)if(child.name.equals("beats"))groups++;
                if (groups>1 || t.text("beats").contains("+") || t.has("senza-misura")) {
                    warnings.add(tr("不支持复合或自由拍号，沿用原拍号", "Unsupported additive or free meter; kept the previous time signature")); return;
                }
                int beats = t.integer("beats", 0), unit = t.integer("beat-type", 0);
                if (!meter(beats, unit)) warnings.add(tr("不支持该拍号，沿用原拍号", "Unsupported time signature; kept the previous one"));
                else if (rows.isEmpty()) { song.beats = beats; song.unit = unit; }
                else if (song.beats != beats || song.unit != unit) warnings.add(tr("中途变拍仅保留初始拍号", "Only the initial time signature was kept"));
            }
        }

        static double positive(String text,String field)throws IOException{
            try{
                double v=Double.parseDouble(text);
                if(v>0&&v<=Integer.MAX_VALUE)return v;
            }catch(NumberFormatException ignored){}
            throw new IOException(field+tr(" 必须为正数", " must be positive."));
        }
        private void tieLoss(){
            warnings.add(tr("不完整、跨休止或不同音高的延音线已忽略", "Incomplete, resting or mismatched ties were ignored"));
        }
        static final int START=1,STOP=2;
        int tieType(Node mark){
            if("start".equals(mark.type))return START;
            if("stop".equals(mark.type))return STOP;
            if("continue".equals(mark.type))return START|STOP;
            tieLoss();return 0;
        }
        private void tie(int marks,int midi){
            // A note often includes both the playback <tie> and engraving
            // <tied>. Use their union once; stop+start forms a chain, not a slur.
            int i=rows.size();boolean stop=(marks&STOP)!=0;
            // Compare before range clamping / rounding: two different low notes
            // must not become a sustained G3 merely because both hit the limit.
            if(tieOpen&&stop&&midi>0&&originalPitch==tiePitch)ties[i-1]=true;
            else if(tieOpen||stop)tieLoss();
            tieOpen=(marks&START)!=0&&midi>0;
            tiePitch=originalPitch;
            if(midi==0&&marks!=0)tieLoss();
        }
        void note(Node n) throws IOException {
            if (n.has("chord")) { warnings.add(tr("和弦仅保留首音", "Only the first note of each chord was kept")); return; }
            if (n.has("grace")) { warnings.add(tr("已跳过倚音", "Grace notes were skipped")); return; }
            if (n.has("unpitched")) { warnings.add(tr("已跳过无固定音高的音符", "Unpitched notes were skipped")); return; }
            String v = n.text("voice"), s = n.text("staff");
            if (backedUp || (!voice.isEmpty() && !v.isEmpty() && !voice.equals(v)) ||
                    (!staff.isEmpty() && !s.isEmpty() && !staff.equals(s))) {
                warnings.add(tr("多声部仅取首声部", "Only the first voice was imported")); return;
            }
            if (!v.isEmpty()) voice = v;
            if (!s.isEmpty()) staff = s;
            boolean rest = n.has("rest") || n.name.equals("forward");
            int midi = rest ? 0 : pitch(n);
            if(n.has("lyric"))warnings.add(tr("歌词未导入", "Lyrics were omitted"));
            if(n.has("cue")||n.has("notehead")||n.has("play")||n.has("listen"))expressionLoss();
            if(n.name.equals("forward"))warnings.add(tr("时间偏移按休止符处理", "Forward offsets were converted to rests"));
            int ticks = duration(n);
            int[] row = {midi,ticks,0,-1,0,0,0};
            int marks=0;
            for(Node item:n.children)if(item.name.equals("tie"))marks|=tieType(item);
            for (Node ns : n.children) if (ns.name.equals("notations")) {
                for (Node mark : ns.children) {
                    switch (mark.name) {
                        case "technical": technical(mark, row); break;
                        case "slur":
                            String id = mark.number == null ? "1" : mark.number;
                            if ("start".equals(mark.type)) slurs.add(id);
                            if ("stop".equals(mark.type) && !slurs.remove(id)) warnings.add(tr("连弓起点缺失", "Missing slur start"));
                            if (slurs.size() > 1) warnings.add(tr("多层连弓已合并", "Overlapping slurs were merged"));
                            break;
                        case "tuplet": break;
                        case "tied":marks|=tieType(mark);break;
                        default: warnings.add(tr("部分演奏记号未导入", "Some playing techniques were not imported"));
                    }
                }
            }
            tie(marks,midi);
            if(!slurs.isEmpty()){
                if(rest)warnings.add(tr("跨休止符的连弓已断开", "Slurs across rests were broken"));
                else row[4]=1;
            }
            if (rows.size() >= MAX_NOTES) throw new IOException(tr("单曲最多 ", "Each score is limited to ") + MAX_NOTES + tr(" 个音符", " notes."));
            for(Node b:n.children)if(b.name.equals("beam")){
                if(b.number!=null&&!b.number.equals("1")){
                    if(!b.number.equals("2"))warnings.add(tr("复杂符梁已简化","Complex beams were simplified"));
                    continue;
                }
                int i=rows.size();
                if(b.value.equals("begin")||b.value.equals("continue"))joins[i]=1;
                else if(b.value.equals("end"))joins[i]=-1;
                else warnings.add(tr("复杂符梁已简化","Complex beams were simplified"));
                if(i>0&&b.value.equals("begin"))joins[i-1]=-1;
            }
            rows.add(row);
        }

        int pitch(Node note)throws IOException {
            int midi=rawPitch(note);
            if (midi < 55 || midi > 96) warnings.add(tr("超出 G3–C7 的音已移至音域边界", "Pitches outside G3–C7 were moved to the nearest limit"));
            return Math.max(55, Math.min(96, midi));
        }
        int rawPitch(Node note) throws IOException {
            Node p=note.child("pitch");
            int step = STEPS.indexOf(p.text("step").toUpperCase(Locale.ROOT));
            int octave = p.integer("octave", -1);
            if (p.text("step").length() != 1 || step < 0 || octave < 0 || octave > 9)
                throw new IOException(tr("第 ", "Note ") + (rows.size()+1) + tr(" 音缺少有效的 step 或 octave", ": missing or invalid step or octave."));
            double alter = 0;
            if (p.has("alter")) {
                try { alter = Double.parseDouble(p.text("alter")); }
                catch (NumberFormatException e) { throw new IOException(tr("无法解析变音 alter", "Cannot parse the alter value."), e); }
                if (!(alter >= -4 && alter <= 4)) throw new IOException(tr("无效变音 alter", "Invalid alter value."));
                if (alter != Math.round(alter)) warnings.add(tr("微分音近似到半音", "Microtones were rounded to the nearest semitone"));
            }
            else if(note.has("accidental")){
                // Some OMR outputs supply a displayed sign but omit pitch/alter.
                // Never apply the key a second time to standards-compliant pitches.
                switch(note.text("accidental")){
                    case "sharp":alter=1;break;
                    case "flat":alter=-1;break;
                    case "double-sharp":case "sharp-sharp":alter=2;break;
                    case "flat-flat":alter=-2;break;
                    case "natural":break;
                    default:expressionLoss();
                }
                if(alter!=0)warnings.add(tr("部分变音根据临时记号推算，请核对", "Some pitches inferred from displayed accidentals; please check"));
            }
            originalPitch=(octave+1)*12+NATURAL[step]+alter;
            return (int)Math.round(originalPitch);
        }

        double exactDuration(Node n) throws IOException {
            Node mod = n.child("time-modification");
            int actual = mod.integer("actual-notes", 1), normal = mod.integer("normal-notes", 1);
            if (actual <= 0 || normal <= 0) throw new IOException(tr("无效连音比例", "Invalid tuplet ratio."));
            if (mod != EMPTY && (actual != 3 || normal != 2)) warnings.add(tr("仅支持标准三连音", "Only standard triplets are supported"));
            double exact;
            if (n.has("duration")) exact=positive(n.text("duration"),"duration")*12.0/divisions;
            else if (n.has("rest") && !n.has("type")) exact = song.beats * 48.0 / song.unit;
            else {
                switch (n.text("type")) {
                    case "whole": exact = 48; break;
                    case "half": exact = 24; break;
                    case "quarter": exact = 12; break;
                    case "eighth": exact = 6; break;
                    case "16th": exact = 3; break;
                    case "32nd": exact = 1.5; break;
                    default: throw new IOException(tr("第 ", "Note ") + (rows.size()+1) + tr(" 音缺少有效时值", ": missing or invalid duration."));
                }
                double dot=exact;
                for(Node child:n.children)if(child.name.equals("dot")){dot*=.5;exact+=dot;}
                exact *= (double)normal / actual;
            }
            if (!Double.isFinite(exact)||exact <= 0) throw new IOException(tr("时值 duration 必须为正数", "duration must be positive."));
            return exact;
        }
        int duration(Node n)throws IOException{
            double exact=exactDuration(n);
            int nearest = LENGTH[0];
            for (int len : LENGTH) if (Math.abs(len-exact) < Math.abs(nearest-exact)) nearest = len;
            if (exact != nearest) warnings.add(tr("部分时值已近似到支持的长度", "Some durations were rounded to supported values"));
            return nearest;
        }

        void technical(Node technical, int[] row) {
            for (Node mark : technical.children) {
                switch (mark.name) {
                    case "down-bow": row[2] = 1; break;
                    case "up-bow": row[2] = -1; break;
                    case "fingering":
                        if (mark.value.matches("[0-4]") && row[3] == -1) row[3] = Integer.parseInt(mark.value);
                        else warnings.add(tr("已忽略复杂指法", "Complex fingerings were ignored"));
                        break;
                    case "other-technical":
                        if (mark.value.matches(POSITION + "[1-7]")) row[5] = Integer.parseInt(mark.value.substring(POSITION.length()));
                        else if (mark.value.matches(REGION + "[1-6]")) row[6] = Integer.parseInt(mark.value.substring(REGION.length()));
                        else warnings.add(tr("部分演奏记号未导入", "Some playing techniques were not imported"));
                        break;
                    default: warnings.add(tr("部分演奏记号未导入", "Some playing techniques were not imported"));
                }
            }
        }
    }
}
