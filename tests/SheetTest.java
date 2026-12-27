import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.violinmate.Scan;

public class SheetTest {
    public static void main(String[] args) throws Exception {
        int w=1440,h=820;
        BufferedImage image=new BufferedImage(w,h,BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g=image.createGraphics();
        g.setColor(Color.WHITE);g.fillRect(0,0,w,h);g.setColor(Color.BLACK);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        int[] steps={0,1,2,3,4,3,2,1,2,3,4,5,6,5,4,2};
        int[] expected={64,65,67,69,71,69,67,65,67,69,71,72,74,72,71,67};
        for(int r=0;r<2;r++){
            int b=300+345*r;
            g.setStroke(new BasicStroke(2));
            for(int j=0;j<5;j++)g.drawLine(72,b-j*30,1368,b-j*30);
            for(int x:new int[]{72,777,1368})g.drawLine(x,b-120,x,b);
            g.setStroke(new BasicStroke(6));
            Path2D p=new Path2D.Double();p.moveTo(142,b-4);p.curveTo(90,b-26,150,b-79,165,b-32);p.curveTo(179,b+20,74,b+12,106,b-59);p.curveTo(120,b-90,177,b-117,144,b-173);p.curveTo(109,b-130,162,b-14,151,b+36);p.curveTo(149,b+59,109,b+59,120,b+30);g.draw(p);g.fillOval(111,b+22,19,19);
            for(int i=0;i<8;i++){
                int step=steps[r*8+i],x=250+150*i,y=b-15*step,side=step<4?1:-1;
                g.rotate(-0.32,x,y);g.fillOval(x-20,y-14,40,28);g.rotate(0.32,x,y);
                g.setStroke(new BasicStroke(3));g.drawLine(x+side*18,y-side*4,x+side*18,y-side*97);
            }
        }
        g.dispose();ImageIO.write(image,"png",new File("samples/Etude.png"));
        byte[] gray=(byte[])image.getRaster().getDataElements(0,0,w,h,null);
        java.lang.reflect.Method m=Scan.class.getDeclaredMethod("read",byte[].class,int.class,int.class,int.class);
        m.setAccessible(true);int[] result=(int[])m.invoke(null,gray,w,h,128);
        System.out.println(Arrays.toString(result));assert Arrays.equals(result,expected);
    }
}
