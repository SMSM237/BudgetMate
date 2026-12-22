package kr.smsm.budgetmateplus;
import android.app.AlertDialog;
import android.widget.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

final class Transfers {
    static final long GAP=120000;
    static final class Pair {
        final Entry debit,credit;
        Pair(Entry out,Entry in){debit=out;credit=in;}
    }
    static String bank(String source){
        String name=LocalAI.norm(source);
        if(name.matches(".*(카드|카드사|증권|wallet|월렛|페이|pay|직접입력).*"))return "";
        if(name.matches(".*(국민은행|국민뱅크|kb스타뱅킹|kb국민).*"))return "국민";
        if(name.matches(".*(신한은행|신한sol|신한쏠).*"))return "신한";
        if(name.matches(".*(우리은행|우리won|우리원뱅킹).*"))return "우리";
        if(name.matches(".*(하나은행|하나원큐).*"))return "하나";
        if(name.matches(".*(농협|nh뱅킹|nh스마트뱅킹).*"))return "농협";
        if(name.matches(".*(기업은행|ibk기업|ionebank).*"))return "기업";
        if(name.matches(".*(케이뱅크|k뱅크).*"))return "케이뱅크";
        if(name.contains("카카오뱅크"))return "카카오뱅크";
        if(name.contains("토스뱅크"))return "토스뱅크";
        if(name.matches(".+(은행|뱅크)$")||name.matches("새마을금고|신협|우체국|수협"))return name;
        return "";
    }
    static boolean compatible(Entry out,Entry in){
        if(out.id<=0||in.id<=0||out.id==in.id||out.kind!=SPEND||in.kind!=INCOME||in.salary()||out.months!=1||Billing.active(out)||out.peer!=0||in.peer!=0||
                out.amount!=in.amount||Math.abs(out.at-in.at)>GAP||out.time().equals(java.time.LocalTime.MIDNIGHT)||
                in.time().equals(java.time.LocalTime.MIDNIGHT))return false;
        if(LocalAI.norm(out.name+in.name).matches(".*(카드대금|카드결제|체크승인|이자수익|월급|급여|카드값|캐시백|자동납부).*"))return false;
        String a=bank(out.source),b=bank(in.source);
        return !a.isEmpty()&&!b.isEmpty()&&!a.equals(b);
    }
    /** Candidates require a unique match in both directions. Changes require user confirmation. */
    static List<Pair> find(List<Entry> rows,Span span){
        List<Pair> result=new ArrayList<>();
        List<Entry> sorted=new ArrayList<>();
        for(Entry e:rows)if(e.peer==0&&(e.kind==SPEND||e.kind==INCOME)&&e.months==1&&
            !e.time().equals(java.time.LocalTime.MIDNIGHT)&&!bank(e.source).isEmpty())sorted.add(e);
        sorted.sort(Comparator.comparingLong(e->e.at));
        Map<Long,Integer> counts=new HashMap<>();Map<Long,Pair> firstMatch=new LinkedHashMap<>();
        for(int i=0;i<sorted.size();i++){
            Entry x=sorted.get(i);if(x.peer!=0||x.kind!=SPEND&&x.kind!=INCOME)continue;
            for(int j=i+1;j<sorted.size();j++){
                Entry y=sorted.get(j);if(y.at-x.at>GAP)break;
                if(y.amount!=x.amount||x.kind==y.kind)continue;
                Entry out=x.kind==SPEND?x:y,in=out==x?y:x;
                if(!compatible(out,in))continue;
                counts.put(out.id,counts.getOrDefault(out.id,0)+1);
                counts.put(in.id,counts.getOrDefault(in.id,0)+1);
                if(!firstMatch.containsKey(out.id))firstMatch.put(out.id,new Pair(out,in));
            }
        }
        for(Pair pair:firstMatch.values()){
            if(counts.get(pair.debit.id)==1&&counts.get(pair.credit.id)==1&&
               (span.has(pair.debit.date())||span.has(pair.credit.date())))result.add(pair);
        }
        Collections.reverse(result);return result;
    }
    static void render(MainActivity a){
        a.layout("내 계좌 이체",true,-1);
        List<Pair> suggestions=a.db.candidates(a.period);
        LinearLayout c=a.card(a.first);a.heading(c,a.period.title(),null);a.space(c,8);
        a.message(c,"서로 다른 은행에서 2분 안에 같은 금액이 나가고 들어온 거래가 한 쌍일 때만 제안해요. 직접 확인하기 전에는 합계가 바뀌지 않아요.");
        a.space(c,9);a.message(c,"내 계좌 이체는 수입과 지출에서 빠져요. 저축으로 묶으면 입금일에 한 번만 저축으로 기록해요.");
        if(suggestions.isEmpty()){
            a.space(c,13);a.full(c,a.text("확인할 이체 후보가 없어요.",14,INK,true));
            a.space(c,7);a.message(c,"같은 은행이거나 한쪽 기록만 있으면 거래 수정에서 ‘이체’나 ‘저축’을 선택하세요. 저축은 한 건에만 지정하세요.");
        }
        for(int i=0;i<Math.min(a.pageSize,suggestions.size());i++){
            Pair pair=suggestions.get(i);LinearLayout box=a.card(a.second);
            a.heading(box,won(pair.debit.amount),null);
            a.space(box,5);row(a,box,pair.debit,"출금");a.line(box);row(a,box,pair.credit,"입금");
            a.space(box,10);a.full(box,a.button("내 계좌 이체로 묶기",false,()->change(a,pair,true)));
            a.space(box,7);a.full(box,a.button("저축으로 묶기",true,()->{
                boolean saved=a.db.pair(pair,true,true);
                a.toast(saved?"입금 한 건만 저축에 반영했어요.":"거래가 변경됐어요. 다시 확인해 주세요.");
                BudgetWidget.refresh(a);a.show();
            }));
            a.space(box,7);a.full(box,a.button("서로 다른 거래",true,()->change(a,pair,false)));
        }
        if(suggestions.size()>a.pageSize)a.full(a.second,a.button("더 보기",true,()->{a.pageSize+=50;a.show();}));
    }
    static void row(MainActivity a,LinearLayout c,Entry e,String title){
        LinearLayout r=a.full(c,a.row());r.setMinimumHeight(a.dp(62));
        a.emblem(r,e.kind==INCOME?ic_in:ic_swap,INK,a.pale,34);a.space(r,10);
        LinearLayout desc=a.flex(r,a.col());a.full(desc,a.one(title+" · "+e.source,14.4f,INK,true));
        a.full(desc,a.one(md(e.date())+" "+e.time().format(DATES.time)+"  ·  "+e.name,12.4f,SUB,false));
    }
    static void change(MainActivity a,Pair pair,boolean own){
        boolean ok=a.db.pair(pair,own);
        a.toast(!ok?"거래가 변경됐어요. 다시 확인해 주세요.":own?"수입과 지출 합계에서 제외했어요.":"두 거래를 그대로 유지했어요.");
        BudgetWidget.refresh(a);a.show();
    }
    static void linked(MainActivity a,Entry e){
        Entry peer=a.db.find(e.peer);
        boolean saving=e.kind==SAVING||peer!=null&&peer.kind==SAVING;
        new AlertDialog.Builder(a).setTitle(saving?"저축 이체":"내 계좌 이체").setMessage(e.source+"  ·  "+won(e.amount)+"\n"+
            (saving?"입금 한 건만 저축에 반영했어요.":"두 거래를 합계에서 제외하고 있어요.")+" 연결을 해제하면 원래 입금과 출금으로 돌아가요.")
            .setPositiveButton("이체 해제",(d,i)->{a.db.unlink(e.id);BudgetWidget.refresh(a);a.show();}).setNegativeButton("닫기",null).show();
    }
}
