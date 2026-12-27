package com.anticonfusion.cinemahome;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.Random;

/** Original offline scenery drawn without a bitmap or timer. */
final class CinemaBackdrop extends Drawable {
    static final String PREF = "landscape";
    private static final int[][] PALETTES = {
        {0xff0a1329,0xff714360,0xffefa16a,0xffffdd9a,0xff231d38},
        {0xff061425,0xff166370,0xff84c5bd,0xffd4f6e2,0xff062639},
        {0xff080b24,0xff35376a,0xffaf86bd,0xffe1deff,0xff191639}
    };
    private final int[] colors;
    CinemaBackdrop(int style) { colors = PALETTES[Math.floorMod(style,PALETTES.length)]; }
    private static int mix(int a, int b, float f) {
        return Color.rgb(Math.round(Color.red(a)*(1-f)+Color.red(b)*f),
                Math.round(Color.green(a)*(1-f)+Color.green(b)*f),
                Math.round(Color.blue(a)*(1-f)+Color.blue(b)*f));
    }
    private static LinearGradient gradient(float a, float b, int... colors) {
        return new LinearGradient(0,a,0,b,colors,null,Shader.TileMode.CLAMP);
    }
    @Override public void draw(Canvas c) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        int save=c.save();
        c.translate(bounds.left,bounds.top);
        c.scale(bounds.width()/1920f,bounds.height()/1080f);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Random random=new Random(4217);
        p.setShader(gradient(0,598,colors[0],colors[1],colors[2]));
        c.drawRect(0,0,1920,1080,p);
        p.setShader(null);
        for (int i=0;i<175;i++) {
            p.setColor(Color.argb(32+random.nextInt(115),249,241,216));
            c.drawCircle(random.nextInt(1920),random.nextInt(355),.45f+random.nextFloat(),p);
        }
        p.setAlpha(255);
        p.setShader(new RadialGradient(598,370,585,new int[]{colors[2],(colors[2] & 0xffffff) | 0x55000000,0x00ffffff},
                new float[]{0,.48f,1},Shader.TileMode.CLAMP));
        c.drawRect(0,0,1920,800,p);
        p.setShader(gradient(274,466,0xfffff5d9,colors[3]));
        c.drawCircle(598,370,96,p);
        p.setShader(null);
        for (int layer=0;layer<5;layer++) {
            Path path=new Path();
            path.moveTo(0,700);
            float noise=0;
            for (int x=0;x<=1920;x+=4) {
                float side=Math.min(1,Math.abs(x-598-layer*34)/830f);
                noise=noise*.94f+random.nextFloat()*10-5;
                float ridge= (float)(Math.sin(.006*x+layer*4)*49+Math.sin(.018*x+3*layer)*19
                          +Math.cos(.038*x)*6+noise);
                path.lineTo(x,488+layer*50-side*(166+layer*7)+ridge);
            }
            path.lineTo(1920,700); path.close();
            p.setColor(mix(colors[2],colors[4],.3f+.17f*layer));
            c.drawPath(path,p);
        }
        p.setShader(gradient(640,995,mix(colors[4],colors[2],.55f),colors[4],0xff090c15));
        c.drawRect(0,640,1920,1080,p);
        p.setShader(null);
        for(int i=0;i<650;i++){
            float y=random.nextFloat();
            float x=(float)(598+random.nextGaussian()*(55+125*y));
            p.setColor(colors[3]);
            p.setAlpha((int)((1-y)*random.nextInt(150)));
            c.drawRect(x,642+y*230,x+random.nextInt(80),644+y*230,p);
        }
        p.setAlpha(255);
        p.setShader(gradient(572,1020,0x00050a14,0xb1050a14,0xff050912));
        c.drawRect(0,572,1920,1080,p);
        c.restoreToCount(save);
    }
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity(){return PixelFormat.OPAQUE;}
}
