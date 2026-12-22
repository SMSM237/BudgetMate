package kr.smsm.budgetmateplus;
import java.time.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Repayments.*;

public class BillingStress {
    static void verifyPosting(Entry e,int start,long net){
        Span all=new Span(e.date(),e.date().plusYears(7));
        List<Entry> purchases=Collections.singletonList(e);
        long spent=0,prepaid=0,billed=0;
        YearMonth origin=YearMonth.from(cycle(e.date(),start).from);
        for(Entry row:Installments.project(purchases,all,start)){
            spent+=row.spend();
            if(row.part==EARLY){
                if(e.advances.stream().noneMatch(a->a.date.equals(row.date())))throw new AssertionError("repayment date");
                prepaid+=row.spend();
                continue;
            }
            int offset=row.part==Billing.CREDIT?0:row.part-e.first;
            if(!month(origin.plusMonths(offset),start).has(row.date()))throw new AssertionError("budget month");
            if(!dateOf(row.billAt).equals(Billing.due(e,offset)))throw new AssertionError("statement link");
            if(offset==0&&row.at!=e.at)throw new AssertionError("approval time");
        }
        for(Entry row:Installments.statement(purchases,all,start)){
            if(row.part==EARLY)throw new AssertionError("prepaid twice");
            if(!row.date().equals(Billing.due(e,row.part==Billing.CREDIT?0:row.part-e.first)))throw new AssertionError("bill date");
            billed+=row.spend();
        }
        if(spent!=net||spent!=prepaid+billed)throw new AssertionError("spending and billing totals");
    }
    public static void main(String[] args){
        Random r=new Random(6002026);
        int plans=2000,count=0,targets=0;
        for(int i=0;i<plans;i++){
            Entry e=new Entry();
            LocalDate day=LocalDate.of(2026,1,1).plusDays(r.nextInt(1080));
            e.at=epoch(day)+36000000;e.name="예시";e.source="예시카드";
            e.months=2+r.nextInt(59);e.amount=e.months+r.nextInt(50000000);
            e.rate=r.nextInt(2401);e.payDay=1+r.nextInt(31);e.closeDay=1+r.nextInt(31);
            if(i%4==0)e.firstBill=day.plusDays(1+r.nextInt(50)).toEpochDay();
            e.discountType=r.nextBoolean()?Billing.RATE:Billing.FIXED;
            e.discountValue=e.discountType==Billing.RATE?1+r.nextInt(10000):1+r.nextInt((int)e.amount);
            if(e.discountType==Billing.RATE&&r.nextBoolean())e.discountCap=r.nextInt(500000);
            Billing.validate(e);
            long retired=0;
            for(int k=0;k<6;k++){
                day=day.plusDays(r.nextInt(47));int start=r.nextInt(31)+1;
                List<Entry> rows=schedule(e,start);
                Quote q=new Quote(e,rows,day,r.nextBoolean());if(q.balance==0)break;
                long mask=0,paid;
                if(r.nextInt(3)!=0){
                    mask=q.available&r.nextLong()&r.nextLong();if(mask==0)mask=Long.lowestOneBit(q.available);
                    paid=selected(rows,q.through,mask);targets+=Long.bitCount(mask);
                    if(Long.bitCount(mask)==1&&paid>1&&r.nextBoolean())paid/=2;
                    else retired|=mask;
                }else paid=1+r.nextInt((int)q.balance);
                e=with(e,new Advance(day,q.through,paid,r.nextInt(3000),mask==0&&r.nextBoolean(),mask));
                e.advances=decode(encode(e.advances));
                long principal=0,fees=0,discount=0,net=0;
                for(Entry row:Billing.charges(e,r.nextInt(31)+1)){
                    if(row.part>0&&(retired&bit(row.part))!=0)throw new AssertionError("revived");
                    net+=row.spend();fees+=row.fee;
                    if(row.part==Billing.CREDIT)discount+=row.amount;
                    else{discount+=row.appliedDiscount;principal+=Billing.gross(row)-row.fee;}
                    if(row.original().amount!=e.amount||row.original().at!=e.at)throw new AssertionError("approval");
                }
                if(principal!=e.amount||discount!=Billing.discount(e)||net!=e.amount+fees-discount)throw new AssertionError(i+" "+k);
                verifyPosting(e,start,net);
                count++;
            }
        }
        System.out.println(plans+" card plans, "+count+" prepayments, "+targets+" specifically selected parts verified");
    }
}
