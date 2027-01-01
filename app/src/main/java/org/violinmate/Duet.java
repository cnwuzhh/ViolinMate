package org.violinmate;

import java.util.List;

/** A single immutable performance snapshot. Times are absolute, 12 ticks per quarter. */
final class Duet {
    static final class Event {
        final int tick,duration,pitch,staff;
        final boolean tie,slur,beam;
        // Staff 0 = piano treble, 1 = piano bass, 2 = violin. Pitch 0 is a rest.
        // tie/slur/beam indicate a connection to the following note on this staff.
        Event(int tick,int duration,int pitch,int staff,boolean tie,boolean slur,boolean beam){
            this.tick=tick;this.duration=duration;this.pitch=pitch;this.staff=staff;
            this.tie=tie;this.slur=slur;this.beam=beam;
        }
    }
    final MusicXml.Song violin;
    final int pianoIndex,beats,unit,fifths;
    final int[] bars; // including final exclusive tick
    final List<Event> events; // sorted by start tick, all staves
    Duet(MusicXml.Song violin,int pianoIndex,int[] bars,List<Event> events){
        this.violin=violin;this.pianoIndex=pianoIndex;this.bars=bars;this.events=events;
        beats=violin.beats;unit=violin.unit;fifths=violin.fifths;
    }
    int length(){return bars[bars.length-1];}
    int bar(int tick){int i=java.util.Arrays.binarySearch(bars,tick);return Math.min(bars.length-2,Math.max(0,i<0?-i-2:i));}
}
