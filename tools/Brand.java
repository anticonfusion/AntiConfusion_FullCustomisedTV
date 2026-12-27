import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Regenerate the original local TV icon and banner with java tools/Brand.java. */
class Brand {
    private static final File RES = new File("app/src/main/res");

    private static void draw(boolean banner) throws Exception {
        int w=banner?640:384, h=banner?360:384;
        BufferedImage img=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setPaint(new GradientPaint(0,h,new Color(0x432237),w,0,new Color(0x081326)));
        g.fillRect(0,0,w,h);
        if (banner) {
            Font font=Font.createFont(Font.TRUETYPE_FONT,new File(RES,"font/outfit.ttf")).deriveFont(82f);
            g.setFont(font);
            g.setColor(new Color(0xfff6e5));
            g.drawString("Cinema",285,170);
            g.drawString("Home",285,251);
            g.translate(32,68);
            g.scale(.58,.58);
        }
        g.setStroke(new BasicStroke(36,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setPaint(new GradientPaint(170,50,new Color(0xffe9b9),210,340,new Color(0xf59863)));
        g.draw(new Arc2D.Float(60,60,264,264,40,280,Arc2D.OPEN));
        Path2D triangle=new Path2D.Float();
        triangle.moveTo(168,136);
        triangle.lineTo(257,192);
        triangle.lineTo(168,248);
        triangle.closePath();
        g.setStroke(new BasicStroke(20,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(triangle);
        g.fill(triangle);
        g.dispose();
        ImageIO.write(img,"png",new File(RES,banner?"drawable-nodpi/banner.png":"mipmap-xhdpi/ic_launcher.png"));
    }

    public static void main(String[] args)throws Exception{draw(false);draw(true);}
}
