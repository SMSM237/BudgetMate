package kr.smsm.budgetmateplus;

import java.time.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Immutable payment events belong to the original purchase. Each event records
 * the regular instalments already paid. Later changes of budget start day must
 * never consume a second regular payment or change the paid-off principal. */
final class Repayments {
    static final int EARLY=-2,MAX_EVENTS=60;
    static final class Advance {
        final LocalDate date;
        final int through;
        // cash is the out-of-pocket portion of principal, excluding settlement
        // fees. Keep it fixed if the user corrects a discount after paying.
        final long cash,extra,targets;
        final boolean shorten,includesFirst;
        Advance(LocalDate date,int through,long principal,long extra,boolean shorten){
            this(date,through,principal,extra,shorten,0);
        }
        Advance(LocalDate date,int through,long principal,long extra,boolean shorten,long targets){
            this(date,through,principal,extra,shorten,targets,false);
        }
        static Advance includingFirst(LocalDate date,long paid,long fee,boolean shorten){
            if(paid<1||paid>MAX||fee<0||fee>=paid)throw new IllegalArgumentException();
            return new Advance(date,0,paid-fee,fee,shorten,0,true);
        }
        private Advance(LocalDate date,int through,long principal,long extra,boolean shorten,long targets,boolean includesFirst){
            if(includesFirst&&(through!=0||targets!=0))throw new IllegalArgumentException();
            if(targets<0||targets>=(1L<<60)||targets!=0&&(shorten||((1L<<through)-1&targets)!=0))throw new IllegalArgumentException();
            this.targets=targets;this.includesFirst=includesFirst;
            if(date==null||through<0||through>=Installments.MAX_TERM||principal<1||principal>MAX||
                extra<0||extra>MAX||extra+principal>MAX)throw new IllegalArgumentException();
            this.date=date;this.through=through;this.cash=principal;this.extra=extra;this.shorten=shorten;
        }
        long paid(){return cash+extra;}
        long cleared(Entry e){return cash+(includesFirst?Billing.discount(e):0);}
    }
    static String encode(List<Advance> events){
        StringJoiner text=new StringJoiner(";");
        for(Advance p:events)text.add(p.date+"/"+p.through+"/"+p.cash+"/"+p.extra+"/"+(p.shorten?1:0)+
            (p.includesFirst?"/0/F":p.targets!=0?"/"+Long.toString(p.targets,36):""));
        return text.toString();
    }
    static List<Advance> decode(String text){
        if(text==null||text.isEmpty())return Collections.emptyList();
        if(text.length()>4096)throw new IllegalArgumentException();
        List<Advance> list=new ArrayList<>();
        for(String line:text.split(";",-1)){
            String[] f=line.split("/",-1);
            boolean first=f.length==7&&f[5].equals("0")&&f[6].equals("F");
            if(list.size()>=MAX_EVENTS||(f.length!=5&&f.length!=6&&!first)||!f[4].matches("[01]"))throw new IllegalArgumentException();
            list.add(new Advance(LocalDate.parse(f[0]),Integer.parseInt(f[1]),
                Long.parseLong(f[2]),Long.parseLong(f[3]),f[4].equals("1"),f.length==6?Long.parseLong(f[5],36):0,first));
        }
        return Collections.unmodifiableList(list);
    }
    static Entry with(Entry source,Advance next){
        Entry copy=new Entry(source);
        List<Advance> events=new ArrayList<>(source.advances);
        if(next!=null)events.add(next);
        else events.remove(events.size()-1);
        copy.advances=Collections.unmodifiableList(events);
        return copy;
    }
    static boolean sameTerms(Entry a,Entry b){
        return a.id==b.id&&a.kind==SPEND&&b.kind==SPEND&&a.months==b.months&&a.first==b.first&&
            a.rate==b.rate&&a.amount==b.amount&&a.at==b.at&&a.peer<=0&&b.peer<=0&&
            a.payDay==b.payDay&&a.closeDay==b.closeDay&&a.firstBill==b.firstBill&&
            a.discountType==b.discountType&&a.discountValue==b.discountValue&&a.discountCap==b.discountCap&&
            encode(a.advances).equals(encode(b.advances));
    }
    static long bit(int part){return 1L<<(part-1);}
    static String parts(long mask){
        StringJoiner s=new StringJoiner(", ");
        for(int i=1;i<=60;i++)if((mask&bit(i))!=0)s.add(""+i);
        return s+"회차";
    }
    static long selected(List<Entry> rows,int through,long mask){
        long sum=0;
        for(Entry row:rows)if(row.part>through&&(mask&bit(row.part))!=0)sum+=row.amount-row.fee;
        return sum;
    }
    static Advance last(Entry e){return e.advances.isEmpty()?null:e.advances.get(e.advances.size()-1);}
    /** Inclusive calendar bounds. Editing replaces one event and never reorders
     * its neighbours. A payment can be planned up to the next regular debit. */
    static final class Dates {
        final LocalDate from,to;
        Dates(LocalDate from,LocalDate to){
            this.from=from;this.to=to.isBefore(from)?from:to;
        }
        boolean contains(LocalDate d){return !d.isBefore(from)&&!d.isAfter(to);}
        LocalDate clamp(LocalDate d){return d.isBefore(from)?from:d.isAfter(to)?to:d;}
    }
    static Entry prefix(Entry e,int count){
        Entry copy=new Entry(e);
        copy.advances=e.advances.subList(0,count);return copy;
    }
    static Dates newDates(Entry e,int start,LocalDate today){
        LocalDate from=last(e)==null?e.date():last(e).date;
        LocalDate pivot=today.isAfter(from)?today:from;
        LocalDate limit=from;
        for(Entry r:schedule(e,start)){
            if(r.part<=0)continue;
            limit=r.date();
            // The approval date doubles as the first posting date when the
            // user has not configured the card. Allow the rest of this cycle.
            if(!Billing.assigned(e)&&r.part==e.first&&limit.equals(e.date()))continue;
            if(!limit.isBefore(pivot))break;
        }
        return new Dates(from,limit);
    }
    static Dates editDates(Entry e,int index,int start){
        Advance p=e.advances.get(index);
        LocalDate from=index==0?e.date():e.advances.get(index-1).date;
        LocalDate to=p.date;
        if(p.includesFirst){
            to=Billing.assigned(e)?Billing.first(e):dateOf(Installments.dueAt(e,1,start)).minusDays(1);
        }else{
            for(Entry row:schedule(prefix(e,index),start)){
                if(row.part<=0)continue;
                if(row.part<=p.through){
                    // Keep settled instalments fixed. The first assumed debit
                    // can be unwound when a payment is moved before that bill.
                    if(row.part>1&&row.date().isAfter(from))from=row.date();
                    if(row.part==1&&row.date().equals(p.date)&&Billing.assigned(e)){
                        to=p.date;break;
                    }
                }else{to=row.date();break;}
            }
        }
        if(index+1<e.advances.size()&&to.isAfter(e.advances.get(index+1).date))to=e.advances.get(index+1).date;
        // Legacy records can already be just outside a nominal billing cycle.
        if(from.isAfter(p.date))from=p.date;
        if(to.isBefore(p.date))to=p.date;
        return new Dates(from,to);
    }
    static Entry reschedule(Entry e,int index,LocalDate day,int start){
        if(!editDates(e,index,start).contains(day))throw new IllegalArgumentException("date");
        Advance old=e.advances.get(index);
        int through=old.through;
        if(through==1&&e.first==1&&day.isBefore(Billing.first(e)))through=0;
        Advance changed=new Advance(day,through,old.cash,old.extra,old.shorten,old.targets,old.includesFirst);
        List<Advance> events=new ArrayList<>(e.advances);events.set(index,changed);
        Entry copy=new Entry(e);copy.advances=Collections.unmodifiableList(events);
        schedule(copy,start);
        return copy;
    }
    static boolean planned(Entry e,LocalDate today){return last(e)!=null&&last(e).date.isAfter(today);}
    static long balanceOn(Entry e,int start,LocalDate day){
        long balance=0;
        // Scheduled advances are projected into their own budget period, but
        // should not be subtracted from today's principal before their date.
        for(Entry row:schedule(e,start))if(row.date().isAfter(day))balance+=row.amount-row.fee;
        return balance;
    }
    static long balanceAfter(Entry e,int index,int start){
        for(Entry r:schedule(e,start))if(r.part==EARLY&&index--==0)return r.remaining;
        throw new IllegalArgumentException("index");
    }
    static boolean firstSettled(Entry e){return !e.advances.isEmpty()&&e.advances.get(0).includesFirst;}
    static boolean canIncludeFirst(Entry e,LocalDate when,int start){
        return e.first==1&&e.months>=2&&e.advances.isEmpty()&&Billing.discount(e)<e.amount&&
            !when.isBefore(e.date())&&when.isBefore(dateOf(Installments.dueAt(e,1,start)));
    }
    static long firstCash(Entry e){return Math.max(0,Installments.payment(e.amount,e.months,0)-Billing.discount(e));}
    // Offer a correction only when one unambiguous, non-targeted payment
    // can be replaced without rewriting any later user-entered events.
    static Entry correctedFirst(Entry e,int start){
        if(e.advances.size()!=1)return null;
        Advance p=last(e);
        if(p.includesFirst||p.targets!=0||p.through>1)return null;
        Entry original=with(e,null);
        if(!canIncludeFirst(original,p.date,start)||p.cash<firstCash(e)||p.cash>e.amount-Billing.discount(e))return null;
        return with(original,Advance.includingFirst(p.date,p.paid(),p.extra,p.shorten));
    }
    static final class Quote {
        int through,remainingCount;
        long available;
        long balance,fees;
        boolean regularToday;
        Quote(Entry e,List<Entry> rows,LocalDate date,boolean includeToday){
            this(e,rows,date,includeToday,false);
        }
        Quote(Entry e,List<Entry> rows,LocalDate date,boolean includeToday,boolean includeFirst){
            Advance prev=last(e);
            through=prev==null?e.first-1:prev.through;
            for(Entry row:rows){
                if(row.part<=through)continue;
                if(!includeFirst&&row.date().equals(date))regularToday=true;
                if(!includeFirst&&(row.date().isBefore(date)||includeToday&&row.date().equals(date)))through=row.part;
                else{balance+=row.amount-row.fee;fees+=row.fee;remainingCount++;available|=bit(row.part);}
            }
        }
    }
    // A partial advance either spreads the new balance over the remaining
    // original dates or keeps the principal schedule and cuts off its tail.
    static List<Entry> schedule(Entry e,int start){
        if(e.kind!=SPEND||e.part!=0||e.months<2||e.months>Installments.MAX_TERM||e.first<1||e.first>e.months||
           e.amount<e.months||e.amount>MAX||e.advances.size()>MAX_EVENTS)throw new IllegalArgumentException();
        List<Entry> rows=new ArrayList<>();
        LocalDate floor=e.date();
        int i=e.first-1;
        long balance=Installments.outstanding(e,i),retired=0;
        long[] scheduled=new long[e.months];
        for(int k=i;k<e.months;k++)scheduled[k]=Installments.payment(e.amount,e.months,k);
        for(int j=0;j<=e.advances.size();j++){
            Advance p=j==e.advances.size()?null:e.advances.get(j);
            int end=p==null?e.months:p.through;
            if(p!=null){
                if(end<i||end>=e.months||p.date.isBefore(floor))throw new IllegalArgumentException();
                // A custom end-of-month cutoff can move a due date by a few days.
                int next=end;
                while(next<e.months&&scheduled[next]==0)next++;
                if(next>=e.months)throw new IllegalArgumentException();
                int tolerance=Billing.assigned(e)?0:3;
                if(p.includesFirst){
                    if(j!=0||e.first!=1||p.cleared(e)<scheduled[0])throw new IllegalArgumentException();
                    // With no card cycle the app puts the first charge on the
                    // purchase date. Allow recording the actual debit later.
                    next=1;
                }
                LocalDate nextDate=dateOf(Installments.dueAt(e,next,start));
                if(p.includesFirst)nextDate=nextDate.minusDays(1);
                if(p.date.isAfter(nextDate.plusDays(tolerance))||end>=e.first&&p.date.isBefore(dateOf(Installments.dueAt(e,end-1,start)).minusDays(tolerance)))
                    throw new IllegalArgumentException();
            }
            for(;i<end&&balance>0;i++){
                long capital=Math.min(balance,scheduled[i]);
                if(capital==0)continue;
                Entry r=new Entry(e);r.principal=e.amount;r.approval=e.at;r.part=i+1;
                r.at=Installments.dueAt(e,i,start);
                if(r.date().isBefore(floor))r.at=epoch(floor);
                if(p!=null&&r.date().isAfter(p.date))r.at=epoch(p.date);
                r.fee=Installments.fee(e,i,balance);r.amount=capital+r.fee;
                balance-=capital;r.remaining=balance;rows.add(r);
            }
            if(p==null)break;
            long cleared=p.cleared(e);
            if(cleared>balance)throw new IllegalArgumentException();
            balance-=cleared;
            Entry r=new Entry(e);r.part=EARLY;r.principal=e.amount;r.approval=e.at;
            r.at=Math.max(e.at,epoch(p.date));r.fee=p.extra;r.amount=cleared+p.extra;r.includesFirst=p.includesFirst;
            r.remaining=balance;r.paidParts=p.targets;rows.add(r);floor=p.date;
            // The first payment is already part of this single debit. Retire
            // that slot permanently before spreading or shortening the rest.
            if(p.includesFirst){
                cleared-=scheduled[0];scheduled[0]=0;retired|=bit(1);
                if(cleared==0)continue;
            }
            if(p.targets!=0){
                long mask=p.targets,unallocated=cleared;
                for(int k=i;k<e.months;k++){
                    long flag=bit(k+1);if((flag&mask)==0)continue;
                    if(scheduled[k]==0||unallocated==0)throw new IllegalArgumentException();
                    long portion=Math.min(unallocated,scheduled[k]);
                    scheduled[k]-=portion;unallocated-=portion;mask&=~flag;
                    if(scheduled[k]==0)retired|=flag;
                }
                if(unallocated!=0||mask!=0)throw new IllegalArgumentException();
            }else if(p.shorten){
                long left=cleared;
                for(int k=e.months-1;k>=i&&left>0;k--){
                    long cut=Math.min(left,scheduled[k]);scheduled[k]-=cut;left-=cut;
                }
            }else{
                // Preserve the earlier app's reset-to-original-term option, except
                // that a specifically settled part must never reappear.
                int slots=0;for(int k=i;k<e.months;k++)if((retired&bit(k+1))==0)slots++;
                int n=0;
                for(int k=i;k<e.months;k++)if((retired&bit(k+1))==0)scheduled[k]=Installments.payment(balance,slots,n++);
            }
        }
        if(balance!=0)throw new IllegalArgumentException();
        return rows;
    }
}
