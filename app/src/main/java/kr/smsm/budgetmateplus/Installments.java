package kr.smsm.budgetmateplus;

import java.time.*;
import java.math.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Store the approval once. Budget dates and won amounts are derived, never re-split. */
final class Installments {
    static final int MAX_TERM=60;
    // 1 is a single payment, 0 requires review. Avoid reading a date, price or card suffix as a term.
    private static final Pattern TERM=Pattern.compile("(?<!\\d)(\\d{1,3})\\s*개\\s*월|(?:할부|무이자)\\s*[:：(/\\-]?\\s*(\\d{1,2})(?![\\d,/.:원])(?:\\s*회)?(?=\\s|\\)|$)|(?<!\\d)(\\d{1,2})\\s*(?:회\\s*)?할부");
    static int parse(String text,boolean column){
        String compact=text.replaceAll("\\s+","");
        if(compact.equals("확인필요"))return 0;
        if(compact.contains("일시불"))return 1;
        if(column&&compact.matches("\\d{1,2}(회|개월할부|개월무이자)")){
            int m=Integer.parseInt(compact.replaceAll("[^0-9]",""));
            return m<=1?1:m<=MAX_TERM?m:0;
        }
        if(column&&compact.matches("\\d{1,3}(?:\\.0+)?")){
            int m=Integer.parseInt(compact.split("\\.")[0]);
            return m<=1?1:m<=MAX_TERM?m:0;
        }
        if(compact.contains("할부")&&compact.matches(".*(회차|할부청구|할부납부|할부잔액|할부금납입|할부전환|할부변경|할부이자|할부수수료|\\d+회/\\d+).*"))return 0;
        Matcher matcher=TERM.matcher(text);int value=-1;
        while(matcher.find()){
            String n=matcher.group(1)!=null?matcher.group(1):matcher.group(2)!=null?matcher.group(2):matcher.group(3);
            int m=Integer.parseInt(n);
            if(m>MAX_TERM||value!=-1&&value!=m)return 0;
            value=m;
        }
        if(value!=-1)return Math.max(value,1);
        return compact.contains("할부")||compact.contains("무이자")?0:1;
    }
    static long payment(long total,int months,int index){
        if(months<1||index<0||index>=months)return 0;
        return total/months+(index<total%months?1:0);
    }
    static String percent(int rate){return BigDecimal.valueOf(rate,2).stripTrailingZeros().toPlainString()+"%";}
    static int readRate(String input){
        String value=input.trim().replace("%","").replace(',','.');
        if(value.isEmpty())return 0;
        if(!value.matches("[0-9]{1,3}(?:[.][0-9]{1,2})?"))throw new IllegalArgumentException();
        int bp=new BigDecimal(value).movePointRight(2).intValueExact();
        if(bp>10000)throw new IllegalArgumentException();
        return bp;
    }
    static long outstanding(Entry e,int i){
        return e.months<=0?0:e.amount-e.amount/e.months*i-Math.min(i,e.amount%e.months);
    }
    // Estimated same-day monthly periods. Use a separate daily denominator in each calendar year.
    static long fee(Entry e,int i){return fee(e,i,outstanding(e,i));}
    static long fee(Entry e,int i,long balance){
        if(e.rate<=0||e.months<=1||i<e.first-1||i>=e.months)return 0;
        LocalDate from=e.date().plusMonths(i-e.first+1),end=e.date().plusMonths(i-e.first+2);
        if(Billing.assigned(e)){
            int offset=i-e.first+1;end=Billing.due(e,offset);
            from=offset==0?(e.first==1?e.date():Billing.due(e,-1)):Billing.due(e,offset-1);
        }
        BigDecimal annual=BigDecimal.valueOf(balance).multiply(BigDecimal.valueOf(e.rate,4));
        BigDecimal value=BigDecimal.ZERO;
        while(from.isBefore(end)){
            LocalDate to=from.withDayOfYear(1).plusYears(1);
            if(end.isBefore(to))to=end;
            value=value.add(annual.multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(from,to)))
                .divide(BigDecimal.valueOf(from.lengthOfYear()),12,RoundingMode.HALF_UP));
            from=to;
        }
        return value.setScale(0,RoundingMode.HALF_UP).longValueExact();
    }
    static long charge(Entry e,int i){return payment(e.amount,e.months,i)+fee(e,i);}
    static String note(Entry e){
        if(e.months==0)return "할부 개월 수 확인 필요 · 합계 제외";
        if(e.months==1)return "일시불";
        if(!e.advances.isEmpty())return e.months+"개월 할부 · 중도상환 "+e.advances.size()+"건 포함";
        return e.months+"개월 할부 · "+(e.first==1?"첫 회 ":e.first+"회차 ")+won(charge(e,e.first-1))+(e.rate>0?" (추정)":"");
    }
    static LocalDate due(LocalDate date,int index,int start){
        if(index==0)return date;
        LocalDate nominal=date.plusMonths(index);
        if(start==1)return nominal;
        // A short February must not merge two charges into the same custom budget period.
        Span period=month(YearMonth.from(cycle(date,start).from).plusMonths(index),start);
        if(nominal.isBefore(period.from))return period.from;
        return nominal.isBefore(period.to)?nominal:period.to.minusDays(1);
    }
    private static long periodAt(Entry e,int offset,int start){
        if(offset==0)return e.at;
        return due(e.date(),offset,start).atTime(e.time()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
    // Statement dates govern interest and the amount still owed to the issuer.
    static long dueAt(Entry e,int index,int start){
        int offset=index-e.first+1;
        if(Billing.assigned(e))return Billing.due(e,offset).atTime(e.time()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        return periodAt(e,offset,start);
    }
    // Use original part numbers even when a prepayment removed one or more parts.
    // Recorded repayments retain the date the user chose, including a bundled first instalment.
    static long budgetAt(Entry original,Entry charge,int start,CardBudget rule){
        if(charge.part==Repayments.EARLY||!Billing.assigned(original))return charge.at;
        int offset=charge.part>0?charge.part-original.first:0;
        if(!rule.enabled())return periodAt(original,offset,start);
        return epoch(rule.periodFor(charge.date(),start).from);
    }
    static Entry part(Entry e,int i,int start){
        Entry row=new Entry(e);row.principal=e.amount;row.approval=e.at;row.part=i+1;
        row.fee=fee(e,i);row.amount=payment(e.amount,e.months,i)+row.fee;row.at=dueAt(e,i,start);return row;
    }
    static String matchKey(Entry e){
        String title=LocalAI.norm(e.name),source=LocalAI.norm(e.source);
        if(title.length()<2||source.isEmpty()||title.matches("카드결제|출금|결제|입금|은행|카드"))return "";
        return e.amount+"/"+title+"/"+source;
    }
    static List<Entry> project(List<Entry> originals,Span span,int start){
        return project(originals,span,start,CardBudget.USE);
    }
    static List<Entry> project(List<Entry> originals,Span span,int start,CardBudget rule){
        return project(originals,span,start,false,rule);
    }
    static List<Entry> statement(List<Entry> originals,Span span,int start){
        return project(originals,span,start,true,CardBudget.USE);
    }
    // The calendar statement excludes cash and early repayments. Both budget
    // modes include them and match returns against the original approval.
    private static List<Entry> project(List<Entry> originals,Span span,int start,boolean statement,CardBudget rule){
        List<Entry> result=new ArrayList<>();
        Map<String,List<Entry>> plans=new HashMap<>();
        List<Entry> refunds=new ArrayList<>();
        for(Entry e:originals){
            if(e.peer>0){
                if(!statement&&span.has(e.date())){
                    Entry moved=new Entry(e);moved.kind=e.exportKind();
                    moved.category=moved.kind==SAVING?"저축":"내 계좌 이체";result.add(moved);
                }
                continue;
            }
            if(e.kind==SPEND&&(e.months>1||e.months==1&&Billing.active(e))){
                if(Billing.first(e).plusMonths(e.months+3).isBefore(span.from))continue;
                String key=matchKey(e);plans.computeIfAbsent(key,k->new ArrayList<>()).add(e);
            }else if(e.kind==REFUND)refunds.add(e);
            else if(!statement&&span.has(e.date()))result.add(e);
        }
        // Only link a reversal when the transaction is unambiguous. An ordinary
        // purchase of the same value from that shop could be the one reversed.
        Map<String,List<Entry>> singles=new HashMap<>();
        if(!plans.isEmpty()&&!refunds.isEmpty())for(Entry t:originals){
            if(t.peer>0||t.kind!=SPEND||t.months!=1||Billing.active(t))continue;
            String k=matchKey(t);if(plans.containsKey(k))singles.computeIfAbsent(k,ignored->new ArrayList<>()).add(t);
        }
        Map<Entry,Entry> canceled=new IdentityHashMap<>();
        refunds.sort(Comparator.comparingLong(e->e.at));
        for(Entry refund:refunds){
            String key=matchKey(refund);Entry match=null;
            if(!key.isEmpty())for(Entry plan:plans.getOrDefault(key,Collections.emptyList())){
                long until=dueAt(plan,plan.months-1,start);
                if(plan.months==1)until=epoch(Billing.first(plan).plusMonths(3).plusDays(1));
                if(plan.differentCard(refund)||canceled.containsKey(plan)||plan.at>refund.at||until<refund.at)continue;
                if(match!=null){match=null;break;}
                match=plan;
            }
            if(match!=null)for(Entry single:singles.getOrDefault(key,Collections.emptyList())){
                if(!single.differentCard(refund)&&single.at>=match.at&&single.at<=refund.at){match=null;break;}
            }
            if(match!=null)canceled.put(match,refund);
            else if(!statement&&span.has(refund.date()))result.add(refund);
        }
        long end=epoch(span.to);
        for(List<Entry> group:plans.values())for(Entry plan:group){
            Entry cancel=canceled.get(plan);long charged=0;
            if(statement&&!Billing.active(plan))continue;
            if(!plan.advances.isEmpty()||Billing.active(plan)){
                for(Entry row:Billing.charges(plan,start)){
                    if(statement&&row.part==Repayments.EARLY)continue;
                    long bill=row.at;
                    if(!statement&&Billing.assigned(plan)&&row.part!=Repayments.EARLY){
                        row.billAt=bill;
                        if(rule.enabled())row.budgetStart=rule.periodFor(row.date(),start).from;
                        else row.at=budgetAt(plan,row,start,rule);
                    }
                    // Decide whether a charge was actually due before a void using the
                    // debit schedule, never the first day of the allocated budget.
                    LocalDate allocation=row.accountingDate();
                    if(!allocation.isBefore(span.to)||cancel!=null&&row.at>cancel.at)continue;
                    if(cancel!=null&&row.budgetStart!=null&&cancel.date().isBefore(row.budgetStart))continue;
                    // Reverse the net purchase. An estimated fee due after a
                    // full cancellation was never collected by the issuer.
                    boolean unbilled=cancel!=null&&bill>cancel.at;
                    charged+=row.part==Billing.CREDIT?-row.amount:row.amount-(unbilled?0:row.fee);
                    if(span.has(allocation))result.add(row);
                }
            }else for(int i=plan.first-1;i<plan.months;i++){
                long at=dueAt(plan,i,start);
                if(at>=end||cancel!=null&&at>cancel.at)break;
                charged+=payment(plan.amount,plan.months,i);
                if(span.has(dateOf(at)))result.add(part(plan,i,start));
            }
            // A cancellation before the first debit has no effect on the payday budget.
            if(!statement&&cancel!=null&&span.has(cancel.date())&&(!rule.enabled()||charged!=0||!Billing.assigned(plan))){
                Entry reversal=new Entry(cancel);
                reversal.principal=cancel.amount;reversal.approval=cancel.at;
                reversal.amount=Math.abs(charged);if(charged<0)reversal.kind=SPEND;reversal.part=-1;reversal.reversalOf=plan.id;
                if(UN.equals(reversal.category))reversal.category=plan.category;
                result.add(reversal);
            }
        }
        result.sort(Comparator.comparingLong((Entry e)->e.at).thenComparingLong(e->e.id).reversed());
        return result;
    }
}
