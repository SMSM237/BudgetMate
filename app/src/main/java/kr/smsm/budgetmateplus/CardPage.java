package kr.smsm.budgetmateplus;

import android.app.*;
import android.view.*;
import android.widget.*;
import android.text.*;
import java.time.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

/** User-defined schedules. No dates or promotions are inferred from an issuer. */
final class CardPage {
    final MainActivity a;
    final String[] issuers={"삼성카드","신한카드","현대카드","KB국민카드","롯데카드","우리카드","하나카드","NH농협카드","BC카드","직접 입력"};
    int day=14,close=31;
    String name="",editing="";
    boolean apply;
    CardPage(MainActivity a){this.a=a;}
    boolean choosing(){return "billing".equals(a.stack.peek());}
    void open(){
        name="";editing="";day=14;close=31;apply=false;
        if(a.page.equals("billing")){
            String src=a.billing.draft.source;
            if(src.contains("카드")&&!src.equals("카드 내역")&&!a.db.cards().containsKey(Billing.key(src)))name=src;
        }
        a.go("cards");
    }
    void chooseDay(boolean payment){
        String[] choices=new String[31];
        for(int i=1;i<=31;i++)choices[i-1]=i==31?"31일  ·  말일":i+"일";
        new AlertDialog.Builder(a).setTitle(payment?"매월 결제일":"이용 기간 마감일")
            .setSingleChoiceItems(choices,(payment?day:close)-1,(d,i)->{
                if(payment)day=i+1;else close=i+1;
                d.dismiss();a.show();
            }).setNegativeButton("취소",null).show();
    }
    void use(Billing.Card card){
        card.use(a.billing.draft);a.billing.draft.source=card.name;
        a.billing.draft.keepBilling=true;a.back();
    }
    void draw(){
        a.layout("카드별 결제일",true,-1);
        Map<String,Billing.Card> saved=a.db.cards();
        LinearLayout form=a.card(a.first);
        LinearLayout heading=a.heading(form,editing.isEmpty()?"결제일 등록":"결제일 수정",null);
        if(!editing.isEmpty()){
            TextView cancel=a.fit(heading,a.chip("새 카드",INK,a.pale));
            a.press(cancel,this::open);
        }
        a.space(form,11);
        LinearLayout header=a.full(form,a.row());
        EditText input=a.flex(header,a.field(name,"카드사 또는 카드 별칭",false));
        input.setContentDescription("카드 이름");input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(44)});
        input.setEnabled(editing.isEmpty());input.setTextColor(INK);
        if(editing.isEmpty()){
            a.space(header,6);
            a.fit(header,a.button("목록",true,()->new AlertDialog.Builder(a).setTitle("카드사 선택").setItems(issuers,(d,i)->{
                if(i==issuers.length-1){input.setText("");a.focus(input);return;}
                Billing.Card card=saved.get(Billing.key(issuers[i]));
                if(card!=null){edit(card);return;}
                input.setText(issuers[i]);input.setSelection(input.length());
            }).show()));
        }
        a.watch(input,text->name=text);
        a.space(form,12);LinearLayout times=a.full(form,a.row());
        PaymentEditor.option(a,times,"매월 결제일",day+"일",()->chooseDay(true));a.space(times,9);
        PaymentEditor.option(a,times,"이용 마감일",close==31?"말일":close+"일",()->chooseDay(false));
        a.space(form,12);
        LinearLayout example=a.full(form,a.col());example.setBackground(a.shape(a.warm?0xfffff8e5:0xffedf4ff,14,0));a.pad(example,13,12);
        Entry ex=new Entry();ex.at=epoch(a.today);ex.payDay=day;ex.closeDay=close;
        LocalDate first=Billing.first(ex);
        YearMonth month=YearMonth.from(first).minusMonths(day<=close?1:0);
        a.full(example,a.one("오늘 사용하면 "+md(first)+" 결제",15,INK,true));a.space(example,6);
        a.message(example,"이용 기간  "+md(point(month.minusMonths(1),close).plusDays(1))+" ~ "+md(point(month,close)));
        a.space(form,8);
        a.message(form,"카드 명세서의 이용 기간 마지막 날을 마감일로 입력하세요. 해당 날짜가 없는 달에는 말일에 반영해요.");
        a.space(form,6);
        CheckBox existing=a.full(form,new CheckBox(a));existing.setTextColor(INK);existing.setTextSize(13);existing.setChecked(apply);
        existing.setText("선택한 달의 기존 승인 건에도 적용");
        existing.setOnCheckedChangeListener((v,on)->apply=on);
        a.space(form,9);
        a.full(form,a.button(choosing()?"저장하고 이 카드 선택":"결제일 저장",false,()->{
            String n=name.trim();
            if(Billing.key(n).isEmpty()||n.matches("직접 입력|카드 내역|카드|현금|거래 파일|출금|입금")){
                input.setError("다른 카드와 구분되는 이름을 적어 주세요.");return;
            }
            Billing.Card card=new Billing.Card(n,day,close);
            boolean overwrite=saved.containsKey(Billing.key(n));
            Span period=apply?a.period:null;
            int count=apply?a.db.matching(card,period).size():0;
            if(count>0||overwrite&&editing.isEmpty()){
                new AlertDialog.Builder(a).setTitle(n+" 결제일을 변경할까요?")
                    .setMessage(card.subtitle()+"\n"+(apply?period.title()+" 승인 건 중 "+count+"건의 지출일이 바뀔 수 있어요. 첫 결제일을 직접 정했거나 중도상환한 거래는 유지해요.":"기존 거래는 그대로 유지하고 새 거래부터 적용해요."))
                    .setNegativeButton("취소",null).setPositiveButton("저장",(dialog,i)->save(card,period)).show();
            }else save(card,period);
        }));
        LinearLayout cards=a.card(a.second);
        a.heading(cards,"등록한 카드 "+saved.size()+"개",null);a.space(cards,8);
        if(saved.isEmpty())a.message(cards,"자주 쓰는 카드 이름을 등록하세요. 같은 카드사라도 별칭을 다르게 정하면 결제일을 따로 관리할 수 있어요.");
        for(Billing.Card card:saved.values()){
            LinearLayout r=a.full(cards,a.row());r.setMinimumHeight(a.dp(65));
            a.emblem(r,ic_credit,INK,a.pale,34);a.space(r,10);
            LinearLayout text=a.flex(r,a.col());a.full(text,a.one(card.name,15,INK,true));a.space(text,4);
            a.full(text,a.one(card.subtitle(),12.3f,SUB,false));
            a.press(r,()->{if(choosing())use(card);else edit(card);});
            TextView more=a.fit(r,a.chip(choosing()?"선택":"수정",a.primary,a.pale));a.press(more,()->{if(choosing())use(card);else edit(card);});
            if(!choosing()){
                a.space(r,4);TextView delete=a.fit(r,a.chip("삭제",RED,FAINT));
                a.press(delete,()->new AlertDialog.Builder(a).setTitle(card.name+" 결제일을 삭제할까요?")
                    .setMessage("저장된 거래의 결제일은 그대로 유지해요.").setNegativeButton("취소",null)
                    .setPositiveButton("삭제",(d,i)->{a.db.removeCard(card.name);open();}).show());
            }
            a.line(cards);
        }
        a.space(cards,13);a.message(cards,"새 알림과 거래 파일은 결제 수단이 등록한 카드와 일치할 때만 결제일을 적용해요. 휴일로 날짜가 달라지면 거래에서 첫 결제일을 수정하세요.");
    }
    void edit(Billing.Card c){name=editing=c.name;day=c.day;close=c.close;apply=false;a.show();}
    void save(Billing.Card c,Span period){
        int n=a.db.saveCard(c,period);BudgetWidget.refresh(a);
        if(choosing())use(c);else{editing=name="";apply=false;a.show();}
        a.toast(n>0?n+"건의 결제일을 변경했어요.":"결제일을 저장했어요.");
    }
    YearMonth statementMonth;
    List<Entry> billed(YearMonth month){
        List<Entry> result=new ArrayList<>();
        for(Entry e:a.db.list(Ledger.month(month,1))){
            if(e.part==Billing.CREDIT||e.part==Billing.BILL||e.part>0&&Billing.active(e))result.add(e);
        }
        return result;
    }
    void openStatement(){
        statementMonth=YearMonth.from(a.period.has(a.today)?a.today:a.period.from);
        if(billed(statementMonth).isEmpty()&&!billed(statementMonth.plusMonths(1)).isEmpty())statementMonth=statementMonth.plusMonths(1);
        a.go("bills");
    }
    void statement(){
        a.layout("카드 청구 예정",true,-1);
        a.gap();TextView manage=a.fit(a.bar,a.chip("결제일 관리",a.primary,a.pale));manage.setMinHeight(a.dp(38));a.press(manage,this::open);
        List<Entry> rows=billed(statementMonth);
        Map<String,List<Entry>> groups=new TreeMap<>();
        long fees=0,off=0;
        for(Entry e:rows){
            String key=e.date()+"|"+e.source;
            groups.computeIfAbsent(key,k->new ArrayList<>()).add(e);
            off+=e.part==Billing.CREDIT?e.amount:e.appliedDiscount;fees+=e.fee;
        }
        LinearLayout c=a.card(a.first);
        LinearLayout bar=a.full(c,a.row());
        a.fit(bar,a.button("이전 달",true,()->{statementMonth=statementMonth.minusMonths(1);a.show();}));
        a.flex(bar,a.center(statementMonth.getYear()+"년 "+statementMonth.getMonthValue()+"월",16,INK,true));
        a.fit(bar,a.button("다음 달",true,()->{statementMonth=statementMonth.plusMonths(1);a.show();}));
        a.space(c,16);
        LinearLayout total=a.full(c,a.col());a.pad(total,15,14);
        total.setBackground(a.shape(a.warm?0xfffff7e3:0xffedf4ff,15,0));
        a.full(total,a.one("할인 후 청구 예정액",13,SUB,true));a.space(total,6);
        long net=new Summary(rows).spent;
        a.full(total,a.scale(a.one(won(net),27,INK,true),17,27));
        a.space(c,9);a.meta(c,"청구 원금",won(net+off-fees),INK);
        a.meta(c,"예상 이자",won(fees),INK);
        a.meta(c,"청구할인",off>0?"−"+won(off):"없음",GREEN);
        a.space(c,9);a.line(c);a.space(c,10);
        a.message(c,"달력 기준으로 결제일이나 할인을 지정한 거래를 모았어요. 별도 환불과 중도상환 지출은 거래 내역에서 확인하세요.");
        if(groups.isEmpty()){
            LinearLayout empty=a.card(a.second);
            a.heading(empty,"이달은 예정된 청구가 없어요",null);a.space(empty,10);
            a.message(empty,"카드별 결제일을 등록하거나 거래에서 직접 지정해 보세요.");
        }
        for(List<Entry> group:groups.values()){
            Entry e=group.get(0);LinearLayout b=a.card(a.second,15);
            LinearLayout head=a.full(b,a.row());a.fit(head,a.chip(md(e.date()),a.primary,a.pale));a.space(head,8);
            a.flex(head,a.one(e.source,15,INK,true));a.space(head,4);
            a.fit(head,a.one(won(new Summary(group).spent),16,INK,true));a.space(b,11);a.line(b);
            int max=Math.min(a.pageSize,group.size());
            for(int i=0;i<max;i++){a.space(b,6);a.transaction(b,group.get(i),false);}
            if(max<group.size())a.full(b,a.button("거래 더 보기",true,()->{a.pageSize+=55;a.show();}));
        }
    }
}
