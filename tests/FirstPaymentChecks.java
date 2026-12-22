package kr.smsm.budgetmateplus;
import java.time.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Repayments.*;

public class FirstPaymentChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static void reject(Runnable f){
        try{f.run();}catch(IllegalArgumentException expected){return;}
        throw new AssertionError("invalid event accepted");
    }
    static Entry sample(){
        Entry e=new Entry();e.amount=2400100;e.months=24;e.at=epoch(LocalDate.of(2026,12,10));
        e.discountType=Billing.RATE;e.discountValue=300;return e;
    }
    static void example(){
        for(int day:new int[]{0,14}){
            Entry e=sample();if(day==14){e.payDay=14;e.closeDay=31;}
            LocalDate today=e.date().plusDays(12);
            check(Billing.discount(e)==72003&&firstCash(e)==28002);
            for(LocalDate d:new LocalDate[]{e.date(),today,Billing.first(e)})for(boolean cut:new boolean[]{false,true}){
                check(canIncludeFirst(e,d,1));
                Quote q=new Quote(e,schedule(e,1),d,true,true);
                check(q.through==0&&q.balance==2400100);
                Entry t=with(e,Advance.includingFirst(d,650000,0,cut));
                t.advances=decode(encode(t.advances));
                List<Entry> projected=Billing.charges(t,1);
                Entry paid=projected.get(0);
                check(paid.amount==650000&&paid.part==EARLY&&paid.includesFirst&&paid.appliedDiscount==72003);
                check(paid.remaining==1678097&&paid.date().equals(d));
                check(projected.get(1).part==2&&projected.get(1).date().equals(dateOf(Installments.dueAt(e,1,1))));
                check(projected.size()==(cut?18:24));
                check(new Summary(projected).spent==2328097);
                check(new Quote(t,schedule(t,1),d,true).balance==1678097);
                check(!canIncludeFirst(t,d,1));
                check(Billing.charges(with(t,null),1).get(0).amount==28002);
                Entry u=with(t,new Advance(d,0,100000,500,false));
                check(Billing.charges(u,1).get(2).part==2);
                check(new Summary(Billing.charges(u,1)).spent==2328597);
                Entry done=with(t,new Advance(d,0,1678097,0,true));
                check(Billing.charges(done,1).size()==2);
                check(new Summary(Billing.charges(done,1)).spent==2328097);
                reject(()->schedule(with(t,Advance.includingFirst(d,100000,0,false)),1));
                Entry corrected=new Entry(t);corrected.discountType=Billing.FIXED;corrected.discountValue=60000;
                Entry after=Billing.charges(corrected,1).get(0);
                check(after.amount==650000&&after.appliedDiscount==60000&&after.remaining==1690100);
            }
            Entry exact=with(e,Advance.includingFirst(today,28002,0,false));
            check(Billing.charges(exact,1).get(0).remaining==2300095);
            reject(()->schedule(with(e,Advance.includingFirst(today,28001,0,false)),1));
            reject(()->schedule(with(e,Advance.includingFirst(today,2328098,0,false)),1));
            reject(()->schedule(with(e,Advance.includingFirst(today,123,123,false)),1));
            reject(()->schedule(with(e,Advance.includingFirst(today.plusMonths(3),600000,0,false)),1));
            Entry other=new Entry(e);other.first=2;
            reject(()->schedule(with(other,Advance.includingFirst(today,650000,0,false)),1));
        }
        String old="2026-12-10/0/50000/0/0;2026-12-11/0/1000/0/0/f";
        check(encode(decode(old)).equals(old));
        reject(()->decode("2026-12-10/0/50000/0/0/1/F"));
        reject(()->decode("2026-12-10/0/50000/0/0/0/unknown"));
    }
    public static void main(String[] args){
        example();
        int plans=3000,more=0;
        Random rand=new Random(6102026);
        for(int i=0;i<plans;i++){
            Entry e=new Entry();
            e.months=2+rand.nextInt(59);e.amount=rand.nextInt(4500000)+e.months;
            e.at=epoch(LocalDate.of(2026,1,1).plusDays(rand.nextInt(1100)))+54000000;
            if(i%3!=0){e.payDay=1+rand.nextInt(31);e.closeDay=1+rand.nextInt(31);}
            if(i%8==0)e.firstBill=e.date().plusDays(rand.nextInt(54)).toEpochDay();
            if(i%4==0)e.rate=rand.nextInt(2000);
            if(i%5==1){e.discountType=Billing.FIXED;e.discountValue=rand.nextInt((int)e.amount-1)+1;}
            if(i%5>1){e.discountType=Billing.RATE;e.discountValue=1+rand.nextInt(9999);if(i%2==1)e.discountCap=rand.nextInt(60000);}
            Billing.validate(e);
            long discount=Billing.discount(e),before=e.amount-discount,min=Math.max(1,firstCash(e));
            long principal=i%6==0?before:i%6==1?min:min+rand.nextInt((int)(before-min+1));
            long fee=rand.nextInt(2500);
            LocalDate day=i%2==0?e.date():Billing.first(e);
            int start=1+rand.nextInt(31);
            check(canIncludeFirst(e,day,start));
            e=with(e,Advance.includingFirst(day,principal+fee,fee,rand.nextBoolean()));
            long retired=bit(1);
            for(int j=0;j<5;j++){
                e.advances=decode(encode(e.advances));
                List<Entry> rows=Billing.charges(e,start);
                check(rows.get(0).amount==principal+fee&&rows.get(0).remaining==before-principal);
                long sum=0,fees=0,credit=0,capital=0;
                for(Entry row:rows){
                    if(row.part>0)check((retired&bit(row.part))==0);
                    check(row.part!=Billing.CREDIT&&row.amount>=0);
                    sum+=row.spend();fees+=row.fee;credit+=row.appliedDiscount;capital+=Billing.gross(row)-row.fee;
                    check(row.original().amount==e.amount&&row.original().part==0);
                }
                check(sum==before+fees&&credit==discount&&capital==e.amount&&rows.get(rows.size()-1).remaining==0);
                if(j==4)break;
                day=day.plusDays(rand.nextInt(45));
                List<Entry> schedule=schedule(e,start);
                Quote quote=new Quote(e,schedule,day,rand.nextBoolean());
                if(quote.balance==0)break;
                long mask=rand.nextBoolean()?Long.lowestOneBit(quote.available):0;
                long add=mask==0?rand.nextInt((int)quote.balance)+1:selected(schedule,quote.through,mask);
                retired|=mask;
                e=with(e,new Advance(day,quote.through,add,rand.nextInt(1000),mask==0&&rand.nextBoolean(),mask));more++;
            }
        }
        System.out.println("First bill and discount: exact balance 1678097; "+plans+" randomized plans, "+more+" follow-up payments verified");
    }
}
