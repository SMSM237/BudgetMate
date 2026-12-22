package kr.smsm.budgetmateplus;

import android.graphics.*;

/** A calico with a teal coin purse, a dark ear and a striped question-mark tail. */
final class Cat extends Companion {
    private static final int TABBY=0xffed873e,SLATE=0xff514954,PINK=0xffff9890;
    Cat(){super(0xff372d34);}

    private void tail(Canvas c,float wag){
        c.save();c.translate(-9,-8);c.rotate(14*wag);
        from(0,0);path.cubicTo(-13,4,-22,-5,-18,-14);path.cubicTo(-16,-18,-11,-17,-11,-13);
        ink(outline,8);c.drawPath(path,pen);ink(TABBY,4.6f);c.drawPath(path,pen);
        line(c,-16,-3,-17,-4.5f,SLATE,4.6f);line(c,-18.7f,-9,-18.4f,-10.5f,MILK,4.1f);
        oval(c,-11.4f,-13.7f,2.5f,2.4f,SLATE,0);c.restore();
    }
    private void eye(Canvas c,float x,float blink,boolean happy){
        if(happy){
            from(x-2,-30);path.quadTo(x,-33.5f,x+2,-30);paint(c,0,1.65f);
        }else{
            oval(c,x,-31,1.7f+.3f*blink,2.6f-2*blink,outline,0);
            if(blink<.45f)oval(c,x+.52f,-32,.54f,.63f,Color.WHITE,0);
        }
    }
    private void face(Canvas c,float blink,boolean happy,float tilt,float glance){
        c.save();c.rotate(tilt,1,-23);c.translate(glance,0);
        from(-18,-34);path.lineTo(-17,-48);path.quadTo(-17,-51,-14,-49);
        path.lineTo(-6,-44);path.quadTo(2,-46,8,-43);path.lineTo(16,-48);
        path.quadTo(19,-50,19,-46);path.lineTo(19.8f,-35);
        path.cubicTo(25,-25,18,-19,7,-19);path.cubicTo(-13,-17,-24,-22,-18,-34);path.close();
        paint(c,MILK,0);
        c.save();c.clipPath(path);
        from(-22,-52);path.lineTo(0,-52);path.cubicTo(0,-39,-5,-34,-12,-33);
        path.lineTo(-22,-27);path.close();paint(c,SLATE,0);
        from(6,-49);path.cubicTo(5,-39,14,-37,12,-30);path.quadTo(17,-26,24,-28);
        path.lineTo(24,-51);path.close();paint(c,TABBY,0);
        c.restore();
        from(-18,-34);path.lineTo(-17,-48);path.quadTo(-17,-51,-14,-49);
        path.lineTo(-6,-44);path.quadTo(2,-46,8,-43);path.lineTo(16,-48);
        path.quadTo(19,-50,19,-46);path.lineTo(19.8f,-35);
        path.cubicTo(25,-25,18,-19,7,-19);path.cubicTo(-13,-17,-24,-22,-18,-34);path.close();
        paint(c,0,2.1f);
        from(-14.3f,-39);path.lineTo(-14,-45);path.lineTo(-9,-41);path.close();paint(c,PINK,0);
        from(12,-41);path.lineTo(16.4f,-44.1f);path.lineTo(16.7f,-38);path.close();paint(c,PINK,0);
        c.save();c.translate(glance*.55f,0);
        eye(c,-3,blink,happy);eye(c,10,blink,happy);
        oval(c,-8,-27.5f,3,1.7f,PINK,0);oval(c,14.5f,-27.4f,2.7f,1.6f,PINK,0);
        if(happy)oval(c,3.6f,-25,1.9f,2.3f,PINK,1);
        oval(c,3.6f,-29,1.35f,1,outline,0);
        from(.3f,-26.8f);path.quadTo(2,-25,3.6f,-27.7f);path.quadTo(5,-25,7,-27);paint(c,0,1.2f);
        c.restore();
        for(int i:new int[]{-1,1}){
            line(c,1+i*15,-28,1+i*22,-29,outline,1.15f);
            line(c,1+i*15,-25.5f,1+i*21,-24.4f,outline,1.15f);
        }
        c.restore();
    }
    private void heart(Canvas c,float x,float y,float t){
        if(t<=0||t>=1)return;
        float size=Math.min(1,Math.min(t*5,(1-t)*4));
        c.save();c.translate(x+sin(t*6)*3,y-t*17);c.rotate(-10+20*t);
        c.scale(size,size);from(0,6);path.cubicTo(-14,-3,-5,-10,0,-4);
        path.cubicTo(5,-10,14,-3,0,6);path.close();ink(MILK,3);c.drawPath(path,pen);
        paint(c,0xffff587a,0);c.restore();
    }
    @Override float draw(Canvas c,float x,long elapsed,long tap,boolean moving){
        float t=elapsed*.001f,react=tap*.001f,phase=(float)(t*Math.PI*2/2.4);
        boolean joyful=tap>=0&&tap<1280;
        float jump=0;
        if(joyful){
            float u=(react-.1f)/.56f;
            jump=Math.max(0,4*u*(1-u))+pulse(react,.67f,.31f)*.4f;
        }
        float step=moving?sin(t*21):0;
        float lift=jump*9+Math.abs(step)*1.9f;
        float breath=sin(phase*2);
        c.save();c.translate(x,149.8f);
        oval(c,-1,-.1f,20-5*jump,2.8f,0x30573328,0);
        c.translate(0,-lift);tail(c,sin(phase*2+.3f)+jump*.5f);
        for(int i=-1;i<=1;i+=2){
            c.save();c.translate(i*7,-7-Math.max(0,step*i)*2);
            c.rotate(-i*jump*30+step*i*34);rect(c,-4.5f,-4,9,11,4,MILK,1.8f);c.restore();
        }
        c.scale(1+.04f*pulse(react,0,.12f),1+.017f*breath-.08f*pulse(react,0,.12f));
        rect(c,-13,-24,26,20,9,MILK,2);
        line(c,-10,-19,9,-6,outline,4);line(c,-10,-19,9,-6,JADE,2.1f);
        c.save();c.rotate(5*breath+15*step,7,-14);
        rect(c,0,-16,16,12,4,0xff25b79d,1.7f);line(c,3,-13,13,-13,MILK,1);
        oval(c,8,-10,3.8f,3.8f,HONEY,1.1f);sparkle(c,8,-10,2.7f,MILK);c.restore();
        c.save();c.rotate(joyful?45+sin(react*20)*22:7*breath,-11,-15);
        oval(c,-11,-12,4.1f,5.1f,MILK,1.7f);c.restore();
        oval(c,13,-14,3.6f,3.7f,MILK,1.6f);
        face(c,pulse(t%2.4f,1.02f,.24f),joyful,3*sin(phase)-8*jump,1.1f*sin(phase));
        c.restore();
        int side=x>321?-1:1;
        if(joyful){
            heart(c,x+side*33,124,(react-.14f)/.86f);
            heart(c,x+side*46,133,(react-.36f)/.87f);
        }else sparkle(c,x+side*29,116,4.5f*pulse(t%2.4f,1.45f,.7f),0xffff9c28);
        return lift*.7f;
    }
}
