package kr.smsm.budgetmateplus;

import java.time.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** A statement credit is used once, on the first bill or the debit settling it.
 * Preserve the original approval, fees and file signature. */
final class Billing {
    static final int NONE=0,FIXED=1,RATE=2,BILL=-3,CREDIT=-4;
    static final class Card {
        final String name;
        final int day,close;
        Card(String name,int day,int close){
            this.name=name.trim();this.day=day;this.close=close;
            if(key(name).isEmpty()||this.name.length()>44||day<1||day>31||close<1||close>31)throw new IllegalArgumentException();
        }
        void use(Entry e){
            e.payDay=day;e.closeDay=close;e.firstBill=0;
        }
        String subtitle(){return "매월 "+day+"일 결제  ·  "+(close==31?"말일":close+"일")+" 마감";}
    }
    static String key(String name){
        String n=LocalAI.norm(name);
        if(n.matches("kb국민카드|국민카드|kbpay|kb페이"))return "kb국민카드";
        if(n.matches("신한쏠페이|신한sol페이|신한플레이|신한카드"))return "신한카드";
        if(n.matches("비씨카드|bc카드|페이북"))return "bc카드";
        if(n.matches("농협카드|nh농협카드"))return "nh농협카드";
        if(n.matches("디지로카|롯데카드"))return "롯데카드";
        return n;
    }
    static void defaults(Entry e,Map<String,Card> cards){
        if(e.kind!=SPEND||assigned(e)||!e.advances.isEmpty()||e.keepBilling)return;
        Card c=cards.get(key(e.source));if(c!=null)c.use(e);
    }
    static boolean assigned(Entry e){return e.payDay>0||e.firstBill!=0;}
    static boolean active(Entry e){return assigned(e)||e.discountType!=NONE;}
    static void clear(Entry e){
        e.payDay=e.closeDay=e.discountType=0;e.firstBill=e.discountValue=e.discountCap=0;
    }
    static LocalDate automatic(Entry e){
        LocalDate d=e.date();
        if(e.payDay==0)return d;
        YearMonth m=YearMonth.from(d);
        if(e.first>1){
            LocalDate current=point(m,e.payDay);
            return current.isBefore(d)?point(m.plusMonths(1),e.payDay):current;
        }
        if(d.isAfter(point(m,e.closeDay)))m=m.plusMonths(1);
        return point(e.payDay<=e.closeDay?m.plusMonths(1):m,e.payDay);
    }
    static LocalDate first(Entry e){return e.firstBill!=0?LocalDate.ofEpochDay(e.firstBill):automatic(e);}
    static LocalDate due(Entry e,int offset){
        LocalDate initial=first(e);
        if(offset==0)return initial;
        return point(YearMonth.from(initial).plusMonths(offset),e.payDay>0?e.payDay:initial.getDayOfMonth());
    }
    static long discount(Entry e){
        long total=e.part!=0?e.principal:e.amount;
        if(e.discountType==FIXED)return Math.min(total,e.discountValue);
        if(e.discountType==RATE){
            long limit=e.discountCap>0?e.discountCap:total;
            return Math.min(total*e.discountValue/10000,limit);
        }
        return 0;
    }
    static String explanation(Entry e){
        return e.discountType==RATE?Installments.percent((int)e.discountValue)+(e.discountCap>0?" · 최대 "+won(e.discountCap):""):
            e.discountType==FIXED?won(e.discountValue):"없음";
    }
    static String problem(Entry e){
        if(e.payDay<0||e.payDay>31||e.closeDay<0||e.closeDay>31||(e.payDay==0)!=(e.closeDay==0))return "결제일과 마감일을 확인해 주세요.";
        if(e.firstBill!=0&&(e.firstBill<e.date().toEpochDay()||e.firstBill>e.date().plusMonths(12).toEpochDay()))return "첫 결제일은 거래일부터 12개월 이내로 지정하세요.";
        if(e.discountType<0||e.discountType>2||e.discountValue<0||e.discountCap<0||e.discountCap>MAX)return "할인 조건을 확인해 주세요.";
        if(e.discountType==FIXED&&(e.discountValue==0||e.discountValue>e.amount))return "할인액은 1원부터 승인 금액까지 입력하세요.";
        if(e.discountType==RATE&&(e.discountValue<=0||e.discountValue>10000))return "할인율은 0% 초과 100% 이하로 입력하세요.";
        if(e.discountType==NONE&&e.discountValue!=0||e.discountType!=RATE&&e.discountCap!=0)return "할인 방식을 확인해 주세요.";
        return "";
    }
    static void validate(Entry e){if(!problem(e).isEmpty())throw new IllegalArgumentException("billing");}
    static long gross(Entry row){return row.amount+row.appliedDiscount;}
    static String description(Entry row){
        if(row.part==CREDIT)return "청구할인";
        if(row.part==BILL)return row.appliedDiscount>0?"청구할인 "+won(row.appliedDiscount):"카드 결제";
        return "";
    }
    static List<Entry> charges(Entry e,int start){
        List<Entry> rows;
        if(e.months==1){
            rows=new ArrayList<>();Entry one=new Entry(e);
            one.approval=e.at;one.principal=e.amount;one.part=BILL;
            one.at=Installments.dueAt(e,0,start);rows.add(one);
        }else rows=Repayments.schedule(e,start);
        long credit=discount(e);
        if(credit==0)return rows;
        if(Repayments.firstSettled(e)){
            Entry paid=rows.get(0);
            if(!paid.includesFirst||paid.amount<credit)throw new IllegalArgumentException();
            paid.appliedDiscount=credit;paid.amount-=credit;
            return rows;
        }
        LocalDate d=first(e);
        for(Entry r:rows){
            if((r.part==BILL||r.part==e.first)&&r.date().equals(d)){
                r.appliedDiscount=Math.min(credit,r.amount);
                r.amount-=r.appliedDiscount;credit-=r.appliedDiscount;break;
            }
        }
        // A large discount, or prepayment of the first instalment, can leave
        // a credit even if that date has no remaining debit.
        if(credit>0){
            Entry r=new Entry(e);r.kind=REFUND;r.part=CREDIT;r.amount=credit;
            r.at=Installments.dueAt(e,e.first-1,start);r.principal=e.amount;r.approval=e.at;
            rows.add(r);rows.sort(Comparator.comparingLong(v->v.at));
        }
        return rows;
    }
}
