package org.violinmate;

import java.util.*;

/** Geometry in source pixels. Staff space, not a fixed pixel count, is the local unit. */
final class StaffReader {
    private final int w,h,cut;
    private final byte[] pixels;
    private static final int[] NATURAL={0,2,4,5,7,9,11};
    StaffReader(byte[] gray,int w,int h,int cut){this.pixels=gray;this.w=w;this.h=h;this.cut=cut;}
    private boolean dark(int x,int y){return x>=0&&x<w&&y>=0&&y<h&&(pixels[y*w+x]&255)<=cut;}
    // The page may be rotated as well as curved. Score slopes using a sparse
    // horizontal projection. Keep the original grid unless the gain is clear.
    private double tilt(){
        int stride=Math.max(w/120,1),count=0;
        int[] index=new int[Math.min(90000,(w/stride+1)*h)];
        for(int y=0;y<h;y++)for(int x=stride/2;x<w;x+=stride)if(dark(x,y)){
            if(count==index.length)return 0;
            index[count++]=y*w+x;
        }
        double peak=0,flat=0,angle=0;
        int[] bins=new int[h+w];
        for(int j=-24;j<=24;j++){
            double slope=j*.005;Arrays.fill(bins,0);double sum=0;
            for(int i=0;i<count;i++){
                int pos=index[i],y=pos/w,x=pos-y*w;
                int bin=y+(int)Math.round(w*.5-(x-w*.5)*slope);
                sum+=2*bins[bin]+1;bins[bin]++;
            }
            if(j==0)flat=sum;
            if(sum>peak){peak=sum;angle=slope;}
        }
        return peak>flat*1.12&&Math.abs(angle)>=.015?angle:0;
    }
    private List<Scan.Head> rotated(double slope,float sx,float sy){
        double cos=1/Math.sqrt(1+slope*slope),sin=cos*slope;
        byte[] data=new byte[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            double xx=(x-w*.5)*cos-(y-h*.5)*sin+w*.5,yy=(x-w*.5)*sin+(y-h*.5)*cos+h*.5;
            int a=(int)xx,b=(int)yy;
            if(xx<0||a>=w-1||yy<0||b>=h-1){data[y*w+x]=(byte)255;continue;}
            double u=xx-a,v=yy-b;int i=b*w+a;
            double top=(pixels[i]&255)*(1-u)+(pixels[i+1]&255)*u;
            double bottom=(pixels[i+w]&255)*(1-u)+(pixels[i+w+1]&255)*u;
            data[y*w+x]=(byte)Math.round(top*(1-v)+bottom*v);
        }
        List<Scan.Head> result=new ArrayList<>();
        for(Scan.Head n:new StaffReader(data,w,h,cut).horizontal(1,1)){
            double x=(n.x-w*.5)*cos-(n.y-h*.5)*sin+w*.5;
            double y=(n.x-w*.5)*sin+(n.y-h*.5)*cos+h*.5;
            Scan.Head original=new Scan.Head(n.pitch,(float)x*sx,(float)y*sy,(float)(y+(n.bottom-n.y)*cos)*sy,n.gap*sy);
            original.line=n.line;original.ticks=n.ticks;original.copyHeader(n);result.add(original);
        }
        return result;
    }
    private static final class Point {
        int x;double bottom,gap,quality;
        Point(int x,double b,double g,double q){this.x=x;bottom=b;gap=g;quality=q;}
    }
    private static final class Staff {
        final ArrayList<Point> path=new ArrayList<>();
        Point first(){return path.get(0);}
        Point last(){return path.get(path.size()-1);}
        Point at(double x){
            if(x<first().x||x>last().x){
                boolean left=x<first().x;
                Point a=left?first():last(),b=path.get(left?Math.min(4,path.size()-1):Math.max(0,path.size()-5));
                double slope=(b.bottom-a.bottom)/(b.x-a.x);
                return new Point((int)x,a.bottom+slope*(x-a.x),a.gap,0);
            }
            int j=1;while(j<path.size()-1&&path.get(j).x<x)j++;
            Point a=path.get(j-1),b=path.get(j);double t=(x-a.x)/(b.x-a.x);
            return new Point((int)x,a.bottom+t*(b.bottom-a.bottom),a.gap+t*(b.gap-a.gap),0);
        }
    }
    // Fit a five-line comb to a short horizontal strip. A beam, a ledger line or a
    // stem can add peaks, so do not assume that five adjacent peaks form a staff.
    private List<Point> strip(int x,int radius,double threshold,double tilt){
        int n=2*radius;int[] profile=new int[h];
        int[] offsets=new int[n];int lim=(int)Math.ceil(radius*Math.abs(tilt));
        for(int j=0;j<n;j++)offsets[j]=j+w*(int)Math.round((j-radius)*tilt);
        for(int y=lim;y<h-lim;y++){
            int base=y*w+x-radius;
            for(int d:offsets)if((pixels[base+d]&255)<=cut)profile[y]++;
        }
        ArrayList<Double> centers=new ArrayList<>();ArrayList<Double> weights=new ArrayList<>();
        for(int i=0;i<h;){
            if(profile[i]<n*threshold){i++;continue;}
            int from=i;double total=0,avg=0,peak=0;
            while(i<h&&profile[i]>=n*threshold){double k=profile[i]-n*.24;total+=k;avg+=k*i;peak=Math.max(peak,k);i++;}
            if(i-from<=Math.max(6,n*.18)) { centers.add(avg/total);weights.add(peak/n); }
        }
        List<Point> candidates=new ArrayList<>();
        for(int i=0;i<centers.size();i++)for(int j=i+4;j<centers.size()&&j<i+12;j++){
            double start=centers.get(i),gap=(centers.get(j)-start)/4;
            if(gap<3.8||gap>Math.min(h/5.,w/6.))continue;
            double error=0,mid=0,slope=0,weight=0;int k=i;
            for(int l=0;l<5;l++){
                double target=start+gap*l;
                while(k<j&&Math.abs(centers.get(k+1)-target)<Math.abs(centers.get(k)-target))k++;
                double y=centers.get(k);error=Math.max(error,Math.abs(y-target));
                mid+=y;slope+=(l-2)*y;weight+=weights.get(k);
            }
            if(error<Math.max(1.1,gap*.17)&&weight>1.23)
                candidates.add(new Point(x,mid/5+slope/5,slope/10,weight-error/gap));
        }
        candidates.sort((a,b)->Double.compare(b.quality,a.quality));List<Point> result=new ArrayList<>();
        outer:for(Point a:candidates){for(Point b:result)if(a.bottom>b.bottom-3.8*b.gap&&b.bottom>a.bottom-3.8*a.gap)continue outer;result.add(a);}
        return result;
    }
    private List<Staff> trace(){
        int step=Math.min(w/4,Math.max(10,w/52));List<Staff> rows=new ArrayList<>();
        for(int x=step;x+step<=w;x+=step){
            List<Point> points=new ArrayList<>(),estimates=new ArrayList<>();
            // Curled paper changes the slope from strip to strip and from row
            // to row. Try sheared projections, retaining the best local comb.
            for(int slope=-3;slope<=3;slope++)estimates.addAll(strip(x,step,.54,slope*.04));
            estimates.addAll(strip(x,step,.32,0));
            estimates.sort((a,b)->Double.compare(b.quality,a.quality));
            outer:for(Point p:estimates){
                for(Point other:points)if(Math.abs(p.bottom-other.bottom)<2*p.gap)continue outer;
                points.add(p);
            }
            for(Point p:points){
                Staff best=null;double min=1e6;
                for(int k=rows.size()-1;k>=0;k--){
                    Staff s=rows.get(k);Point a=s.last();int dx=p.x-a.x;
                    if(dx==0||dx>step*10||Math.abs(p.gap-a.gap)>.19*a.gap)continue;
                    double distance=Math.abs(p.bottom-a.bottom);
                    if(distance<min&&distance<Math.max(.54*a.gap,.155*dx)){best=s;min=distance;}
                }
                if(best==null){best=new Staff();rows.add(best);}best.path.add(p);
            }
        }
        rows.removeIf(s->s.path.size()<4||s.last().x-s.first().x<w*.22);
        // A beam can temporarily masquerade as a sixth staff line. Do not
        // count the overlapping tracks twice when the true staff reappears.
        rows.sort(Comparator.comparingInt(s->s.first().x));
        for(int i=0;i<rows.size();i++){
            Staff a=rows.get(i);
            for(int j=i+1;j<rows.size();){
                Staff b=rows.get(j);
                if(b.first().x>a.last().x+step*3)break;
                int mid=(b.first().x+Math.min(a.last().x,b.last().x))/2;
                Point left=a.at(mid),right=b.at(mid);
                if(Math.abs(left.bottom-right.bottom)>2*left.gap||Math.abs(left.gap-right.gap)>.22*left.gap){j++;continue;}
                // Ignore an isolated beam replacing the top or bottom line near a gap.
                if(a.path.size()>=5&&b.first().x>a.last().x){
                    int last=a.path.size()-1;
                    while(last>=4&&a.last().x-a.path.get(last-1).x<step*4&&
                            Math.abs(a.last().bottom-b.first().bottom)>.55*left.gap&&
                            Math.abs(a.path.get(last-2).bottom-b.first().bottom)<.55*left.gap){
                        a.path.remove(last--);
                    }
                }
                for(Point p:b.path)if(p.x>a.last().x)a.path.add(p);
                rows.remove(j);
            }
        }
        rows.sort(Comparator.comparingDouble(s->s.path.get(s.path.size()/2).bottom));return rows;
    }
    private static final class Mark {
        double x,y,gap,bottom,score,stemX,tip;
        int step,dir,ticks=12;boolean rest;
        Mark beamTo;
    }
    // +1 means the stem goes down (head at its top right), -1 means up.
    private Mark head(Staff staff,int x,int top,int bottom,int dir,int adjust){
        double g=staff.at(x).gap;
        double cx=x+dir*.53*g;Point p=staff.at(cx);g=p.gap;
        int edge=dir==1?top:bottom;
        double expected=edge+dir*.26*g;
        int step=(int)Math.round((p.bottom-expected)*2/g)+adjust;
        if(step< -9||step>17)return null;
        double cy=p.bottom-step*g/2;
        int inside=0,empty=0,area=0,rim=0,hole=0,core=0;
        for(int j=-6;j<=6;j++)for(int i=-6;i<=6;i++){
            double u=i*.13,v=j*.13;
            double r=u*u/.42+(v+u*.25)*(v+u*.25)/.197;
            if(r>3.1)continue;
            boolean black=dark((int)Math.round(cx+g*u),(int)Math.round(cy+g*v));
            if(r<.85){area++;if(black)inside++;if(r<.24){core++;if(!black)hole++;}}
            if(r>1.56&&Math.abs(v)>.14&&Math.abs(v)<.87&&!(u*dir<-.31&&v*dir>0)){
                if(Math.abs(v*2-step-Math.rint((v*2-step)/2)*2)<.25)continue;
                rim++;if(!black)empty++;
            }
        }
        double fill=(double)inside/area,clear=(double)empty/Math.max(1,rim);
        double score=fill+.65*clear;
        boolean hollow=hole>=core*.31 && clear>.85 && fill>.48;
        if(hollow){
            // Both edges of a hollow oval must exist, not just a pair of bar lines.
            int sides=0;
            for(int i=-4;i<=4;i++){
                double u=i*.09;
                for(int sign:new int[]{-1,1})if(dark((int)Math.round(cx+u*g),(int)Math.round(cy+g*(sign*.36-u*.26))))sides++;
            }
            if(sides<12)return null;
            for(int k=0;k<=7;k++){
                int opposite=0;
                for(int j=1;j<=8;j++)if(sample(cx+dir*k*.10*g,cy+dir*j*.25*g))opposite++;
                if(opposite>=7)return null;
            }
        }else if(score<1.41||fill<.79||clear<.50)return null;
        if(Math.abs(cy-edge)>.66*g)return null;
        Mark m=new Mark();m.x=cx;m.y=cy;m.gap=g;m.bottom=p.bottom;m.step=step;m.dir=dir;m.score=score;
        // A thick beam at the opposite stem end may look like a head. Prefer a
        // full core and penalize ink continuing horizontally past the oval.
        m.score+=.24*fill;
        int beyond=0;
        for(int j=-3;j<=3;j++)if(sample(cx+dir*g,cy+j*.12*g))beyond++;
        if(beyond>=4)m.score-=.18;
        m.stemX=x;m.tip=dir==1?bottom:top;
        if(hollow)m.ticks=24;return m;
    }
    private List<Mark> readStaff(Staff staff){
        ArrayList<Mark> candidates=new ArrayList<>();int margin=Math.max(10,w/52);
        int x0=Math.max(0,staff.first().x-margin),x1=Math.min(w,staff.last().x+5*margin);
        for(int x=x0;x<x1;x++){
            Point p=staff.at(x);double g=p.gap;if(g<3)continue;
            int begin=Math.max(0,(int)(p.bottom-10*g)),end=Math.min(h,(int)(p.bottom+6*g));
            for(int y=begin;y<end;){
                if(!dark(x,y)){y++;continue;}
                int a=y++;while(y<end&&dark(x,y))y++;
                // Resolve short gaps from faded prints without joining separate staff lines.
                if(y-a>=1.6*g){
                    int limit=Math.min(end,y+(int)Math.ceil(.25*g));
                    for(int next=y+1;next<limit;next++)if(dark(x,next)&&dark(x,next+1)){
                        y=next+2;while(y<end&&dark(x,y))y++;break;
                    }
                }
                if(y-a<g*2.16||y-a>g*7.5)continue;
                for(int dir=-1;dir<=1;dir+=2)for(int adj=-1;adj<=1;adj++){Mark m=head(staff,x,a,y-1,dir,adj);if(m!=null)candidates.add(m);}
            }
        }
        candidates.sort((a,b)->Double.compare(b.score,a.score));List<Mark> notes=new ArrayList<>();
        outer:for(Mark m:candidates){for(Mark n:notes)if(Math.abs(m.x-n.x)<1.24*m.gap)continue outer;notes.add(m);}
        notes.removeIf(m->m.x<staff.first().x+3.5*m.gap &&
                ((m.ticks==24&&clef(m.x,m.bottom,m.gap))||(m.x<x0+4*m.gap&&m.score<1.74)));
        notes.sort(Comparator.comparingDouble(n->n.x));
        for(Mark m:notes){
            // On a tilted scan no one column need cover the entire stem.
            int r=Math.max(1,(int)Math.round(.18*m.gap));
            for(int y=(int)m.tip+m.dir; Math.abs(y-m.y)<6*m.gap; y+=m.dir){
                boolean ink=false;
                for(int k=-r;k<=r;k++)if(dark((int)m.stemX+k,y)){ink=true;break;}
                if(!ink)break;
                m.tip=y;
            }
        }
        rhythm(notes);
        rests(staff,x0,x1,notes);
        notes.sort(Comparator.comparingDouble(n->n.x));return notes;
    }
    private boolean clef(double center,double bottom,double gap){
        // The loop of a treble clef can resemble a hollow note, but its ink
        // extends well beyond both edges of the staff at the same x.
        int above=0,below=0;
        for(int i=-6;i<=6;i++)for(int j=4;j<=12;j++){
            double x=center+i*.12*gap;
            if(sample(x,bottom-(4+j*.1)*gap))above++;
            if(sample(x,bottom+j*.1*gap))below++;
        }
        return above>6&&below>6;
    }
    private boolean sample(double x,double y){return dark((int)Math.round(x),(int)Math.round(y));}
    // Sample an oblique strip joining the outer ends of two stems. Staff lines
    // are much thinner than beams; empty space between groups breaks the run.
    private boolean connected(Mark a,Mark b,double offset){return coverage(a,b,offset)>=12;}
    private int coverage(Mark a,Mark b,double offset){
        int good=0;
        for(int i=1;i<16;i++){
            double t=i/16.,x=a.stemX+(b.stemX-a.stemX)*t,y=a.tip+(b.tip-a.tip)*t;
            int ink=0;for(int j=-3;j<=3;j++)if(sample(x,y-a.dir*a.gap*(offset+j*.075)))ink++;
            if(ink>=4)good++;
        }
        return good;
    }
    private boolean findBeam(Mark a,Mark b){
        // A stem may run into a finger number. Search from the other tip for
        // the thick continuous beam, without treating a thin staff as one.
        if(Math.abs(a.tip-b.tip)<a.gap*.6)return false;
        double origA=a.tip,origB=b.tip;
        for(int j=-4;j<=4;j++){
            a.tip=origB+j*.105*a.gap;
            if(Math.abs(a.tip-a.y)>2*a.gap&&connected(a,b,.21))return true;
            a.tip=origA;b.tip=origA+j*.105*a.gap;
            if(Math.abs(b.tip-b.y)>2*b.gap&&connected(a,b,.21))return true;
            b.tip=origB;
        }
        return false;
    }
    // Two parallel beams can be traced from either edge when a thin or broken
    // stem terminates at the inner rather than outer beam.
    private boolean doubleBeam(Mark a,Mark b){
        if(connected(a,b,.99))return true;
        int pairs=0;
        for(int i=1;i<10;i++){
            double t=i/10.,x=a.stemX+(b.stemX-a.stemX)*t,y=a.tip+(b.tip-a.tip)*t;
            int first=-100,ink=0;
            for(int j=-15;j<=22;j++){
                if(sample(x,y-a.dir*a.gap*j*.075)){ink++;continue;}
                if(ink>=5){
                    int mid=j-ink/2;
                    if(mid-first>=9&&mid-first<=17){pairs++;break;}
                    first=mid;
                }
                ink=0;
            }
        }
        return pairs>=6;
    }
    // Check the shoulder, arch and narrow free tail on the right of an
    // isolated stem. Probe a clear opening beneath the arch as well as ink.
    private boolean flag(Mark m){
        double x=m.stemX,g=m.gap;
        for(int j=-2;j<=2;j++){
            double y=m.tip+.08*j*g;int arc=0,clear=0;
            for(int i=0;i<9;i++){
                double dx=.14+i*.106,dy=.49+.84*dx;
                if(sample(x+g*dx,y-m.dir*g*dy)||sample(x+g*dx,y-m.dir*g*(dy+.13)))arc++;
                if(!sample(x+g*dx,y-m.dir*g*(dy+.75)))clear++;
            }
            if(arc<7||clear<5)continue;
            int tail=0;
            for(int i=0;i<10;i++){
                double v=1.39+i*.10;
                for(int k=0;k<5;k++)if(sample(x+g*(.87+.09*k),y-m.dir*g*v)){tail++;break;}
            }
            if(tail>=8)return true;
        }
        return false;
    }
    private void rhythm(List<Mark> notes){
        for(int i=1;i<notes.size();i++){
            Mark a=notes.get(i-1),b=notes.get(i);
            if(a.dir!=b.dir||b.x-a.x>6*a.gap||a.ticks>12||b.ticks>12)continue;
            if(!connected(a,b,.21)&&!findBeam(a,b))continue;
            a.beamTo=b;
            int ticks=doubleBeam(a,b)?3:6;
            a.ticks=Math.min(a.ticks,ticks);b.ticks=Math.min(b.ticks,ticks);
        }
        for(Mark m:notes){
            if(m.ticks==12&&flag(m))m.ticks=6;
            if(m.ticks%2!=0)continue; // no integral dotted duration at this resolution
            double y=m.y-(m.step%2==0?.5:0)*m.gap;
            for(double x=m.x+.88*m.gap;x<m.x+1.48*m.gap;x++){
                int ink=0;
                for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++)if(sample(x+i*.08*m.gap,y+j*.08*m.gap))ink++;
                if(ink>=17&&!sample(x-.39*m.gap,y)&&!sample(x+.39*m.gap,y)&&!sample(x,y-.32*m.gap)&&!sample(x,y+.32*m.gap)){
                    m.ticks+=m.ticks/2;break;
                }
            }
        }
    }
    // A single eighth rest has a round lobe in the space above the middle
    // line, and a thin oblique descending stroke down to the next line.
    private boolean eighthRest(int x,double y,double g){
        int lobe=0,empty=0;
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            if(sample(x+i*.09*g,y+(-.51+j*.09)*g))lobe++;
            if(!sample(x+i*.10*g,y+(.52+j*.09)*g))empty++;
        }
        if(lobe<21||empty<17)return false;
        for(double dx=.50;dx<=.94;dx+=.07)for(double slope=.29;slope<=.62;slope+=.08){
            int stroke=0,free=0;
            for(int i=0;i<16;i++){
                double v=-.58+i*.10,u=dx-slope*(v+.58);
                if(sample(x+u*g,y+v*g))stroke++;
                if(!sample(x+(u+.33)*g,y+v*g))free++;
            }
            if(stroke>=14&&free>=12)return true;
        }
        return false;
    }
    // A printed quarter rest crosses the middle three lines. Require two
    // distinct lobes joined by a narrow diagonal, with clear sides.
    private void rests(Staff staff,int left,int right,List<Mark> notes){
        if(notes.isEmpty())return;
        for(int x=left;x<right;x++){
            Point p=staff.at(x);double g=p.gap,y=p.bottom-2*g;
            if(!sample(x,y-.5*g))continue;
            if(x<staff.first().x+3*g&&(clef(x,p.bottom,g)||clef(x+g,p.bottom,g)||clef(x+2*g,p.bottom,g)))continue;
            boolean near=false;for(Mark m:notes)if(Math.abs(m.x-x)<1.4*g){near=true;break;}
            if(near)continue;
            if(eighthRest(x,y,g)){
                Mark r=new Mark();r.rest=true;r.x=x+.3*g;r.y=y;r.bottom=p.bottom;r.gap=g;r.ticks=6;notes.add(r);continue;
            }
            if(!sample(x,y+.7*g))continue;
            int ok=0,clear=0;
            for(int i=-7;i<=7;i++){
                if(i%5==0)continue;double v=i*.2;
                int n=0;
                for(int j=-4;j<=4;j++)if(sample(x+j*.13*g,y+v*g))n++;
                if(n>0&&n<9)ok++;
                if(!sample(x-g*.85,y+v*g)&&!sample(x+g*.85,y+v*g))clear++;
            }
            if(ok<11||clear<10)continue;
            int high=0,low=0,center=0;
            for(int j=-5;j<=5;j++){
                double u=x+j*.1*g;
                if(sample(u,y-.53*g))high++;
                if(sample(u,y+.71*g))low++;
                if(sample(u,y+.27*g))center++;
            }
            if(high<4||low<5||center>4||sample(x,y-1.75*g)||sample(x,y+1.75*g))continue;
            // A stacked time signature extends almost to the top and bottom lines.
            int edges=0;
            for(int k=-5;k<=5;k++)for(int sign=-1;sign<=1;sign+=2)
                if(sample(x+k*.10*g,y+sign*1.76*g))edges++;
            if(edges>=3)continue;
            Mark rest=new Mark();rest.rest=true;rest.x=x;rest.y=y;rest.bottom=p.bottom;rest.gap=g;notes.add(rest);
        }
    }
    private int join(Mark a,Mark b,boolean bar){
        if(bar||b==null||a.rest||b.rest||a.dir!=b.dir||a.ticks>9||b.ticks>9)return -1;
        if(a.beamTo==b)return 1;
        // A partly erased beam between two short notes is ambiguous. Leave
        // that edge to the meter fallback; clean white space is a real split.
        return b.x-a.x<=6*a.gap&&coverage(a,b,.21)>=5?0:-1;
    }
    // Probe a narrow, nearly vertical stroke through the four staff spaces.
    // Never count a stem, the five horizontal lines alone, or a row break.
    private boolean barAfter(Staff staff,Mark a,Mark b){
        double g=a.gap;
        int left=(int)Math.ceil(a.x+.85*g);
        int right=(int)Math.floor(b==null?Math.min(w-1,a.x+6*g):b.x-.85*b.gap);
        for(int x=left;x<=right;x++){
            Point p=staff.at(x);double gap=p.gap,mid=p.bottom-2*gap;
            if(!sample(x,mid-.25*gap)&&!sample(x,mid+.25*gap))continue;
            for(int tilt=-4;tilt<=4;tilt++){
                double slope=tilt*.025;int inside=0,side=0;
                for(int j=-2;j<2;j++)for(int k=1;k<=5;k++){
                    double dy=(j+k/6.)*gap,xx=x+dy*slope,yy=mid+dy;
                    if(sample(xx,yy))inside++;
                    if(sample(xx-.24*gap,yy))side++;
                    if(sample(xx+.24*gap,yy))side++;
                }
                if(inside<18||side>12)continue;
                if(!sample(x-2.35*gap*slope,mid-2.35*gap)&&!sample(x+2.35*gap*slope,mid+2.35*gap))return true;
            }
        }
        return false;
    }
    List<Scan.Head> read(float sx,float sy){
        double slope=tilt();
        return slope==0?horizontal(sx,sy):rotated(slope,sx,sy);
    }
    private List<Scan.Head> horizontal(float sx,float sy){
        List<Scan.Head> found=new ArrayList<>();int line=0;boolean afterBar=false;
        for(Staff staff:trace()){
            List<Mark> notes=readStaff(staff);
            if(notes.isEmpty())continue;
            List<Scan.Head> lineHeads=new ArrayList<>(notes.size());
            for(int j=0;j<notes.size();j++){
                Mark m=notes.get(j),next=j+1<notes.size()?notes.get(j+1):null;
                int degree=2+m.step;int pitch=60+12*Math.floorDiv(degree,7)+NATURAL[Math.floorMod(degree,7)];
                Scan.Head n=new Scan.Head(m.rest?0:pitch,(float)m.x*sx,(float)m.y*sy,(float)m.bottom*sy,(float)m.gap*sy);
                n.barStart=afterBar;
                afterBar=barAfter(staff,m,next);
                n.join=join(m,next,afterBar);
                n.ticks=m.ticks;n.line=line;lineHeads.add(n);
            }
            lineHeads.get(0).staffStart=staff.first().x;
            SignatureReader.read(pixels,w,h,cut,lineHeads,sx,sy);
            found.addAll(lineHeads);line++;
        }return found;
    }
}
