package kr.smsm.budgetmateplus;
import java.time.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Repayments.*;

/** Reproducible synthetic schedules. Requires only the plain Java logic build. */
public class RepaymentStress {
    public static void main(String[] args){
        Random rng=new Random(481920);
        int schedules=2500,payments=0;
        for(int j=0;j<schedules;j++){
            Entry t=new Entry();t.months=2+rng.nextInt(59);t.first=1+rng.nextInt(t.months);
            t.amount=t.months+rng.nextInt(100000000);t.rate=rng.nextInt(3000);
            LocalDate when=LocalDate.of(2026,1,1).plusDays(rng.nextInt(1100));
            t.at=epoch(when)+36000000;t.name="예시";t.source="카드";
            long principal=Installments.outstanding(t,t.first-1);
            for(int k=0;k<10;k++){
                int start=1+rng.nextInt(31);
                when=when.plusDays(rng.nextInt(43));
                Quote q=new Quote(t,schedule(t,start),when,rng.nextBoolean());
                if(q.balance==0)break;
                long paid=rng.nextInt(8)==0?q.balance:1+rng.nextInt((int)q.balance);
                t=with(t,new Advance(when,q.through,paid,rng.nextInt(2000),rng.nextBoolean()));
                t.advances=decode(encode(t.advances));
                List<Entry> rows=schedule(t,1+rng.nextInt(31));
                long sum=0;LocalDate previous=t.date();
                for(Entry e:rows){
                    sum+=e.amount-e.fee;
                    if(e.date().isBefore(previous)||e.amount<=e.fee||e.remaining!=principal-sum||e.remaining<0)
                        throw new AssertionError("bad schedule "+j+" "+encode(t.advances));
                    previous=e.date();
                }
                if(principal!=sum)throw new AssertionError("lost principal "+j);
                payments++;
            }
        }
        System.out.println(schedules+" random schedules and "+payments+" early payments conserved principal");
    }
}
