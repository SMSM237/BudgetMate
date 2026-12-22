package kr.smsm.budgetmateplus;

import android.graphics.*;

/** The original scarf-and-wallet character. Coordinates are relative to the paws. */
final class Cat {
    private static final int INK=0xff413226,CREAM=0xfffffcf4,ORANGE=0xffffb24e;
    private static class Shape extends Path {
        Shape(float x,float y){moveTo(x,y);}
        Shape l(float x,float y){lineTo(x,y);return this;}
        Shape q(float a,float b,float x,float y){quadTo(a,b,x,y);return this;}
        Shape c(float a,float b,float d,float e,float x,float y){cubicTo(a,b,d,e,x,y);return this;}
        Shape end(){close();return this;}
    }
    private final Shape tail=new Shape(0,4).c(-10,7,-14,0,-14,-5).c(-14,-10,-20,-11,-21,-6)
        .c(-22,-1,-19,11,-2,11).end();
    private final Shape tip=new Shape(-14,-4).c(-14,-11,-20,-10,-20,-6).l(-20,-4).end();
    private final Shape body=new Shape(-12,-21).c(-14,-16,-18,-7,-11,-5).q(-2,-2,7,-6).q(14,-10,10,-21).end();
    private final Shape ribbon=new Shape(-11,-20).q(-20,-27,-24,-20).l(-21,-18).l(-23,-15).q(-15,-15,-11,-20).end();
    private final Shape scarf=new Shape(-12,-19).q(-4,-14,11,-20).l(10,-16).q(2,-11,-14,-16).end();
    private final Shape head=new Shape(-12,-23).q(-18,-28,-15,-40).l(-14,-48).q(-14,-51,-10,-49)
        .l(-3,-45).q(3,-46,8,-44).l(15,-48).q(18,-50,18,-46).l(19,-36).q(24,-26,16,-22).q(4,-16,-12,-23).end();
    private final Shape patch=new Shape(-14,-40).l(-13,-47).q(-13.3f,-49,-10,-47).l(-3,-43).l(0,-44).q(-4,-34,-14,-33).end();
    private final Shape spot=new Shape(10,-43).l(16,-47).l(17.5f,-37).q(11,-37,10,-43).end();
    private final Shape ear=new Shape(-11,-42).l(-11,-46).l(-7,-43).end();
    private final Shape otherEar=new Shape(14,-43).l(16,-45).l(16,-41).end();
    private final Shape smile=new Shape(4,-30).q(5,-27,7.1f,-29.8f).q(9,-27,10.3f,-30);
    private final Shape nose=new Shape(5.5f,-31.6f).l(8.5f,-31.6f).l(7,-30).end();
    private final Shape paw=new Shape(3,-14).q(2,-10,7,-10).q(11,-11,8,-14);
    private final Shape happy=new Shape(-2,0).q(0,-3.5f,2,0);
    private final Shape heart=new Shape(0,5).c(-11,-2,-4,-9,0,-4).c(4,-9,11,-2,0,5).end();
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    Cat(){p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);}
    private void fill(int color){p.setStyle(Paint.Style.FILL);p.setColor(color);}
    private void edge(float w,int color){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(w);p.setColor(color);}
    private void shape(Canvas c,Path path,int color,float border){
        if(color!=0){fill(color);c.drawPath(path,p);}
        if(border>0){edge(border,INK);c.drawPath(path,p);}
    }
    private void box(Canvas c,float x,float y,float w,float h,float r,int color,float stroke){
        fill(color);c.drawRoundRect(x,y,x+w,y+h,r,r,p);
        edge(stroke,INK);c.drawRoundRect(x,y,x+w,y+h,r,r,p);
    }
    private static float sin(double r){return (float)Math.sin(r);}
    private static float pulse(float t,float start,float duration){
        if(t<=start||t>=start+duration)return 0;
        float x=sin((t-start)*Math.PI/duration);return x*x;
    }
    private static float jump(float time,float start,float length){
        float t=(time-start)/length;
        return t>0&&t<1?4*t*(1-t):0;
    }
    private void eye(Canvas c,float x,float y,float blink,boolean delighted){
        c.save();c.translate(x,y);
        if(delighted)shape(c,happy,0,1.8f);
        else{
            float h=2.35f-blink*1.65f,w=1.65f+blink*.55f;
            fill(INK);c.drawOval(-w,-h,w,h,p);
            if(blink<.35f){fill(0xfffffdf2);c.drawCircle(.45f,-.85f,.52f,p);}
        }
        c.restore();
    }
    private void love(Canvas c,float x,float y,float t,float size,int color){
        if(t<=0||t>=1)return;
        float scale=size*Math.min(1,Math.min(6*t,4*(1-t)));
        c.save();c.translate(x+2*sin(t*6.28),y-19*t);c.rotate(13*sin(t*6.28));c.scale(scale,scale);
        edge(2.7f,0xfffff8eb);c.drawPath(heart,p);shape(c,heart,color,0);c.restore();
    }

    /** Draw on the budget track, returning how far the speech bubble should lift. */
    float draw(Canvas c,float x,long elapsed,long tap,boolean walking){
        float time=elapsed/1000f,t=tap/1000f,phase=time%8.4f;
        boolean joy=t>=0&&t<1.35f;
        float bounce=joy?jump(t,.11f,.47f)+.51f*jump(t,.62f,.32f):0;
        float crouch=joy?pulse(t,0,.13f)+pulse(t,.55f,.1f)+.6f*pulse(t,.92f,.11f):0;
        float look=joy||walking?0:pulse(phase,2.15f,2.25f);
        float stride=walking?sin(time*22):0;
        float stretch=sin(time*3.45f);
        float rise=9.5f*bounce+(walking?2.5f*Math.abs(stride):0);
        float blink=Math.max(pulse(time%3.25f,1.1f,.23f),pulse(phase,6.35f,.22f));
        float wag=joy?sin(t*17):sin(time*4.05f+.75*sin(time*1.9));
        c.save();c.translate(x,149.8f);c.scale(.925f,.925f);
        float shadow=23-6*bounce;
        fill(0x27574215);c.drawOval(-shadow,-2.7f,shadow,2.7f,p);
        c.translate(0,-rise);
        c.save();c.rotate(10+22*wag,-13,-10);
        c.translate(-13,-14);shape(c,tail,0xfffff9ee,2.1f);shape(c,tip,0xffffad4b,0);c.restore();
        for(int i=-1;i<=1;i+=2){
            c.save();c.translate(i<0?-7:8,-6-bounce-Math.max(0,i*stride)*1.8f);
            c.rotate(-i*(14+36*stride+36*bounce)+(i<0?0:-6));
            box(c,-4,-6,8,12,4,i<0?0xffffe0ae:0xfffffaf0,2);c.restore();
        }
        c.scale(1+.045f*crouch,1-.065f*crouch+.012f*stretch);
        shape(c,body,0xfffffbed,2);
        c.save();c.rotate(9*sin(time*6.7f)+12*bounce,-12,-19);shape(c,ribbon,0xff2b8c7b,1.7f);c.restore();
        shape(c,scarf,0xff32ac91,1.9f);
        c.save();c.translate(-1.3f*look,-.63f*stretch);
        c.rotate(2.6f*sin(time*2.76)-9*look+6*bounce,2,-21);
        shape(c,head,CREAM,2.2f);shape(c,patch,ORANGE,0);shape(c,spot,ORANGE,0);
        shape(c,ear,0xffee8b79,0);shape(c,otherEar,0xffed8365,0);
        float turn=look+.3f*pulse(phase,6.05f,1.3f);
        c.save();c.translate(-5.7f*turn,-1.2f*look);
        eye(c,.4f,-33,blink,joy);eye(c,13.8f,-32.6f,blink,joy);
        fill(joy?0xffff917d:0xffffb59c);
        c.drawOval(-7.1f,-30.8f,-1.9f,-28.2f,p);c.drawOval(15.2f,-30.2f,18.8f,-27.8f,p);
        if(joy){fill(0xffed8365);c.drawOval(5.5f,-29.5f,8.4f,-26.7f,p);}
        shape(c,smile,0,1.3f);shape(c,nose,INK,0);c.restore();
        edge(1.15f,INK);c.drawLine(-12,-31,-17,-32,p);c.drawLine(-12,-28.5f,-17,-27,p);c.restore();
        c.save();c.rotate(3*stretch+8*stride-14*bounce,6,-12);
        box(c,6,-17,13,10.5f,3,0xfff6a442,1.6f);box(c,13,-14,6,4,1,0xffffdc7c,1);
        fill(INK);c.drawCircle(15,-12,.85f,p);shape(c,paw,0xfffffdf5,1.8f);c.restore();
        c.restore();
        if(joy){
            int side=x>318?-1:1;
            love(c,x+side*33,121,(t-.12f)/.92f,1.03f,0xfffc5966);
            love(c,x+side*46,128,(t-.33f)/.97f,.73f,0xffff8395);
            love(c,x+side*31,130,(t-.68f)/.66f,.52f,0xfffc5966);
        }
        return Math.min(7.8f,rise*.83f)+1.7f*look;
    }
}
