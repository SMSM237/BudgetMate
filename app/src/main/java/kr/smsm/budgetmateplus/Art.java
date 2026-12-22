package kr.smsm.budgetmateplus;

import android.graphics.*;
import android.view.*;
import android.content.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

final class Art {
    static final int INK=0xff292622,SUB=0xff655f58,MUTE=0xff766f66,WHITE=0xffffffff,LINE=0xffdee2e7,FAINT=0xfff5f6f8,
        GOLD=0xffffc633,PALE=0xfffff1c9,GREEN=0xff118269,RED=0xffce3747,BLUE=0xff2265eb;
    static final int[] PAL={0xffffbc29,0xff369e8c,0xff6c94e0,0xfff18560,0xffac86c6,0xff89b269,0xffe76c78,0xff7069c8,0xff996abb,0xff539fb9,0xffb58b5f,0xffda7292,0xff969eac,0xffa3a3a3};
    static final int[] ICON={ic_fork,ic_bag,ic_car,ic_wallet,ic_coffee,ic_home,ic_plus,ic_tag,ic_paw,ic_list,ic_pin,ic_ai,ic_more,ic_bag};
    static int tint(int base,float value){
        return Color.rgb((int)(255+(Color.red(base)-255)*value),(int)(255+(Color.green(base)-255)*value),(int)(255+(Color.blue(base)-255)*value));
    }
    static int dark(int base){
        return Color.rgb((int)(Color.red(base)*.69),(int)(Color.green(base)*.69),(int)(Color.blue(base)*.69));
    }
    private static final Map<Integer,Bitmap> cache=new HashMap<>();
    static Bitmap bitmap(Context c,int id){
        Bitmap b=cache.get(id);
        if(b==null){b=BitmapFactory.decodeResource(c.getResources(),id);if(b!=null)cache.put(id,b);}
        return b;
    }
    static class Painting extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final Typeface normal=Typeface.create("sans-serif",Typeface.NORMAL),bold=Typeface.create("sans-serif",Typeface.BOLD);
        Painting(Context c){super(c);}
        void picture(Canvas canvas,int id,float x,float y,float w,float h){
            Bitmap b=bitmap(getContext(),id);if(b!=null)canvas.drawBitmap(b,null,new RectF(x,y,x+w,y+h),p);
        }
        void style(float size,boolean heavy,int color){
            p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(heavy?bold:normal);p.setTextSize(size);p.setLetterSpacing(heavy?-.038f:-.022f);
        }
        float fit(String text,float max,float size){
            p.setTextSize(size);float width=p.measureText(text);if(width>max)p.setTextSize(size*max/width);return p.measureText(text);
        }
        void mid(Canvas canvas,String text,float x,float y){
            canvas.drawText(text,x-p.measureText(text)/2,y,p);
        }
        void round(Canvas c,float left,float top,float w,float h,float rad,int color){
            p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawRoundRect(left,top,left+w,top+h,rad,rad,p);
        }
    }
    static class Hero extends Painting {
        long amount,expense;
        android.widget.TextView budgetLabel;
        int days;
        boolean cat,historic;
        float position;
        boolean motion,petting,widget,masked;
        long touchedAt=-10000;
        final Companion actorArt;
        final String cheer;
        private static final String[] CHEERS={
            "아낄 땐 알뜰하게, 쓸 땐 즐겁게!","오늘도 나답게, 기분 좋게!",
            "작은 저축이 내일의 여행이 돼요","오늘의 나를 위해 기분 좋게 써요",
            "오늘 한 번 더 생각하고 사요","조금씩 모아도 충분히 잘하고 있어요",
            "좋아하는 일엔 기꺼이 써요","오늘도 즐겁게 살아봐요!",
            "한 걸음씩, 내 속도로 가요"
        };
        final Rect visible=new Rect();
        android.animation.ValueAnimator animator;
        Hero(Context c,boolean warm){
            super(c);cat=warm;actorArt=Companion.create(cat);
            cheer=CHEERS[(int)Math.floorMod(java.time.LocalDate.now().toEpochDay(),(long)CHEERS.length)];
        }
        boolean animated(){return motion&&android.animation.ValueAnimator.areAnimatorsEnabled();}
        float actorX(){return Math.min(cat?349:344,Math.max(cat?38:46,20+344*position));}
        boolean hitsActor(MotionEvent event){
            if(!animated()||getWidth()<=0)return false;
            float scale=384f/getWidth(),y=event.getY()*scale;
            return Math.abs(event.getX()*scale-actorX())<(cat?34:44)&&y>=92&&y<=155;
        }
        void pet(){
            touchedAt=android.os.SystemClock.uptimeMillis();invalidate();
        }
        @Override public boolean onTouchEvent(MotionEvent event){
            int op=event.getActionMasked();
            if(op==MotionEvent.ACTION_DOWN)petting=hitsActor(event);
            if(!petting)return super.onTouchEvent(event);
            if(op==MotionEvent.ACTION_UP&&hitsActor(event))pet();
            if(op==MotionEvent.ACTION_CANCEL||op==MotionEvent.ACTION_UP)petting=false;
            return true;
        }
        private static final int PET=0x01100888;
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);
            if(animated())info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(PET,cat?"고양이 쓰다듬기":"자동차 출발"));
        }
        @Override public boolean performAccessibilityAction(int action,android.os.Bundle args){
            if(action==PET&&animated()){pet();return true;}
            return super.performAccessibilityAction(action,args);
        }
        @Override public void onVisibilityAggregated(boolean visible){
            super.onVisibilityAggregated(visible);
            if(visible&&motion)invalidate();
        }
        void bind(long amount,long expense,int days,boolean historic){
            this.amount=amount;this.expense=Math.max(0,expense);this.days=days;this.historic=historic;
            if(budgetLabel!=null)budgetLabel.setText(amount>0?"예산 "+won(amount):"예산 설정");
            position=amount<=0?0:Math.min(1f,(float)this.expense/amount);
            if(widget)setContentDescription((masked?"금액 숨김 · "+cheer:amount==0?"월 예산 설정":(this.expense>amount?"초과 금액 ":"남은 예산 ")+won(Math.abs(amount-this.expense)))+
                " · 사용률 "+pct(this.expense,amount)+" · "+days+"일 남음 · 가계부 열기");
            else setContentDescription((amount==0?"월 예산 설정":(this.expense>amount?"초과 금액 ":"남은 예산 ")+won(Math.abs(amount-this.expense))+" · 사용률 "+pct(this.expense,amount))+
                " · "+(historic?"지난 예산 기간":days+"일 남음")+" · 예산 변경");
            invalidate();
        }
        void moveFrom(float previous){
            if(!animated())return;
            animator=android.animation.ValueAnimator.ofFloat(previous,position);
            animator.setDuration(cat?750:480);
            animator.addUpdateListener(a->{
                position=(float)a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }
        @Override protected void onDetachedFromWindow(){if(animator!=null)animator.end();super.onDetachedFromWindow();}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int w=MeasureSpec.getSize(widthSpec);setMeasuredDimension(w,Math.round(w*((widget?165f:161f)/384)));
        }
        @Override protected void onDraw(Canvas c){
            boolean animate=animated();
            long now=android.os.SystemClock.uptimeMillis(),sinceTap=now-touchedAt;
            drawScene(c,animate?now%840000:0,animate?sinceTap:-1,animator!=null&&animator.isRunning());
            if(animate&&isAttachedToWindow()&&isShown()&&getWindowVisibility()==VISIBLE&&getLocalVisibleRect(visible))
                postInvalidateDelayed(sinceTap<1400?30:62);
        }
        void drawScene(Canvas c,long time,long tap,boolean walking){
            drawScene(c,time,tap,walking,true);
        }
        void drawScene(Canvas c,long time,long tap,boolean walking,boolean includeActor){
            float factor=getWidth()/384f;c.save();c.scale(factor,factor);
            Path outline=new Path();float corner=22*getResources().getDisplayMetrics().density/factor;
            if(widget)corner=22;
            outline.addRoundRect(new RectF(0,0,384,widget?165:205),corner,corner,Path.Direction.CW);c.clipPath(outline);
            if(widget)c.drawColor(cat?0xfffff7d9:0xffe1f3ff);
            picture(c,cat?sunny:city,0,0,384,155);
            long left=amount-expense;boolean over=left<0&&amount>0;
            String head=amount<=0?"월 예산 설정":over?"초과 금액":"남은 예산";
            String note;
            if(amount<=0)note="여기를 눌러 예산을 정하세요";
            else if(historic||days==0)note="지난 예산 기간이에요";
            else if(left<0)note="지출 내역을 확인해 보세요";
            else if(left==0)note="이번 달 예산을 모두 썼어요";
            else note="하루 "+won(left/days)+"씩 쓸 수 있어요";
            if(widget&&masked){
                style(21,true,cat?0xff4e3920:0xff214766);
                fit(cheer,337,21);mid(c,cheer,192,36);
            }else{
                if(widget&&amount==0)note="가계부에서 예산을 정하세요";
                style(16.6f,true,cat?0xff564521:0xff304d66);
                c.drawText(head,20,31,p);float labelEnd=p.measureText(head)+20;
                p.setColorFilter(new PorterDuffColorFilter(p.getColor(),PorterDuff.Mode.SRC_IN));
                picture(c,widget?(cat?ic_paw:ic_car):ic_edit,labelEnd+5,16,17,17);p.setColorFilter(null);
                style(12.5f,false,cat?0xff68522a:0xff365c7e);
                if(p.measureText(note)>160&&left>0&&days>0)note="하루 "+won(left/days)+"씩";
                float textWidth=fit(note,158,12.5f);
                c.drawText(note,20,51,p);
                float room=364-Math.max(20+textWidth,labelEnd+23)-13;
                String n=fmt(amount==0?0:Math.abs(left));float s=39;
                style(s,true,over?RED:INK);
                float measure=p.measureText(n)+.68f*p.measureText("원");
                s=Math.min(s,(room-2)/measure*s);
                float baseline=34.2f+.36f*s;p.setTextSize(.68f*s);
                float edge=364-p.measureText("원");c.drawText("원",edge,baseline-.4f,p);
                p.setTextSize(s);c.drawText(n,edge-2-p.measureText(n),baseline,p);
            }
            float x=20+344*position,actor=actorX();
            if(actor<(cat?327:317))picture(c,cat?flag_cat:flag_car,354,122,18,32);
            round(c,19,150,346,12,6,WHITE);round(c,20,151,344,10,5,cat?0xfffffae9:0xffe8f6ff);
            if(position>0){
                if(!over)p.setShader(new LinearGradient(20,151,Math.max(x,21),151,cat?0xffffb520:0xff448eff,cat?0xfffa920d:BLUE,Shader.TileMode.CLAMP));
                round(c,20,151,Math.max(2,344*position),10,5,over?RED:cat?GOLD:BLUE);p.setShader(null);
            }
            float lift=includeActor?actorArt.draw(c,actor,time,tap,walking):0;
            String pc=pct(expense,amount);
            String ds=historic||days==0?"기간 종료":days+"일 남음";
            float y=65-lift;
            style(pc.length()>9?11.6f:13.3f,true,WHITE);
            float nw=Math.max(46,p.measureText(pc)+19);
            style(12.1f,true,WHITE);float dw=Math.max(74,p.measureText(ds)+22),w=nw+dw;
            float bx=Math.min(370-w,Math.max(14,actor-w/2)),cut=bx+nw;
            round(c,bx,y,w,25,12.5f,over?RED:cat?0xff302c22:0xff204bb9);
            Path a=new Path();a.moveTo(actor-5,y+23);a.lineTo(actor+5,y+23);a.lineTo(actor,y+29);a.close();c.drawPath(a,p);
            style(pc.length()>9?11.6f:13.3f,true,WHITE);mid(c,pc,bx+nw/2,y+17);
            p.setColor(0x66ffffff);p.setStrokeWidth(1);c.drawLine(cut,y+6.8f,cut,y+18.5f,p);
            style(12.1f,true,WHITE);mid(c,ds,cut+dw/2,y+17);
            c.restore();
        }
    }
    static class Ring extends Painting {
        final Summary s;final java.util.List<String> keys;
        Ring(Context c,Summary s){super(c);this.s=s;keys=s.categories();}
        @Override protected void onDraw(Canvas c){
            c.save();c.scale(getWidth()/128f,getHeight()/128f);
            float angle=-90;long total=s.positive();RectF rect=new RectF(11,11,117,117);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(15);
            p.setColor(LINE);c.drawOval(rect,p);
            if(total>0){
                for(int i=0;i<keys.size();i++){
                    String k=keys.get(i);float sweep=360f*Math.max(0,s.totals.get(k))/total;
                    p.setColor(PAL[i%PAL.length]);
                    if(sweep>0)c.drawArc(rect,angle+Math.min(.95f,sweep/4),Math.max(.45f,sweep-1.9f),false,p);
                    angle+=sweep;
                }
                style(11,false,MUTE);mid(c,"가장 큰 지출",64,60);
                style(16,true,INK);fit(keys.get(0),80,16);mid(c,keys.get(0),64,83);
            }else{style(13,true,MUTE);mid(c,"지출 없음",64,69);}
            c.restore();
        }
    }
    static class Bars extends Painting {
        long[] data;String[] names;boolean warm;int selected=-1;
        Bars(Context c,boolean warm,long[] data,String[] names){super(c);this.warm=warm;this.data=data;this.names=names;}
        @Override protected void onDraw(Canvas c){
            if(data.length==0)return;
            c.save();c.scale(getWidth()/340f,getHeight()/124f);long high=1;
            for(long v:data)high=Math.max(high,Math.abs(v));
            p.setStrokeWidth(.8f);p.setColor(LINE);for(int y:new int[]{10,52,94})c.drawLine(0,y,340,y,p);
            float step=340f/data.length,bw=Math.min(39,step*.62f);
            for(int i=0;i<data.length;i++){
                float h=Math.max(2.7f,84f*Math.abs(data[i])/high),x=step*(i+.5f);
                boolean peak=data[i]==high;
                round(c,x-bw/2,94-h,bw,h,Math.min(5,bw/3),data[i]<0?GREEN:data[i]==0?LINE:
                        warm?(peak?0xffed9a13:0xffffdc83):(peak?BLUE:0xff9ac2fe));
                style(11.4f,peak,peak?INK:MUTE);float half=p.measureText(names[i])/2;
                mid(c,names[i],Math.max(half,Math.min(340-half,x)),115);
            }c.restore();
        }
    }
}
