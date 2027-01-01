package kr.smsm.budgetmateplus;

import java.time.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Allocation only. Never change the approval, statement or bank date. */
final class CardBudget {
    static final CardBudget USE=new CardBudget(0);
    final int salaryDay;
    CardBudget(int salaryDay){
        if(salaryDay<0||salaryDay>31)throw new IllegalArgumentException();
        this.salaryDay=salaryDay;
    }
    boolean enabled(){return salaryDay>0;}

    // A bill belongs to the month of the most recent payday, including
    // that day. Only then locate the budget with that label. Its own start
    // day, the approval date and the issuer cannot change the label.
    Span periodFor(LocalDate bill,int start){
        if(!enabled())throw new IllegalStateException();
        YearMonth label=YearMonth.from(cycle(bill,salaryDay).from);
        return month(label,start);
    }
    Span billsFor(Span budget){
        if(!enabled())throw new IllegalStateException();
        return month(YearMonth.from(budget.from),salaryDay);
    }
    LocalDate first(Entry original,int start){
        return periodFor(Billing.first(original),start).from;
    }
}
