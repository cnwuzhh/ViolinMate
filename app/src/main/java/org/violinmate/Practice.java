package org.violinmate;

/** Wait for a sustained pitch; a repeated target requires a new attack. */
final class Practice {
    private long since=-1;
    private int held=-1, index=-1;
    void reset(){since=held=index=-1;}
    boolean accept(double midi,int target,int position,long now){
        if(index!=position){index=position;since=-1;}
        if(Math.abs(midi-held)>.5)held=-1;
        if(target==held||Math.abs(midi-target)>.25){since=-1;return false;}
        if(since<0)since=now;
        if(now-since<180)return false;
        held=target;since=-1;return true;
    }
}
