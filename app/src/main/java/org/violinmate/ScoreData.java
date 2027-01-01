package org.violinmate;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;

/** Single-voice timeline. Interchange rows never expose mutable internal state. */
final class ScoreData {
    static final int QUARTER = 12;
    static final int[] NORMAL = {3,6,12,18,24,36,48};
    static final int[] TRIPLE = {2,4,8,16,32};
    static final String[] REGIONS = {"", "全弓", "上半", "下半", "弓尖", "弓中", "弓根"};
    static final String[] POSITIONS = {"", "I", "II", "III", "IV", "V", "VI", "VII"};
    static int bound(int n,int low,int high) { return Math.max(low,Math.min(high,n)); }

    static final class Note {
        int pitch, ticks=QUARTER, bow, finger=-1, position, region, resume=69;
        // Local-only scan anchors survive insertion, deletion, undo and session restore.
        int photo=-1, source=-1;
        boolean slur,tie;
        // Explicit boundaries from the page are independent of bowing slurs.
        boolean beamNext;
        int boundary; // before note: +1 printed/forced, -1 suppressed, 0 automatic
        int join; // 1 = join, -1 = break, 0 = group according to the meter
        // Recomputed each time the pitch, meter or duration changes.
        int bar, step, accidental;
        Note(int midi) { pitch = midi==0 ? 0 : bound(midi,1,127); }
        Note(int[] row) {
            this(row[0]);
            if(row.length>1 && row[1]>0) ticks=row[1];
            if(row.length>2) bow=bound(row[2],-1,1);
            if(row.length>3) finger=bound(row[3],-1,4);
            if(row.length>4) slur=row[4]==1;
            if(row.length>5) position=bound(row[5],0,7);
            if(row.length>6) region=bound(row[6],0,6);
            if(row.length>7) resume=bound(row[7],1,127);
            if(row.length>9){photo=row[8];source=row[9];}
            if(row.length>11){boundary=bound(row[10],-1,1);join=bound(row[11],-1,1);}
            if(row.length>12)tie=row[12]==1;
        }
        int[] row() { return new int[]{pitch,ticks,bow,finger,slur?1:0,position,region}; }
        boolean triplet() { return ticks==2||ticks==4||ticks==8||ticks==16||ticks==32; }
        boolean dotted() { return ticks==9||ticks==18||ticks==36; }
        int base() { return triplet()? ticks*3/2 : dotted()? ticks*2/3 : ticks; }
        void duration(int direction) {
            int[] lengths=triplet()?TRIPLE:NORMAL;
            if(direction<0) {
                for(int i=lengths.length-1;i>=0;i--) if(lengths[i]<ticks){ ticks=lengths[i]; return; }
            } else {
                for(int length:lengths) if(length>ticks){ ticks=length; return; }
            }
        }
    }

    // Strokes are anchored to a note and staff, not device pixels or page numbers.
    static final class Stroke {
        int anchor;
        final ArrayList<Float> xy=new ArrayList<>();
        Stroke(int anchor) { this.anchor=anchor; }
        void add(float dx,float dy) {
            int k=xy.size();
            if(k>0 && Math.abs(xy.get(k-2)-dx)+Math.abs(xy.get(k-1)-dy)<0.9f) return;
            xy.add(dx); xy.add(dy);
        }
    }
    final ArrayList<Note> notes=new ArrayList<>();
    final ArrayList<Stroke> ink=new ArrayList<>();
    int beats=4,unit=4,fifths;
    String movement="",tempoText="";
    int duetPart=-1; // lead index in the retained MusicXML; -1 means no linked accompaniment
    int sourceTempo; // MusicXML tempo is always in quarters/minute
    void writeXml(java.io.OutputStream out,String title,String composer,String opus,int practiceBpm,boolean compressed)throws java.io.IOException{
        MusicXml.Song meta=new MusicXml.Song();meta.composer=composer;meta.opus=opus;
        meta.movement=movement;meta.tempoText=tempoText;
        meta.tempo=sourceTempo>0?sourceTempo:(int)Math.round(practiceBpm*4.0/unit);
        int size=notes.size();int[][] rows=new int[size][];int[] bars=new int[size];
        boolean[] beams=new boolean[size];meta.ties=new boolean[size];
        for(int i=0;i<size;i++){
            Note n=notes.get(i);rows[i]=n.row();bars[i]=n.bar;beams[i]=n.beamNext;meta.ties[i]=n.tie;
        }
        MusicXml.write(out,title,rows,beats,unit,fifths,bars,beams,meta,compressed);
    }
    void meter(int b,int u,int f) {
        beats=bound(b,1,64);
        unit=(u==1||u==2||u==4||u==8||u==16)?u:4;
        fifths=bound(f,-7,7);
    }
    int last() { return notes.size()-1; }
    int clamp(int n) { return bound(n,0,last()); }
    boolean playablePair(int i) {
        return i>=0 && i<last() && notes.get(i).pitch!=0 && notes.get(i+1).pitch!=0;
    }
    void autoBow(int from,int to) {
        int dir=1;
        for(int i=from;i<=to;i++) {
            Note n=notes.get(i);
            if(n.pitch!=0) { if(n.bow!=0)dir=n.bow; break; }
        }
        for(int i=from;i<=to;i++) {
            Note n=notes.get(i);
            if(n.pitch==0 || (i>0 && notes.get(i-1).slur)) n.bow=0;
            else { n.bow=dir; dir=-dir; }
        }
    }

