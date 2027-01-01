package kr.smsm.budgetmateplus;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.*;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.time.*;
import java.time.temporal.*;
import java.util.*;
import java.io.*;
import static android.view.ViewGroup.LayoutParams.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

public class MainActivity extends BaseScreen {
    Book db;
    SharedPreferences pref;
    LocalDate today,anchor;
    YearMonth selectedMonth;
    Span current,period,focusSpan;
    CardBudget cardBudget=CardBudget.USE;
    int start,mode=2,pageSize=55;
    float previousHome=-1;
    String previousKey="";
    long limit;
    String page="home",filter="",search="",groupTitle="";
    boolean onlyPending;
    int kindFilter=-1;
    final ArrayDeque<String> stack=new ArrayDeque<>();
    long budgetDraft,increaseDraft,sliderMax;
    boolean editingIncrease;
    Span budgetPeriod;
    int dayDraft;
    boolean listByUse,groupByUse;
    final PaydayPage payday=new PaydayPage(this);
    String entry="";
    int caret;
    Entry edit;
    boolean learn,automatic,pickedCategory,applyImported;
    int groupKind=-1;
    EditText searchBox;
    boolean registered;
    String appFilter="";
    Set<String> checked;
    final BackupPage backup=new BackupPage(this);
    final HistoryPage history=new HistoryPage(this);
    final RepaymentPage repayment=new RepaymentPage(this);
    final BillingPage billing=new BillingPage(this);
    final CardPage cards=new CardPage(this);
    final IssuerEditor issuer=new IssuerEditor(this);
    final ReviewPage review=new ReviewPage(this);
    private boolean isForm(){return Arrays.asList("budget","pad","start","payday","edit","repay","billing","cards","notices","test","settings","search","model","history","backup","legacy").contains(page);}
    private final BroadcastReceiver changes=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(!isForm()&&!isFinishing()){today=LocalDate.now();show();}
        }
    };
    @Override public void onCreate(Bundle state){
        super.onCreate(state);db=Book.open(this);pref=MoneyListener.prefs(this);
        prepare();today=LocalDate.now();anchor=today;
        if(state!=null){
            mode=state.getInt("mode",2);search=state.getString("search","");
            if(state.containsKey("month"))selectedMonth=YearMonth.parse(state.getString("month"));
            String p=state.getString("page","home");
            if(Arrays.asList("home","list","stats","search","settings","notices","history","backup","legacy").contains(p))page=p;
            if("legacy".equals(page))backup.legacy.scan("");
        }
        show();
    }
    @Override protected void onSaveInstanceState(Bundle b){
        b.putString("page",page);b.putInt("mode",mode);b.putString("search",search);
        if(selectedMonth!=null)b.putString("month",selectedMonth.toString());
        super.onSaveInstanceState(b);
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(BudgetWidget.OPEN.equals(intent.getAction())&&!Arrays.asList("budget","pad","start","payday","edit","repay","billing","cards","notices","history","test","backup","legacy").contains(page)){
            today=LocalDate.now();selectedMonth=null;refresh();tab(0);
        }
    }
    @Override protected void onStart(){
        super.onStart();
        IntentFilter f=new IntentFilter(MoneyListener.CHANGED);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(changes,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(changes,f);
        registered=true;
    }
    @Override protected void onResume(){
        super.onResume();
        if(!today.equals(LocalDate.now())){today=LocalDate.now();anchor=today;selectedMonth=null;}
        if(page.equals("notices")||page.equals("settings")||!isForm())show();
    }
    @Override protected void onStop(){if(registered)unregisterReceiver(changes);registered=false;super.onStop();}
    @Override public void onConfigurationChanged(Configuration c){
        super.onConfigurationChanged(c);density=getResources().getDisplayMetrics().density;contentWidth=dp(c.screenWidthDp);show();
    }
    void refresh(){
        start=pref.getInt("start",1);current=cycle(today,start);cardBudget=db.cardBudget();
        period=selectedMonth==null?current:month(selectedMonth,start);
        limit=db.limit(period);
    }
    @Override void show(){
        cancelWork();
        if(isFinishing()||isDestroyed())return;
        refresh();
        switch(page){
            case "home":home();break;
            case "list":listPage(false);break;
            case "review":review.draw();break;
            case "group":listPage(true);break;
            case "stats":stats();break;
            case "search":searchPage();break;
            case "model":modelInfo();break;
            case "budget":budget();break;
            case "pad":keypad();break;
            case "start":startPage();break;
            case "payday":payday.draw();break;
            case "edit":editor();break;
            case "repay":repayment.draw();break;
            case "billing":billing.draw();break;
            case "cards":cards.draw();break;
            case "bills":cards.statement();break;
            case "settings":settings();break;
            case "backup":backup.draw();break;
            case "legacy":backup.legacy.draw();break;
            case "history":history.draw();break;
            case "transfers":Transfers.render(this);break;
            case "widget":BudgetWidget.settings(this);break;
            case "notices":notices();break;
            case "test":parseTest();break;
            default:page="home";home();
        }
    }
    void go(String p){hide();if(!page.equals(p))stack.push(page);page=p;pageSize=55;show();}
    @Override void tab(int i){openTab(i,false);}
    void openTab(int i,boolean byUse){
        listByUse=i==1&&byUse&&cardBudget.enabled();
        stack.clear();hide();kindFilter=-1;pageSize=55;page=new String[]{"home","list","stats","search"}[i];
        anchor=period.has(today)?today:period.to.minusDays(1);mode=2;show();
    }
    @Override void back(){
        hide();if(page.equals("history")&&history.back())return;
        if(page.equals("backup")&&backup.back())return;
        if(page.equals("legacy")){backup.legacy.requestId++;backup.legacy.reading=false;backup.legacy.pasted="";}
        if(!stack.isEmpty()){page=stack.pop();show();}
        else if(!page.equals("home"))tab(0);
        else finish();
    }
    @Override public void onBackPressed(){back();}
    void watch(EditText e,java.util.function.Consumer<String> fn){
        e.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){fn.accept(t.toString());}
            public void afterTextChanged(Editable t){}
        });
    }
    void chooseMonth(){
        YearMonth chosen=YearMonth.from(period.from);int[] year={chosen.getYear()};
        LinearLayout parent=col();pad(parent,20,15);LinearLayout header=full(parent,row());
        TextView title=center("",18,INK,true);LinearLayout days=full(parent,col());
        AlertDialog dlg=new AlertDialog.Builder(this).setView(parent).setNegativeButton("닫기",null)
            .setPositiveButton("이번 달",(d,i)->{selectedMonth=null;anchor=today;show();}).create();
        Runnable fill=()->{
            title.setText(year[0]+"년");days.removeAllViews();LinearLayout row=null;
            for(int j=1;j<=12;j++){
                if(j%3==1){space(days,6);row=full(days,row());}
                else space(row,7);
                YearMonth ym=YearMonth.of(year[0],j);boolean active=ym.equals(chosen);
                TextView t=center(j+"월",15,active?primary:INK,true);
                t.setBackground(shape(active?pale:FAINT,14,0));add(row,t,0,47,1);
                press(t,()->{selectedMonth=ym.equals(YearMonth.from(current.from))?null:ym;anchor=month(ym,start).from;dlg.dismiss();show();});
            }
        };
        action(header,ic_back,"이전 해",()->{year[0]--;fill.run();});flex(header,title);
        action(header,ic_next,"다음 해",()->{year[0]++;fill.run();});fill.run();dlg.show();
    }
    String monthTitle(){return (period.from.getYear()==today.getYear()?"":period.from.getYear()+"년 ")+period.from.getMonthValue()+"월 가계부";}
    void home(){
        layout(monthTitle(),false,0);
        press(bar.getChildAt(0),this::chooseMonth);
        ImageView arrow=icon(bar,ic_down,23,INK);press(arrow,this::chooseMonth);
        if(start!=1&&widthDp()>=380&&period.from.getYear()==today.getYear()){
            space(bar,9);TextView info=flex(bar,one(period.title(),11.7f,MUTE,true));press(info,this::chooseMonth);
        }else gap();
        action(bar,ic_circleplus,"거래 추가",()->begin(null));action(bar,ic_gear,"설정",()->go("settings"));
        Summary s=new Summary(db.list(period),today);
        Summary usage=cardBudget.enabled()?new Summary(db.byUse(period),today):s;
        heroCard(first,period,limit+db.increase(period),s,true);
        if(wide)categories(first,s,period,true);
        if(start!=1&&(widthDp()<380||period.from.getYear()!=today.getYear())){
            TextView t=full(second,center(period.title(),13,SUB,true));press(t,this::chooseMonth);space(second,10);
        }
        if(s.items.isEmpty()&&period.has(today)&&history.emptyBook()){
            LinearLayout migration=card(second,12);
            setting(migration,ic_shield,"이전 앱에서 옮기기","월별 CSV · 카드와 설정 · 백업 파일",()->go("backup"));
        }
        int pairs=db.candidates(period).size();
        if(pairs>0){
            LinearLayout box=card(second,11);
            setting(box,ic_swap,"내 계좌 이체 후보 "+pairs+"쌍","입금과 출금을 함께 확인하세요",()->go("transfers"));
        }
        recent(second,usage);
        if(!wide&&s.count>0)categories(first,s,period,true);
    }
    Hero heroCard(LinearLayout p,Span span,long base,Summary s,boolean details){
        long budget=s.budget(base);
        LinearLayout card=card(p,0);card.setBackground(shape(WHITE,22,LINE));
        Hero h=full(card,new Hero(this,warm));
        h.bind(budget,s.usage(),span.left(today),span.to.compareTo(today)<=0);
        if(details){
            h.motion=pref.getBoolean(warm?"motion":"carMotion",true);
            String key=span.monthKey();
            if(previousKey.equals(key)&&Math.abs(previousHome-h.position)>.00001f)h.moveFrom(previousHome);
            previousKey=key;previousHome=budget<=0?0:Math.min(1f,(float)s.usage()/budget);
            press(h,this::openBudget);
        }
        LinearLayout bottom=full(card,col());pad(bottom,16,0);
        LinearLayout values=full(bottom,row());values.setMinimumHeight(dp(41));
        TextView u=scale(one(won(s.spent)+(s.spent<0?" 순환불":" 사용"),14,INK,true),10,14);
        if(s.spent<0)u.setText(won(-s.spent)+" 순환불");
        add(values,u,0,34,1);
        TextView target=scale(one(budget>0?"예산 "+won(budget):"예산 설정",13,SUB,false),10,13);
        target.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);add(values,target,0,34,1);
        h.budgetLabel=target;
        if(details){press(u,()->openStats(2));press(target,this::openBudget);}
        if(details){
            line(bottom);
            LocalDate d=span.has(today)?today:span.to.minusDays(1);
            long daily=new Summary(db.byUse(day(d))).spent,weekly=new Summary(db.byUse(week(d))).spent;
            if(cardBudget.enabled()){
                TextView basis=full(bottom,scale(one("월급일 "+cardBudget.salaryDay+"일 · 월간은 납부일, 일간·주간은 사용일 기준",12,SUB,false),10,12));
                press(basis,payday::open);space(bottom,5);
            }
            LinearLayout totals=full(card,row());pad(totals,4,0);
            boolean now=span.has(today);
            String[] labels={now?"오늘 지출":"마지막 날 지출",now?"이번 주 지출":"마지막 주 지출",now?"이번 달 수입":"기간 수입"};
            long[] nums={daily,weekly,s.income};
            for(int i=0;i<3;i++){
                final int n=i;
                if(i!=0){View sep=new View(this);sep.setBackgroundColor(0xffece9e4);add(totals,sep,1,31,0);}
                LinearLayout box=col();box.setGravity(Gravity.CENTER);add(totals,box,0,65,1);pad(box,4,0);
                full(box,center(labels[i],12,MUTE,false));space(box,1);
                add(box,scale(center(won(nums[i]),16,i==2?GREEN:INK,true),9,16),MATCH_PARENT,25,0);
                press(box,()->{if(n==2)group("수입 내역",span,"",INCOME,false);else openStats(n);});
            }
            LinearLayout link=full(card,col());pad(link,16,0);
            long extra=db.increase(span);
            line(link);LinearLayout increase=full(link,row());increase.setMinimumHeight(dp(45));
            icon(increase,ic_circleplus,18,primary);space(increase,7);
            flex(increase,one(now?"이번 달만 증액":"이 기간만 증액",13.5f,INK,true));
            TextView value=fit(increase,scale(one(extra>0?"+"+won(extra):"금액 추가",14,extra>0?GREEN:SUB,true),10,14));
            value.setMaxWidth(dp(Math.max(110,pane()/2-20)));space(increase,4);icon(increase,ic_next,16,MUTE);
            press(increase,()->openBudget(true));
            IncomeBudget.link(this,link,span,s);
        }else space(bottom,4);

        card.setForeground(shape(Color.TRANSPARENT,22,0x30313943));
        return h;
    }
    void recent(LinearLayout p,Summary s){
        LinearLayout c=card(p,wide?17:16);c.setPadding(dp(17),dp(12),dp(17),dp(8));
        LinearLayout head=heading(c,"최근 내역",()->openTab(1,true));
        if(s.pending>0){
            TextView waiting=fit(head,chip("확인 대기 "+s.pending+"건",0xff94530c,0xfffff1ce));
            press(waiting,()->group("확인 대기",period,"",-1,true));
        }
        if(!s.items.isEmpty()){
            space(head,5);
            TextView organize=fit(head,chip("거래 정리",primary,pale));
            organize.setMinHeight(dp(37));press(organize,review::open);
        }
        if(s.items.isEmpty()){
            space(c,13);
            if(period.has(today)){
                if(!MoneyListener.access(this)||MoneyListener.sources(this).isEmpty()){
                    message(c,"은행·카드 앱을 선택하면 새 거래 알림을 여기에 기록해요.");
                    space(c,15);full(c,button("거래 알림 연결",false,this::openNotices));
                }else message(c,"새로 도착하는 거래 알림이 여기에 표시됩니다.");
            }else message(c,"이 예산 기간에 기록한 거래가 없어요.");
            if(!period.from.isAfter(today)){
                space(c,8);full(c,button("이전 내역 가져오기",true,()->go("history")));
            }
            space(c,8);full(c,button("직접 입력",true,()->begin(null)));
            return;
        }
        space(c,5);
        LocalDate previous=null;
        for(int i=0;i<Math.min(s.items.size(),wide?6:3);i++){
            Entry e=s.items.get(i);LocalDate d=e.date();
            if(wide&&!d.equals(previous)){
                if(previous!=null){space(c,4);line(c);}dateLabel(c,d);previous=d;
            }
            transaction(c,e,!wide&&!d.equals(today));
        }
    }
    void dateLabel(LinearLayout p,LocalDate d){dateLabel(p,d,new Summary(db.byUse(day(d))).spent);}
    void dateLabel(LinearLayout p,LocalDate d,long spend){
        LinearLayout h=full(p,row());h.setMinimumHeight(dp(34));
        flex(h,one((d.equals(today)?"오늘  ·  ":d.equals(today.minusDays(1))?"어제  ·  ":"")+d.format(DATES.day),12.7f,MUTE,true));
        if(spend!=0)fit(h,one("지출 "+won(spend),12.3f,MUTE,false));
    }
    void transaction(LinearLayout parent,Entry e,boolean date){transaction(parent,e,date,false);}
    void transaction(LinearLayout parent,Entry e,boolean date,boolean choose){
        LinearLayout r=full(parent,row());r.setMinimumHeight(dp(e.billAt!=0||page.equals("bills")?62:52));
        CategoryIcons art=CategoryIcons.of(e);
        emblem(r,art.icon,art.color,tint(art.color,.13f),35);space(r,10);
        LinearLayout detail=flex(r,col());LinearLayout caption=full(detail,row());
        TextView name=flex(caption,one(e.name,15.3f,INK,true));
        if(e.salary()||e.budgetIncome()&&!choose){
            TextView badge=fit(caption,chip(e.salary()?SALARY:e.date().isAfter(today)?"반영 예정":"예산 반영",GREEN,0xffe8f7f1));
            badge.setTextSize(10.3f);pad(badge,6,2);
        }
        if(e.pending()||e.kind==MOVE){
            String tag=e.peer>0?"내 이체":e.kind==HOLD?"중복 의심":e.kind==MOVE?"집계 제외":e.months==0?"개월 확인":"분류 필요";
            TextView t=fit(caption,chip(tag,e.kind==MOVE?SUB:0xff9a560d,e.kind==MOVE?FAINT:0xfffff0d2));t.setTextSize(10.3f);pad(t,6,2);
        }
        String timing=e.includesFirst?"1회차 포함 중도상환":e.part==Repayments.EARLY?(e.paidParts!=0?Repayments.parts(e.paidParts)+" 상환":e.remaining==0?"전액 중도상환":"일부 중도상환"):
            e.part>0?"할부 "+e.part+"/"+e.months+"회"+(e.rate>0?" (추정)":""):e.part==-1?"할부·청구 취소":Billing.description(e);
        if(e.part==Repayments.EARLY&&e.date().isAfter(today))timing="상환 예정"+(e.includesFirst?" · 1회차 포함":e.paidParts==0?"":" · "+Repayments.parts(e.paidParts));
        String label=e.pending()||e.kind==MOVE?"":e.salary()?"수입":e.label();
        String info=(timing.isEmpty()?"":timing+" · ")+(label.isEmpty()?"":label+"  ·  ")+e.source;
        if(e.cardTail.contains("*")&&e.source!=null&&!e.source.isEmpty()){
            // Keep the issuer visible even when the former payment method was
            // the only place where the masked card identifier was shown.
            boolean visible=e.cardTail.equals(CardHint.manual(e.source))||e.cardTail.equals(CardHint.manual(e.name));
            info=e.source+(visible?"":" "+e.cardTail)+(label.isEmpty()?"":"  ·  "+label)+(timing.isEmpty()?"":"  ·  "+timing);
        }
        space(detail,2);full(detail,one(info,12.1f,e.part!=0?GREEN:MUTE,false));
        if(e.appliedDiscount>0&&(e.part>0||e.includesFirst))full(detail,one("청구할인 −"+won(e.appliedDiscount),12,GREEN,true));
        if(page.equals("bills")){
            String ref=md(dateOf(e.approval))+(e.first>1?" 기록 시작":" 사용");
            if(e.part==Billing.BILL&&e.appliedDiscount>0)ref+="  ·  승인 "+won(e.principal);
            full(detail,scale(one(ref,11.8f,SUB,false),10,12));
        }else if(e.billAt!=0){
            String ref=md(dateOf(e.billAt))+" 청구";
            if(cardBudget.enabled()){
                LocalDate bill=dateOf(e.billAt);
                ref=md(dateOf(e.approval))+(e.first>1?" 시작":" 사용")+" · "+md(bill)+" 납부";
            }else if(e.part==Billing.BILL&&e.appliedDiscount>0)ref="승인 "+won(e.principal)+"  ·  "+ref;
            full(detail,scale(one(ref,11.8f,SUB,false),10,12));
        }else if(e.part==Billing.BILL&&e.appliedDiscount>0)full(detail,one("승인 "+won(e.principal),11.5f,SUB,false));
        space(r,6);LinearLayout right=fit(r,col());right.setGravity(Gravity.RIGHT);
        TextView a=fit(right,one(e.signed(),15.2f,e.excluded()?MUTE:e.kind==SAVING?BLUE:e.kind==SPEND?INK:GREEN,true));
        if(e.amount>99999999)a.setTextSize(12);
        space(right,2);fit(right,one(e.budgetStart!=null?e.budgetStart.getMonthValue()+"월 예산":page.equals("bills")?"사용 "+e.time().format(DATES.time):e.part==Repayments.EARLY?md(e.date()):(date?md(e.date())+"  ":"")+e.time().format(DATES.time),11.7f,MUTE,false));
        if(choose)IncomeBudget.quick(this,r,e);
        press(r,()->begin(e));
    }
    void categories(LinearLayout p,Summary s,Span span,boolean mini){
        LinearLayout c=card(p,17);
        LinearLayout h=heading(c,"카테고리별 지출",mini?()->openStats(2):null);
        fit(h,one(mini?(start==1?span.from.getMonthValue()+"월":span.title()):"총 "+s.count+"건",12,MUTE,false));
        if(s.count==0){
            space(c,14);message(c,"지출이 생기면 카테고리별 비중을 보여드려요.");space(c,8);return;
        }
        space(c,13);
        LinearLayout r=full(c,row());int dia=pane()<360?80:100;
        Ring ring=new Ring(this,s,mini);add(r,ring,dia,dia,0);space(r,9);LinearLayout rows=flex(r,col());
        List<String> cs=s.categories();
        for(int j=0;j<cs.size();j++){
            boolean merged=mini&&cs.size()>4&&j==3;
            String k=merged?"그 외":cs.get(j);long value=0;
            for(int i=j;i<(merged?cs.size():j+1);i++)value+=s.totals.get(cs.get(i));
            LinearLayout item=full(rows,row());item.setMinimumHeight(dp(mini?27:35));
            CategoryIcons art=CategoryIcons.named(k);icon(item,art.icon,18,art.color);space(item,5);
            add(item,scale(one(k,13,SUB,true),9,13),0,24,1);
            if(pane()>=345&&s.positive()>0&&value>=0&&value<100000000)fit(item,one(Math.round(100d*value/s.positive())+"%  ",11,MUTE,false));
            fit(item,one(won(value),value>9999999?11.4f:12.8f,INK,true));
            press(item,()->{if(merged)openStats(2);else group(k+" 내역",span,k,SPEND,false);});
            if(merged)break;
        }
    }
    void group(String title,Span span,String cat,int kind,boolean pending){
        groupByUse=pending||page.equals("stats")&&mode!=2||page.equals("list")&&listByUse;
        groupTitle=title;focusSpan=span;filter=cat;groupKind=kind;onlyPending=pending;go("group");
    }
    void listPage(boolean group){
        layout(group?groupTitle:"거래 내역",group,1);
        gap();
        if(!group){
            TextView bills=fit(bar,chip("카드 청구",primary,pale));bills.setMinHeight(dp(37));press(bills,cards::openStatement);space(bar,4);
        }
        action(bar,ic_circleplus,"거래 추가",()->begin(null));action(bar,ic_search,"AI 검색",()->tab(3));
        Span span=group?focusSpan:period;
        LinearLayout filters=card(first);
        LinearLayout title=heading(filters,span.title(),group?null:this::chooseMonth);
        if(!group){
            TextView organize=fit(title,chip("거래 정리",primary,pale));organize.setMinHeight(dp(37));press(organize,review::open);
            if(cardBudget.enabled()){
                space(filters,10);
                segment(filters,new String[]{"월 예산 · 납부일","사용일 내역"},listByUse?1:0,
                        i->{listByUse=i==1;pageSize=55;show();});
            }
            List<Integer> kinds=Arrays.asList(-1,SPEND,INCOME,SAVING,MOVE);
            space(filters,10);segment(filters,new String[]{"전체","지출","수입","저축","제외"},kinds.indexOf(kindFilter),i->{kindFilter=kinds.get(i);pageSize=55;show();});
        }
        int activeKind=group?groupKind:kindFilter;
        ArrayList<Entry> matches=new ArrayList<>();
        boolean imported=false;
        List<Entry> all=(group?groupByUse:listByUse)?db.byUse(span):db.list(span);
        for(Entry e:all){
            if(ImportCategories.file(e)&&e.part!=Repayments.EARLY&&span.has(e.original().date()))imported=true;
            if(group&&onlyPending&&!e.pending())continue;
            if(group&&!filter.isEmpty()&&!filter.equals(e.category))continue;
            if(activeKind>=0&&e.kind!=activeKind&&!(activeKind==SPEND&&e.kind==REFUND)&&!(activeKind==MOVE&&e.kind==HOLD))continue;
            matches.add(e);
        }
        Summary s=new Summary(matches,today);
        if(group&&activeKind==INCOME&&SALARY.equals(filter)){
            space(filters,9);meta(filters,"월급 "+matches.size()+"건",won(s.salary),GREEN);
            message(filters,"월급은 저축률과 소비율 계산에만 쓰고 월 예산에는 더하지 않아요.");
        }else if(activeKind==INCOME){
            space(filters,9);meta(filters,"수입 합계",won(s.income),GREEN);
            IncomeBudget.summary(this,filters,span,s);
        }else if(activeKind==SAVING){
            space(filters,8);meta(filters,"저축 "+matches.size()+"건",won(s.savings),BLUE);
            message(filters,"저축은 소비와 수입에서 제외해요.");
        }else if(wide){
            space(filters,16);meta(filters,"기간 지출",won(s.spent),INK);meta(filters,"기간 수입",won(s.income),GREEN);
            if(s.pending>0)meta(filters,"확인 대기",s.pending+"건",0xffb46912);
            if(s.savings>0)meta(filters,"기간 저축",won(s.savings),BLUE);
            if(!group)categories(first,s,span,false);
        }else{space(filters,10);full(filters,one(matches.size()+"건  ·  지출 "+won(s.spent)+"  ·  수입 "+won(s.income),12.5f,SUB,true));}
        if(imported&&(!group||onlyPending)){
            space(filters,10);
            LinearLayout tools=full(filters,row());
            flex(tools,one("엑셀 · CSV 거래",13,SUB,true));
            TextView again=fit(tools,chip("분류 새로고침",primary,pale));
            again.setMinHeight(dp(38));press(again,()->refreshCategories(span));
        }
        listInto(second,matches,activeKind==INCOME);
    }
    void refreshCategories(Span span){
        Map<Long,String> changed=ImportCategories.changes(db.raw(span),db.labels(),null);
        if(changed.isEmpty()){toast("이 기간에 새로 분류할 파일 거래가 없어요.");return;}
        new AlertDialog.Builder(this).setTitle("파일 거래 "+changed.size()+"건 분류")
            .setMessage(span.title()+"의 원거래에 직접 지정하거나 기억한 분류를 적용해요. 직접 정한 분류와 파일에 적힌 분류는 유지해요.")
            .setNegativeButton("취소",null).setPositiveButton("적용",(dialog,i)->{
                int n=db.refreshImported(span,null);show();BudgetWidget.refresh(this);toast(n+"건의 분류를 갱신했어요.");
            }).show();
    }
    void listInto(LinearLayout into,List<Entry> items){listInto(into,items,false);}
    void listInto(LinearLayout into,List<Entry> items,boolean choose){
        LinearLayout c=card(into,15);
        if(items.isEmpty()){message(c,"해당하는 거래가 없어요.");return;}
        Map<LocalDate,Long> byDay=new HashMap<>();
        for(Entry t:items){LocalDate d=t.date();byDay.put(d,byDay.getOrDefault(d,0L)+t.spend());}
        LocalDate prev=null;
        for(int i=0;i<Math.min(pageSize,items.size());i++){
            Entry e=items.get(i);
            if(!e.date().equals(prev)){
                if(prev!=null){space(c,5);line(c);space(c,4);}dateLabel(c,e.date(),byDay.getOrDefault(e.date(),0L));prev=e.date();
            }
            transaction(c,e,false,choose);
        }
        if(items.size()>pageSize){
            space(c,8);full(c,button("더 보기  ·  "+(items.size()-pageSize)+"건 남음",true,()->{
                int y=other.getScrollY();pageSize+=55;show();other.post(()->other.scrollTo(0,y));
            }));
        }
    }
    void openStats(int which){
        mode=which;anchor=period.has(today)?today:period.to.minusDays(1);stack.clear();page="stats";show();
    }
    Span statisticsSpan(){return mode==0?day(anchor):mode==1?week(anchor):cycle(anchor,start);}
    void shift(int delta){
        anchor=mode==0?anchor.plusDays(delta):mode==1?anchor.plusWeeks(delta):
            month(YearMonth.from(statisticsSpan().from).plusMonths(delta),start).from;
        show();
    }
    void stats(){
        layout("지출 분석",false,2);gap();action(bar,ic_search,"AI 검색",()->tab(3));
        segment(first,new String[]{"일간","주간","월간"},mode,i->{mode=i;show();});space(first,11);
        Span span=statisticsSpan();Summary s=new Summary(mode==2?db.list(span):db.byUse(span),today);
        LinearLayout c=card(first,15);LinearLayout r=full(c,row());
        action(r,ic_back,"이전 기간",()->shift(-1));TextView label=flex(r,center((span.from.getYear()==today.getYear()?"":span.from.getYear()+"년 ")+span.title(),13.4f,SUB,true));
        press(label,()->{anchor=today;show();});action(r,ic_next,"다음 기간",()->shift(1));
        TextView total=full(c,one(won(s.spent),s.spent>99999999?25:31,INK,true));press(total,()->group("지출 내역",span,"",SPEND,false));
        if(cardBudget.enabled())full(c,one(mode==2?"카드 납부일 기준 · 월급일 "+cardBudget.salaryDay+"일":"사용일 기준",12.3f,GREEN,true));
        space(c,5);full(c,one("지출·환불 "+s.count+"건   ·   수입 "+won(s.income),12.6f,MUTE,false));
        space(c,10);
        // The two calendars can overlap only in part. Show the actual
        // dates of all included payments, even outside the cash period.
        LocalDate left=span.from,right=span.to;
        if(mode==2&&cardBudget.enabled()){
            Span bills=cardBudget.billsFor(span);
            long paid=0;
            for(Entry item:s.items)if(item.budgetStart!=null){
                paid+=item.spend();
                if(item.date().isBefore(left))left=item.date();
                if(!item.date().isBefore(right))right=item.date().plusDays(1);
            }
            line(c);space(c,6);
            full(c,one("카드 납부 기간  ·  "+bills.title(),12.5f,SUB,true));
            meta(c,"카드 납부액",won(paid),BLUE);
            meta(c,"그 외 지출·환불",won(s.spent-paid),INK);space(c,8);
        }
        int n=mode==0?6:(int)ChronoUnit.DAYS.between(left,right);
        long[] bars=new long[n];String[] x=new String[n];
        for(Entry e:s.items){
            int idx=mode==0?e.time().getHour()/4:(int)ChronoUnit.DAYS.between(left,e.date());
            if(idx>=0&&idx<n)bars[idx]+=e.spend();
        }
        int peak=0;
        for(int j=0;j<n;j++){
            if(bars[j]>bars[peak])peak=j;
            LocalDate d=left.plusDays(j);
            x[j]=mode==0?j*4+"시":mode==1?"월화수목금토일".substring(j,j+1):
                j==0||j==n-1||j%((n+4)/5)==0&&j<n-1-n/8?d.getMonthValue()+"/"+d.getDayOfMonth():"";
        }
        add(c,new Bars(this,warm,bars,x),MATCH_PARENT,wide?153:114,0);
        if(bars[peak]>0){
            space(c,10);line(c);space(c,7);meta(c,"가장 큰 지출  ·  "+(mode==0?peak*4+"~"+(peak+1)*4+"시":md(left.plusDays(peak))),won(bars[peak]),INK);
        }
        if(mode==2){
            long increase=db.increase(span);
            if(increase>0){
                space(c,8);line(c);meta(c,"일회성 증액","+"+won(increase),GREEN);
                meta(c,"총 예산",won(s.budget(db.limit(span)+increase)),INK);
            }
            IncomeBudget.analysis(this,second,span,s);
        }
        categories(second,s,span,false);
        full(second,button("기간 내 지출 내역",true,()->group("지출 내역",span,"",SPEND,false)));
    }
    private final Handler engineUI=new Handler(Looper.getMainLooper());
    private int renderVersion,editorVersion;
    private java.util.concurrent.Future<?> queryWork;
    private Runnable pendingMemo;
    private boolean live(int ticket){
        return ticket==renderVersion&&!isFinishing()&&!isDestroyed();
    }
    private void cancelWork(){
        renderVersion++;editorVersion++;
        if(queryWork!=null){queryWork.cancel(true);queryWork=null;}
        if(pendingMemo!=null){engineUI.removeCallbacks(pendingMemo);pendingMemo=null;}
    }
    @Override protected void onDestroy(){history.clear();cancelWork();super.onDestroy();}
    void searchPage(){
        layout("AI 검색",false,3);gap();icon(bar,ic_lock,17,MUTE);space(bar,3);fit(bar,one("이 기기에서만 처리",12,MUTE,false));space(bar,10);
        LinearLayout c=card(first);
        if(wide||search.isEmpty()){
            add(c,Companion.icon(this,warm),82,65,0);
            full(c,text("어떤 내역을 찾으세요?",21,INK,true));space(c,7);
            message(c,"기간과 금액, 무엇을 샀는지 함께 적어 보세요.");space(c,15);
        }
        LinearLayout field=full(c,row());
        searchBox=flex(field,field(search,"이번 주 카페에서 얼마 썼어?",false));
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        searchBox.setOnEditorActionListener((v,a,e)->{runSearch(searchBox.getText().toString());return true;});
        action(field,ic_search,"검색 실행",()->runSearch(searchBox.getText().toString()));
        if(wide||search.isEmpty()){
            space(c,13);
            for(String q:new String[]{"이번 주에 커피 마신 돈 전부","이번 달 가장 큰 지출 3건","지난달 5만원 이상 지출","아직 분류하지 않은 결제는?"}){
                TextView v=full(c,one(q,14,INK,true));v.setMinHeight(dp(46));press(v,()->runSearch(q));line(c);
            }
            space(c,10);TextView label=full(c,text("multilingual-e5-small   ·   모델 정보  〉",12.5f,MUTE,true));
            label.setMinHeight(dp(35));press(label,()->go("model"));
        }else{
            space(c,9);TextView clear=fit(c,chip("다른 질문 보기",SUB,FAINT));press(clear,()->runSearch(""));
        }
        if(search.isEmpty()){
            if(wide)recent(second,new Summary(db.byUse(period)));
            return;
        }
        int ticket=renderVersion;
        LinearLayout target=full(second,col());
        LinearLayout waiting=card(target);
        LinearLayout row=full(waiting,row());add(row,new ProgressBar(this),27,27,0);space(row,13);
        flex(row,text("장부에서 내역을 찾고 있어요.",14,SUB,true));
        final String input=search;
        final boolean monthlyBills=cardBudget.enabled();
        final LocalDate when=today;final int firstDay=start;final Span span=period;
        queryWork=ModelHost.worker.submit(()->{
            try{
                LocalAI.Query q=LocalAI.query(input,when,firstDay,span,monthlyBills);
                List<Entry> pool=q.budgetPeriod?db.list(q.span):db.byUse(q.span);
                boolean free=false;
                for(Search.Clause clause:q.positive)if(clause.category.isEmpty())free=true;
                for(Search.Clause clause:q.negative)if(clause.category.isEmpty())free=true;
                Semantic model=free&&!pool.isEmpty()?ModelHost.get(this):null;
                boolean fallback=free&&!pool.isEmpty()&&model==null;
                if(Thread.currentThread().isInterrupted())return;
                List<Entry> rows;
                try{rows=q.filter(pool,model);}
                catch(java.util.concurrent.CancellationException cancelled){return;}
                catch(RuntimeException|LinkageError|OutOfMemoryError ex){
                    ModelHost.failed(ex);fallback=true;
                    q=LocalAI.query(input,when,firstDay,span,monthlyBills);rows=q.filter(pool);
                }
                final LocalAI.Query completed=q;final List<Entry> hits=rows;final boolean basic=fallback;
                engineUI.post(()->{if(live(ticket))present(target,completed,hits,basic);});
            }catch(RuntimeException ex){
                engineUI.post(()->{if(live(ticket)){
                    target.removeAllViews();
                    message(card(target),"질문에서 조건을 읽지 못했어요. 날짜와 금액을 확인해 주세요.");
                }});
            }
        });
    }
    void present(LinearLayout target,LocalAI.Query q,List<Entry> hits,boolean basic){
        target.removeAllViews();
        LinearLayout answer=card(target);heading(answer,q.range,null);
        if(cardBudget.enabled())full(answer,one(q.budgetPeriod?"월 예산 · 카드 납부일 기준":"사용일 기준",12.3f,GREEN,true));
        if(!q.summary().isEmpty()){space(answer,8);full(answer,text(q.summary(),13.2f,SUB,true));}
        if(basic){space(answer,9);message(answer,"모델을 실행하지 못해 기본 조건과 직접 일치하는 글자로 검색했어요.");}
        space(answer,10);
        if(hits.isEmpty()){
            full(answer,text("일치하는 내역을 찾지 못했어요.",17,INK,true));space(answer,8);
            message(answer,"위 조건을 확인하고 기간이나 사용처를 바꿔 보세요.");
            return;
        }
        Summary s=new Summary(hits);
        long sum=0;for(Entry t:hits)sum+=t.amount;
        if(!q.pending&&(q.kind==SPEND||q.kind==-1&&s.count>0))sum=s.spent;
        if(q.kind==-1&&s.count==0&&s.income>0&&!q.pending)sum=s.income;
        if(q.kind==-1&&(s.income>0&&s.count>0||s.savings>0&&(s.income>0||s.count>0))){
            if(s.count>0)meta(answer,"지출",won(s.spent),INK);
            if(s.income>0)meta(answer,"수입",won(s.income),GREEN);
            if(s.savings>0)meta(answer,"저축",won(s.savings),BLUE);
        }else full(answer,one(won(sum),29,INK,true));
        space(answer,6);message(answer,hits.size()+"건을 찾았어요."+(q.pending?"  ·  거래를 눌러 분류해 주세요.":""));
        if(q.semantic){
            space(answer,8);full(answer,text("E5 의미 검색  ·  아래 거래를 확인해 주세요.",12.5f,primary,true));
        }
        listInto(target,hits);
    }
    void modelInfo(){
        layout("기기 내 언어모델",true,-1);
        LinearLayout c=card(first);LinearLayout head=full(c,row());
        emblem(head,ic_ai,primary,pale,38);space(head,12);flex(head,text("multilingual-e5-small",18,INK,true));
        space(c,16);meta(c,"모델 파일","118.3 MB · INT8",INK);
        meta(c,"문장 벡터","384차원",INK);
        meta(c,"실행 환경","ONNX Runtime 1.22",INK);
        space(c,7);line(c);space(c,11);
        TextView state=full(c,text(ModelHost.status(),14,primary,true));space(c,10);
        message(c,"이 기기에서 메모와 검색어의 뜻을 비교해요. 기간과 금액은 장부에서 직접 계산합니다. 모델과 거래 내용은 외부로 전송되지 않아요.");
        LinearLayout test=card(second);heading(test,"메모 분류 체험",null);space(test,8);
        message(test,"아래 문장을 바꿔서 모델이 어떤 의미로 읽었는지 확인해 보세요. 장부에 저장하지 않습니다.");
        space(test,13);
        EditText phrase=full(test,field("동료들이랑 순두부찌개 먹었어요","구매한 내용을 적어 주세요",false));
        space(test,10);
        LinearLayout result=col();int ticket=renderVersion;
        watch(phrase,val->{editorVersion++;result.removeAllViews();});
        full(test,button("모델로 분류해 보기",false,()->{
            final String content=phrase.getText().toString().trim();
            if(content.length()<2){toast("구매한 내용을 조금 더 적어 주세요.");return;}
            int attempt=++editorVersion;
            result.removeAllViews();space(result,12);message(result,"문장의 뜻을 읽고 있어요.");
            queryWork=ModelHost.worker.submit(()->{
                Semantic engine=ModelHost.get(this);Semantic.Match prediction=null;
                try{if(engine!=null)prediction=engine.purchase(content);}
                catch(RuntimeException|LinkageError|OutOfMemoryError error){ModelHost.failed(error);}
                final Semantic.Match m=prediction;
                engineUI.post(()->{
                    if(!live(ticket)||attempt!=editorVersion)return;
                    state.setText(ModelHost.status());result.removeAllViews();space(result,16);
                    if(m==null){message(result,"모델을 실행하지 못했어요. 앱을 다시 실행해 주세요.");return;}
                    full(result,text(m.usable(false)?m.category:"분류 확인 필요",19,primary,true));space(result,6);
                    message(result,m.usable(false)?"‘"+m.example+"’에 가까운 표현이에요.":"무엇을 샀는지 조금 더 구체적으로 적어 보세요.");
                });
            });
        }));
        full(test,result);space(test,12);
        TextView link=full(test,one("모델 및 오픈소스 고지   〉",13,MUTE,true));link.setMinHeight(dp(40));
        press(link,()->notices("Notices.txt"));
    }
    void notices(String file){
        try(BufferedReader r=new BufferedReader(new InputStreamReader(getAssets().open(file),"UTF-8"))){
            StringBuilder b=new StringBuilder();String line;while((line=r.readLine())!=null)b.append(line).append('\n');
            AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle("오픈소스 고지").setMessage(b.toString()).setPositiveButton("닫기",null);
            if(file.equals("Notices.txt"))d.setNeutralButton("추가 고지",(dialog,x)->notices("ThirdPartyNotices.txt"));
            d.show();
        }catch(IOException ex){toast("고지 파일을 읽지 못했어요.");}
    }
    void runSearch(String next){hide();search=next.trim();pageSize=55;show();}
    void openBudget(){openBudget(false);}
    void openBudget(boolean increase){
        loadBudget(increase);go("budget");
    }
    private void loadBudget(boolean increase){
        budgetPeriod=period;budgetDraft=limit;increaseDraft=db.increase(period);
        editingIncrease=increase;resetSlider();
    }
    private long draftAmount(){return editingIncrease?increaseDraft:budgetDraft;}
    private void setDraftAmount(long amount){
        if(editingIncrease)increaseDraft=amount;else budgetDraft=amount;
    }
    private void resetSlider(){sliderMax=Math.max(3000000L,(draftAmount()+999999L)/1000000*1000000L);}
    void startPicker(){dayDraft=start;go("start");}
    void openPad(boolean empty){
        entry=empty||draftAmount()==0?"":String.valueOf(draftAmount());caret=entry.length();go("pad");
    }
    private boolean canSaveBudget(long savedIncrease){
        if(budgetDraft==0&&limit>0||increaseDraft>MAX)return false;
        if(editingIncrease&&increaseDraft==0&&savedIncrease==0)return false;
        return budgetDraft>0||increaseDraft>0||savedIncrease>0;
    }
    void budget(){
        // If the month rolls over while a form is open, do not silently
        // apply a draft entered for another cycle.
        if(budgetPeriod==null||!period.from.equals(budgetPeriod.from)||!period.to.equals(budgetPeriod.to))loadBudget(editingIncrease);
        layout("예산 설정",true,-1);
        Summary s=new Summary(db.list(period),today);
        long savedIncrease=db.increase(period);
        Hero preview=wide?heroCard(first,period,budgetDraft+increaseDraft,s,false):null;
        LinearLayout c=card(second,16);
        String only=period.has(today)?"이번 달만 증액":"이 기간만 증액";
        segment(c,new String[]{"기본 월 예산",only},editingIncrease?1:0,i->{
            if(editingIncrease!=(i==1)){editingIncrease=i==1;resetSlider();show();}
        });
        space(c,10);LinearLayout head=full(c,row());head.setMinimumHeight(dp(37));
        String range=(period.from.getYear()!=today.getYear()?period.from.getYear()+"년 ":"")+period.title();
        flex(head,scale(one(range,13.5f,INK,true),10,14));
        TextView fresh=fit(head,one("처음부터 입력",13.2f,SUB,true));fresh.setMinHeight(dp(37));press(fresh,()->openPad(true));
        space(c,4);
        LinearLayout money=full(c,row());money.setBackground(shape(0xfffffaec,14,0xffefdcad));pad(money,11,5);
        icon(money,ic_pen,20,0xff985c12);space(money,7);
        fit(money,one(editingIncrease?"증액분 입력":"직접 입력",12.4f,0xff985c12,true));space(money,5);
        TextView digits=scale(one("",29,INK,true),11,30);digits.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);add(money,digits,0,50,1);
        press(money,()->openPad(false));
        space(c,14);LinearLayout bounds=full(c,row());
        flex(bounds,one("10만 원 단위",12.5f,SUB,true));TextView max=fit(bounds,one("",12.5f,MUTE,false));
        SeekBar seek=new SeekBar(this);seek.setContentDescription((editingIncrease?"일회성 증액":"월 예산")+" 10만 원 단위 조절");
        seek.setProgressTintList(ColorStateList.valueOf(warm?0xffffb626:BLUE));seek.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));
        GradientDrawable thumb=shape(WHITE,15,0);thumb.setStroke(dp(3.5f),accent);thumb.setSize(dp(24),dp(24));
        seek.setThumb(thumb);seek.setThumbOffset(dp(12));pad(seek,13,0);add(c,seek,MATCH_PARENT,45,0);
        LinearLayout quick=full(c,row());space(c,14);
        LinearLayout remainder=full(c,col());remainder.setBackground(shape(FAINT,14,0));pad(remainder,12,6);
        space(c,12);
        LinearLayout actions=full(c,row());
        if(editingIncrease&&savedIncrease>0&&increaseDraft>0){
            fit(actions,button("증액 지우기",true,()->{increaseDraft=0;show();}));space(actions,9);
        }
        TextView save=flex(actions,button("예산 저장",false,()->{
            if(!canSaveBudget(savedIncrease))return;
            boolean canceled=savedIncrease>0&&increaseDraft==0;
            try{db.saveBudget(budgetPeriod,today,budgetDraft,increaseDraft);}
            catch(android.database.sqlite.SQLiteException ex){toast("예산을 저장하지 못했어요. 기기 저장 공간을 확인해 주세요.");return;}
            BudgetWidget.refresh(this);tab(0);
            toast(canceled?"일회성 증액을 취소했어요.":editingIncrease?"선택한 기간에만 증액했어요.":"예산을 저장했어요.");
        }));
        LinearLayout info=card(first,16);
        message(info,editingIncrease?"수입으로 기록하지 않아요. 이 증액은 "+md(period.to.minusDays(1))+"까지만 적용돼요.":"기본 월 예산은 다음 달에도 이어져요. 한 번만 늘리려면 ‘"+only+"’을 선택하세요.");
        space(info,9);line(info);meta(info,"누적 지출",won(s.spent),INK);
        TextView daily=null;
        if(period.has(today)){
            LinearLayout row=full(info,row());row.setMinimumHeight(dp(34));
            flex(row,one("오늘 포함 "+period.left(today)+"일",13,SUB,false));
            daily=fit(row,one("",14,GREEN,true));
        }
        final TextView perDay=daily;
        IncomeBudget.link(this,info,period,s);line(info);
        setting(info,ic_cal,"월 시작일","매월 "+start+"일  ·  "+period.title(),this::startPicker);
        payday.setting(info);
        Runnable update=()->{
            long amount=draftAmount();
            if(amount>sliderMax)sliderMax=((amount+999999)/1000000)*1000000;
            digits.setText(won(amount));seek.setMax((int)(sliderMax/100000));
            seek.setProgress((int)Math.round(amount/100000d));max.setText("최대 "+fmt(sliderMax/10000)+"만 원");
            long allowance=budgetDraft+increaseDraft,available=s.remaining(allowance);
            remainder.removeAllViews();
            if(editingIncrease)budgetLine(remainder,"기본 월 예산",won(budgetDraft),SUB);
            else if(increaseDraft>0)budgetLine(remainder,"일회성 증액","+"+won(increaseDraft),GREEN);
            if(s.extra>0)budgetLine(remainder,"예산에 더한 수입","+"+won(s.extra),GREEN);
            budgetLine(remainder,"총 예산",won(s.budget(allowance)),INK);
            budgetLine(remainder,available<0?"초과 금액":"남은 예산",won(Math.abs(available)),available<0?RED:GREEN);
            if(perDay!=null)perDay.setText("하루 "+won(Math.max(0,available)/period.left(today)));
            if(preview!=null)preview.bind(s.budget(allowance),s.usage(),period.left(today),!period.has(today));
            boolean valid=canSaveBudget(savedIncrease);
            boolean both=budgetDraft!=limit&&increaseDraft!=savedIncrease;
            save.setText(both?"두 항목 저장":!editingIncrease?"예산 저장":increaseDraft==0&&savedIncrease>0?"증액 취소":"증액 저장");
            save.setEnabled(valid);save.setAlpha(valid?1:.45f);
        };
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
            public void onProgressChanged(SeekBar s,int n,boolean user){if(user){setDraftAmount(Math.min(999999900000L,n*100000L));update.run();}}
        });
        for(int j:new int[]{5,10,100}){
            if(j!=5)space(quick,7);TextView b=button("+"+j+"만 원",true,()->{setDraftAmount(Math.min(MAX,draftAmount()+j*10000L));update.run();});
            pad(b,2,0);b.setBackground(shape(pale,13,warm?0xffffda79:0xffbed6fa));add(quick,b,0,46,1);
        }
        update.run();
    }
    private void budgetLine(LinearLayout p,String title,String amount,int color){
        LinearLayout r=full(p,row());r.setMinimumHeight(dp(28));
        fit(r,one(title,13.2f,SUB,false));space(r,7);
        TextView n=flex(r,scale(one(amount,14.8f,color,true),10,15));n.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
    }
    void keypad(){
        layout(editingIncrease?"일회성 증액 입력":"월 예산 입력",true,-1);
        Summary spent=new Summary(db.list(budgetPeriod),today);
        long otherAmount=editingIncrease?budgetDraft:increaseDraft;
        Hero preview=wide?heroCard(first,budgetPeriod,otherAmount+Ledger.digits(entry),spent,false):null;
        LinearLayout c=card(second);LinearLayout top=heading(c,editingIncrease?"증액분 입력":"금액 입력",null);
        TextView clear=fit(top,one("전체 지우기",13.2f,SUB,true));clear.setMinHeight(dp(40));
        space(c,7);LinearLayout r=full(c,row());r.setBackground(shape(0xfffffaec,14,accent));pad(r,11,3);
        icon(r,ic_wallet,23,0xff985c12);
        EditText value=field("","0",false);value.setTextSize(26);value.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setBackground(null);pad(value,4,0);value.setInputType(InputType.TYPE_CLASS_NUMBER);value.setHorizontallyScrolling(false);
        value.setFilters(new InputFilter[]{new InputFilter.LengthFilter(15)});
        value.setShowSoftInputOnFocus(false);value.setLongClickable(false);value.setCursorVisible(true);
        add(r,value,0,55,1);fit(r,one("원",21,INK,true));space(c,11);
        LinearLayout fine=full(c,row());space(c,7);
        LinearLayout keypad=full(c,col());space(c,14);
        TextView done=full(c,button("입력 완료",false,()->{
            long n=Ledger.digits(entry);if(n==0&&!editingIncrease)return;
            setDraftAmount(n);back();
        }));
        Runnable draw=()->{
            long n=Ledger.digits(entry);
            String formatted=n>0?fmt(n):"";
            value.setTextSize(formatted.length()>=13?20:formatted.length()>=11?23:28);
            value.setText(formatted);
            int x=0;for(int idx=0;x<formatted.length()&&idx<caret;x++)if(formatted.charAt(x)!=',')idx++;
            value.requestFocus();value.setSelection(Math.min(value.length(),x));
            if(preview!=null)preview.bind(spent.budget(otherAmount+n),spent.usage(),budgetPeriod.left(today),!budgetPeriod.has(today));
            boolean valid=n>0||editingIncrease&&increaseDraft>0;
            done.setEnabled(valid);done.setAlpha(valid?1:.45f);
        };
        press(clear,()->{entry="";caret=0;draw.run();});
        for(int add:new int[]{1000,10000,50000}){
            if(add>1000)space(fine,7);
            TextView b=button(add==1000?"+1천 원":"+"+(add/10000)+"만 원",true,()->{
                entry=String.valueOf(Math.min(MAX,Ledger.digits(entry)+add));caret=entry.length();draw.run();
            });
            pad(b,1,0);b.setTextSize(13);add(fine,b,0,40,1);
        }
        String[] keys={"1","2","3","4","5","6","7","8","9","00","0","⌫"};
        LinearLayout row=null;
        for(int j=0;j<keys.length;j++){
            if(j%3==0){space(keypad,7);row=full(keypad,row());}
            else space(row,7);
            String key=keys[j];TextView v=center(key,21,INK,true);v.setBackground(shape(FAINT,14,0xffeceef1));add(row,v,0,51,1);
            if(j==11)v.setContentDescription("한 자리 지우기");
            press(v,()->{
                String formatted=value.getText().toString();
                int a=Math.max(0,value.getSelectionStart()),end=Math.max(0,value.getSelectionEnd());
                int from=formatted.substring(0,Math.min(a,end)).replace(",","").length();
                int to=formatted.substring(0,Math.max(a,end)).replace(",","").length();
                String raw=formatted.replaceAll("[^0-9]","");
                if(key.equals("⌫")&&from==to)from=Math.max(0,from-1);
                String piece=key.equals("⌫")?"":key;
                String next=raw.substring(0,Math.min(from,raw.length()))+piece+raw.substring(Math.min(to,raw.length()));
                String clean=next.replaceFirst("^0+","");
                if(clean.length()>12){toast("최대 12자리까지 입력할 수 있어요.");return;}
                caret=Math.max(0,from+piece.length()-(next.length()-clean.length()));
                entry=clean;draw.run();
            });
        }
        value.setOnKeyListener((v,k,event)->{
            if(k==KeyEvent.KEYCODE_BACK)return false;
            if(event.getAction()==KeyEvent.ACTION_DOWN){
                int ix=k==KeyEvent.KEYCODE_DEL?11:k==KeyEvent.KEYCODE_0?10:k>=KeyEvent.KEYCODE_1&&k<=KeyEvent.KEYCODE_9?k-KeyEvent.KEYCODE_1:-1;
                if(ix>=0){LinearLayout line=(LinearLayout)keypad.getChildAt(1+2*(ix/3));line.getChildAt((ix%3)*2).performClick();return true;}
                if(k==KeyEvent.KEYCODE_ENTER){if(done.isEnabled())done.performClick();return true;}
            }
            return false;
        });
        draw.run();
    }
    void startPage(){
        layout("월 시작일",true,-1);Span span=cycle(today,dayDraft);
        if(wide){
            heroCard(first,span,db.limit(current)+db.increase(span),new Summary(db.list(span,dayDraft,db.cardBudget()),today),false);
            LinearLayout desc=card(first);heading(desc,"예산 기간",null);space(desc,15);full(desc,text(span.title(),23,INK,true));
            space(desc,10);message(desc,"오늘 포함 "+span.left(today)+"일 남음");
        }
        LinearLayout c=card(second);
        LinearLayout h=heading(c,"매월 "+dayDraft+"일 시작",null);fit(h,one("오늘 포함 "+span.left(today)+"일 남음",12.2f,SUB,true));
        space(c,10);full(c,one(span.title(),15,MUTE,true));space(c,15);line(c);space(c,9);
        for(int i=0;i<5;i++){
            LinearLayout r=full(c,row());
            for(int j=1;j<=7;j++){
                int day=i*7+j;
                if(day>31){flex(r,new Space(this));continue;}
                boolean on=dayDraft==day;
                TextView b=center(""+day,16,on&&!warm?WHITE:INK,on);
                add(r,b,0,45,1);
                if(on)b.setBackground(shape(accent,24,0));b.setSelected(on);press(b,()->{dayDraft=day;show();});
            }
        }
        space(c,13);TextView d=message(c,"선택한 날짜가 없는 달에는 말일에 시작해요.\n다음 달에는 원래 시작일을 적용해요.");
        d.setBackground(shape(FAINT,13,0));pad(d,12,13);space(c,14);
        full(c,button("매월 "+dayDraft+"일로 저장",false,()->{
            db.moveActiveLimit(current,span);
            pref.edit().putInt("start",dayDraft).apply();BudgetWidget.refresh(this);selectedMonth=null;anchor=today;back();
        }));
    }
    void begin(Entry original){
        if(original!=null&&original.peer>0){Transfers.linked(this,original);return;}
        edit=original==null?new Entry():original.original();
        if(original==null){
            edit.source="직접 입력";
            if(!period.has(today))edit.at=period.from.atTime(LocalTime.now()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        }
        if(original==null&&(page.equals("group")||page.equals("list"))){
            int filterKind=page.equals("group")?groupKind:kindFilter;
            if(filterKind==SAVING)edit.setIncomeType(2);
            if(filterKind==INCOME)edit.setIncomeType(page.equals("group")&&SALARY.equals(filter)?1:0);
            if(page.equals("group")&&focusSpan.days()>0&&!focusSpan.has(edit.date()))
                edit.at=focusSpan.from.atTime(edit.time()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        }
        issuer.start(edit);learn=false;pickedCategory=false;applyImported=true;automatic=original==null||UN.equals(edit.category)&&!edit.confirmed;go("edit");
    }
    void caption(LinearLayout box,String s){
        space(box,12);TextView t=full(box,one(s,12.5f,SUB,true));space(box,6);
    }
    void editor(){
        layout(edit.id==0?"직접 입력":edit.pending()?"거래 확인":"거래 수정",true,-1);
        gap();
        if(edit.id!=0){
            TextView del=fit(bar,one("삭제",14,RED,true));pad(del,10,10);
            press(del,()->new AlertDialog.Builder(this).setTitle("이 거래를 삭제할까요?").setMessage(edit.name+"   "+won(edit.amount)+(edit.months>1?"\n전체 할부 회차와 중도상환 기록이 함께 삭제돼요.":""))
                    .setNegativeButton("취소",null).setPositiveButton("삭제",(d,i)->{db.remove(edit.id);BudgetWidget.refresh(this);back();}).show());
        }
        LinearLayout c=card(first);
        if(edit.kind==MOVE&&NoticeParser.PAYOFF.equals(edit.name)){
            message(c,"할부 상환 알림은 중복 지출을 막기 위해 제외했어요. 원래 할부 거래에서 ‘중도상환’을 눌러 납부한 원금을 기록하세요.");space(c,10);
        }
        if(edit.kind==HOLD){
            message(c,"다른 앱에서 같은 금액이 들어와 합계에서 제외했어요. 별도 거래라면 아래에서 종류를 선택해 주세요.");space(c,10);
        }
        List<Integer> types=Arrays.asList(SPEND,INCOME,SAVING,MOVE,REFUND);
        segment(c,new String[]{"지출","수입","저축","이체","환불"},types.indexOf(edit.kind),index->{
            int i=types.get(index);
            if(!edit.advances.isEmpty()&&i!=SPEND){toast("중도상환 기록을 먼저 되돌려 주세요.");return;}
            if(edit.kind==HOLD&&edit.memo.startsWith("중복 가능성"))edit.memo="";
            if(edit.kind!=i)edit.addToBudget=false;
            if(i==INCOME&&edit.kind!=INCOME)edit.category=KIND[INCOME];
            if(i==SAVING)edit.category=KIND[SAVING];
            edit.kind=i;if((i==SPEND||i==REFUND)&&!Arrays.asList(CATS).contains(edit.category)){edit.category=UN;automatic=true;}
            show();
        });
        caption(c,edit.kind==SPEND&&edit.months!=1?"총 결제 금액":"금액");
        EditText amount=field(edit.amount>0?""+edit.amount:"","0",true);full(c,amount);
        if(!edit.advances.isEmpty()){amount.setFocusable(false);amount.setEnabled(false);amount.setTextColor(SUB);}
        TextView formatted=full(c,one(won(edit.amount),13,SUB,true));formatted.setGravity(Gravity.END);
        watch(amount,v->{edit.amount=Ledger.digits(v);formatted.setText(won(edit.amount));});
        if(edit.kind==SPEND)PaymentEditor.control(this,c,edit,amount);
        if(edit.kind==INCOME)IncomeBudget.editor(this,c,amount);
        if(edit.kind==SAVING){
            space(c,8);message(c,"월 예산을 차감하지 않고 저축률에 반영해요. 같은 이체의 입금과 출금은 한 건만 저축으로 기록하세요.");
        }
        caption(c,edit.kind==INCOME?"입금처":edit.kind==SAVING?"저축 항목":"사용처");
        EditText title=full(c,field(edit.name,edit.kind==INCOME?"입금처 또는 회사명":edit.kind==SAVING?"예) 여행 적금":"가게 이름 또는 사용처",false));
        LinearLayout issuerPanel=full(c,col());
        caption(c,"결제 수단 · 출처");
        EditText src=full(c,field(edit.source,"현금, 카드 또는 은행",false));watch(src,v->edit.source=v);
        issuer.bind(issuerPanel,src);
        if(edit.kind==SPEND){
            billing.entry(c,amount,src);
            if(!edit.advances.isEmpty()&&Billing.assigned(edit)){src.setEnabled(false);src.setTextColor(SUB);}
        }
        caption(c,edit.kind==SPEND?(edit.first>1?edit.first+"회차 반영일 · 시간":"사용일 · 시간"):"날짜 · 시간");LinearLayout dates=full(c,row());
        TextView date=button(edit.date().toString(),true,()->{
            LocalDate dt=edit.date();
            new DatePickerDialog(this,(v,y,m,d)->{edit.at=LocalDate.of(y,m+1,d).atTime(edit.time()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();show();},
                    dt.getYear(),dt.getMonthValue()-1,dt.getDayOfMonth()).show();
        });add(dates,date,0,45,1.5f);space(dates,6);
        TextView time=button(edit.time().format(DATES.time),true,()->new TimePickerDialog(this,(v,h,m)->{
            edit.at=edit.date().atTime(h,m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();show();
        },edit.time().getHour(),edit.time().getMinute(),true).show());
        add(dates,time,0,45,1);
        if(!edit.advances.isEmpty()){date.setEnabled(false);time.setEnabled(false);date.setAlpha(.65f);time.setAlpha(.65f);}
        LinearLayout detail=card(second);
        boolean categorize=edit.kind==SPEND||edit.kind==REFUND;
        heading(detail,categorize?"무엇을 구매하셨나요?":"메모",null);space(detail,10);
        EditText note=full(detail,field(edit.memo,categorize?"예) 고양이 모래 샀어요":"내용을 입력하세요",false));
        LinearLayout suggestion=full(detail,col());TextView category=button("",true,()->{
            CategoryIcons.choose(this,"카테고리",edit.category,picked->{
                edit.category=picked;automatic=false;pickedCategory=true;show();
            });
        });
        Map<String,String> remembered=db.labels();
        int viewTicket=renderVersion;
        CheckBox cb=new CheckBox(this);
        cb.setTextColor(SUB);cb.setTextSize(12.5f);cb.setChecked(learn);
        cb.setOnCheckedChangeListener((v,b)->learn=b);
        CheckBox related=new CheckBox(this);
        related.setTextColor(INK);related.setTextSize(13);related.setChecked(applyImported);
        related.setText("이 예산 기간에 가져온 같은 사용처도 분류");
        related.setOnCheckedChangeListener((v,b)->applyImported=b);
        final boolean[] pending={false};
        final TextView[] saveButton={null};
        java.util.function.Consumer<LocalAI.Guess> paint=g->{
            if(automatic)edit.category=g.cat;
            related.setVisibility(!UN.equals(edit.category)&&!ImportCategories.key(edit).isEmpty()?View.VISIBLE:View.GONE);
            category.setText("카테고리    "+edit.category+"   〉");
            CategoryIcons.named(edit.category).attach(this,category,21);
            suggestion.removeAllViews();space(suggestion,11);
            LinearLayout answer=full(suggestion,col());answer.setBackground(shape(warm?0xfffff8e6:0xffedf4ff,14,0));pad(answer,13,12);
            LinearLayout row=full(answer,row());
            CategoryIcons proposed=CategoryIcons.named(g.cat);icon(row,proposed.icon,19,proposed.color);space(row,6);
            flex(row,one(g.known()?(g.reason.startsWith("E5")?"E5 추천 · ":"추천 · ")+g.cat:"분류 확인 필요",14.2f,primary,true));
            space(answer,6);message(answer,pending[0]?"메모와 사용처를 확인하고 있어요.":g.reason);
            if(!ModelHost.failure.isEmpty())message(answer,"기본 분류만 적용했어요. 설정에서 모델을 확인해 주세요.");
            if(g.known()&&!automatic&&!g.cat.equals(edit.category)){
                space(answer,7);TextView apply=fit(answer,chip("추천 적용",primary,WHITE));press(apply,()->{
                    edit.category=g.cat;automatic=false;pickedCategory=true;show();
                });
            }
            if(saveButton[0]!=null){
                saveButton[0].setEnabled(!pending[0]||!automatic);
                saveButton[0].setAlpha(pending[0]&&automatic?.62f:1f);
            }
        };
        Runnable suggest=()->{
            if(!categorize)return;
            final int attempt=++editorVersion;
            if(pendingMemo!=null)engineUI.removeCallbacks(pendingMemo);
            String name=edit.name,noteText=edit.memo;
            boolean broad=LocalAI.broad(name);
            cb.setText(broad?"다음에도 비슷한 메모에 이 분류 적용":"이 사용처와 메모에 분류 기억하기");
            if(broad&&LocalAI.clean(noteText).length()<2){cb.setChecked(false);cb.setEnabled(false);}
            else cb.setEnabled(true);
            LocalAI.Guess hint=LocalAI.suggest(name,noteText,remembered);
            pending[0]=(!hint.known()&&!broad&&name.trim().length()>=3)||(!noteText.trim().isEmpty()&&noteText.trim().length()>=2
                      &&!remembered.containsKey("n/"+LocalAI.clean(noteText)));
            paint.accept(hint);
            if(!pending[0])return;
            pendingMemo=()->{
                if(!live(viewTicket)||attempt!=editorVersion)return;
                ModelHost.worker.execute(()->{
                    LocalAI.Guess g=ModelHost.infer(this,name,noteText,remembered);
                    engineUI.post(()->{
                        if(!live(viewTicket)||attempt!=editorVersion)return;
                        pending[0]=false;paint.accept(g);
                    });
                });
            };
            engineUI.postDelayed(pendingMemo,240);
        };
        watch(title,v->{edit.name=v;suggest.run();});watch(note,v->{edit.memo=v;suggest.run();});
        if(categorize){
            space(detail,10);full(detail,category);
            if(edit.kind==SPEND){
                if(ImportCategories.file(edit)&&pickedCategory)full(detail,related);
                full(detail,cb);
            }
        }else if(edit.kind==MOVE){space(detail,10);message(detail,"카드 대금, 내 계좌 간 이체 등은 수입과 지출에서 제외해요.");}
        space(detail,13);
        saveButton[0]=full(detail,button(edit.id==0?"거래 저장":"변경 저장",false,()->{
            if(edit.amount<=0){toast("금액을 확인해 주세요.");focus(amount);return;}
            if(edit.kind==SPEND&&edit.months==0){PaymentEditor.pick(this,edit,this::show);return;}
            if(edit.kind==SPEND&&edit.amount<edit.months){toast("총 결제 금액이 개월 수보다 작아요.");return;}
            if(edit.name.trim().isEmpty()){toast(edit.kind==INCOME?"입금처를 적어 주세요.":edit.kind==SAVING?"저축 항목을 적어 주세요.":"사용처를 적어 주세요.");focus(title);return;}
            if(edit.kind==SPEND&&!Billing.problem(edit).isEmpty()){toast(Billing.problem(edit));return;}
            if(edit.kind!=SPEND)Billing.clear(edit);
            if(edit.source.trim().isEmpty())edit.source="직접 입력";
            edit.name=edit.name.trim();edit.source=edit.source.trim();edit.memo=edit.memo.trim();
            if(edit.kind!=SPEND&&edit.kind!=HOLD)edit.months=1;
            if(edit.kind==INCOME&&!edit.salary()||edit.kind==MOVE||edit.kind==SAVING)edit.category=KIND[edit.kind];
            edit.confirmed=true;edit.autoCategory=false;
            boolean propagate=applyImported&&pickedCategory&&!UN.equals(edit.category)&&!ImportCategories.key(edit).isEmpty();
            boolean newEntry=edit.id==0;
            boolean link=issuer.linking();
            if(issuer.changed()){
                edit.cardState=CardLinks.validName(edit.source)?CARD_SET:CARD_PENDING;
                edit.issuerPinned=!link&&edit.cardState==CARD_SET;
            }
            int changes=db.saveAndRefresh(edit,learn,propagate?cycle(edit.date(),start):null,link,issuer.changed()?issuer.extra:Collections.emptySet());
            BudgetWidget.refresh(this);
            boolean onBill=cardBudget.enabled()&&Billing.assigned(edit)&&edit.kind==SPEND&&edit.months>0;
            LocalDate budgetDate=onBill?cardBudget.first(edit,start):edit.date();
            // Stay on the original usage period when editing a recent transaction.
            boolean showUsage="list".equals(stack.peek())&&listByUse||"home".equals(stack.peek());
            LocalDate applied=Repayments.firstSettled(edit)?edit.advances.get(0).date:showUsage?edit.date():budgetDate;
            if((edit.months<=1||newEntry)&&!period.has(applied)&&("home".equals(stack.peek())||"list".equals(stack.peek()))){
                selectedMonth=YearMonth.from(cycle(applied,start).from);anchor=applied;
            }
            toast(link?edit.source+" · "+fmt(changes+1)+"건과 이후 같은 카드에 적용해요.":issuer.changed()&&!issuer.extra.isEmpty()?edit.source+" · "+fmt(changes+1)+"건에 적용했어요.":changes>0?"같은 사용처 "+changes+"건도 분류했어요.":Repayments.firstSettled(edit)?"1회차 포함 내역을 저장했어요.":onBill?md(Billing.first(edit))+" 납부  ·  "+cycle(budgetDate,start).budgetName():Billing.assigned(edit)?md(edit.date())+" 사용  ·  "+md(Billing.first(edit))+" 청구 예정":"저장했어요.");back();
        }));
        suggest.run();
    }
    void settings(){
        layout("설정",true,0);LinearLayout c=card(first);heading(c,"가계부",null);space(c,5);
        long increase=db.increase(period);
        setting(c,ic_wallet,"월 예산",(limit==0?"기본 예산 설정":"기본 "+won(limit))+(increase>0?"  ·  증액 "+won(increase):""),this::openBudget);
        setting(c,ic_cal,"월 시작일","매월 "+start+"일  ·  "+current.title(),this::startPicker);
        payday.setting(c);
        boolean access=MoneyListener.access(this);
        setting(c,ic_credit,"카드별 결제일","결제일 · 이용 마감일  ·  "+db.cards().size()+"개 등록",cards::open);
        setting(c,ic_list,"거래 정리","카드사 미지정 · 미분류 · 여러 건 지정",review::open);
        setting(c,ic_bell,"은행 · 카드 알림",(access?"접근 허용":"접근 꺼짐")+"  ·  "+MoneyListener.sources(this).size()+"개 앱 선택",this::openNotices);
        setting(c,ic_shield,"백업 및 복원","전체 장부 · 카드 · 설정 · 기존 앱 이전",()->go("backup"));
        setting(c,ic_list,"이전 내역 가져오기","받은 문자 · 알림 · CSV · 엑셀",()->go("history"));
        setting(c,ic_swap,"내 계좌 이체","같은 금액의 입금과 출금 확인",()->go("transfers"));
        setting(c,BudgetWidget.car(this)?ic_car:ic_paw,"예산 위젯",
            (BudgetWidget.car(this)?"자동차":"고양이")+(BudgetWidget.hidden(this)?" · 응원 문구":" · 금액 표시"),()->go("widget"));
        setting(c,ic_swap,"중복 지출 관리",pref.getBoolean("dedup",true)?"중복 의심 거래를 합계에서 제외":"다른 앱의 중복 검토 꺼짐",()->{
            boolean[] enabled={pref.getBoolean("dedup",true)};
            new AlertDialog.Builder(this).setTitle("중복 지출 관리").setMultiChoiceItems(new String[]{"다른 앱의 중복 알림 검토"},enabled,(d,i,v)->enabled[0]=v)
                .setNeutralButton("집계 기준",(d,i)->new AlertDialog.Builder(this).setTitle("지출 집계 기준")
                   .setMessage("같은 알림이 반복되면 한 번만 기록해요. 다른 앱에서 비슷한 결제가 연이어 오면 두 번째 거래를 확인 대기에 둡니다.\n\n내용이 명확한 카드 대금과 내 계좌 간 이체는 합계에서 제외해요. 별도 지출이면 거래를 열어 지출로 바꾸세요. 환불은 알림을 받은 날짜의 지출에서 뺍니다.")
                   .setPositiveButton("확인",null).show())
                .setPositiveButton("저장",(d,i)->{pref.edit().putBoolean("dedup",enabled[0]).apply();show();}).setNegativeButton("취소",null).show();
        });
        space(c,7);line(c);space(c,14);heading(c,"홈 화면 테마",null);space(c,10);LinearLayout r=full(c,row());
        for(int j=0;j<2;j++){
            boolean car=j==1;if(car)space(r,10);
            LinearLayout b=col();b.setGravity(Gravity.CENTER);b.setBackground(shape(car?0xffe6f4ff:0xfffff0be,15,car!=warm?primary:0));
            add(r,b,0,113,1);add(b,Companion.icon(this,!car),92,68,0);fit(b,center(car?"도심 드라이브":"고양이 산책",13,INK,true));
            press(b,()->{pref.edit().putBoolean("car",car).apply();tab(0);});
        }
        {
            space(c,12);LinearLayout motion=full(c,row());motion.setMinimumHeight(dp(47));
            String label=warm?"고양이 움직임":"자동차 움직임",key=warm?"motion":"carMotion";
            LinearLayout txt=flex(motion,col());full(txt,text(label,15,INK,true));space(txt,2);
            full(txt,text(warm?"홈에서 고양이를 눌러 보세요.":"홈에서 자동차를 눌러 보세요.",12.4f,MUTE,false));
            Switch sw=fit(motion,new Switch(this));sw.setContentDescription(label);sw.setChecked(pref.getBoolean(key,true));
            sw.setOnCheckedChangeListener((v,on)->pref.edit().putBoolean(key,on).apply());press(motion,sw::toggle);
        }
        LinearLayout settings=card(second);heading(settings,"기기 내 데이터",null);space(settings,4);
        setting(settings,ic_ai,"기기 내 언어모델","multilingual-e5-small · 분류 체험",()->go("model"));
        setting(settings,ic_search,"알림 인식 테스트","예시 문구 또는 직접 입력으로 확인",()->{testText="";go("test");});
        setting(settings,ic_ai,"저장한 분류 초기화","직접 기억시킨 분류 규칙만 삭제",()->new AlertDialog.Builder(this)
                .setTitle("저장한 분류 규칙을 삭제할까요?").setMessage("이미 기록한 거래와 카테고리는 유지돼요.")
                .setPositiveButton("초기화",(d,i)->{db.clearLabels();toast("분류 규칙을 초기화했어요.");}).setNegativeButton("취소",null).show());
        setting(settings,ic_list,"CSV 내보내기","선택 기간 거래만 · 설정 제외",this::export);
        line(settings);space(settings,14);
        message(settings,"앱을 지우면 기기 안의 장부도 삭제돼요. 앱을 바꾸기 전에는 ‘백업 및 복원’에서 카드와 설정까지 저장하세요.");
        String about="SMSM";
        try{
            String version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;
            if(version!=null)about="앱 버전 "+version+"   ·   SMSM";
        }catch(PackageManager.NameNotFoundException ignored){}
        space(settings,9);full(settings,text(about,12,MUTE,true));
    }
    static class Source {
        String pkg,name;boolean finance;
        Source(String id,String label,boolean suggested){pkg=id;name=label;finance=suggested;}
    }
    String testText="";
    void openNotices(){appFilter="";checked=MoneyListener.sources(this);go("notices");}
    List<Source> installed(){
        PackageManager pm=getPackageManager();Map<String,Source> choices=new HashMap<>();
        Intent i=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for(ResolveInfo a:pm.queryIntentActivities(i,0)){
            String pkg=a.activityInfo.packageName;if(pkg.equals(getPackageName())||choices.containsKey(pkg))continue;
            String n=a.loadLabel(pm).toString();
            boolean finance=n.toLowerCase(Locale.ROOT).matches(".*(은행|뱅크|신한|카드|국민|토스|우리won|뱅킹|농협|수협|새마을금고|신협|페이|케이뱅크|우체국|금고|캐피탈|하나원큐|메시지|문자|삼성월렛|삼성 월렛|pay|bank|card|wallet|messages|kb스타|카카오톡|i-one|지역화폐|하나머니).*");
            choices.put(pkg,new Source(pkg,n,finance));
        }
        String sms=android.provider.Telephony.Sms.getDefaultSmsPackage(this);
        if(sms!=null)choices.put(sms,new Source(sms,MoneyListener.nameOf(this,sms),true));
        for(String pkg:checked)if(!choices.containsKey(pkg))choices.put(pkg,new Source(pkg,MoneyListener.nameOf(this,pkg),true));
        ArrayList<Source> list=new ArrayList<>(choices.values());
        list.sort((a,b)->{
            int n=Boolean.compare(checked.contains(b.pkg),checked.contains(a.pkg));
            if(n==0)n=Boolean.compare(b.finance,a.finance);
            return n!=0?n:a.name.compareTo(b.name);
        });
        return list;
    }
    void openAccess(){
        try{
            if(Build.VERSION.SDK_INT>=30){
                Intent i=new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS);
                i.putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,new ComponentName(this,MoneyListener.class).flattenToString());
                startActivity(i);return;
            }
        }catch(ActivityNotFoundException|SecurityException ignored){}
        try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
        catch(ActivityNotFoundException|SecurityException e){toast("휴대폰 설정에서 알림 접근 허용을 검색해 주세요.");}
    }
    void notices(){
        if(checked==null)checked=MoneyListener.sources(this);
        layout("거래 알림",true,-1);
        gap();TextView save=fit(bar,chip("적용",WHITE,primary));pad(save,17,9);
        Runnable apply=()->{pref.edit().putStringSet("apps",new HashSet<>(checked)).apply();
            if(!checked.isEmpty()&&!MoneyListener.access(this)){toast("앱 선택을 저장했어요. 알림 접근을 허용해 주세요.");openAccess();}
            else{toast(checked.size()+"개 앱 선택을 저장했어요.");back();}};
        press(save,apply);
        boolean allowed=MoneyListener.access(this);
        LinearLayout c=card(first);
        LinearLayout hd=heading(c,"알림 접근",null);
        fit(hd,chip(allowed?"허용됨":"꺼짐",allowed?GREEN:SUB,allowed?0xffdff4ed:FAINT));
        space(c,9);
        message(c,"안드로이드 알림 접근을 허용하면 앱이 다른 앱의 알림을 볼 수 있어요. 선택한 앱에서 새로 오는 거래 알림을 자동 기록해요. 알림창에 남은 거래는 ‘이전 내역 가져오기’에서 직접 선택할 수 있어요. 카드사 자동 지정을 위해 카드 끝 4자리와 가려진 경우 본인·가족 표시를 보관해요. 알림 원문은 저장하지 않아요.");
        space(c,10);full(c,button(allowed?"알림 접근 설정 열기":"알림 접근 허용하기",allowed,this::openAccess));
        space(c,10);message(c,"인증·광고 문구와 본문이 숨겨진 알림은 건너뜁니다. 전체 메시지 앱보다 은행·카드 앱을 먼저 선택해 주세요.");
        LinearLayout choice=card(second);LinearLayout head=heading(choice,"알림을 읽을 앱",null);
        TextView count=fit(head,one(checked.size()+"개 선택",12.6f,SUB,true));
        List<Source> all=installed();space(choice,10);EditText filter=full(choice,field(appFilter,"은행, 카드 또는 다른 앱 검색",false));
        space(choice,6);LinearLayout rows=full(choice,col());
        Runnable display=()->{
            rows.removeAllViews();int n=0;
            for(Source app:all){
                if(appFilter.isEmpty()&&!app.finance&&!checked.contains(app.pkg))continue;
                if(!LocalAI.norm(app.name+app.pkg).contains(LocalAI.norm(appFilter)))continue;
                LinearLayout r=full(rows,row());r.setMinimumHeight(dp(52));
                emblem(r,ic_bank,BLUE,0xffe6f0ff,33);space(r,10);
                LinearLayout item=flex(r,col());full(item,one(app.name,14.4f,INK,true));full(item,one(app.pkg,10.5f,MUTE,false));
                Switch b=fit(r,new Switch(this));b.setChecked(checked.contains(app.pkg));b.setContentDescription(app.name);
                b.setOnCheckedChangeListener((button,yes)->{
                    if(yes)checked.add(app.pkg);else checked.remove(app.pkg);
                    count.setText(checked.size()+"개 선택");
                });press(r,b::toggle);n++;
            }
            if(n==0)message(rows,"표시할 앱이 없어요. 설치된 앱 이름을 검색해 보세요.");
        };
        display.run();watch(filter,v->{appFilter=v;display.run();});space(choice,10);
        full(choice,button("선택한 앱 적용",false,apply));
        space(choice,10);message(choice,"목록에 없다면 위 검색창에서 앱 이름을 입력하세요. 월렛과 카드사의 알림을 함께 켜면 같은 결제가 두 번 들어올 수 있어요.");
    }
    void parseTest(){
        layout("알림 인식 테스트",true,-1);LinearLayout p=card(first);heading(p,"알림 문구",null);
        space(p,10);message(p,"개인정보를 가린 알림 형식으로 확인하세요. 이 화면에서는 거래가 저장되지 않아요.");
        space(p,12);EditText field=field(testText,"알림 문구 입력",false);field.setSingleLine(false);
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);field.setMinLines(3);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(600)});full(p,field);space(p,12);
        String[] example={"삼성카드(1234) 승인\n5,200원 일시불 12/20 17:42\n모퉁이커피\n누적 120,000원",
            "우리은행 입금 80,000원\n김하늘\n잔액 1,234,500원","신한은행 출금 45,000원\n한강주유소\n잔액 2,000,000원","신한카드 승인 21,000원 네이버페이","KB국민카드 승인 취소 12,000원 소담식당","[Web발신]\n삼성카드 승인\n300,000원 무이자 3개월 할부\n12/10 15:20 한빛전자"};
        String[] titles={"카드 승인","계좌 입금","계좌 출금","미분류 결제","결제 취소","할부 승인"};
        for(int j=0;j<example.length;j++){
            int i=j;TextView t=full(p,one(titles[j]+" 예시   〉",14,SUB,true));t.setMinHeight(dp(42));press(t,()->{field.setText(example[i]);field.setSelection(field.length());hide();});
        }
        LinearLayout result=card(second);Runnable test=()->{
            result.removeAllViews();heading(result,"인식 결과",null);space(result,10);
            NoticeParser.Parsed parsed=NoticeParser.parse("",testText,"예시",System.currentTimeMillis());
            if(parsed==null){message(result,testText.isEmpty()?"예시를 누르거나 문구를 입력해 주세요.":"거래가 분명하지 않아 기록하지 않아요.");return;}
            Entry e=parsed.entry;meta(result,"종류",KIND[e.kind],INK);meta(result,"금액",won(e.amount),INK);meta(result,"사용처",e.name,INK);meta(result,"카테고리",e.category,INK);
            if(!e.issuerHint.isEmpty())meta(result,"카드사",e.issuerHint,INK);
            if(!e.cardTail.isEmpty())meta(result,"카드 표시",e.cardTail,GREEN);
            if(e.kind==SPEND)meta(result,"결제 방식",Installments.note(e),GREEN);
        };watch(field,v->{testText=v;test.run();});test.run();
    }
    Span exportSpan;
    void export(){
        exportSpan=period;
        new AlertDialog.Builder(this).setTitle("거래를 CSV로 내보낼까요?").setMessage(period.title()+" 원거래와 메모를 평문 파일에 저장해요. 거래의 결제일, 할인과 중도상환 기록을 포함해요. 등록한 카드 목록과 설정은 ‘백업 및 복원’에서 저장하세요.")
             .setNegativeButton("취소",null).setPositiveButton("저장 위치 선택",(d,i)->{
                try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/csv").putExtra(Intent.EXTRA_TITLE,"BudgetMate-"+exportSpan.monthKey()+".csv"),208);}
                catch(ActivityNotFoundException e){toast("파일 저장 앱을 찾지 못했어요.");}
             }).show();
    }
    String csv(String v){
        String s=v.replace("\r"," ").replace("\n"," ").replace("\t"," ");
        if(s.trim().matches("^[=+@-].*"))s="'"+s;
        return "\""+s.replace("\"","\"\"")+"\"";
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
        super.onRequestPermissionsResult(request,names,results);
        if(request==SmsInbox.REQUEST)history.messages.permission(names,results);
    }
    @Override protected void onActivityResult(int req,int code,Intent data){
        super.onActivityResult(req,code,data);
        if(req==LegacySettings.TEXT){backup.legacy.result(code,data);return;}
        if(req==BackupPage.OPEN||req==BackupPage.SAVE){backup.result(req,code,data);return;}
        if(req==HistoryPage.MIGRATE){
            if(page.equals("history")&&code==RESULT_OK&&data!=null)history.restore(data);
            return;
        }
        if(req==HistoryPage.PICK){
            if(page.equals("history")&&code==RESULT_OK&&data!=null)history.read(data.getData());
            return;
        }
        if(req!=208||code!=RESULT_OK||data==null||data.getData()==null)return;
        if(exportSpan==null){toast("저장할 기간을 다시 선택해 주세요.");return;}
        try(OutputStream stream=getContentResolver().openOutputStream(data.getData(),"wt");Writer writer=new OutputStreamWriter(stream,"UTF-8")){
            writeCsv(writer,exportSpan);
            writer.flush();toast("CSV 파일을 저장했어요.");
        }catch(IOException|RuntimeException ex){toast("저장 위치를 확인한 뒤 다시 시도해 주세요.");}
    }
    void writeCsv(Writer writer,Span span)throws IOException{
        writer.write("\ufeff날짜,시간,종류,금액(원),사용처,카테고리,결제수단,메모,할부개월,연이율(%),시작회차,중도상환기록,카드결제일,이용마감일,첫결제일,청구할인액,청구할인율,할인한도,예산반영\r\n");
        for(Entry e:db.raw(span))writer.write(e.date()+","+e.time().format(DATES.time)+","+KIND[e.exportKind()]+","+e.amount+","+csv(e.name)+","+csv(e.category)+","+csv(e.source)+","+csv(e.memo)+","+(e.months==0?"확인필요":""+e.months)+","+Installments.percent(e.rate)+","+e.first+","+csv(Repayments.encode(e.advances))+","+
            (e.payDay==0?"":e.payDay)+","+(e.closeDay==0?"":e.closeDay)+","+(e.firstBill==0?"":LocalDate.ofEpochDay(e.firstBill))+","+
            (e.discountType==Billing.FIXED?e.discountValue:"")+","+(e.discountType==Billing.RATE?Installments.percent((int)e.discountValue):"")+","+
            (e.discountCap>0?e.discountCap:"")+","+(e.budgetIncome()?"1":"0")+"\r\n");
    }
}
