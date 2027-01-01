package kr.smsm.budgetmateplus;

import android.app.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.Billing.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

final class BillingPage {
    final MainActivity a;
    Entry draft;
    String fixed="",rate="",cap="";
    BillingPage(MainActivity a){this.a=a;}
    void open(){
        draft=new Entry(a.edit);
        fixed=draft.discountType==FIXED?fmt(draft.discountValue):"";
        rate=draft.discountType==RATE?Installments.percent((int)draft.discountValue).replace("%",""):"";
        cap=draft.discountCap>0?fmt(draft.discountCap):"";
        a.go("billing");
    }
    void choose(){
        if(!draft.advances.isEmpty()){a.toast("중도상환 기록을 되돌리면 결제일을 변경할 수 있어요.");return;}
        List<Card> list=new ArrayList<>(a.db.cards().values());
        String[] options=new String[list.size()+2];
        for(int i=0;i<list.size();i++){
            Card c=list.get(i);options[i]=c.name+"   ·   매월 "+c.day+"일";
        }
        options[list.size()]="＋ 카드별 결제일 등록";
        options[list.size()+1]="등록한 결제일 사용 안 함";
        new AlertDialog.Builder(a).setTitle("카드 선택").setItems(options,(d,i)->{
            if(i==list.size()){a.cards.open();return;}
            if(i<list.size()){
                Card card=list.get(i);card.use(draft);draft.source=card.name;
            }else{draft.payDay=draft.closeDay=0;draft.firstBill=0;}
            draft.keepBilling=true;draft.autoBill=false;a.show();
        }).setNegativeButton("취소",null).show();
    }
    void firstDate(){
        if(!draft.advances.isEmpty()){a.toast("중도상환 기록이 있어 결제일을 유지해요.");return;}
        LocalDate d=first(draft);
        DatePickerDialog dialog=new DatePickerDialog(a,(v,y,m,n)->{
            draft.firstBill=LocalDate.of(y,m+1,n).toEpochDay();draft.keepBilling=true;draft.autoBill=false;a.show();
        },d.getYear(),d.getMonthValue()-1,d.getDayOfMonth());
        dialog.getDatePicker().setMinDate(epoch(draft.date()));
        dialog.getDatePicker().setMaxDate(epoch(draft.date().plusMonths(12).plusDays(1))-1);
        dialog.show();
    }
    String validate(){
        draft.discountValue=0;draft.discountCap=0;
        if(draft.discountType==FIXED)draft.discountValue=digits(fixed);
        if(draft.discountType==RATE){
            try{draft.discountValue=Installments.readRate(rate);}
            catch(IllegalArgumentException ex){return "0% 초과 100% 이하로 소수점 두 자리까지 입력하세요.";}
            draft.discountCap=digits(cap);
        }
        if(draft.discountType!=NONE&&(draft.amount<1||draft.amount<draft.months))return "거래에서 총 결제 금액을 먼저 입력하세요.";
        if(draft.discountType==RATE&&draft.discountValue>0&&discount(draft)<1)return "할인액이 1원 미만이에요. 할인율을 확인하세요.";
        String issue=problem(draft);
        if(issue.isEmpty()&&Repayments.firstSettled(draft)){
            try{Repayments.schedule(draft,a.start);}
            catch(IllegalArgumentException ex){return "이 할인액으로는 저장된 상환액과 회차가 맞지 않아요. 상환 기록을 되돌린 후 수정하세요.";}
        }
        return issue;
    }
    void apply(){
        String issue=validate();
        if(!issue.isEmpty()){a.toast(issue);return;}
        a.edit=new Entry(draft);a.back();
    }
    void draw(){
        a.layout("카드 결제일과 할인",true,-1);
        a.gap();TextView action=a.fit(a.bar,a.chip("적용",a.primary,a.pale));action.setMinHeight(a.dp(37));
        a.press(action,this::apply);
        LinearLayout c=a.card(a.first,16);
        LinearLayout h=a.full(c,a.row());a.flex(h,a.one(draft.name.isEmpty()?"승인 금액":draft.name,17,INK,true));
        a.space(h,5);a.fit(h,a.one(won(draft.amount),17,INK,true));
        a.space(c,6);a.full(c,a.one(draft.date()+"  ·  "+(draft.months>1?draft.months+"개월 할부":draft.months==1?"일시불":"개월 수 확인 필요"),13,SUB,false));
        a.space(c,12);a.line(c);a.space(c,10);
        LinearLayout card=a.full(c,a.row());a.flex(card,a.one("결제 카드",13.5f,SUB,true));
        String name=draft.payDay==0?"카드 선택":draft.source+"  ·  "+draft.payDay+"일";
        TextView choose=a.fit(card,a.chip(name+"  〉",a.primary,a.pale));
        choose.setContentDescription("결제 카드 선택");choose.setMaxWidth(a.dp(Math.max(132,a.pane()-130)));choose.setMinHeight(a.dp(40));
        a.press(card,this::choose);
        a.space(c,7);
        LinearLayout date=a.full(c,a.row());a.flex(date,a.one(draft.months>1?"첫 청구일":"카드 청구일",13.5f,SUB,true));
        TextView when=a.fit(date,a.chip(first(draft)+"  〉",a.primary,a.pale));
        when.setContentDescription("청구일 지정");when.setMinHeight(a.dp(40));a.press(date,this::firstDate);
        a.space(c,7);
        if(draft.advances.isEmpty()&&draft.firstBill!=0){
            TextView auto=a.fit(c,a.chip("자동 계산으로 복원",GREEN,0xffe5f7ee));a.press(auto,()->{draft.firstBill=0;a.show();});
        }else if(Repayments.firstSettled(draft))a.message(c,"1회차는 중도상환에 포함됐어요. 할인을 수정해도 실제 납부액은 그대로 두고 잔금을 다시 계산해요.");
        else if(!draft.advances.isEmpty())a.message(c,"중도상환 일정은 유지하고 할인 조건만 수정할 수 있어요.");
        else if(draft.payDay==0)a.message(c,"가계부에는 거래일에 기록해요. 카드 청구일을 따로 지정할 수 있어요.");
        else a.message(c,"매월 "+(draft.closeDay==31?"말일":draft.closeDay+"일")+" 마감 · 월 예산은 "+(a.db.byPayday()?"월급일 이월":"사용일")+" 기준이에요.");
        a.space(c,12);a.line(c);a.space(c,13);
        LinearLayout offHead=a.heading(c,"청구할인",null);
        TextView compact=a.fit(offHead,a.chip("",GREEN,0xffe5f7ee));
        compact.setMaxWidth(a.dp(Math.max(130,a.pane()-123)));
        a.space(c,10);
        a.segment(c,new String[]{"없음","정액 할인","정률 할인"},draft.discountType,i->{draft.discountType=i;a.show();});
        LinearLayout summary=a.card(a.second,17);
        LinearLayout result=a.full(summary,a.col());
        a.space(summary,12);
        TextView apply=a.full(summary,a.button("거래에 적용",false,this::apply));
        a.space(summary,10);a.message(summary,"거래 화면에서 저장하면 장부에 반영돼요. 카드사에 변경을 요청하지 않아요.");
        Runnable update=()->{
            String issue=validate();apply.setEnabled(issue.isEmpty());apply.setAlpha(issue.isEmpty()?1f:.45f);
            result.removeAllViews();a.heading(result,"결제 예상액",null);a.space(result,11);
            compact.setVisibility(!a.wide&&issue.isEmpty()?View.VISIBLE:View.GONE);
            if(!issue.isEmpty()){a.full(result,a.text(issue,14,RED,false));return;}
            long net=preview(result);
            compact.setText((Repayments.firstSettled(draft)?"납부 후 잔금 ":net<0?"남는 할인 ":draft.months>1?"첫 청구액 ":"청구액 ")+won(Math.abs(net)));
        };
        if(draft.discountType==FIXED){
            a.repayment.caption(c,"할인 금액 (원)");
            EditText value=a.repayment.money(c,fixed,"할인 금액",21,48);
            a.repayment.bindAmount(value,s->{fixed=s;update.run();});
        }else if(draft.discountType==RATE){
            a.space(c,10);
            LinearLayout fields=a.full(c,a.row());LinearLayout l=a.add(fields,a.col(),0,-2,.78f);
            a.space(fields,8);LinearLayout r=a.add(fields,a.col(),0,-2,1.22f);
            a.full(l,a.one("할인율 (%)",12.5f,SUB,true));a.space(l,6);
            a.full(r,a.one("최대 할인액 (원, 선택)",12.5f,SUB,true));a.space(r,6);
            EditText percent=a.full(l,a.field(rate,"0",true));percent.setTextSize(19);percent.setMinHeight(a.dp(48));
            percent.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
            percent.setContentDescription("할인율");percent.setSelectAllOnFocus(true);
            a.watch(percent,s->{rate=s;update.run();});
            EditText max=a.repayment.money(r,cap,"최대 할인액",19,48);max.setHint("한도 없음");
            a.repayment.bindAmount(max,s->{cap=s;update.run();});
        }
        if(draft.discountType!=NONE){
            a.space(c,10);
            a.message(c,Repayments.firstSettled(draft)?"청구할인은 1회차를 포함한 중도상환일에 한 번만 반영해요.":
                draft.months>1?"승인 총액으로 계산한 할인을 첫 회차에 한 번 빼요. 1회차 포함 중도상환을 기록하면 상환일에 반영해요.":"승인 금액을 기준으로 계산해요. 1원 미만은 버려요.");
        }
        update.run();
    }
    long preview(LinearLayout root){
        long d=discount(draft),total=draft.amount-d,firstNet=total,fees=0;
        boolean plan=draft.months>1&&draft.amount>=draft.months;
        if(plan){
            total=0;firstNet=0;
            for(Entry row:charges(draft,a.start)){
                if(row.date().equals(first(draft))&&row.part!=Repayments.EARLY)firstNet+=row.spend();
                total+=row.spend();fees+=row.fee;
            }
        }
        boolean paid=Repayments.firstSettled(draft);
        if(paid)firstNet=draft.amount-draft.advances.get(0).cleared(draft);
        if(a.wide){
        LinearLayout panel=a.full(root,a.col());a.pad(panel,14,13);
        panel.setBackground(a.shape(a.warm?0xfffff7e3:0xffedf4ff,15,0));
        a.full(panel,a.one(paid?md(draft.advances.get(0).date)+" 납부 직후 잔금":md(first(draft))+(firstNet<0?" 차감 후 남는 할인":plan?" 첫 청구액":" 청구액"),13,SUB,true));a.space(panel,5);
        a.full(panel,a.scale(a.one(won(Math.abs(firstNet)),26,INK,true),17,26));
        if(d>0){a.space(panel,7);a.full(panel,a.one(won(d)+" 할인",14,GREEN,true));}
        a.space(root,11);
        }
        if(!paid)a.meta(root,draft.first>1?"가계부 시작일":"가계부 사용일",draft.date().toString(),INK);
        if(assigned(draft)&&!paid)a.meta(root,plan?"첫 청구일":"카드 청구일",first(draft).toString(),GREEN);
        if(a.db.byPayday()&&assigned(draft)){
            LocalDate date=paid?draft.advances.get(0).date:a.db.cardBudget().first(draft,a.start);
            a.meta(root,plan?"첫 반영 예산":"반영 예산",cycle(date,a.start).budgetName(),INK);
        }
        a.meta(root,"승인 금액",won(draft.amount),INK);
        a.meta(root,"청구할인",d>0?"−"+won(d):"없음",GREEN);
        if(plan&&draft.first>1)a.meta(root,"이전 회차 원금 제외","−"+won(draft.amount-Installments.outstanding(draft,draft.first-1)),SUB);
        if(plan)a.meta(root,"예상 이자 · 정산액","+"+won(fees),SUB);
        a.space(root,4);a.line(root);a.space(root,5);
        a.meta(root,plan?"기록 회차 합계":"할인 후 지출",won(total),INK);
        if(paid)a.meta(root,"1회차 포함 납부액",won(draft.advances.get(0).paid()),GREEN);
        if(plan){a.space(root,6);TextView schedule=a.fit(root,a.chip("회차별 예정표  〉",a.primary,a.pale));schedule.setMinHeight(a.dp(38));a.press(schedule,()->PaymentEditor.preview(a,draft));}
        return firstNet;
    }
    void entry(LinearLayout box,EditText amount,EditText source){
        Entry edit=a.edit;
        Map<String,Card> cards=a.db.cards();
        a.space(box,12);LinearLayout block=a.full(box,a.col());
        block.setBackground(a.shape(a.warm?0xfffffaed:0xfff2f6ff,14,a.warm?0xfff1e2bb:LINE));a.pad(block,13,12);
        LinearLayout bar=a.full(block,a.row());
        a.flex(bar,a.one("카드 결제일 · 청구할인",14.5f,INK,true));a.fit(bar,a.one("설정  〉",13,SUB,true));
        TextView line=a.full(block,a.text("",13,GREEN,true));a.press(block,this::open);
        Runnable paint=()->{
            String issue=problem(edit);
            line.setVisibility(active(edit)?View.VISIBLE:View.GONE);
            if(active(edit)){
                line.setPadding(0,a.dp(7),0,0);
                line.setTextColor(issue.isEmpty()?GREEN:RED);
                long off=discount(edit);
                String detail=Repayments.firstSettled(edit)?md(edit.advances.get(0).date)+" 1회차 포함 납부":md(edit.date())+(edit.first>1?" 시작":" 사용")+(assigned(edit)?"  ·  "+md(first(edit))+(edit.months>1?" 첫 청구":" 청구"):"");
                if(off>0)detail+="  ·  "+won(off)+" 할인";
                if(edit.months==1)detail+="  ·  "+won(edit.amount-off);
                line.setText(issue.isEmpty()?detail:issue);
            }
        };
        a.watch(amount,v->paint.run());
        a.watch(source,v->{
            if(!edit.advances.isEmpty())return;
            if(CardLinks.eligible(edit)){
                CardLinks.assign(edit,v,cards);
            }else{
                Card match=cards.get(key(v));edit.firstBill=0;edit.payDay=edit.closeDay=0;edit.autoBill=false;
                if(match!=null)match.use(edit);
            }
            paint.run();
        });
        paint.run();
    }
}
