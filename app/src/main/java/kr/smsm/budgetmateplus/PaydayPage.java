package kr.smsm.budgetmateplus;

import android.app.AlertDialog;
import android.widget.*;
import java.time.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

/** Preview an independent card cutoff without moving the monthly boundary. */
final class PaydayPage {
    static final String TITLE="카드 예산 기준";
    final MainActivity a;
    int day;
    boolean enabled;
    YearMonth example;
    PaydayPage(MainActivity a){this.a=a;}
    void setting(LinearLayout parent){
        String detail=a.db.byPayday()?"납부일 기준  ·  월급일 "+a.db.salaryDay()+"일":"사용일 기준  ·  월급일 설정 안 함";
        a.setting(parent,ic_credit,TITLE,detail,this::open);
    }
    void open(){
        enabled=a.db.byPayday();day=enabled?a.db.salaryDay():21;
        example=YearMonth.from(a.today);a.go("payday");
    }
    void pickDay(){
        String[] choices=new String[31];
        for(int i=1;i<=31;i++)choices[i-1]=i==31?"31일  ·  말일":i+"일";
        new AlertDialog.Builder(a).setTitle("월급일").setSingleChoiceItems(choices,day-1,(d,i)->{
            day=i+1;d.dismiss();a.show();
        }).setNegativeButton("취소",null).show();
    }
    void save(){
        a.db.savePayday(enabled?day:0);
        BudgetWidget.refresh(a);a.back();
    }
    void draw(){
        a.layout(TITLE,true,-1);
        LinearLayout form=a.card(a.first,16);
        LinearLayout top=a.heading(form,"월 예산에 넣을 날짜",null);
        a.fit(top,a.one("월 시작일 "+a.start+"일",12,SUB,true));
        a.space(form,12);
        a.segment(form,new String[]{"사용일 기준","납부일 기준"},enabled?1:0,i->{enabled=i==1;a.show();});
        a.space(form,14);
        CardBudget rule=new CardBudget(day);
        if(enabled){
            PaymentEditor.option(a,a.full(form,a.row()),"월급일",day+"일",this::pickDay);
            a.space(form,12);
            a.message(form,"모든 카드에 같은 기준을 적용해요. 월급일 전날까지 납부하는 금액은 지난달, 월급일 당일부터는 이번 달 예산에 넣어요.");
            if(day>=29){a.space(form,5);a.message(form,"월급일이 없는 달은 말일을 기준으로 해요.");}
            LocalDate boundary=point(example,day);
            a.space(form,12);
            LinearLayout sample=a.full(form,a.col());a.pad(sample,12,8);
            sample.setBackground(a.shape(a.warm?0xfffff7e3:0xffedf4ff,15,0));
            for(LocalDate d:new LocalDate[]{boundary.minusDays(1),boundary})
                a.meta(sample,md(d)+" 납부",rule.periodFor(d,a.start).budgetName(),d.equals(boundary)?a.primary:INK);
        }else a.message(form,"카드 지출은 사용한 달에, 할부는 사용한 달부터 한 회차씩 예산에 넣어요.");
        a.space(form,16);
        a.full(form,a.button("설정 저장",false,this::save));
        a.space(form,10);
        a.message(form,"월 시작일은 그대로 유지해요. 납부일이 없는 거래와 중도상환은 실제 거래일을 따릅니다.");
        LinearLayout box=a.card(a.second,16);
        a.heading(box,enabled?"카드별 납부일 미리보기":"카드별 결제일",null);a.space(box,12);
        if(enabled){
            LinearLayout nav=a.full(box,a.row());
            a.fit(nav,a.button("이전 달",true,()->{example=example.minusMonths(1);a.show();}));
            a.flex(nav,a.center(example.getYear()+"년 "+example.getMonthValue()+"월",16,INK,true));
            a.fit(nav,a.button("다음 달",true,()->{example=example.plusMonths(1);a.show();}));
            a.space(box,12);
            Collection<Billing.Card> saved=a.db.cards().values();
            for(Billing.Card card:saved)preview(box,card,rule);
            if(!saved.isEmpty())a.line(box);
            a.space(box,10);
            a.message(box,saved.isEmpty()?"카드별 결제일을 등록하면 납부일과 반영할 예산을 확인할 수 있어요.":"등록한 결제일 기준이에요. 직접 지정한 청구일이 있으면 그 날짜로 계산해요.");
        }else a.message(box,"납부일 기준을 선택하면 카드별로 어느 달 예산에 들어가는지 미리 볼 수 있어요.");
        a.space(box,12);a.full(box,a.button("카드별 결제일 관리",true,a.cards::open));
    }
    private void preview(LinearLayout parent,Billing.Card card,CardBudget rule){
        LocalDate bill=point(example,card.day);
        Span target=rule.periodFor(bill,a.start);
        a.line(parent);a.space(parent,12);
        LinearLayout row=a.full(parent,a.row());
        a.emblem(row,ic_credit,INK,a.pale,34);a.space(row,10);
        LinearLayout info=a.flex(row,a.col());
        a.full(info,a.one(card.name,15,INK,true));a.space(info,4);
        a.full(info,a.one(md(bill)+" 납부 예정",12.5f,SUB,false));
        a.space(row,6);a.fit(row,a.one(target.budgetName(),14,YearMonth.from(target.from).equals(example)?a.primary:INK,true));
        a.space(parent,12);
    }
}
