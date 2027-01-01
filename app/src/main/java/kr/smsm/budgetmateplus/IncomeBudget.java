package kr.smsm.budgetmateplus;

import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

/** Keep pay, savings and optional top-ups separate from the recurring budget. */
final class IncomeBudget {
    private static final int MINT=0xffe8f7f1;
    private IncomeBudget(){}

    static void link(MainActivity a,LinearLayout p,Span period,Summary s){
        if(s.income==0)return;
        a.line(p);
        LinearLayout bar=a.full(p,a.row());bar.setMinimumHeight(a.dp(45));
        a.icon(bar,ic_in,18,GREEN);a.space(bar,7);
        String label=s.extra>0?"예산에 더한 수입 "+s.extraCount+"건":s.salary==s.income?"월급과 수입 관리":"수입을 예산에 더하기";
        a.flex(bar,a.one(label,13.5f,INK,true));
        TextView value=a.scale(a.one(s.extra>0?"+"+won(s.extra):s.salary==s.income?"내역":"선택",14,GREEN,true),10,14);
        value.setMaxWidth(a.dp(Math.max(92,a.pane()/2-32)));
        a.fit(bar,value);a.space(bar,4);a.icon(bar,ic_next,16,MUTE);
        a.press(bar,()->a.group("수입 내역",period,"",INCOME,false));
    }

    static Switch toggle(MainActivity a,LinearLayout row,boolean enabled){
        Switch sw=a.fit(row,new Switch(a));
        sw.setMinHeight(a.dp(46));sw.setSwitchMinWidth(a.dp(43));
        int[][] states={{android.R.attr.state_checked},{}};
        sw.setThumbTintList(new ColorStateList(states,new int[]{GREEN,0xfff7f8fa}));
        sw.setTrackTintList(new ColorStateList(states,new int[]{0xff9bd9c8,0xffced4db}));
        sw.setChecked(enabled);
        return sw;
    }
    static void editor(MainActivity a,LinearLayout p,EditText amount){
        Entry e=a.edit;
        a.space(p,9);
        a.segment(p,new String[]{"일반 수입","월급"},e.salary()?1:0,type->{
            e.setIncomeType(type);a.show();
        });
        a.space(p,9);
        if(e.salary()){
            a.message(p,"월급은 저축률과 소비율의 기준이에요. 월 예산에는 더하지 않아요.");
            return;
        }
        Span cycle=cycle(e.date(),a.start);
        List<Entry> other=a.db.raw(cycle);
        other.removeIf(t->t.id==e.id);
        long without=new Summary(other,a.today).budget(a.db.allowance(cycle));
        LinearLayout box=a.full(p,a.col());a.pad(box,12,7);
        LinearLayout row=a.full(box,a.row());
        a.flex(row,a.one("이 기간 예산에 더하기",14.5f,INK,true));
        Switch sw=toggle(a,row,e.budgetIncome());sw.setContentDescription("수입 예산 반영");
        TextView hint=a.full(box,a.text("",12.6f,SUB,false));a.space(box,4);
        Runnable draw=()->{
            boolean on=e.budgetIncome();
            box.setBackground(a.shape(on?MINT:FAINT,14,on?0xffb6e5d6:LINE));
            String msg=!on?"수입으로만 기록해요.":e.date().isAfter(a.today)?
                md(e.date())+"부터 "+won(e.amount)+"을 더해요.":
                "총 예산 "+won(without+e.amount);
            hint.setText(cycle.title()+"  ·  "+msg);
        };
        sw.setOnCheckedChangeListener((v,checked)->{e.addToBudget=checked;draw.run();});
        a.press(box,sw::toggle);a.watch(amount,v->draw.run());draw.run();
    }

