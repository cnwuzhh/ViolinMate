package org.violinmate;

import java.io.IOException;
import java.util.*;
import org.violinmate.MusicXml.Importer;
import org.violinmate.MusicXml.Node;
import org.violinmate.MusicXml.Parts;
import org.violinmate.MusicXml.Song;
import static org.violinmate.Lang.tr;

/** Strict performance timeline. Never use the lossy solo conversion for the accompaniment. */
final class DuetReader {
    private static final int MAX_BARS=4096,MAX_EVENTS=16384;
    private DuetReader(){}

    // Labels are not always translated, or even present in OMR output. Check MIDI
    // programs and actual staves too. Don't turn every arbitrary pair into a duet.
    private static int instrument(Node root,Parts parts,int index)throws IOException{
        StringBuilder names=new StringBuilder(parts.names[index]);int program=0;
        for(Node part:root.child("part-list").children)if(parts.ids.get(index).equals(part.id)){
            names.append(' ').append(part.text("part-abbreviation")).append(' ').append(part.child("score-instrument").text("instrument-name"));
            try{program=part.child("midi-instrument").integer("midi-program",0);}
            catch(IOException invalid){/* Optional instrument hint, not a musical event. */}
        }
        String label=names.toString().toLowerCase(Locale.ROOT);
        if(label.contains("violin")||label.contains("小提琴")||label.contains("vln")||program==41)return 1;
        if(label.contains("piano")||label.contains("钢琴")||label.contains("鋼琴")||label.contains("pno")||label.contains("klavier")||(program>0&&program<=8))return 2;
        for(Node m:parts.measures.get(index))for(Node n:m.children)
            if("2".equals(n.text("staves"))||"2".equals(n.text("staff")))return 2;
        return 0;
    }

