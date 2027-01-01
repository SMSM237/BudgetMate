package kr.smsm.budgetmateplus;

import java.time.*;
import java.time.temporal.*;
import java.util.*;
import java.text.*;

final class Ledger {
    static final int SPEND=0, INCOME=1, MOVE=2, REFUND=3, HOLD=4, SAVING=5;
    static final String[] KIND={"지출","수입","이체·제외","환불","중복 의심","저축"};
    // Payment identification is independent of classification and category confirmation.
    static final int CARD_UNKNOWN=0,CARD_PENDING=1,CARD_SET=2;
    static final String SALARY="월급";
    static final String UN="미분류";
    static final String[] CATS={"식비","쇼핑","교통","생활","카페","주거·통신","건강","문화·여가","반려동물","교육","여행","경조사","기타",UN};
    static final long MAX=999999999999L;
    static final DateTimeFormatterKo DATES=new DateTimeFormatterKo();
    static final class DateTimeFormatterKo {
        final java.time.format.DateTimeFormatter day=java.time.format.DateTimeFormatter.ofPattern("M월 d일 EEEE",Locale.KOREAN);
        final java.time.format.DateTimeFormatter time=java.time.format.DateTimeFormatter.ofPattern("HH:mm",Locale.KOREAN);
    }
    static final class Entry {
        long id,at,amount;
        int kind,months=1,part,first=1,rate;
        long principal,approval,fee,peer;
        LocalDate budgetStart; // Projected card rows only. Their date() remains the real due date.
        long billAt; // Only on budget rows, never persisted in place of the approval.
        String name="",source="",category=UN,memo="",pkg="",signature="";
        String cardTail="",issuerHint="";
        boolean issuerPinned,autoBill;
        int cardState;
        boolean confirmed,autoCategory,keepBilling,includesFirst,addToBudget;
        int payDay,closeDay,discountType;
        long firstBill,discountValue,discountCap,appliedDiscount,paidParts;
        List<Repayments.Advance> advances=Collections.emptyList();
        long remaining,reversalOf;
        Entry(){at=System.currentTimeMillis();}
        Entry(Entry e){id=e.id; at=e.at; amount=e.amount; kind=e.kind; name=e.name; source=e.source;
            cardTail=e.cardTail;issuerHint=e.issuerHint;issuerPinned=e.issuerPinned;autoBill=e.autoBill;cardState=e.cardState;
            category=e.category;memo=e.memo;pkg=e.pkg;signature=e.signature;confirmed=e.confirmed;addToBudget=e.addToBudget;autoCategory=e.autoCategory;advances=e.advances;remaining=e.remaining;
            payDay=e.payDay;closeDay=e.closeDay;firstBill=e.firstBill;discountType=e.discountType;
            discountValue=e.discountValue;discountCap=e.discountCap;appliedDiscount=e.appliedDiscount;keepBilling=e.keepBilling;paidParts=e.paidParts;includesFirst=e.includesFirst;
            months=e.months;first=e.first;rate=e.rate;fee=e.fee;peer=e.peer;part=e.part;principal=e.principal;approval=e.approval;billAt=e.billAt;budgetStart=e.budgetStart;}
        Entry original(){
            Entry t=new Entry(this);
            if(part==Billing.CREDIT)t.kind=SPEND;
            if(part==-1)t.kind=REFUND;
            t.budgetStart=null;t.billAt=t.appliedDiscount=t.paidParts=0;t.includesFirst=false;
            if(part!=0){t.at=approval;t.amount=principal;t.principal=t.approval=t.fee=t.remaining=0;t.part=0;}
            return t;
        }
        LocalDate date(){return dateOf(at);}
        LocalDate accountingDate(){return budgetStart!=null?budgetStart:date();}
        LocalTime time(){return instant(at).toLocalTime();}
        long spend(){return kind==SPEND?(part==0?Installments.charge(this,first-1)-(months>0?Billing.discount(this):0):amount):kind==REFUND?-amount:0;}
        boolean salary(){return kind==INCOME&&SALARY.equals(category);}
        boolean canAdd(){return kind==INCOME&&peer<=0&&!salary();}
        boolean budgetIncome(){return canAdd()&&addToBudget;}
        int exportKind(){return peer>0&&kind!=SAVING?MOVE:kind;}
        void setIncomeType(int type){
            kind=type==2?SAVING:INCOME;
            category=type==1?SALARY:KIND[kind];
            if(!canAdd())addToBudget=false;
        }
        boolean differentCard(Entry other){return !cardTail.isEmpty()&&!other.cardTail.isEmpty()&&!cardTail.equals(other.cardTail);}
        boolean pending(){return kind==HOLD||kind==SPEND&&(months==0||UN.equals(category));}
        boolean excluded(){return kind==MOVE||kind==HOLD||kind==SPEND&&months==0;}
        String label(){return part==Billing.CREDIT?"청구할인":kind==SPEND||salary()?category:KIND[kind];}
        String signed(){return (kind==INCOME||kind==REFUND?"+":excluded()||kind==SAVING?"":"−")+won(amount);}
    }
    static ZonedDateTime instant(long ms){return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());}
    static LocalDate dateOf(long ms){return instant(ms).toLocalDate();}
    static long epoch(LocalDate d){return d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();}
    static String md(LocalDate d){return d.getMonthValue()+"월 "+d.getDayOfMonth()+"일";}
    static String fmt(long n){return NumberFormat.getIntegerInstance(Locale.US).format(n);}
    static String won(long n){return fmt(n)+"원";}
    static long digits(String s){
        String t=s.replaceAll("[^0-9]","");
        if(t.isEmpty()||t.length()>12)return 0;
        return Long.parseLong(t);
    }
    static String pct(long s,long budget){
        if(budget<=0)return "0%";
        int p=(int)Math.min(999999999,Math.round(100d*Math.max(0,s)/budget));
        if(p==0&&s>0)return "<1%";
        if(p==100&&s!=budget)return s>budget?">100%":"99%";
        return fmt(p)+"%";
    }
    static int catIndex(String cat){
        int i=Arrays.asList(CATS).indexOf(cat);
        return i<0?CATS.length-1:i;
    }
    static LocalDate point(YearMonth m,int start){return m.atDay(Math.min(start,m.lengthOfMonth()));}
    static class Span {
        final LocalDate from,to; // end is exclusive
        Span(LocalDate a, LocalDate b){from=a;to=b;}
        boolean has(LocalDate d){return !d.isBefore(from)&&d.isBefore(to);}
        int days(){return (int)ChronoUnit.DAYS.between(from,to);}
        int left(LocalDate d){return (int)Math.min(days(),Math.max(0,ChronoUnit.DAYS.between(d,to)));}
        String title(){return days()==1?from.format(DATES.day):md(from)+" ~ "+md(to.minusDays(1));}
        String budgetName(){return from.getYear()+"년 "+from.getMonthValue()+"월 예산";}
        String monthKey(){return YearMonth.from(from).toString();}
        List<Entry> select(List<Entry> all){
            ArrayList<Entry> r=new ArrayList<>();
            for(Entry e:all)if(has(e.date()))r.add(e);
            return r;
        }
    }
    static Span month(YearMonth m,int start){return new Span(point(m,start),point(m.plusMonths(1),start));}
    static Span cycle(LocalDate now,int start){
        YearMonth m=YearMonth.from(now);
        return month(now.isBefore(point(m,start))?m.minusMonths(1):m,start);
    }
    static Span week(LocalDate now){
        LocalDate d=now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return new Span(d,d.plusDays(7));
    }
    static Span day(LocalDate now){return new Span(now,now.plusDays(1));}
    static class Summary {
        long spent,income,extra,upcoming,salary,savings;
        int count,pending,extraCount;
        final Map<String,Long> totals=new HashMap<>();
        final List<Entry> items;
        Summary(List<Entry> entries){this(entries,LocalDate.now());}
        Summary(List<Entry> entries,LocalDate today){
            items=entries;
            for(Entry e:entries){
                if(e.kind==SAVING)savings+=e.amount;
                if(e.kind==INCOME&&e.peer<=0){
                    if(e.salary())salary+=e.amount;
                    income+=e.amount;
                    if(e.budgetIncome()){
                        if(e.date().isAfter(today))upcoming+=e.amount;
                        else{extra+=e.amount;extraCount++;}
                    }
                }
                if((e.kind==SPEND||e.kind==REFUND)&&!e.excluded()){
                    spent+=e.spend();count++;
                    totals.put(e.category,totals.getOrDefault(e.category,0L)+e.spend());
                }
                if(e.pending())pending++;
            }
        }
        // The allowance includes the period's one-time increase. Income is
        // derived separately so turning its switch off never removes an increase.
        long budget(long allowance){return allowance+extra;}
        long remaining(long allowance){return budget(allowance)-usage();}
        String wageShare(long value){
            if(salary<=0)return "—";
            if(value<=0)return "0%";
            double rate=value*100d/salary;
            if(rate<.1)return "<0.1%";
            if(rate<100&&rate>=99.95)return "99.9%";
            if(rate>100&&rate<100.05)return ">100%";
            return String.format(Locale.US,"%,.1f",rate).replaceFirst("[.]0$","")+"%";
        }
        long usage(){return Math.max(0,spent);}
        List<String> categories(){
            ArrayList<String> keys=new ArrayList<>(totals.keySet());
            keys.sort((a,b)->Long.compare(totals.get(b),totals.get(a)));
            return keys;
        }
        long positive(){long t=0;for(long n:totals.values())t+=Math.max(0,n);return t;}
    }
}
