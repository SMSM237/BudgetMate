package kr.smsm.budgetmateplus;

import android.app.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

/** A separate draft. Changing how card spending is grouped must never move
 * the monthly boundary, a cash transaction or the recurring allowance. */
final class PaydayPage {
    static final String TITLE="월급일과 카드 이월";
    final MainActivity a;
    int day;
    boolean enabled,alwaysDefer,fromPayday;
    String main;
    LocalDate example;
    PaydayPage(MainActivity a){this.a=a;}
    void setting(LinearLayout parent){
        String detail=a.db.byPayday()?"매월 "+a.db.salaryDay()+"일  ·  "+a.db.mainCard():"사용일 기준  ·  월급일 설정 안 함";
        a.setting(parent,ic_credit,TITLE,detail,this::open);
    }
    void open(){
        enabled=a.db.byPayday();day=enabled?a.db.salaryDay():21;main=a.db.mainCard();
        alwaysDefer=a.pref.getBoolean(Book.DEFER_ALL,false);
        fromPayday=a.pref.getBoolean(Book.FROM_PAYDAY,true);
        example=a.today;a.go("payday");
    }
    void pickDay(){
        String[] choices=new String[31];
        for(int i=1;i<=31;i++)choices[i-1]=i==31?"31일  ·  말일":i+"일";
        new AlertDialog.Builder(a).setTitle("월급일").setSingleChoiceItems(choices,day-1,(d,i)->{
            day=i+1;d.dismiss();a.show();
        }).setNegativeButton("취소",null).show();
    }
    void pickMain(){
        List<Billing.Card> cards=new ArrayList<>(a.db.cards().values());
        String[] choices=new String[cards.size()+1];
        for(int i=0;i<cards.size();i++){
            Billing.Card c=cards.get(i);choices[i]=c.name+"  ·  매월 "+c.day+"일 납부";
        }
        choices[cards.size()]="＋ 카드별 결제일 등록";
        new AlertDialog.Builder(a).setTitle("메인 카드 선택").setItems(choices,(d,i)->{
            if(i==cards.size()){a.cards.open();return;}
            main=cards.get(i).name;a.show();
        }).setNegativeButton("취소",null).show();
    }
    void pickDate(){
        new DatePickerDialog(a,(v,y,m,d)->{example=LocalDate.of(y,m+1,d);a.show();},
                example.getYear(),example.getMonthValue()-1,example.getDayOfMonth()).show();
    }
    void save(){
        if(enabled&&!a.db.cards().containsKey(Billing.key(main))){pickMain();return;}
        a.db.savePayday(enabled?day:0,enabled?main:"",alwaysDefer,fromPayday);
        BudgetWidget.refresh(a);a.back();
    }
    void draw(){
        a.layout(TITLE,true,-1);
        Map<String,Billing.Card> saved=a.db.cards();
        Billing.Card chosen=saved.get(Billing.key(main));
        LinearLayout form=a.card(a.first,16);
        LinearLayout top=a.heading(form,"카드 지출 기준",null);
        a.fit(top,a.one("월 시작일 "+a.start+"일",12,SUB,true));
        a.space(form,12);
        a.segment(form,new String[]{"사용일 기준","월급일 기준"},enabled?1:0,i->{enabled=i==1;a.show();});
        a.space(form,12);
        if(enabled){
            LinearLayout fields=a.full(form,a.row());
            PaymentEditor.option(a,fields,"월급일",day+"일",this::pickDay);
            a.space(fields,10);
            PaymentEditor.option(a,fields,"메인 카드",chosen==null?"카드 선택":chosen.name,this::pickMain);
            a.space(form,12);
            a.full(form,a.one("서브 카드",13,SUB,true));a.space(form,6);
            a.segment(form,new String[]{"납부일에 따라 이월","항상 한 달 이월"},alwaysDefer?1:0,i->{alwaysDefer=i==1;a.show();});
            a.space(form,9);
            a.message(form,alwaysDefer?"서브 카드 사용액은 한 달씩 이월해요.":"메인 카드 납부일과 서브 카드 납부일 사이에 월급일이 있으면 서브 카드 사용액을 이월해요.");
            LinearLayout row=a.full(form,a.row());
            String title="월급일 당일부터 쓴 금액도 이월";
            a.flex(row,a.scale(a.one(title,14,INK,true),11,14));
            Switch late=IncomeBudget.toggle(a,row,fromPayday);late.setContentDescription(title);a.press(row,late::toggle);
            late.setOnCheckedChangeListener((v,on)->{fromPayday=on;a.show();});
            if(fromPayday)a.message(form,"메인 카드도 포함해요. 조건이 겹쳐도 한 달만 넘겨요.");
            if(day>28){a.space(form,5);a.message(form,"월급일이 없는 달은 말일을 적용해요.");}
            a.space(form,11);
        }else{
            a.message(form,"기존처럼 카드를 쓴 날짜를 기준으로 월 지출을 계산해요. 월 시작일은 별도로 설정할 수 있어요.");
            a.space(form,16);
        }
        if(enabled&&chosen==null){
            a.full(form,a.button(saved.isEmpty()?"카드별 결제일 등록":"메인 카드 선택",false,saved.isEmpty()?a.cards::open:this::pickMain));
        }else a.full(form,a.button("설정 저장",false,this::save));
        if(!enabled)return;
        LinearLayout box=a.card(a.second,16);
        LinearLayout heading=a.heading(box,"카드별 미리보기",null);
        TextView change=a.fit(heading,a.chip(md(example)+" 사용  〉",a.primary,a.pale));
        change.setMinHeight(a.dp(38));a.press(change,this::pickDate);a.space(box,9);
        if(chosen==null){
            a.message(box,"메인 카드를 선택하면 같은 날 결제한 금액이 어느 달 예산에 들어가는지 비교할 수 있어요.");
            return;
        }
        CardBudget rule=new CardBudget(day,chosen,alwaysDefer,fromPayday);
        preview(box,chosen,rule);
        for(Billing.Card c:saved.values())if(c!=chosen)preview(box,c,rule);
        a.space(box,12);
        a.message(box,"사용일을 눌러 다른 날짜도 확인하세요. 직접 지정한 청구일이 있으면 그 날짜를 적용해요.");
        a.space(box,12);a.full(box,a.button("카드별 결제일 관리",true,a.cards::open));
    }
    private void preview(LinearLayout parent,Billing.Card card,CardBudget rule){
        Entry e=new Entry();e.at=epoch(example);e.source=card.name;card.use(e);
        LocalDate bill=Billing.first(e);
        boolean main=rule.primary(e.source),carry=rule.carry(e,bill,0);
        Span target=cycle(rule.first(e,a.start),a.start);
        a.line(parent);a.space(parent,12);
        LinearLayout row=a.full(parent,a.row());
        a.fit(row,a.chip(main?"메인":"서브",main?a.primary:SUB,main?a.pale:FAINT));a.space(row,7);
        a.flex(row,a.one(card.name,15,INK,true));a.space(row,6);
        a.fit(row,a.one(target.budgetName(),14,carry?BLUE:INK,true));
        a.space(parent,5);
        LinearLayout info=a.full(parent,a.row());
        a.flex(info,a.one(md(bill)+" 납부 예정",13,SUB,false));
        a.fit(info,a.one(carry?"다음 달로 이월":"사용한 달에 반영",12.5f,carry?BLUE:MUTE,false));
        a.space(parent,12);
    }
}