    static void summary(MainActivity a,LinearLayout p,Span span,Summary s){
        long base=a.db.limit(span),increase=a.db.increase(span);
        a.space(p,10);a.line(p);a.space(p,6);
        a.meta(p,"기본 월 예산",won(base),INK);
        if(increase>0)a.meta(p,"일회성 증액","+"+won(increase),GREEN);
        a.meta(p,"예산에 더한 수입 "+s.extraCount+"건","+"+won(s.extra),GREEN);
        a.meta(p,"총 예산",won(s.budget(base+increase)),INK);
        if(s.upcoming>0)a.meta(p,"입금일에 반영 예정","+"+won(s.upcoming),SUB);
        a.space(p,4);
        a.message(p,"스위치를 켠 수입만 이 기간의 예산에 더해요. 거래를 누르면 월급이나 저축으로 바꿀 수 있어요.");
    }
    static void quick(MainActivity a,LinearLayout row,Entry e){
        if(!e.canAdd())return;
        a.space(row,8);Switch sw=toggle(a,row,e.budgetIncome());
        sw.setContentDescription(e.name+" "+won(e.amount)+" 예산 반영");
        sw.setOnCheckedChangeListener((button,on)->{
            int x=a.scroll.getScrollY(),y=a.other.getScrollY();
            if(!a.db.setBudgetIncome(e,on))a.toast("거래가 바뀌었어요. 다시 확인해 주세요.");
            else BudgetWidget.refresh(a);
            a.show();ScrollView left=a.scroll,right=a.other;
            left.post(()->{left.scrollTo(0,x);right.scrollTo(0,y);});
        });
    }

    static void analysis(MainActivity a,LinearLayout p,Span span,Summary month){
        LocalDate end=span.to.isAfter(a.today)?a.today.plusDays(1):span.to;
        Span recorded=new Span(span.from,end.isBefore(span.from)?span.from:end);
        Summary s=new Summary(recorded.select(month.items),a.today);
        LinearLayout card=a.card(p,16);
        a.heading(card,"월급 대비 저축과 소비",null);
        a.space(card,7);
        LinearLayout pay=a.full(card,a.row());pay.setMinimumHeight(a.dp(43));
        a.flex(pay,a.one("월급 합계",14,SUB,true));
        a.fit(pay,a.one(won(s.salary),18,INK,true));a.space(pay,3);a.icon(pay,ic_next,16,MUTE);
        a.press(pay,()->{
            if(s.salary>0)a.group("월급 내역",recorded,SALARY,INCOME,false);
            else a.group("수입 내역",span,"",INCOME,false);
        });
        a.line(card);
        bar(a,card,s,"저축",s.savings,GREEN,()->a.group("저축 내역",recorded,"",SAVING,false));
        boolean payday=a.db.byPayday();
        long used=payday?month.usage():s.usage();
        bar(a,card,s,"소비",used,a.warm?0xffd4810b:BLUE,()->a.group("소비 내역",payday?span:recorded,"",SPEND,false));
        a.space(card,13);
        if(s.salary==0){
            a.message(card,"수입 거래에서 ‘월급’을 선택하면 월급 대비 비율이 표시돼요.");
            a.space(card,9);a.full(card,a.button("수입 내역에서 월급 선택",true,()->a.group("수입 내역",span,"",INCOME,false)));
        }else{
            long rest=s.salary-s.savings-used;
            a.line(card);a.meta(card,rest<0?"월급 초과분":"저축·소비 후 월급",won(Math.abs(rest)),rest<0?RED:INK);
            a.message(card,payday?"받은 월급을 기준으로 계산해요. 소비에는 이번 예산에 해당하는 카드 납부액과 그 외 순지출을 포함해요.":(span.has(a.today)?"오늘까지의 ":"이 기간의 ")+"월급 기준이에요. 소비는 환불을 뺀 지출이며 다른 수입은 비율에 포함하지 않아요.");
        }
    }
    static void bar(MainActivity a,LinearLayout p,Summary s,String name,long value,int color,Runnable click){
        LinearLayout row=a.full(p,a.col());
        LinearLayout header=a.full(row,a.row());header.setMinimumHeight(a.dp(38));
        a.fit(header,a.one(name,14,INK,true));a.space(header,8);
        a.flex(header,a.scale(a.one(won(value),14,SUB,false),10,14));
        a.fit(header,a.one(s.wageShare(value),16,color,true));
        a.space(header,3);a.icon(header,ic_next,15,MUTE);
        LinearLayout track=a.full(row,a.row());track.setBackground(a.shape(FAINT,6,0));
        float fraction=s.salary==0?0:Math.min(1f,(float)value/s.salary);
        if(fraction>0){
            View fill=new View(a);fill.setBackground(a.shape(color,6,0));a.add(track,fill,0,8,fraction);
        }
        if(fraction<1)a.add(track,new Space(a),0,8,1-fraction);
        a.space(row,5);a.press(row,click);
    }
}
