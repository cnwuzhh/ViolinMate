package org.violinmate;

import java.util.List;

/** Read printed treble staff prefixes in the same deskewed coordinates used
 * for notes. No title OCR or assumptions about where exercises start. */
final class SignatureReader {
    private final byte[] data;
    private final int width,height,cut;
    private final float sx,sy;
    private SignatureReader(byte[] data,int w,int h,int cut,float sx,float sy){
        this.data=data;width=w;height=h;this.cut=cut;this.sx=sx;this.sy=sy;
    }
    static void read(byte[] pixels,int w,int h,int cut,List<Scan.Head> notes,float sx,float sy){
        if(!notes.isEmpty())new SignatureReader(pixels,w,h,cut,sx,sy).inspect(notes);
    }
    private boolean ink(double x,double y){
        int i=(int)Math.round(x),j=(int)Math.round(y);
        return i>=0&&i<width&&j>=0&&j<height&&(data[j*width+i]&255)<=cut;
    }
    // Coarse masks in staff spaces. Ignore the horizontal staff crossings;
    // compare both positive ink and negative counters of the printed digits.
    private static final String[][] MASKS={
        {"0111110","1100011","1100011","1100011","0011100","0111000","1111111","1001110"},
        {"0111110","1100011","0000111","0001110","0001110","0000011","1100011","0111110"},
        {"0011100","0011100","0111100","0111100","1100110","1111111","0001100","0011110"},
        {"0011110","0110011","1100000","1111100","1100011","1100011","1100011","0111110"},
        {"0111110","1100011","1100011","0111110","0111110","1100011","1100011","0111110"}
    };
    private static final int[] DIGITS={2,3,4,6,8};
    private static final double[] Y={.17,.36,.58,.76,1.19,1.36,1.58,1.78};
    private int digit(double center,double top,double gap,double size){
        int best=0,loss=100,runner=100;int[] miss=new int[DIGITS.length];
        for(int row=0;row<8;row++)for(int col=0;col<7;col++){
            boolean black=ink(center+(col-3)*size/7,top+gap*Y[row]);
            for(int d=0;d<miss.length;d++)if(black!=(MASKS[d][row].charAt(col)=='1'))miss[d]++;
        }
        for(int d=0;d<miss.length;d++){
            if(miss[d]<loss){runner=loss;loss=miss[d];best=DIGITS[d];}
            else runner=Math.min(runner,miss[d]);
        }
        if(loss>15||runner==loss)return 0;
        return best;
    }
    private int density(double x,double top,double g){
        int n=0;
        for(double dy:Y){if(ink(x,top+dy*g))n++;if(ink(x,top+(dy+2)*g))n++;}
        return n;
    }
    private void inspect(List<Scan.Head> line){
        Scan.Head first=line.get(0),anchor=first;
        for(Scan.Head head:line)if(head.pitch!=0){anchor=head;break;}
        double x1=anchor.x/sx,g=anchor.gap/sy,top=anchor.bottom/sy-4*g;
        if(g<5)return;
        int left=(int)Math.max(0,Math.max(first.staffStart-2*g,x1-16*g));
        // Estimate the local slope between clef and first note. A few pixels
        // of deskew error can otherwise merge the digit and a staff line.
        double slope=0,best=-1;
        for(int k=-10;k<=10;k++){
            double m=k*.01,sum=0;
            for(int x=left;x<x1;x+=2)for(int j=0;j<5;j++){
                double y=top+(x-x1)*m+g*j;
                if(ink(x,y))sum++;
                if(ink(x,y-.22*g))sum-=.4;
                if(ink(x,y+.22*g))sum-=.4;
            }
            if(sum>best){best=sum;slope=m;}
        }
        int right=(int)(x1-.8*g),beats=0,unit=0;
        double meterX=x1;
        // A time signature occupies two stacked two-space boxes with clear
        // margins. Search from the first note towards the clef.
        for(int pass=0;pass<2&&beats==0;pass++){
            double angle=pass==0?slope:0;
            for(int x=right;x>left;){
                if(density(x,top+(x-x1)*angle,g)<3){x--;continue;}
                int end=x+1;while(x>left&&density(x,top+(x-x1)*angle,g)>=3)x--;
                int span=end-x-1;if(span<.87*g||span>1.97*g)continue;
                double center=(end+x)*.5;
                double origin=top+(center-x1)*angle;
                int margin=0;
                for(int j=-3;j<=3;j++){
                    if(ink(center+j*.16*g,origin-.25*g))margin++;
                    if(ink(center+j*.16*g,origin+4.25*g))margin++;
                }
                if(margin>2)continue;
                int upper=digit(center,origin,g,span),lower=digit(center,origin+g*2,g,span);
                if(upper==0||(lower!=4&&lower!=8&&lower!=2))continue;
                beats=upper;unit=lower;meterX=center;slope=angle;break;
            }
        }
        if(beats>0)PrintedHeading.read(data,width,height,cut,meterX,top+(meterX-x1)*slope,g,first);
        int fifths=beats==0?99:0;
        // Conventional sharp/flat order in treble clef, in half-spaces below F5.
        int[] sharps={0,3,-1,2,5,1,4},flats={4,1,5,2,6,3,7};
        for(int sign:new int[]{1,-1}){
            int[] steps=sign==1?sharps:flats;
            int count=0;
            for(int x=left;x<meterX-(beats==0?1.62:1.12)*g&&count<7;x++){
                if(symbol(x,top+(x-x1)*slope+steps[count]*g*.5,g)==sign){count++;x+=(int)(.78*g);}
            }
            if(count!=0&&(fifths==99||count>Math.abs(fifths)))fifths=count*sign;
        }
        double previous=meterX==x1?left:meterX+g;
        for(Scan.Head n:line){
            n.beats=beats;n.unit=unit;n.fifths=fifths;
            double x=n.x/sx,y=n.y/sy;g=n.gap/sy;
            // Accidentals are centered on the note to their right. A sharp
            // in a key signature is centered on F5, not necessarily that note.
            if(n.pitch>0)for(int i=(int)(x-.90*g);i>=Math.max(x-2.1*g,previous+.72*g);i--){
                int found=symbol(i,y,g);
                if(found!=99){n.accidental=found;break;}
            }
            previous=x;
        }
    }
    private int run(double x,double y,double g){
        int n=0;for(int j=-8;j<=8;j++)if(ink(x,y+j*g*.111))n++;return n;
    }
    private int symbol(double x,double y,double g){
        // A sharp has two parallel stems and two slanted crossbars; its
        // center is open. A natural has asymmetric stems and shorter arms.
        int left=0,right=0;
        for(int k=-1;k<=1;k++){
            left=Math.max(left,run(x-(.23+k*.073)*g,y,g));
            right=Math.max(right,run(x+(.23+k*.073)*g,y,g));
        }
        if(left>=14&&right>=14){
            int bars=0,center=0,outer=0;
            for(int j=-4;j<=4;j++){
                double dx=j*.114;
                for(int sign:new int[]{-1,1})if(ink(x+dx*g,y+g*(sign*.49-dx*.42))){bars++;if(Math.abs(j)>=3)outer++;}
                if(j>=-1&&j<=1)for(int k=-2;k<=2;k++)if(ink(x+dx*g,y+k*.115*g))center++;
            }
            if(center>10)return 99;
            if(bars>=13&&outer>=4)return 1;
            if(bars>=5&&outer<=2){
                boolean up=false,down=false;
                for(double off=.17;off<.36;off+=.035){
                    if(ink(x-off*g,y-1.16*g)&&ink(x-off*g,y-1.02*g)&&!ink(x-off*g,y+1.19*g))up=true;
                    if(ink(x+off*g,y+1.16*g)&&ink(x+off*g,y+1.02*g)&&!ink(x+off*g,y-1.19*g))down=true;
                }
                if(up&&down)return 0;
            }
        }
        // Flat: one long ascender and a descending bowl to its right.
        if(right<=10&&left>=11){
            int stem=0,bowl=0,air=0;
            for(int j=0;j<8;j++){
                if(ink(x-.27*g,y-(.62+.115*j)*g))stem++;
                if(ink(x+(.25-.055*j)*g,y+(.10+.07*j)*g))bowl++;
                if(!ink(x+.22*g,y-(.65+.11*j)*g))air++;
            }
            if(stem>=7&&bowl>=6&&air>=7&&ink(x+.14*g,y-.28*g)&&!ink(x,y+.09*g))return -1;
        }
        return 99;
    }
}
