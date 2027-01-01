package kr.smsm.budgetmateplus;

import android.app.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Art.*;

final class PaymentEditor {
    static void pick(MainActivity a,Entry e,Runnable changed){
        if(!e.advances.isEmpty()){a.toast("중도상환 기록을 되돌린 후 결제 방식을 수정하세요.");return;}
        String[] terms=new String[Installments.MAX_TERM];
        terms[0]="일시불";
        for(int i=1;i<terms.length;i++)terms[i]=(i+1)+"개월 할부";
        new AlertDialog.Builder(a).setTitle("결제 방식").setSingleChoiceItems(terms,e.months-1,(dialog,index)->{
            if(e.amount>0&&index+1>e.amount){a.toast("결제 금액보다 개월 수가 커요.");return;}
            e.months=index+1;if(e.first>e.months)e.first=1;if(e.months==1)e.rate=0;
            dialog.dismiss();changed.run();
        }).setNegativeButton("취소",null).show();
    }
    static void start(MainActivity a,Entry e){
        String[] options=new String[e.months];
        for(int i=0;i<options.length;i++)options[i]=(i+1)+"회차부터  ·  남은 "+(e.months-i)+"회";
        new AlertDialog.Builder(a).setTitle("이번에 기록할 회차").setSingleChoiceItems(options,e.first-1,(d,j)->{
            e.first=j+1;d.dismiss();a.show();
        }).setNegativeButton("취소",null).show();
    }
    static void rate(MainActivity a,Entry e){
        LinearLayout layout=a.col();a.pad(layout,22,12);
        a.message(layout,"카드사에 표시된 연간 할부 수수료율을 입력하세요. 예를 들어 연 12.5%는 12.5로 입력하세요.");
        a.space(layout,10);EditText value=a.full(layout,a.field(e.rate==0?"":Installments.percent(e.rate).replace("%",""),"0.00",true));
        value.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        value.setSelectAllOnFocus(true);value.setContentDescription("연 이율 입력");
        a.space(layout,9);a.message(layout,"남은 원금과 월별 일수로 추정해요. 실제 청구일과 수수료는 카드사 명세서를 확인하세요.");
        AlertDialog d=new AlertDialog.Builder(a).setTitle("연 이율 (%)").setView(layout)
            .setNeutralButton("무이자",(dlg,i)->{e.rate=0;a.show();}).setNegativeButton("취소",null)
            .setPositiveButton("적용",null).create();
        d.show();d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                e.rate=Installments.readRate(value.getText().toString());d.dismiss();a.show();
            }catch(IllegalArgumentException ex){value.setError("0~100 사이의 숫자를 소수점 두 자리까지 입력하세요.");}
        });
        a.focus(value);
    }
    static void preview(MainActivity a,Entry e){
        if(e.amount<e.months){a.toast("총 결제 금액을 확인해 주세요.");return;}
        StringBuilder lines=new StringBuilder();
        long prepaid=0,pending=0,fees=0,total=0;int count=0;
        java.util.List<Entry> plan=Billing.charges(e,a.start);
        CardBudget budget=a.db.cardBudget();
        for(Entry r:plan){
            String kind=r.includesFirst?"1회차 포함 중도상환":r.part==Repayments.EARLY?(r.paidParts!=0?Repayments.parts(r.paidParts)+" 상환":r.remaining==0?"전액 상환":"일부 상환"):
                r.part==Billing.CREDIT?"청구할인":r.part+"회";
            if(r.part==Repayments.EARLY&&r.date().isAfter(a.today))kind+=" 예정";
            lines.append("\n\n").append(r.date()).append("  ·  ").append(kind).append("    ").append(won(r.spend()));
            long posted=Installments.budgetAt(e,r,a.start,budget);
            if(budget.enabled())lines.append("\n").append(cycle(dateOf(posted),a.start).budgetName());
            else if(posted!=r.at)lines.append("\n가계부 반영일 ").append(dateOf(posted));
            total+=r.spend();if(r.part==Billing.CREDIT)continue;
            long capital=Billing.gross(r)-r.fee;
            lines.append("\n원금 ").append(won(capital)).append(r.part==Repayments.EARLY?" · 정산 ":" · 이자 ").append(won(r.fee));
            if(r.appliedDiscount>0)lines.append("\n청구할인 −").append(won(r.appliedDiscount));
            lines.append("\n남은 원금 ").append(won(r.remaining));
            if(r.part==Repayments.EARLY){if(r.date().isAfter(a.today))pending+=capital;else prepaid+=capital;}
            if(r.part>0&&r.date().isAfter(a.today)){count++;fees+=r.fee;}
        }
        String header="기록한 회차 합계 "+won(total)+"\n"+(Billing.discount(e)>0?(Repayments.firstSettled(e)?"상환일 청구할인 −":"첫 청구할인 −")+won(Billing.discount(e))+"\n":"")+
            (prepaid>0?"중도상환 원금 "+won(prepaid)+"\n":"")+(pending>0?"상환 예정 원금 "+won(pending)+"\n":"")+
            "현재 남은 원금 "+won(Repayments.balanceOn(e,a.start,a.today))+
            "\n남은 "+count+"회 예상 이자 "+won(fees)+"\n\n예상 이자와 실제 청구액은 다를 수 있어요.";
        new AlertDialog.Builder(a).setTitle(prepaid+pending>0?"중도상환 반영 예정표":e.months+"개월 할부 예정표")
            .setMessage(header+lines).setPositiveButton("확인",null).show();
    }
    static TextView option(MainActivity a,LinearLayout r,String title,String text,Runnable run){
        LinearLayout item=a.col();a.add(r,item,0,-2,1);a.full(item,a.one(title,12.5f,SUB,true));a.space(item,5);
        TextView value=a.full(item,a.button(text+"  〉",true,run));a.scale(value,10,14);return value;
    }
    static void control(MainActivity a,LinearLayout c,Entry e,EditText amount){
        LinearLayout bar=a.full(c,a.row());a.space(c,2);
        a.flex(bar,a.one("결제 방식",13,SUB,true));
        TextView term=a.fit(bar,a.chip(e.months==0?"개월 수 선택  〉":e.months==1?"일시불  〉":e.months+"개월 할부  〉",INK,a.pale));
        term.setTextSize(13);a.pad(term,12,9);bar.setMinimumHeight(a.dp(48));a.press(bar,()->pick(a,e,a::show));
        if(e.months==0){
            a.full(c,a.text("개월 수를 확인하기 전까지 지출 합계에서 제외해요.",12.5f,RED,false));
        }else if(e.months>1){
            if(!e.advances.isEmpty()){
                a.space(c,4);
                long now=Repayments.balanceOn(e,a.start,a.today);
                LinearLayout panel=a.full(c,a.col());panel.setBackground(a.shape(a.warm?0xfffff7e3:0xffedf4ff,14,0));a.pad(panel,14,13);
                a.full(panel,a.one("남은 원금 "+won(now)+"   ·   예정표  〉",15,INK,true));a.space(panel,6);
                a.message(panel,(Repayments.firstSettled(e)?"1회차 포함":e.first+"회차부터")+" · "+(e.rate==0?"무이자":"연 "+Installments.percent(e.rate))+" · 중도상환 "+e.advances.size()+"건");
                for(Repayments.Advance p:e.advances)if(p.date.isAfter(a.today)){
                    a.message(panel,md(p.date)+" 상환 예정  ·  "+won(p.paid()));break;
                }
                a.press(panel,()->preview(a,e));a.space(c,10);
                a.full(c,a.button("중도상환 관리",true,a.repayment::open));a.space(c,6);
                a.message(c,"금액과 할부 조건은 상환 기록을 되돌린 뒤 수정할 수 있어요.");return;
            }
            LinearLayout controls=a.full(c,a.row());
            option(a,controls,"이번에 기록할 회차",e.first+"회차부터",()->start(a,e));a.space(controls,8);
            option(a,controls,"연 이율",e.rate==0?"무이자 · 0%":Installments.percent(e.rate),()->rate(a,e));
            a.space(c,11);
            LinearLayout panel=a.full(c,a.col());panel.setBackground(a.shape(a.warm?0xfffff8e6:0xffedf4ff,13,0));a.pad(panel,13,12);
            TextView note=a.full(panel,a.text("",14.4f,INK,true));a.space(panel,5);
            TextView line=a.full(panel,a.text("",12.5f,SUB,false));
            Runnable sync=()->{
                int i=e.first-1;
                note.setText(e.first+"회차 예상 "+won(Installments.charge(e,i)-Billing.discount(e))+"   ·   예정표  〉");
                line.setText("원금 "+won(Installments.payment(e.amount,e.months,i))+"  +  이자 "+won(Installments.fee(e,i))+(Billing.discount(e)>0?"  −  할인 "+won(Billing.discount(e)):""));
            };
            sync.run();a.watch(amount,v->sync.run());
            a.space(panel,6);
            a.message(panel,Billing.assigned(e)?(a.db.byPayday()?"각 회차의 납부일을 월급일과 비교해 예산에 반영해요. ":"가계부는 입력한 날짜부터 매달 한 회씩 기록해요. ")+"첫 청구일은 "+Billing.first(e)+"이에요.":e.first>1?"입력한 날짜부터 남은 "+(e.months-e.first+1)+"회만 반영해요. 이전 회차는 제외해요.":"이미 갚고 있다면 총 결제액을 적고 시작 회차를 바꾸세요.");
            if(e.id>0){a.space(panel,4);a.message(panel,"수정과 삭제는 이 거래의 전체 회차에 적용돼요.");}
            a.press(panel,()->preview(a,e));
            if(e.id>0){a.space(c,10);a.full(c,a.button("중도상환",true,a.repayment::open));}
        }
    }
}