    static Duet read(Node root,Parts parts,int requested)throws IOException{
        if(parts.names.length!=2)return null;
        int a=instrument(root,parts,0),b=instrument(root,parts,1);
        if(a==b)return null;
        int lead=requested==-1?(a==1||b==2?0:1):requested;
        if(parts.ids.get(0).equals(parts.ids.get(1)))throw new IOException(tr("分谱 ID 重复", "Duplicate part ID."));
        int count=Math.max(parts.timewiseCount,Math.max(parts.measures.get(0).size(),parts.measures.get(1).size()));
        if(count==0||count>MAX_BARS)throw new IOException(tr("合练需要 1–4096 个小节", "A duet requires 1–4096 measures."));
        Node[] violin=columns(parts,lead,count),piano=columns(parts,1-lead,count);
        Track v=new Track(true),p=new Track(false);
        SortedSet<Integer> errors=new TreeSet<>();
        int[] bars=new int[count+1];
        String reason="";
        for(int i=0;i<count;i++){
            Node left=violin[i],right=piano[i];
            try{
                if(left==null||right==null||!left.name.equals("measure")||!right.name.equals("measure")
                        ||left.number!=null&&right.number!=null&&!left.number.equals(right.number))
                    throw new IOException(tr("分谱缺少小节或编号不一致", "Missing or mismatched measures."));
                v.meter(left,i);p.meter(right,i);
                if(i==0){
                    if(!v.hasMeter)v.inheritMeter(p);
                    if(!p.hasMeter)p.inheritMeter(v);
                }
                if(v.beats!=p.beats||v.unit!=p.unit)
                    throw new IOException(tr("两个分谱的拍号不同", "The two parts have different meters."));
                int length=v.beats*48/v.unit;
                int vl=v.measure(left,bars[i],i+1,length),pl=p.measure(right,bars[i],i+1,length);
                if(vl!=pl||vl!=length&&!(left.implicit&&right.implicit))throw mismatch();
                bars[i+1]=bars[i]+vl;
            }catch(IOException invalid){
                errors.add(i+1);if(reason.isEmpty())reason=invalid.getMessage();
                bars[i+1]=bars[i]+v.beats*48/v.unit;
                // A malformed bar may leave open starts; don't manufacture a chain of errors.
                p.ties.clear();v.ties.clear();
            }
        }
        if(!p.ties.isEmpty()||!v.ties.isEmpty()){
            for(int[] t:p.ties.values())errors.add(t[1]);
            for(int[] t:v.ties.values())errors.add(t[1]);
            if(reason.isEmpty())reason=tr("延音线未闭合", "Unclosed tie.");
        }
        if(!errors.isEmpty())throw barsError(errors,reason);
        Importer solo=new Importer();solo.song.beats=v.beats;solo.song.unit=v.unit;
        Song song=solo.convert(root,parts,lead,true);
        if(song.tempo==0)song.tempo=p.xml.soundTempo>0?p.xml.soundTempo:p.xml.metronomeTempo;
        if(song.tempoText.isEmpty())song.tempoText=p.xml.song.tempoText;
        // Verify the editable lead is representable, down to each onset. A rounded
        // solo duration or skipped secondary voice must never drift out of sync.
        List<Duet.Event> events=p.events;
        for(int i=0;i<v.events.size();i++){
            Duet.Event e=v.events.get(i);
            if(i>=song.notes.length||song.notes[i][1]!=e.duration||song.notes[i][0]!=e.pitch)
                throw barsError(Collections.singleton(v.barOf.get(i)),tr("主奏分谱无法无损转换为单音练习谱", "Lead cannot be represented as a single-voice practice score."));
            int next=i+1;
            boolean beam=next<song.notes.length&&e.pitch!=0&&song.notes[next][0]!=0&&song.boundaries[next]!=1
                    &&Rhythm.connect(song.beats,song.unit,e.tick-bars[v.barOf.get(i)-1],e.duration,song.notes[next][1],song.joins[i]);
            events.add(new Duet.Event(e.tick,e.duration,e.pitch,2,song.ties[i],song.notes[i][4]!=0,beam));
        }
        if(song.notes.length!=v.events.size())throw mismatch();
        events.sort(Comparator.comparingInt((Duet.Event e)->e.tick).thenComparingInt(e->e.staff));
        return new Duet(song,1-lead,bars,Collections.unmodifiableList(events));
    }
    private static Node[] columns(Parts parts,int index,int count)throws IOException{
        Node[] out=new Node[count];int i=0;
        for(Node m:parts.measures.get(index)){
            int j=m.ordinal==0?i++:m.ordinal-1;
            if(out[j]!=null)throw barsError(Collections.singleton(j+1),tr("重复分谱", "Duplicate part."));
            out[j]=m;
        }
        return out;
    }
    private static IOException mismatch(){return new IOException(tr("时值、休止或声部未对齐", "Durations, rests or voices do not align."));}
    private static IOException barsError(Collection<Integer> bad,String detail){
        StringBuilder text=new StringBuilder();
        for(int i:bad){if(text.length()>112){text.append("…");break;}if(text.length()!=0)text.append(", ");text.append(i);}
        return new IOException(tr("无法合练，请核对第 "+text+" 小节：", "Cannot play duet. Check bars "+text+": ")+detail);
    }
    private static final class Track {
        final boolean lead;
        final Importer xml=new Importer();
        final Map<String,int[]> ties=new HashMap<>();
        final List<Set<String>> slurs=Arrays.asList(new HashSet<>(),new HashSet<>());
        final List<Duet.Event> events=new ArrayList<>();
        final List<Integer> barOf=new ArrayList<>();
        int beats=4,unit=4;
        boolean hasMeter;
        Track(boolean lead){this.lead=lead;}
        void inheritMeter(Track other){beats=other.beats;unit=other.unit;}
        void meter(Node m,int i)throws IOException{
            for(Node a:m.children)if(a.name.equals("attributes"))for(Node time:a.children)if(time.name.equals("time")){
                int b=time.integer("beats",0),u=time.integer("beat-type",0);
                if(!MusicXml.meter(b,u)||(i!=0||hasMeter)&&(beats!=b||unit!=u)||time.children.size()!=2)
                    throw new IOException(tr("合练暂不支持变拍或特殊拍号", "Changing or nonstandard meter is unsupported."));
                beats=b;unit=u;hasMeter=true;
            }
        }
        int measure(Node m,int base,int bar,int length)throws IOException{
            xml.song.beats=beats;xml.song.unit=unit;
            int cursor=0,extent=0,last=-1,lastDuration=0;
            int[] end={0,0};String lastVoice="";
            for(Node n:m.children){
                if(n.name.equals("attributes")){
                    if(n.has("divisions"))xml.divisions=Importer.positive(n.text("divisions"),"divisions");
                    if(n.has("transpose"))throw new IOException(tr("合练暂不支持移调乐器", "Transposing parts are unsupported."));
                    continue;
                }
                if(n.name.equals("direction")){xml.direction(n);continue;}
                if(n.name.equals("sound")){xml.sound(n);continue;}
                boolean forward=n.name.equals("forward"),back=n.name.equals("backup");
                if(!forward&&!back&&!n.name.equals("note"))continue;
                if(n.has("grace"))continue;
                double exact=xml.exactDuration(n);int ticks=(int)Math.round(exact);
                if(ticks<=0||ticks>length||Math.abs(ticks-exact)>1e-7)throw mismatch();
                if(back){
                    if(lead||ticks>cursor)throw mismatch();
                    cursor-=ticks;last=-1;continue;
                }
                int staff=n.integer("staff",1)-1;
                if(staff<0||staff>(lead?0:1))throw mismatch();
                String voice=n.text("voice");if(voice.isEmpty())voice="1";
                if(voice.length()>64||n.has("unpitched")||!forward&&n.has("rest")==n.has("pitch"))throw mismatch();
                boolean chord=n.has("chord"),rest=forward||n.has("rest");
                if(chord&&(lead||rest||last<0||ticks>lastDuration||!voice.equals(lastVoice)))throw mismatch();
                int at=chord?last:cursor;
                if(!chord){last=rest?-1:cursor;lastDuration=ticks;lastVoice=voice;cursor+=ticks;}
                if(cursor>length)throw mismatch();
                extent=Math.max(extent,at+ticks);end[staff]=Math.max(end[staff],at+ticks);
                int pitch=rest?0:xml.rawPitch(n);
                if(!rest&&(pitch<1||pitch>127||pitch!=xml.originalPitch||lead&&(pitch<55||pitch>96)))
                    throw new IOException(tr("音高超出可演奏范围", "Pitch is outside the playable range."));
                int marks=0;boolean beam=false;
                for(Node child:n.children){
                    if(child.name.equals("beam")&&(child.number==null||child.number.equals("1")))beam=child.value.equals("begin")||child.value.equals("continue");
                    if(child.name.equals("tie"))marks|=xml.tieType(child);
                    if(child.name.equals("notations"))for(Node z:child.children){
                        if(z.name.equals("tied"))marks|=xml.tieType(z);
                        if(z.name.equals("slur")){
                            String id=z.number==null?"1":z.number;
                            if("start".equals(z.type))slurs.get(staff).add(id);
                            if("stop".equals(z.type))slurs.get(staff).remove(id);
                        }
                    }
                }
                String key=staff+":"+voice+":"+pitch;
                boolean tie=(marks&Importer.START)!=0,stop=(marks&Importer.STOP)!=0;
                int[] previous=ties.remove(key);
                if(rest&&marks!=0||stop!=(previous!=null)||previous!=null&&previous[0]!=base+at)
                    throw new IOException(tr("延音线两端不匹配", "Mismatched tie endpoints."));
                if(tie)ties.put(key,new int[]{base+at+ticks,bar});
                if(events.size()>=(lead?4096:MAX_EVENTS))throw new IOException(tr("分谱音符数量超限", "Too many notes in the part."));
                events.add(new Duet.Event(base+at,ticks,pitch,lead?2:staff,tie,!rest&&!slurs.get(staff).isEmpty(),beam));
                if(lead)barOf.add(bar);
            }
            if(extent==0||cursor!=extent||end[0]!=0&&end[0]!=extent||end[1]!=0&&end[1]!=extent)throw mismatch();
            return extent;
        }
    }
}
