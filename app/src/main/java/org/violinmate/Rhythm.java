package org.violinmate;

/** One shared measure clock for scan accidentals, playback notation and XML.
 * A printed barline resets the clock, so a pickup or one uncertain duration
 * cannot displace all later bars. A missing line falls back to the meter. */
final class Rhythm {
    private Rhythm(){}
    static int[] bars(int[] ticks,int[] boundaries,int length){
        int[] result=new int[ticks.length];
        long elapsed=0;int bar=0;
        for(int i=0;i<ticks.length;i++){
            if(i>0&&boundaries[i]>0){bar++;elapsed=0;}
            else if(i>0&&elapsed>=length){
                // Avoid an artificial one-note measure immediately before an
                // observed boundary if the reader overestimated one duration.
                long remaining=0;
                int j=i;
                while(j<ticks.length&&boundaries[j]<=0&&remaining<=length/3){
                    remaining+=ticks[j++];
                }
                boolean near=j<ticks.length&&boundaries[j]>0&&remaining+elapsed-length<=length/3;
                if(!near){
                    if(boundaries[i]>=0)bar++;
                    elapsed%=length;
                }
            }
            result[i]=bar;elapsed+=ticks[i];
        }
        return result;
    }
    static boolean shortNote(int ticks){return ticks==2||ticks==3||ticks==4||ticks==6||ticks==9;}
    /** Default groups when no beam could be read. Four eighths per half-bar
     * in common time, four sixteenths per beat, dotted beats in compound time. */
    static boolean connect(int beats,int unit,long offset,int ticks,int next,int join){
        if(!shortNote(ticks)||!shortNote(next))return false;
        if(join!=0)return join>0;
        boolean triplet=ticks==2||ticks==4;
        if(triplet!=(next==2||next==4))return false;
        int group;
        if(triplet)group=3*ticks;
        else if(unit>=8&&beats>=6&&beats%3==0)group=144/unit;
        else if(unit==4&&beats==4&&ticks>=6&&next>=6)group=24;
        else if(unit==8)group=12;
        else group=Math.min(ticks<=3||next<=3?12:24,48/unit);
        return offset/group==(offset+ticks)/group;
    }
}
