package kr.smsm.budgetmateplus;

import java.time.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Monthly allocation only. Never changes approval, statement, or bank dates. */
final class CardBudget {
    static final CardBudget USE=new CardBudget(0,null,false,false);
    final int salaryDay;
    final Billing.Card main;
    final boolean alwaysDefer,fromPayday;
    CardBudget(int salaryDay,Billing.Card main,boolean alwaysDefer,boolean fromPayday){
        this.salaryDay=salaryDay;this.main=main;this.alwaysDefer=alwaysDefer;this.fromPayday=fromPayday;
    }
    boolean enabled(){return salaryDay>0&&main!=null;}
    boolean primary(String source){return main!=null&&Billing.key(main.name).equals(Billing.key(source));}

    // Compare the same purchase on both schedules. A later salary cycle can
    // move a secondary payment once, even if two conditions apply.
    boolean carry(Entry original,LocalDate bill,int offset){
        if(!enabled()||!Billing.assigned(original))return false;
        LocalDate used=original.date();
        if(fromPayday&&!used.isBefore(point(YearMonth.from(used),salaryDay)))return true;
        if(primary(original.source))return false;
        if(alwaysDefer)return true;
        Entry reference=new Entry(original);main.use(reference);
        LocalDate mainBill=Billing.due(reference,offset);
        return cycle(bill,salaryDay).from.isAfter(cycle(mainBill,salaryDay).from);
    }
    LocalDate posted(Entry original,LocalDate bill,int offset,int start){
        boolean next=carry(original,bill,offset);
        LocalDate usual=Installments.due(original.date(),offset,start);
        if(!next)return usual;
        Span target=month(YearMonth.from(cycle(usual,start).from).plusMonths(1),start);
        return target.has(bill)?bill:target.from;
    }
    LocalDate first(Entry original,int start){
        return posted(original,Billing.first(original),0,start);
    }
}
