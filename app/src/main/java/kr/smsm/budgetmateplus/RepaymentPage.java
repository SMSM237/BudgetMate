package kr.smsm.budgetmateplus;

import android.app.*;
import android.text.*;
import android.text.method.DigitsKeyListener;
import java.util.function.Consumer;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.Repayments.*;

/** A payment is a ledger event, not an instruction to a card company.
 * Write only the event list. Draft edits in the underlying editor remain drafts. */
final class RepaymentPage {
    final MainActivity a;
    LocalDate date;
    boolean full,shorten,includeToday,canceled,pickParts,includeFirst;
    Boolean firstChoice;
    long targetMask,targetLimit;
    String capital="",extra="";
    Entry source;
    RepaymentPage(MainActivity a){this.a=a;}
    void open(){
        Entry stored=a.db.find(a.edit.id);
        if(stored==null||!sameTerms(stored,a.edit)){
            a.toast("할부 조건을 먼저 저장한 뒤 다시 열어 주세요.");return;
        }
        source=stored;canceled=a.db.refunded(stored,a.today);reset();a.go("repay");
    }
    void reset(){
        date=newDates(source,a.start,a.today).clamp(a.today);
        full=false;pickParts=false;targetMask=targetLimit=0;includeToday=!future();shorten=false;capital="";extra="";firstChoice=null;
        includeFirst=defaultFirst();
    }
    boolean future(){return date.isAfter(a.today);}
    boolean defaultFirst(){
        return canIncludeFirst(source,date,a.start)&&source.rate==0&&Billing.discount(source)>0&&
            (!Billing.assigned(source)||!date.isAfter(Billing.first(source)));
    }
    void clearTargets(){
        if(pickParts)capital="";
        targetMask=targetLimit=0;
    }
    void selectParts(List<Entry> rows,Quote q){
        List<Entry> unpaid=new ArrayList<>();
        for(Entry r:rows)if(r.part>q.through)unpaid.add(r);
        String[] titles=new String[unpaid.size()];boolean[] checked=new boolean[unpaid.size()];
        for(int i=0;i<titles.length;i++){
            Entry r=unpaid.get(i);checked[i]=(targetMask&bit(r.part))!=0;
            titles[i]=r.part+"회 · "+r.date().getMonthValue()+"/"+r.date().getDayOfMonth()+" · "+won(r.amount-r.fee);
        }
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("미리 낼 회차 선택")
            .setMultiChoiceItems(titles,checked,(d,i,on)->checked[i]=on)
            .setPositiveButton("선택 적용",null).setNegativeButton("취소",null).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            long mask=0;
            for(int i=0;i<checked.length;i++)if(checked[i])mask|=bit(unpaid.get(i).part);
            if(mask==0){a.toast("상환할 회차를 선택하세요.");return;}
            targetMask=mask;targetLimit=selected(rows,q.through,mask);
            capital=fmt(targetLimit);dialog.dismiss();a.show();
        });
    }
    void calendar(LocalDate selected,Dates bounds,Consumer<LocalDate> changed){
        a.hide();
        DatePickerDialog dialog=new DatePickerDialog(a,(v,y,m,d)->{
            LocalDate next=LocalDate.of(y,m+1,d);
            if(bounds.contains(next))changed.accept(next);
            else a.toast("선택할 수 있는 상환일 범위를 확인해 주세요.");
        },selected.getYear(),selected.getMonthValue()-1,selected.getDayOfMonth());
        dialog.getDatePicker().setMinDate(epoch(bounds.from));
        dialog.getDatePicker().setMaxDate(epoch(bounds.to.plusDays(1))-1);
        dialog.show();
    }
    void pickDate(){
        calendar(date,newDates(source,a.start,a.today),next->{
            if(next.equals(date))return;
            date=next;includeToday=!future();
            boolean combined=!pickParts&&canIncludeFirst(source,date,a.start)
                &&(firstChoice==null?defaultFirst():firstChoice);
            if(includeFirst!=combined&&!extra.isEmpty()){
                extra="";a.toast("납부 방식이 달라져 이자와 수수료를 다시 확인해 주세요.");
            }
            includeFirst=combined;
            if(targetMask!=0){
                List<Entry> rows=schedule(source,a.start);
                Quote q=new Quote(source,rows,date,includeToday);
                if((targetMask&~q.available)!=0){clearTargets();a.toast("선택한 회차가 지나 다시 선택해 주세요.");}
            }
            a.show();
        });
    }
    void changeDate(int index){
        Advance old=source.advances.get(index);
        Dates bounds=editDates(source,index,a.start);
        if(bounds.from.equals(bounds.to)){a.toast("앞뒤 상환 기록과 납부일이 겹쳐 옮길 수 있는 날짜가 없어요.");return;}
        calendar(old.date,bounds,next->{
            if(next.equals(old.date))return;
            Entry revised;
            try{revised=reschedule(source,index,next,a.start);}
            catch(IllegalArgumentException ex){a.toast("선택한 날짜에 기존 상환액과 회차를 유지할 수 없어요.");return;}
            boolean plan=next.isAfter(a.today);
            String detail=old.date+"  →  "+next+"\n"+(plan?"예정액 ":"납부액 ")+won(old.paid())+
                (old.includesFirst?"  ·  1회차 포함":"")+(old.targets!=0?"  ·  "+parts(old.targets):"")+
                "\n상환 직후 잔금 "+won(balanceAfter(revised,index,a.start))+
                (revised.advances.get(index).through!=old.through?"\n1회차 납부 전으로 옮겨 정기분을 다시 계산해요.":"")+
                "\n\n이전 날짜의 지출을 새 날짜로 옮겨요."+
                (plan?" 상환 예정으로 표시하며 카드사에 결제를 요청하지 않아요.":"");
            new AlertDialog.Builder(a).setTitle("상환일을 수정할까요?").setMessage(detail)
                .setNegativeButton("취소",null).setPositiveButton("수정 저장",(dlg,i)->persist(revised,false,"상환일을 수정했어요.")).show();
        });
    }
    void caption(LinearLayout c,String text){
        a.space(c,a.wide?8:12);a.full(c,a.one(text,12.5f,SUB,true));a.space(c,a.wide?4:6);
    }
    EditText money(LinearLayout c,String current,String label,int size,int height){
        EditText field=a.full(c,a.field("","0",true));
        field.setTextSize(size);field.setMinHeight(a.dp(height));field.setContentDescription(label);
        field.setKeyListener(DigitsKeyListener.getInstance("0123456789,"));
        field.setRawInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(15)});
        field.setText(current);field.setSelection(field.length());
        return field;
    }
    void bindAmount(EditText e,Consumer<String> changed){
        boolean[] internal={false};
        a.watch(e,text->{
            if(internal[0])return;
            String raw=text.replace(",","");
            if(raw.length()>12)raw=raw.substring(0,12);
            int pos=Math.max(0,Math.min(text.length(),e.getSelectionStart()));
            int trailing=text.substring(pos).replace(",","").length();
            String formatted=raw.isEmpty()?"":fmt(digits(raw));
            if(!text.equals(formatted)){
                internal[0]=true;
                try{
                    e.setText(formatted);
                    int cursor=formatted.length();
                    while(cursor>0&&trailing>0)if(formatted.charAt(--cursor)!=',')trailing--;
                    e.setSelection(cursor);
                }finally{internal[0]=false;}
            }
            changed.accept(formatted);
        });
    }
    void draw(){
        a.layout(source.advances.isEmpty()?"할부 중도상환":"중도상환 관리",true,-1);
        a.gap();TextView info=a.fit(a.bar,a.chip("저장된 예정표",INK,a.pale));a.press(info,()->PaymentEditor.preview(a,source));
        history();
        LinearLayout c=a.card(a.first,a.wide?14:18);
        LinearLayout top=a.full(c,a.row());
        a.flex(top,a.one(source.name,18,INK,true));a.space(top,5);
        a.fit(top,a.chip(source.months+"개월  ·  "+(source.rate>0?"연 "+Installments.percent(source.rate):"무이자"),SUB,FAINT));
        if(canceled){
            a.space(c,12);a.message(c,"전액 취소된 거래예요. 중도상환을 추가할 수 없어요.");return;
        }
        a.space(c,a.wide?5:13);
        LinearLayout when=a.full(c,a.row());a.flex(when,a.one(source.advances.isEmpty()?"상환일":"추가 상환일",14,SUB,true));
        TextView day=a.fit(when,a.chip(date+"    〉",a.primary,a.pale));day.setMinHeight(a.dp(43));
        day.setTextSize(14);day.setContentDescription("상환일 선택");a.press(when,this::pickDate);
        Dates bounds=newDates(source,a.start,a.today);
        if(bounds.from.isBefore(bounds.to)){
            a.space(c,4);
            String end=Billing.assigned(source)&&bounds.to.equals(Billing.first(source))?"카드 납부일 ":"";
            String begin=source.advances.isEmpty()?"승인일 ":"최근 상환일 ";
            a.full(c,a.text(begin+md(bounds.from)+"  ~  "+end+md(bounds.to),12.5f,MUTE,false));
        }
        if(future()){
            a.space(c,5);a.full(c,a.text("상환 예정  ·  선택한 날짜의 예산에만 반영해요.",13,GREEN,true));
        }
        List<Entry> rows=schedule(source,a.start);
        boolean eligible=canIncludeFirst(source,date,a.start);
        if(!eligible||pickParts)includeFirst=false;
        if(eligible&&!pickParts){
            a.space(c,7);
            a.segment(c,new String[]{"1회차 포함","별도 상환"},includeFirst?0:1,i->{
                if(includeFirst==(i==0))return;
                includeFirst=i==0;firstChoice=includeFirst;includeToday=!future();extra="";a.show();
            });
        }
        Quote quote=new Quote(source,rows,date,includeToday,includeFirst);
        if((targetMask&~quote.available)!=0)clearTargets();
        if(quote.regularToday){
            CheckBox paid=a.full(c,new CheckBox(a));paid.setText(future()?"그날의 정기분을 먼저 낼 예정이에요":"상환일의 정기 납부액을 이미 냈어요");
            paid.setTextColor(SUB);paid.setTextSize(13);paid.setChecked(includeToday);
            paid.setOnCheckedChangeListener((v,b)->{includeToday=b;clearTargets();a.show();});
        }
        a.space(c,a.wide?6:11);
        LinearLayout main=a.full(c,a.col());main.setBackground(a.shape(a.warm?0xfffff7e3:0xffedf4ff,16,0));a.pad(main,15,a.wide?9:14);
        long credit=includeFirst?Billing.discount(source):0;
        TextView remaining;
        if(includeFirst){
            LinearLayout pair=a.full(main,a.row());
            LinearLayout left=a.flex(pair,a.col());a.space(pair,8);LinearLayout right=a.flex(pair,a.col());
            a.full(left,a.one(credit>0?"할인 후 금액":"승인 금액",12.5f,SUB,true));a.space(left,3);
            a.full(left,a.scale(a.one(won(source.amount-credit),20,INK,true),12,20));
            a.full(right,a.one("상환 후 잔금",12.5f,SUB,true));a.space(right,3);
            remaining=a.full(right,a.scale(a.one("—",20,GREEN,true),12,20));
            a.space(main,6);
            String label=credit>0?"청구할인 "+won(credit)+"  ·  1회차에 반영":"1회차를 따로 청구하지 않아요.";
            a.full(main,a.text(label,12.5f,SUB,false));
        }else{
            remaining=null;
            a.full(main,a.one(quote.balance==0?"남은 원금":"상환 전 남은 원금",13,SUB,true));a.space(main,5);
            a.full(main,a.scale(a.one(won(quote.balance),25,INK,true),17,25));a.space(main,6);
            String count=quote.through==0?(firstSettled(source)?(source.advances.get(0).date.isAfter(a.today)?"1회차 포함 상환 예정":"1회차 포함 상환 완료"):"첫 회 납부 전"):quote.through+"회차까지 납부 반영";
            a.full(main,a.one(count+"  ·  남은 "+quote.remainingCount+"회",12.5f,SUB,false));
        }
        a.space(c,a.wide?8:13);
        Advance last=last(source);
        boolean closed=last!=null&&rows.get(rows.size()-1).part==EARLY&&rows.get(rows.size()-1).remaining==0;
        if(quote.balance<=0||source.advances.size()>=MAX_EVENTS){
            a.message(c,closed?(planned(source,a.today)?"전액 상환 예정이에요.":"전액 상환을 기록했어요. 이후 정기 납부액은 없어요."):quote.balance<=0?"이 날짜에는 남은 원금이 없어요. 상환일을 확인해 주세요.":"한 거래에 상환 기록을 60건까지 저장할 수 있어요.");
            return;
        }
        a.segment(c,new String[]{"일부 상환","전액 상환","회차 선택"},pickParts?2:full?1:0,i->{
            if(pickParts!=(i==2)){
                clearTargets();capital="";extra="";
                includeFirst=i!=2&&canIncludeFirst(source,date,a.start)&&(firstChoice==null?defaultFirst():firstChoice);
            }
            full=i==1;pickParts=i==2;a.show();
            if(pickParts&&targetMask==0)selectParts(rows,new Quote(source,rows,date,includeToday));
        });
        EditText principal=null;
        if(!full){
            if(pickParts){
                a.space(c,9);
                TextView parts=a.full(c,a.button(targetMask==0?"회차 고르기":parts(targetMask)+"   ·   선택 변경",true,()->selectParts(rows,quote)));
                parts.setContentDescription("회차 고르기");parts.setMinHeight(a.dp(42));
                if(eligible){
                    a.space(c,6);a.message(c,"회차 선택은 할인 전 원금 기준이에요. 1회차와 추가 상환금을 함께 냈다면 실제 납부액으로 기록하세요.");
                    a.space(c,5);
                    TextView use=a.fit(c,a.chip("1회차 포함 금액 입력  〉",a.primary,a.pale));
                    use.setMinHeight(a.dp(40));a.press(use,()->{clearTargets();pickParts=false;includeFirst=true;firstChoice=true;extra="";a.show();});
                }
            }
            if(!pickParts||targetMask!=0){
                caption(c,includeFirst?(future()?"납부 예정액 (원)":"실제 납부액 (원)"):pickParts&&Long.bitCount(targetMask)==1?"상환할 원금 (일부 금액도 가능)":"상환할 원금 (원)");
                principal=money(c,capital,includeFirst?"실제 납부액":"상환할 원금",24,a.wide?49:58);
                if(pickParts&&Long.bitCount(targetMask)>1){principal.setFocusable(false);principal.setKeyListener(null);}
                if(includeFirst){
                    a.space(c,6);a.message(c,future()?"1회차를 포함해 낼 금액을 입력하세요.":"1회차를 포함해 실제로 빠져나간 금액을 입력하세요.");
                }
            }
            if(!pickParts){
                caption(c,"일부 상환 후");
                a.segment(c,new String[]{"월 원금 줄이기","기간 단축"},shorten?1:0,i->{shorten=i==1;a.show();});
            }
        }
        caption(c,includeFirst&&!full?"납부액에 포함된 이자 · 수수료 (원, 선택)":"추가로 낸 정산 이자 · 수수료 (원, 선택)");
        EditText cost=money(c,extra,"정산 이자 및 수수료",18,44);
        LinearLayout result=a.card(a.second);
        a.heading(result,includeFirst?"상환 후 잔금":"상환 후 예상 내역",null);a.space(result,includeFirst?5:12);
        LinearLayout summary=a.full(result,a.col());
        a.space(result,10);
        TextView save=a.full(result,a.button(future()?"상환 예정 저장":"중도상환 기록",false,()->confirm(quote)));
        a.space(result,10);
        a.message(result,future()?"가계부에 상환 일정을 저장해요. 카드사에 실제 납부를 예약하지 않아요.":includeFirst?"실제 납부액만 상환일 지출로 기록해요. 첫 결제일에 1회차와 할인을 다시 반영하지 않아요.":
            "가계부에만 기록해요. 카드사에 납부한 뒤 입력하세요. 정기분은 그대로 두고 남은 회차의 이자만 다시 계산해요.");
        a.space(result,6);
        a.message(result,"같은 상환액이 별도 출금으로 잡혔다면 해당 출금을 ‘이체·제외’로 바꿔 주세요.");
        Runnable update=()->{
            renderResult(summary,quote,save);
            if(remaining!=null)remaining.setText(problem(quote).isEmpty()?won(quote.balance-value(quote)):"—");
        };
        if(principal!=null)bindAmount(principal,v->{capital=v;update.run();});
        bindAmount(cost,v->{extra=v;update.run();});update.run();
    }
    // Gross principal cleared, including any statement credit consumed now.
    long value(Quote q){
        if(full)return q.balance;
        return digits(capital)+(includeFirst?Billing.discount(source)-digits(extra):0);
    }
    long debit(Quote q){return value(q)+digits(extra)-(includeFirst?Billing.discount(source):0);}
    String problem(Quote q){
        long n=value(q);
        if(!newDates(source,a.start,a.today).contains(date))return "상환일을 다시 확인해 주세요.";
        if(includeFirst){
            if(!canIncludeFirst(source,date,a.start))return "1회차 포함 여부와 상환일을 확인해 주세요.";
            long paid=debit(q),fee=digits(extra);
            if(paid<=0)return "납부액을 입력하면 남은 잔금과 2회차 이후 일정을 보여 드려요.";
            if(paid<=fee)return "이자와 수수료는 실제 납부액보다 작아야 해요.";
            if(n<Installments.payment(source.amount,source.months,0))return "1회차를 포함하려면 이자와 수수료를 제외하고 "+won(firstCash(source))+" 이상 입력하세요.";
            if(n>q.balance)return "이자와 수수료를 제외한 납부액이 할인 후 잔액 "+won(q.balance-Billing.discount(source))+"을 넘어요.";
            if(paid>MAX)return "입력한 금액이 너무 커요.";
            return "";
        }
        if(pickParts&&targetMask==0)return "먼저 미리 낼 회차를 골라 주세요.";
        if(pickParts&&(n>targetLimit||Long.bitCount(targetMask)>1&&n!=targetLimit))return "선택한 회차의 원금은 "+won(targetLimit)+"이에요.";
        if(n<=0)return "상환할 원금을 입력하면 남은 회차와 예상 이자를 보여 드려요.";
        if(n>q.balance)return "남은 원금 "+won(q.balance)+" 이하로 입력하세요.";
        if(n+digits(extra)>MAX)return "입력한 금액이 너무 커요.";
        return "";
    }
    Entry draft(Quote q){
        if(includeFirst)return with(source,Advance.includingFirst(date,debit(q),digits(extra),!full&&shorten));
        return with(source,new Advance(date,q.through,value(q),digits(extra),!pickParts&&!full&&shorten,pickParts?targetMask:0));
    }
    void renderResult(LinearLayout c,Quote q,TextView button){
        c.removeAllViews();String issue=problem(q);
        button.setEnabled(issue.isEmpty());button.setAlpha(issue.isEmpty()?1f:.42f);
        if(!issue.isEmpty()){a.full(c,a.text(issue,14,capital.isEmpty()?SUB:RED,false));return;}
        long amount=value(q),cost=digits(extra);
        long fees=0;int count=0;Entry next=null,end=null;
        Entry changed=draft(q);
        for(Entry row:Billing.charges(changed,a.start))if(row.part>q.through){
            if(next==null)next=row;end=row;count++;fees+=row.fee;
        }
        if(includeFirst){
            long off=Billing.discount(source);
            a.full(c,a.scale(a.one(won(q.balance-amount),28,GREEN,true),17,28));a.space(c,7);
            a.meta(c,"승인 금액",won(source.amount),INK);
            if(off>0)a.meta(c,source.discountType==Billing.RATE?"청구할인  ·  "+Installments.percent((int)source.discountValue):"청구할인","−"+won(off),GREEN);
            a.meta(c,future()?"납부 예정액":"실제 납부액","−"+won(debit(q)),INK);
            if(cost>0)a.meta(c,"납부액 중 이자 · 수수료","+"+won(cost),SUB);
            if(source.rate==0&&off<=Installments.payment(source.amount,source.months,0)){
                long first=firstCash(source);
                a.message(c,"1회차 "+won(first)+"  +  추가 상환 "+won(debit(q)-cost-first));
            }
            a.space(c,9);
        }else{
            a.full(c,a.one("상환일에 반영할 지출",13,SUB,true));a.space(c,5);
            a.full(c,a.scale(a.one(won(amount+cost),25,GREEN,true),17,25));a.space(c,8);
            a.full(c,a.one("원금 "+won(amount)+"  +  정산액 "+won(cost),12.5f,SUB,false));a.space(c,13);
        }
        a.line(c);a.space(c,6);
        if(pickParts)a.meta(c,"선택한 회차",parts(targetMask),GREEN);
        if(!includeFirst)a.meta(c,"상환 후 남은 원금",won(q.balance-amount),INK);
        a.meta(c,"남은 정기 납부",count==0?"상환 완료":count+"회",count==0?GREEN:INK);
        if(next!=null){
            a.meta(c,includeFirst?next.part+"회차 예상액  ·  "+md(next.date()):"다음 납부 예상액",won(next.amount),INK);
            if(!pickParts)a.meta(c,"마지막 납부일",end.date().toString(),INK);
        }
        if(source.rate>0){
            a.meta(c,"앞으로 낼 예상 이자",won(fees),INK);
            a.meta(c,"예상 이자 감소액",won(Math.max(0,q.fees-fees)),GREEN);
            if(cost>0)a.message(c,"이자 감소액은 추가 정산 전 금액이에요.");
        }
        if(count>0){
            a.space(c,7);
            TextView preview=a.fit(c,a.chip("변경 예정표 보기  〉",a.primary,a.pale));
            preview.setMinHeight(a.dp(36));a.press(preview,()->PaymentEditor.preview(a,draft(q)));
        }
    }
    void history(){
        if(source.advances.isEmpty())return;
        LinearLayout history=a.card(a.second);
        a.heading(history,"저장한 중도상환",null);a.space(history,8);
        for(int i=source.advances.size()-1;i>=0;i--){
            Advance p=source.advances.get(i);
            if(i!=source.advances.size()-1){a.space(history,9);a.line(history);}
            int index=i;boolean plan=p.date.isAfter(a.today);
            LinearLayout record=a.full(history,a.row());LinearLayout info=a.flex(record,a.col());
            a.full(info,a.one(p.date+(plan?"  ·  예정":""),13,plan?GREEN:SUB,true));a.space(info,4);
            a.full(info,a.scale(a.one(won(p.paid()),20,INK,true),13,20));a.space(record,6);
            if(!canceled){
                TextView change=a.fit(record,a.chip("상환일 수정",a.primary,a.pale));
                change.setMinHeight(a.dp(44));change.setContentDescription(p.date+" 상환일 수정");
                a.press(record,()->changeDate(index));
            }
            a.space(history,6);
            if(p.targets!=0)a.message(history,parts(p.targets)+" 지정 상환");
            if(p.includesFirst){
                a.message(history,"1회차 포함"+(Billing.discount(source)>0?"  ·  청구할인 "+won(Billing.discount(source)):""));
                a.meta(history,"상환 직후 잔금",won(source.amount-p.cleared(source)),GREEN);
            }
            a.message(history,(plan?"상환 예정 원금 ":p.includesFirst?"차감한 원금 ":"상환 원금 ")+won(p.cleared(source))+" · 정산액 "+won(p.extra));
        }
        Entry corrected=canceled?null:correctedFirst(source,a.start);
        if(corrected!=null){
            Advance payment=last(corrected);
            a.space(history,12);
            a.message(history,"위 납부액에 1회차가 포함된 경우 수정할 수 있어요.");
            a.space(history,7);
            a.full(history,a.button("1회차 포함으로 수정",true,()->{
                long off=Billing.discount(corrected);
                new AlertDialog.Builder(a).setTitle("1회차를 함께 납부하셨나요?")
                    .setMessage(payment.date+"  ·  실제 납부액 "+won(payment.paid())+
                        (off>0?"\n청구할인 "+won(off):"")+(payment.extra>0?"\n포함된 이자 · 수수료 "+won(payment.extra):"")+
                        "\n상환 직후 잔금 "+won(corrected.amount-payment.cleared(corrected))+
                        "\n\n1회차를 따로 계산하지 않고 2회차부터 일정을 다시 계산해요. 1회차를 별도로 냈다면 기존 기록을 유지하세요.")
                    .setNegativeButton("취소",null).setPositiveButton("수정 저장",(d,i)->persist(corrected,false)).show();
            }));
        }
        a.space(history,14);
        a.full(history,a.button("최근 기록 되돌리기",true,()->{
            Advance p=last(source);
            new AlertDialog.Builder(a).setTitle("최근 상환 기록을 지울까요?")
                .setMessage(p.date+"  ·  "+won(p.paid())+"\n이 기록을 추가하기 전의 할부 일정으로 돌아가요.")
                .setNegativeButton("취소",null).setPositiveButton("되돌리기",(d,i)->persist(with(source,null),true)).show();
        }));
    }
    void confirm(Quote q){
        if(!problem(q).isEmpty()){a.toast(problem(q));return;}
        Entry next=draft(q);
        new AlertDialog.Builder(a).setTitle(future()?"상환 예정을 저장할까요?":value(q)==q.balance?"전액 상환을 기록할까요?":"일부 상환을 기록할까요?")
            .setMessage(source.name+"   ·   "+date+(pickParts?"\n"+parts(targetMask)+" 지정 상환":"")+
                (includeFirst?(future()?"\n1회차 포함 예정액 ":"\n1회차 포함 납부액 ")+won(debit(q))+(digits(extra)>0?"\n그중 이자 · 수수료 "+won(digits(extra)):"")+
                (Billing.discount(source)>0?"\n청구할인 "+won(Billing.discount(source))+" 한 번 반영":""):
                "\n원금 "+won(value(q))+" + 정산액 "+won(digits(extra)))+
                "\n상환 후 원금 "+won(q.balance-value(q))+"\n\n가계부에만 저장하며 실제 결제는 진행하지 않아요.")
            .setNegativeButton("취소",null).setPositiveButton(future()?"예정 저장":"기록 저장",(d,i)->persist(next,false)).show();
    }
    void persist(Entry next,boolean undo){
        persist(next,undo,undo?"이전 납부 일정을 복원했어요.":planned(next,a.today)?"상환 예정을 저장했어요.":"중도상환을 기록했어요.");
    }
    void persist(Entry next,boolean undo,String message){
        try{
            if(!a.db.replaceAdvances(source,next)){a.toast("거래가 변경됐어요. 내역에서 다시 열어 주세요.");return;}
        }catch(RuntimeException ex){a.toast("상환 기록을 저장하지 못했어요. 날짜와 원금을 확인해 주세요.");return;}
        source=next;a.edit.advances=next.advances;BudgetWidget.refresh(a);
        reset();a.hide();a.show();a.toast(message);
    }
}
