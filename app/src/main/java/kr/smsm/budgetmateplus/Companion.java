package kr.smsm.budgetmateplus;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Original artwork for BudgetMate. All proportions use the 384-unit budget track. */
abstract class Companion {
    static final int MILK=0xfffffcf3, HONEY=0xffffbc3f, JADE=0xff12877f;
    final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path=new Path();
    final int outline;
    Companion(int color){
        outline=color;
        pen.setStrokeJoin(Paint.Join.ROUND);pen.setStrokeCap(Paint.Cap.ROUND);
    }
    static float sin(double angle){return (float)Math.sin(angle);}
    static float pulse(float t,float start,float len){
        if(t<start||t>start+len)return 0;
        float a=sin(Math.PI*(t-start)/len);return a*a;
    }
    void ink(int color,float width){
        pen.setColor(color);pen.setStyle(width>0?Paint.Style.STROKE:Paint.Style.FILL);
        if(width>0)pen.setStrokeWidth(width);
    }
    void oval(Canvas c,float x,float y,float rx,float ry,int color,float line){
        ink(color,0);c.drawOval(x-rx,y-ry,x+rx,y+ry,pen);
        if(line>0){ink(outline,line);c.drawOval(x-rx,y-ry,x+rx,y+ry,pen);}
    }
    void rect(Canvas c,float x,float y,float w,float h,float r,int fill,float edge){
        ink(fill,0);c.drawRoundRect(x,y,x+w,y+h,r,r,pen);
        if(edge>0){ink(outline,edge);c.drawRoundRect(x,y,x+w,y+h,r,r,pen);}
    }
    void line(Canvas c,float x,float y,float x2,float y2,int color,float width){
        ink(color,width);c.drawLine(x,y,x2,y2,pen);
    }
    Path from(float x,float y){path.rewind();path.moveTo(x,y);return path;}
    void paint(Canvas c,int fill,float edge){
        if(fill!=0){ink(fill,0);c.drawPath(path,pen);}
        if(edge>0){ink(outline,edge);c.drawPath(path,pen);}
    }
    void sparkle(Canvas c,float x,float y,float size,int color){
        if(size<=.05f)return;
        from(x,y-size);path.quadTo(x+.1f*size,y-.1f*size,x+.83f*size,y);
        path.quadTo(x+.1f*size,y+.1f*size,x,y+size);path.quadTo(x-.1f*size,y+.1f*size,x-.83f*size,y);
        path.quadTo(x-.1f*size,y-.1f*size,x,y-size);paint(c,color,0);
    }
    abstract float draw(Canvas c,float x,long elapsed,long tap,boolean moving);
    static Companion create(boolean cat){return cat?new Cat():new Car();}
    static View icon(Context ctx,boolean cat){
        return new View(ctx){
            final Companion art=create(cat);
            @Override protected void onDraw(Canvas c){
                float scale=Math.min(getWidth()/(cat?75f:104f),getHeight()/65f);
                c.save();c.translate(getWidth()/2f,getHeight()/2f+(cat?26:21)*scale);
                c.scale(scale,scale);c.translate(-170,-150);art.draw(c,170,410,-1,false);c.restore();
            }
        };
    }
}
