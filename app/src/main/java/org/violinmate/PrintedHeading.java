package org.violinmate;

import java.util.*;

/** Small, conservative reader for printed exercise numbers and conventional
 * Italian tempo words, not general text recognition. No network, no model. */
final class PrintedHeading {
    private static final String LETTERS="0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    // 8x8 binary occupancy descriptors from generic bold serif glyphs.
    private static final long[] PATTERNS={
        0x3c66e7e7e7e7663cL, 0x3cfc1c1c1c1c1c7fL, 0xfe8707060c30e1ffL, 0xfe86061e0e0787feL,
        0x0c1c2c6c4cff0c1fL, 0x7e40584e070787fcL, 0x3e62e0fee7e7673eL, 0xffff82040c081030L,
        0x7ee6e77ee6e7e77eL, 0x7ce6e7e77f07067cL, 0x18183c2c0c7e46c7L, 0xfe66667e676367feL,
        0x3e63e1e0e0e0633eL, 0xfc666363636366fcL, 0xff61607e626061ffL, 0xff71707e727070f8L,
        0x3e63e1c0c7e3633eL, 0xe766667e666666e7L, 0xff3c3c3c3c3c3cffL, 0x3f1e1e1e1e1e1cfcL,
        0xe6647870787c6ee7L, 0xf0707070707071ffL, 0xe766663a3a1a12c7L, 0xe372725a5e4e46c6L,
        0x3c66c3c3c3c3663cL, 0xfe6767667c6060f0L, 0x3e63c3c3c3661c06L, 0xfc66666c7c6c66f7L,
        0x7ec2e0fe3f07c3feL, 0xff9918181818183cL, 0xe36262626262623cL, 0xe3626234343c1818L,
        0xcb48587e7e662424L, 0xf6743838182c0eefL, 0xf372343c1818183cL, 0xff8e0e1c387061ffL,
        0x7c4e067ee6e6ee77L, 0xe0606c76676767feL, 0x3e73e0e0e0e1723cL, 0x0e06366ee6c6e67fL,
        0x3c66e7ffe0e0623cL, 0x3f797878787878fcL, 0x7fe6e6e6ee7e067cL, 0xe0606c76666666ffL,
        0x3c3cfc3c3c3c3cffL, 0x0f0e1f0f0f0f0ffeL, 0xe0606064687c6effL, 0xfc3c3c3c3c3c3cffL,
        0xf6da5a5a5a5a5affL, 0xfc6e6666666666ffL, 0x3c66e7e7e7e7663cL, 0xfe676767677e60f0L,
        0x7fe6e6e6e67e060fL, 0xf77b7070707070f8L, 0x7ee3e0fe3f87c7feL, 0x7878fe7878787b3eL,
        0xee66666666666e37L, 0xf7627234343c1818L, 0xeb485a7e7e7e2424L, 0xf77634383c3c4effL,
        0xf372343c18181070L, 0xff8e1e1c3870f1ffL,
    };
    private static final String[] WORDS={"Largo","Lento","Adagio","Andante","Andantino","Allegro","Allegretto","Moderato","Vivace","Presto","Prestissimo","Grave","Maestoso","Cantabile","Sostenuto","Allegro moderato","Andante moderato","Allegro vivace","Allegro ma non troppo","Poco allegro","Poco adagio"};
    private static final class Glyph {
        int left,top,right,bottom;
        long mask;
        Glyph(int x,int y){left=right=x;top=bottom=y;}
        int width(){return right-left+1;}
        int height(){return bottom-top+1;}
        int error(char c){return Long.bitCount(mask^PATTERNS[LETTERS.indexOf(c)]);}
        void finish(int[] points,int count,int w){
            int[] bins=new int[64];
            for(int i=0;i<count;i++){
                int x=points[i]%w-left,y=points[i]/w-top;
                bins[(y*8/height())*8+x*8/width()]++;
            }
            for(int n:bins)mask=(mask<<1)|(n*150>=width()*height()?1:0);
        }
    }
    /** Connected components limited to a small window around a detected meter. */
    static void read(byte[] img,int w,int h,int cut,double meter,double top,double gap,Scan.Head first){
        // A lighter threshold separates touching letters; retry at the staff
        // threshold if fine strokes were lost. Never replace a confident word.
        attempt(img,w,h,cut,meter,top,gap,first,.79);
        if(first.title==null||first.title.equals(first.number+"."))attempt(img,w,h,cut,meter,top,gap,first,1);
    }
    private static void attempt(byte[] img,int w,int h,int cut,double meter,double top,double gap,Scan.Head first,double threshold){
        int x0=Math.max(0,(int)(meter-15*gap)),x1=Math.min(w,(int)(meter+36*gap));
        int y0=Math.max(0,(int)(top-7*gap)),y1=Math.min(h,(int)(top+5*gap));
        int dx=x1-x0,dy=y1-y0;
        if(dx<=0||dy<=0||dx*dy>900000)return;
        boolean[] ink=new boolean[dx*dy];
        for(int y=0;y<dy;y++)for(int x=0;x<dx;x++)ink[y*dx+x]=(img[(y0+y)*w+x0+x]&255)<=cut*threshold;
        int[] points=new int[ink.length];List<Glyph> glyphs=new ArrayList<>();
        for(int i=0;i<ink.length;i++)if(ink[i]){
            int count=1;points[0]=i;ink[i]=false;Glyph glyph=new Glyph(i%dx,i/dx);
            for(int k=0;k<count;k++){
                int x=points[k]%dx,y=points[k]/dx;
                glyph.left=Math.min(glyph.left,x);glyph.right=Math.max(glyph.right,x);
                glyph.top=Math.min(glyph.top,y);glyph.bottom=Math.max(glyph.bottom,y);
                for(int yy=Math.max(0,y-1);yy<=Math.min(dy-1,y+1);yy++)for(int xx=Math.max(0,x-1);xx<=Math.min(dx-1,x+1);xx++){
                    int pos=yy*dx+xx;if(ink[pos]){ink[pos]=false;points[count++]=pos;}
                }
            }
            if(glyph.height()<gap*.75||glyph.height()>gap*3.6||glyph.width()<gap*.25||glyph.width()>gap*3.5||count<gap*gap*.17)continue;
            glyph.finish(points,count,dx);glyph.left+=x0;glyph.right+=x0;glyph.top+=y0;glyph.bottom+=y0;
            glyphs.add(glyph);if(glyphs.size()>150)return;
        }
        glyphs.sort(Comparator.comparingInt(g->g.left));
        int number=0,end=0;String tempo=null;double best=14.5;
        for(Glyph g:glyphs){
            if(g.right<meter-4*gap&&g.height()>1.45*gap&&Math.abs((g.top+g.bottom)*.5-top-2*gap)<gap){
                int digit=-1,error=23;
                for(int k=0;k<10;k++){int e=g.error((char)('0'+k));if(e<error){error=e;digit=k;}}
                // Serifs curl inward on some printed threes. Unlike an eight,
                // the two lobes are both open on the left near the waist.
                if(digit==8||digit==3){
                    int openings=0;
                    for(int r=0;r<2;r++){
                        for(int row=0;row<5;row++){
                            int y=g.top+(int)((r==0?.31:.55)*g.height())+row*g.height()/32;
                            int inkCount=0;
                            for(int x=g.left;x<g.left+g.width()*.48;x++)if((img[y*w+x]&255)<cut)inkCount++;
                            if(inkCount<=g.width()*.06){openings++;break;}
                        }
                    }
                    if(openings==2)digit=3;
                }
                if(digit>=0){number=g.left-end<gap*.8&&number<100?number*10+digit:digit;end=g.right;}
            }
            if(g.height()<gap*1.3||g.bottom>top-.7*gap||g.bottom<top-4*gap||Math.abs(g.left-meter)>3.5*gap)continue;
            ArrayList<Glyph> text=new ArrayList<>();
            for(Glyph t:glyphs)if(t.left>=g.left&&Math.abs(t.bottom-g.bottom)<g.height()*.49&&t.height()>=g.height()*.43&&t.height()<=g.height()*1.35){
                if(!text.isEmpty()&&t.left-text.get(text.size()-1).right>g.height()*1.8)break;
                text.add(t);
            }
            for(String word:WORDS){
                String letters=word.replace(" ","");if(letters.length()!=text.size())continue;
                int sum=0;for(int k=0;k<letters.length();k++)sum+=text.get(k).error(letters.charAt(k));
                double mean=(double)sum/letters.length();
                if(mean<best){best=mean;tempo=word;}
            }
        }
        if(first.number>0)number=first.number;
        first.number=number;
        if(number>0||tempo!=null)first.title=(number==0?"":number+".")+(number>0&&tempo!=null?" ":"")+(tempo==null?"":tempo);
    }
}
