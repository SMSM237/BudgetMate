package kr.smsm.budgetmateplus;

import android.graphics.*;

/** A little electric wagon with a yellow suitcase, rotating hubs and sprung body. */
final class Car extends Companion {
    private static final int SKY=0xffd7f6ff, GLASS=0xff80d2eb, TEAL=0xff11a79e;
    Car(){super(0xff1b354b);}
    private void wheel(Canvas c,float x,float angle){
        c.save();c.translate(x,-8.6f);oval(c,0,0,8.6f,8.6f,outline,0);
        oval(c,0,0,5.8f,5.8f,MILK,0);c.rotate(angle);
        for(int i=0;i<3;i++){line(c,0,0,0,-4,0xff477d96,2.2f);c.rotate(120);}
        oval(c,0,0,2.5f,2.5f,HONEY,1.1f);c.restore();
    }
    private void cabin(Canvas c,float glow){
        line(c,-20,-38,6,-38,outline,2.5f);
        rect(c,-19,-47,22,9,2.8f,HONEY,2);
        line(c,-14,-46,-14,-39,0xff9e552c,2);line(c,-2,-46,-2,-39,0xff9e552c,2);
        line(c,-10,-49,-6,-49,outline,2);
        from(-33,-25);path.quadTo(-30,-37,-22,-37);path.lineTo(9,-37);
        path.quadTo(15,-37,25,-22);path.lineTo(-33,-21);path.close();paint(c,MILK,2);
        rect(c,-26,-33,16,12,3,GLASS,1.7f);
        from(-6,-33);path.lineTo(7,-33);path.quadTo(11,-33,18,-22);
        path.lineTo(-6,-22);path.close();paint(c,GLASS,1.8f);
        line(c,-23,-27,-20,-30,SKY,1.7f);line(c,1,-25,6,-30,SKY,2.5f);
        from(-34,-23);path.quadTo(-35,-24,-29,-24);path.lineTo(20,-24);
        path.lineTo(32,-21);path.quadTo(38,-20,38,-12);path.quadTo(38,-7,32,-7);
        path.lineTo(-32,-7);path.quadTo(-36,-7,-36,-12);path.close();paint(c,TEAL,2.2f);
        line(c,-31,-21,23,-21,0xff71e9cf,1.5f);
        rect(c,12,-26,8,5,2.4f,MILK,1.3f);
        rect(c,-36,-21,5,7,2,0xffff6870,1.5f);line(c,-4,-19,1,-19,outline,1.5f);
        rect(c,30,-19,8,5,2,0xfffff7a5,1.5f);
        rect(c,32,-11,8,4,1.8f,MILK,1.4f);rect(c,-38,-11,7,4,1.8f,MILK,1.4f);
        line(c,-13,-9,12,-9,outline,1.8f);
        sparkle(c,4,-15,4.3f,MILK);
        if(glow>0){
            oval(c,35,-17,4+glow*5,2+glow*3,0x60fff896,0);
            sparkle(c,36,-17,glow*7,Color.WHITE);
            sparkle(c,45,-24,glow*4.4f,0xffffae19);
        }
    }
    @Override float draw(Canvas c,float x,long elapsed,long tap,boolean moving){
        float time=(elapsed%2400)/1000f,cycle=(float)(time*Math.PI*2/2.4),t=tap*.001f;
        boolean turbo=tap>=0&&tap<1330;
        float flash=pulse(t,0,.36f)+pulse(t,.41f,.39f);
        float glide=turbo?pulse(t,.15f,1.05f):0;
        float travel=3.4f*sin(cycle)+glide*7-2*pulse(t,0,.22f);
        float bounce=sin(cycle*3)*.94f+glide*sin(t*20);
        c.save();c.translate(Math.max(42,Math.min(342,x+travel)),150);
        oval(c,0,-.2f,36,2.8f,0x3723497a,0);
        for(int i=0;i<3;i++){
            float k=(time*1.25f+.37f*i)%1f;
            float dash=(6+(turbo||moving?12:4))*sin(k*Math.PI);
            float end=-39-10*k;
            line(c,end-dash,-13-i*5,end,-13-i*5,i==1?MILK:0xff53aac5,1.8f);
        }
        c.save();c.translate(0,bounce);
        c.rotate(-2.4f*glide+.6f*sin(2*cycle),0,-9);
        cabin(c,turbo?flash:pulse(time,.7f,.68f));c.restore();
        float angle=time*150f+(moving?elapsed*.19f:0)+glide*55;
        wheel(c,-22,angle);wheel(c,22,angle);
        if(turbo){
            for(int i=0;i<2;i++){
                float k=(t-.13f-i*.19f)/.74f;
                if(k<=0||k>=1)continue;
                float r=sin(k*Math.PI);
                oval(c,-42-k*19,-9-7*k,6*r,3*r,MILK,0);
                sparkle(c,-35-13*k,-28-6*k,6*r,HONEY);
            }
        }
        c.restore();return 0;
    }
}
