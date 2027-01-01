package kr.smsm.budgetmateplus;

import java.time.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Independent day-by-day oracle across New Year, short months and leap year. */
public final class PaydayChecks {
    public static void main(String[] args){
        long checks=0;
        for(int salary=1;salary<=31;salary++){
            CardBudget rule=new CardBudget(salary);
            for(LocalDate due=LocalDate.of(2026,1,1);due.getYear()<=2028;due=due.plusDays(1)){
                YearMonth expected=YearMonth.from(due);
                if(due.getDayOfMonth()<Math.min(salary,due.lengthOfMonth()))expected=expected.minusMonths(1);
                for(int start=1;start<=31;start++){
                    Span result=rule.periodFor(due,start);
                    if(!result.from.equals(expected.atDay(Math.min(expected.lengthOfMonth(),start)))
                            ||!rule.billsFor(result).has(due)
                            ||rule.billsFor(month(expected.minusMonths(1),start)).has(due)
                            ||rule.billsFor(month(expected.plusMonths(1),start)).has(due))
                        throw new AssertionError(due+" payday="+salary+" start="+start+" expected="+expected+" got="+result.from);
                    checks++;
                }
            }
        }
        System.out.println("Payday calendar checks passed: "+checks);
    }
}
