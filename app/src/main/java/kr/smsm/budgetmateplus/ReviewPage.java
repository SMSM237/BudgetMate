package kr.smsm.budgetmateplus;

import android.app.AlertDialog;
import android.view.*;
import android.widget.*;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Consumer;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Review.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

/** One selection, scoped to the visible filters. The detail arrow edits one original. */
final class ReviewPage {
    static final String[] FILTERS={"카드사 미지정","미분류","둘 다","전체"};
    static final String ANY="모든 출처",ANY_CARD="모든 카드",NONE="번호 없음";
    final MainActivity a;
    final Set<Long> selected=new LinkedHashSet<>();
    final List<Item> rows=new ArrayList<>();
    final Map<Long,LinearLayout> visible=new LinkedHashMap<>();
    String channel=ANY,tail=ANY_CARD,month="";
    int filter=ISSUER;
    boolean allTime;
    TextView selection,selectAll,setIssuer,setCategory,applyRules;
    final List<Item> ready=new ArrayList<>();
    ReviewPage(MainActivity a){this.a=a;}
    void open(){
        filter=ISSUER;channel=ANY;tail=ANY_CARD;allTime=false;
        selected.clear();month=a.period.monthKey();a.go("review");
    }
    void reset(){
        selected.clear();a.pageSize=55;a.show();
    }
    void switchRange(){
        allTime=!allTime;channel=ANY;tail=ANY_CARD;reset();
    }
    void draw(){
        a.layout("거래 정리",true,-1);a.gap();
        if(!month.equals(a.period.monthKey())){
            month=a.period.monthKey();selected.clear();a.pageSize=55;channel=ANY;tail=ANY_CARD;allTime=false;
        }
        YearMonth ym=YearMonth.from(a.period.from);
        TextView when=a.fit(a.bar,a.chip((ym.getYear()==a.today.getYear()?"":ym.getYear()+"년 ")+ym.getMonthValue()+"월  ﹀",
            allTime?SUB:INK,allTime?FAINT:a.pale));
        when.setMinHeight(a.dp(39));when.setContentDescription("정리할 예산 기간 선택");
        a.press(when,()->{if(allTime)switchRange();else a.chooseMonth();});
        a.space(a.bar,6);
        TextView range=a.fit(a.bar,a.chip("전체 기간",allTime?INK:SUB,allTime?a.pale:FAINT));
        range.setMinHeight(a.dp(39));range.setSelected(allTime);a.press(range,this::switchRange);
        List<Item> all=Review.load(a.db,allTime?null:a.period);
        List<String> sources=Arrays.asList(ANY,"문자","앱 알림","거래 파일","직접 입력");
        Set<String> markers=new TreeSet<>();
        for(Item item:all)if(channel.equals(ANY)||channel.equals(item.channel))
            markers.add(item.row.cardTail.isEmpty()?NONE:item.row.cardTail);
        List<String> choices=new ArrayList<>();choices.add(ANY_CARD);choices.addAll(markers);
        if(!choices.contains(tail))tail=ANY_CARD;
        int[] totals=new int[4];rows.clear();visible.clear();
        ready.clear();applyRules=null;Set<Long> ids=new HashSet<>();
        for(Item item:all){
            if(!channel.equals(ANY)&&!channel.equals(item.channel))continue;
            String mark=item.row.cardTail.isEmpty()?NONE:item.row.cardTail;
            if(!tail.equals(ANY_CARD)&&!tail.equals(mark))continue;
            for(int i=0;i<4;i++)if(item.matches(i))totals[i]++;
            if(!item.matches(filter))continue;
            rows.add(item);ids.add(item.row.id);
            if(!item.suggested.isEmpty())ready.add(item);
        }
        selected.retainAll(ids);
        LinearLayout controls=a.card(a.first,13);
        LinearLayout filters=a.full(controls,a.row());
        for(int i=0;i<FILTERS.length;i++){
            final int k=i;boolean active=i==filter;
            if(i>0)a.space(filters,4);
            LinearLayout tile=a.add(filters,a.col(),0,68,i==0?1.58f:1);
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(a.shape(active?a.pale:FAINT,14,active?a.accent:0));
            tile.setSelected(active);tile.setContentDescription(FILTERS[i]+" 필터");
            TextView key=a.full(tile,a.scale(a.center(FILTERS[i],12.2f,active?INK:SUB,true),9,12));
            a.pad(key,3,0);a.space(tile,4);
            a.full(tile,a.scale(a.center(fmt(totals[i]),20,active?a.primary:INK,true),13,20));
            a.press(tile,()->{if(filter!=k){filter=k;reset();}});
        }
        a.space(controls,9);LinearLayout menus=a.full(controls,a.row());
        dropdown(menus,channel,"출처 선택",sources,s->{channel=s;tail=ANY_CARD;reset();});
        a.space(menus,8);
        dropdown(menus,tail,"카드 표시 선택",choices,s->{tail=s;reset();});
        if(!ready.isEmpty()){
            a.space(controls,10);
            applyRules=a.full(controls,a.button("",true,()->{
                List<Item> matches=new ArrayList<>();
                for(Item i:ready)if(selected.isEmpty()||selected.contains(i.row.id))matches.add(i);
                if(!matches.isEmpty())confirm(matches,APPLY_RULES,"");
            }));
            applyRules.setContentDescription("저장한 카드 규칙 적용");
        }
        if(a.wide){
            LinearLayout note=a.card(a.first,15);
            a.heading(note,allTime?"전체 기간":a.period.title(),null);a.space(note,8);
            a.message(note,"사용일 기준으로 지출과 환불을 모았어요. 할부는 원거래 한 건만 표시해요.");
            a.space(note,8);a.message(note,"여러 건을 고르면 선택한 거래만 바뀌어요. 같은 카드의 다른 거래와 새 알림도 연결하려면 오른쪽 화살표를 누르세요.");
        }
        LinearLayout list=a.card(a.second,13);
        LinearLayout head=a.full(list,a.row());
        a.flex(head,a.one(FILTERS[filter]+"  "+fmt(rows.size())+"건",16,INK,true));
        selectAll=a.fit(head,a.chip("전체 선택",a.primary,a.pale));selectAll.setMinHeight(a.dp(39));
        a.press(selectAll,()->{
            boolean clear=selected.size()==rows.size();selected.clear();
            if(!clear)for(Item item:rows)selected.add(item.row.id);
            updateSelection();
        });
        if(rows.isEmpty()){
            selectAll.setVisibility(View.GONE);a.space(list,15);
            a.full(list,a.center("표시할 거래가 없어요",15,INK,true));a.space(list,7);
            a.message(list,filter==ISSUER?"현재 조건에서 카드사를 확인할 거래가 없어요. 카드로 인식되지 않은 거래는 ‘전체’에서 확인하세요.":"다른 기간이나 필터를 선택해 보세요.");
            a.space(list,13);
        }
        for(int i=0;i<Math.min(rows.size(),a.pageSize);i++){
            a.space(list,5);a.line(list);a.space(list,5);
            item(list,rows.get(i));
        }
        if(rows.size()>a.pageSize){
            a.space(list,9);
            a.full(list,a.button("더 보기  ·  "+fmt(rows.size()-a.pageSize)+"건 남음",true,()->{
                int y=a.other.getScrollY();a.pageSize+=55;a.show();a.other.post(()->a.other.scrollTo(0,y));
            }));
        }
        LinearLayout tools;
        if(a.wide)tools=a.card(a.first,15);
        else{
            a.line(a.shell);tools=a.full(a.shell,a.col());a.pad(tools,16,9);
        }
        LinearLayout summary=a.full(tools,a.row());
        selection=a.flex(summary,a.one("",14,INK,true));
        TextView clear=a.fit(summary,a.one("선택 해제",13,SUB,true));clear.setMinHeight(a.dp(32));
        a.press(clear,()->{selected.clear();updateSelection();});
        a.space(tools,6);LinearLayout actions=a.full(tools,a.row());
        setIssuer=a.flex(actions,a.button("카드사 지정",true,()->{
            List<Item> group=chosen();if(group.isEmpty())return;
            a.issuer.choose(name->confirm(group,SET_ISSUER,name));
        }));
        a.space(actions,8);
        setCategory=a.flex(actions,a.button("분류 지정",false,()->{
            List<Item> group=chosen();if(group.isEmpty())return;
            CategoryIcons.choose(a,"선택한 "+group.size()+"건 분류","",cat->confirm(group,SET_CATEGORY,cat));
        }));
        updateSelection();
    }
    void dropdown(LinearLayout bar,String s,String title,List<String> values,Consumer<String> onPick){
        LinearLayout cell=a.add(bar,a.row(),0,40,1);cell.setBackground(a.shape(WHITE,12,LINE));a.pad(cell,11,4);
        a.flex(cell,a.one(s,13,INK,true));a.icon(cell,ic_down,17,SUB);cell.setContentDescription(title);
        a.press(cell,()->new AlertDialog.Builder(a).setTitle(title)
            .setSingleChoiceItems(values.toArray(new String[0]),values.indexOf(s),(d,i)->{
                d.dismiss();if(!s.equals(values.get(i)))onPick.accept(values.get(i));
            }).setNegativeButton("취소",null).show());
    }
    void item(LinearLayout parent,Item item){
        Entry e=item.row;LinearLayout line=a.full(parent,a.row());
        LinearLayout hit=a.flex(line,a.row());hit.setMinimumHeight(a.dp(78));a.pad(hit,6,6);
        visible.put(e.id,hit);
        ImageView tick=a.icon(hit,ic_tick,22,WHITE);a.pad(tick,3,3);a.space(hit,9);
        LinearLayout content=a.flex(hit,a.col());
        LinearLayout title=a.full(content,a.row());
        a.flex(title,a.one(e.name,14.8f,INK,true));a.space(title,5);
        TextView value=a.fit(title,a.one(e.signed(),14,e.kind==REFUND?GREEN:INK,true));
        if(e.amount>99999999)value.setTextSize(12);
        a.space(content,4);
        String origin=(allTime?e.date().getYear()+".":"")+e.date().getMonthValue()+"."+e.date().getDayOfMonth()+" "+e.time().format(DATES.time)+"  ·  "+item.channel;
        String method=e.cardTail.isEmpty()&&item.needsIssuer?e.source:e.cardTail;
        if(!method.isEmpty()&&!method.equals(item.channel))origin+="  ·  "+method;
        a.full(content,a.one(origin,11.6f,MUTE,false));a.space(content,5);
        LinearLayout tags=a.full(content,a.row());
        CategoryIcons icon=CategoryIcons.named(e.category);a.icon(tags,icon.icon,15,icon.color);a.space(tags,4);
        TextView category=a.fit(tags,a.one(item.needsCategory?UN:e.category,12,item.needsCategory?0xff9f590d:SUB,true));
        category.setMaxWidth(a.dp(77));a.space(tags,6);
        String issuer=item.needsIssuer?"카드사 미지정":e.source;
        if(!item.suggested.isEmpty())issuer+=" → "+item.suggested;
        if(e.kind==HOLD)issuer="중복 의심 · "+issuer;
        a.flex(tags,a.one(issuer,12,item.needsIssuer?0xff9f590d:SUB,true));
        hit.setContentDescription(e.name+" "+won(e.amount)+" 선택");
        a.press(hit,()->{if(!selected.add(e.id))selected.remove(e.id);updateSelection();});
        ImageView arrow=a.icon(line,ic_next,37,MUTE);a.pad(arrow,8,8);arrow.setMinimumHeight(a.dp(45));
        arrow.setContentDescription(e.name+" 거래 수정");a.press(arrow,()->{selected.clear();a.begin(e);});
    }
    void updateSelection(){
        for(Map.Entry<Long,LinearLayout> pair:visible.entrySet()){
            boolean on=selected.contains(pair.getKey());LinearLayout hit=pair.getValue();
            hit.setSelected(on);hit.setBackground(a.shape(on?a.pale:WHITE,13,0));
            ImageView tick=(ImageView)hit.getChildAt(0);
            tick.setBackground(a.shape(on?a.primary:WHITE,7,on?a.primary:0xffc1c6cc));
            tick.setImageAlpha(on?255:0);
        }
        if(applyRules!=null){
            int count=0;
            for(Item i:ready)if(selected.isEmpty()||selected.contains(i.row.id))count++;
            applyRules.setText("저장한 카드 규칙 적용  ·  "+fmt(count)+"건");
            applyRules.setEnabled(count>0);applyRules.setAlpha(count>0?1f:.48f);
        }
        selectAll.setText(selected.size()==rows.size()?"전체 해제":"전체 선택");
        selection.setText(fmt(selected.size())+"건 선택  /  "+fmt(rows.size())+"건");
        for(TextView action:new TextView[]{setCategory,setIssuer}){
            action.setEnabled(!selected.isEmpty());action.setAlpha(selected.isEmpty()?.48f:1f);
        }
    }
    List<Item> chosen(){
        List<Item> result=new ArrayList<>();
        for(Item item:rows)if(selected.contains(item.row.id))result.add(item);
        return result;
    }
    void confirm(List<Item> group,int action,String value){
        String title=fmt(group.size())+"건 "+(action==SET_CATEGORY?"분류 지정":action==SET_ISSUER?"카드사 지정":"카드 규칙 적용");
        String detail;
        if(action==SET_CATEGORY)detail="선택한 거래의 분류를 ‘"+value+"’ 항목으로 변경해요. 카드사와 결제 조건은 유지해요.";
        else if(action==SET_ISSUER)detail="선택한 거래의 카드사를 ‘"+value+"’로 지정해요. 분류는 유지하고 이후 자동 지정에서 이 거래를 보호해요.";
        else{
            Map<String,Integer> counts=new LinkedHashMap<>();
            for(Item i:group)counts.put(i.suggested,counts.getOrDefault(i.suggested,0)+1);
            StringBuilder lines=new StringBuilder(selected.isEmpty()?"현재 목록에서 규칙이 일치하는 미지정 거래에 적용해요.\n":"선택한 거래 중 규칙이 일치하는 미지정 거래에 적용해요.\n");
            for(String issuer:counts.keySet())lines.append("\n").append(issuer).append("  ·  ").append(counts.get(issuer)).append("건");
            detail=lines.toString();
        }
        new AlertDialog.Builder(a).setTitle(title).setMessage(detail)
            .setNegativeButton("취소",null).setPositiveButton("적용",(dialog,b)->{
                try{
                    int n=Review.apply(a.db,group,action,value);
                    BudgetWidget.refresh(a);a.toast(n+"건에 적용했어요.");
                }catch(Review.Changed ex){a.toast("선택한 거래가 바뀌어 저장하지 않았어요. 다시 확인해 주세요.");}
                catch(android.database.sqlite.SQLiteException ex){a.toast("저장하지 못했어요. 저장 공간을 확인하세요.");}
                reset();
            }).show();
    }
}