    private static final int[] NATURAL={0,2,4,5,7,9,11};
    private static final int[] SHARP_ORDER={3,0,4,1,5,2,6};
    // One staff step is one letter name, with the current key signature applied.
    int atStep(int step){
        int degree=step+37;
        int letter=Math.floorMod(degree,7);
        int pitch=12*Math.floorDiv(degree,7)+NATURAL[letter];
        for(int i=0;i<Math.abs(fifths);i++){
            if(SHARP_ORDER[fifths<0?6-i:i]==letter)pitch+=Integer.signum(fifths);
        }
        return bound(pitch,1,127);
    }
    /** Prefer spellings in the current key. 0 means no sign, 2 is a natural. */
    void prepare() {
        if(notes.isEmpty()) notes.add(new Note(69));
        int[] key=new int[7], alters=new int[84];
        for(int i=0;i<Math.abs(fifths);i++)key[SHARP_ORDER[fifths<0?6-i:i]]=Integer.signum(fifths);
        int[] times=new int[notes.size()],lines=new int[notes.size()];
        for(int i=0;i<notes.size();i++){
            Note n=notes.get(i);times[i]=n.ticks;lines[i]=n.boundary;
        }
        int[] bars=Rhythm.bars(times,lines,beats*48/unit);
        int bar=-1;long offset=0;
        for(int i=0;i<notes.size();i++) {
            Note n=notes.get(i);
            n.bar=bars[i];
            if(n.bar!=bar)offset=0;
            n.beamNext=playablePair(i)&&bars[i+1]==n.bar&&Rhythm.connect(beats,unit,offset,n.ticks,times[i+1],n.join);
            offset+=n.ticks;
            if(!playablePair(i))n.slur=false;
            if(!playablePair(i)||n.pitch!=notes.get(i+1).pitch)n.tie=false;
            if(n.bar!=bar) {
                for(int j=0;j<alters.length;j++)alters[j]=key[j%7];
                bar=n.bar;
            }
            if(n.pitch==0) { n.step=4; continue; }
            int best=100;
            for(int j=0;j<7;j++) {
                int delta=(n.pitch-NATURAL[j]+13)%12-1;
                if(delta>1) continue;
                int cost=delta==key[j]?0:delta==0?1:delta*Integer.signum(fifths<0?-1:1)>0?2:3;
                if(cost<best) {
                    best=cost;
                    int degree=(n.pitch-delta)/12*7+j;
                    n.step=degree-37; // E4 is bottom staff line
                    n.accidental=delta==alters[degree]?0:delta==0?2:delta;
                }
            }
            if(n.accidental!=0)alters[n.step+37]=n.accidental==2?0:n.accidental;
        }
    }

    String encode() {
        try {
            JSONArray data=new JSONArray(), strokes=new JSONArray();
            for(Note n:notes) {
                JSONArray row=new JSONArray();
                for(int value:n.row())row.put(value);
                row.put(n.resume);
                boolean marked=n.boundary!=0||n.join!=0||n.tie;
                if(n.photo>=0||marked)row.put(n.photo).put(n.source);
                if(marked)row.put(n.boundary).put(n.join);
                if(n.tie)row.put(1);
                data.put(row);
            }
            for(Stroke stroke:ink) {
                JSONArray item=new JSONArray().put(stroke.anchor);
                for(float point:stroke.xy)item.put(Math.round(point*10));
                strokes.put(item);
            }
            JSONObject result=new JSONObject().put("v",2).put("beats",beats).put("unit",unit).put("fifths",fifths)
                    .put("notes",data).put("ink",strokes);
            if(!movement.isEmpty())result.put("movement",movement);
            if(!tempoText.isEmpty())result.put("tempoText",tempoText);
            if(duetPart>=0)result.put("duetPart",duetPart);
            if(sourceTempo>0)result.put("sourceTempo",sourceTempo);
            return result.toString();
        } catch(JSONException impossible) { throw new IllegalStateException(impossible); }
    }
    static ScoreData decode(String data) throws JSONException {
        ScoreData result=new ScoreData();
        if(data.trim().startsWith("[")) {
            // 0.1.x persisted an array with duration measured in eighths and a boolean slur.
            JSONArray legacy=new JSONArray(data);
            for(int i=0;i<legacy.length();i++) {
                JSONArray row=legacy.getJSONArray(i);
                result.notes.add(new Note(new int[]{row.getInt(0),row.getInt(1)*6,row.getInt(2),
                        row.getInt(3),row.getBoolean(4)?1:0}));
            }
        } else {
            JSONObject doc=new JSONObject(data);
            if(doc.getInt("v")!=2)throw new JSONException("Unknown score version");
            result.meter(doc.getInt("beats"),doc.getInt("unit"),doc.getInt("fifths"));
            result.movement=doc.optString("movement","");result.tempoText=doc.optString("tempoText","");
            result.duetPart=doc.optInt("duetPart",-1);
            result.sourceTempo=doc.optInt("sourceTempo",0);
            JSONArray rows=doc.getJSONArray("notes"),strokes=doc.getJSONArray("ink");
            for(int i=0;i<rows.length();i++) {
                JSONArray row=rows.getJSONArray(i);
                int[] values=new int[Math.min(13,row.length())];
                if(values.length==0) throw new JSONException("Empty note");
                for(int j=0;j<values.length;j++)values[j]=row.getInt(j);
                result.notes.add(new Note(values));
            }
            for(int i=0;i<strokes.length();i++) {
                JSONArray item=strokes.getJSONArray(i);
                Stroke s=new Stroke(result.clamp(item.getInt(0)));
                for(int j=1;j+1<item.length();j+=2)s.add(item.getInt(j)/10f,item.getInt(j+1)/10f);
                if(!s.xy.isEmpty())result.ink.add(s);
            }
        }
        if(result.notes.isEmpty())throw new JSONException("Empty score");
        return result;
    }
}
