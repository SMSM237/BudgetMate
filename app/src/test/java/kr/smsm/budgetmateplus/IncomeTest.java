package kr.smsm.budgetmateplus;
import android.app.*;
import android.database.sqlite.SQLiteDatabase;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.AppTest.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class IncomeTest {
    ActivityController<MainActivity> ctl;
    MainActivity a;
    @Before public void launch(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();clean(a);
        a.today=LocalDate.of(2026,12,22);a.anchor=a.today;a.refresh();a.db.setLimit(a.period,1500000);
    }
    @After public void finish(){clean(a);ctl.pause().stop().destroy();}
    Entry put(int type,String name,long amount,int ago,boolean extra){
        Entry e=new Entry();e.name=name;e.source="한빛은행";e.kind=type;e.category=type==SPEND?"생활":KIND[type];
        e.amount=amount;e.at=epoch(a.today.minusDays(ago))+13*3600000;
        e.addToBudget=extra;a.db.save(e,false);return e;
    }
    Summary sum(){return new Summary(a.db.list(a.period),a.today);}
    Entry pay(){
        Entry e=put(INCOME,"한빛기획",3000000,12,false);e.setIncomeType(1);
        a.db.save(e,false);return e;
    }
    @Test public void selectedIncomeOnly()throws Exception{
        Entry income=put(INCOME,"벼룩시장",120000,2,false);
        Entry salary=pay();put(INCOME,"용돈",40000,1,false);
        put(SPEND,"생활비",1540000,3,false);a.tab(0);
        assertEquals(-40000,sum().remaining(a.limit));
        tap(a,"수입을 예산에 더하기");((Switch)find(a.root,"벼룩시장 120,000원 예산 반영")).performClick();
        assertEquals(80000,sum().remaining(a.limit));
        assertEquals(1500000,a.db.limit(a.period));assertEquals(3160000,sum().income);
        assertFalse(a.db.setBudgetIncome(salary,true));
        assertNull(find(a.root,"한빛기획 3,000,000원 예산 반영"));
        ((Switch)find(a.root,"벼룩시장 120,000원 예산 반영")).performClick();
        assertEquals(-40000,sum().remaining(a.limit));
        a.begin(a.db.find(income.id));tap(a,"이 기간 예산에 더하기");tap(a,"변경 저장");
        assertEquals(120000,sum().extra);a.tab(0);
        assertNotNull(find(a.root,"예산 1,620,000원"));
        a.openBudget();assertEquals(1500000,a.budgetDraft);tap(a,"+5만 원");
        assertNotNull(find(a.root,"1,670,000원"));tap(a,"예산 저장");
        assertEquals(1550000,a.db.limit(cycle(a.period.to,a.start)));
        assertEquals(0,new Summary(a.db.list(cycle(a.period.to,a.start))).extra);
        Entry changed=a.db.find(income.id);changed.amount=140000;a.db.save(changed,false);
        assertEquals(140000,sum().extra);assertFalse(a.db.setBudgetIncome(income,false));
        a.db.remove(income.id);assertEquals(0,sum().extra);
    }
    @Test public void directSalarySavingsAndAnalysis()throws Exception{
        tap(a,"거래 추가");tap(a,"수입");tap(a,"이 기간 예산에 더하기");
        a.edit.at=epoch(a.today.minusDays(12))+9*3600000;a.edit.amount=3000000;a.edit.name="한빛기획";tap(a,"월급");
        assertFalse(a.edit.addToBudget);tap(a,"거래 저장");assertEquals(3000000,sum().salary);
        tap(a,"거래 추가");tap(a,"저축");a.edit.at=epoch(a.today.minusDays(11))+11*3600000;a.edit.amount=900000;a.edit.name="여행 적금";tap(a,"거래 저장");
        put(INCOME,"중고 판매",100000,1,true);
        add(a,"주거비",550000,"주거·통신","한빛은행",SPEND,9,0,18);
        add(a,"모임 식사",175000,"식비","한빛카드",SPEND,18,22,15);
        add(a,"기차표",98000,"교통","한빛카드",SPEND,10,17,12);
        add(a,"겨울 코트",150000,"쇼핑","한빛카드",SPEND,15,7,9);
        add(a,"주말 장보기",142000,"생활","한빛카드",SPEND,11,2,6);
        add(a,"생활용품 반품",20000,"생활","한빛카드",REFUND,16,3,5);
        add(a,"한강주유소",58000,"교통","한빛카드",SPEND,16,39,3);
        add(a,"소담식당",41800,"식비","한빛카드",SPEND,13,1,1);
        add(a,"모퉁이커피",5200,"카페","한빛카드",SPEND,11,15,0);
        assertEquals(1200000,sum().spent);assertEquals(900000,sum().savings);
        assertEquals(3100000,sum().income);assertEquals(400000,sum().remaining(a.limit));
        a.tab(0);render(a,false,"incomeHome");tap(a,"이번 달 수입");render(a,false,"incomeChoice");
        a.tab(2);assertNotNull(find(a.root,"30%"));assertNotNull(find(a.root,"40%"));
        assertNotNull(find(a.root,"900,000원"));
        render(a,true,"payStats");render(a,false,"payStatsPhone");
        tap(a,"저축");assertNotNull(find(a.root,"여행 적금"));assertNull(find(a.root,"주거비"));
        a.tab(1);tap(a,"수입");tap(a,"중고 판매");render(a,true,"incomeEditWide");
        tap(a,"저축");tap(a,"변경 저장");
        assertEquals(0,sum().extra);assertEquals(1000000,sum().savings);
        assertEquals(1,LocalAI.query("이번 달 월급",a.today,1,a.period).filter(sum().items).size());
        assertEquals(2,LocalAI.query("이번 달 저축 얼마야",a.today,1,a.period).filter(sum().items).size());
    }
    @Test public void salaryDrillDownAndTransferGuard(){
        Entry salary=pay();put(INCOME,"중고 판매",100000,2,true);
        Entry future=put(INCOME,"다음 주 월급",250000,-1,false);future.setIncomeType(1);a.db.save(future,false);
        Entry out=ExtrasTest.bank(true,"신한은행","급한 송금",salary.at+1000);
        out.amount=salary.amount;a.db.save(out,false);
        assertTrue(a.db.candidates(a.period).isEmpty());
        a.tab(2);tap(a,"월급 합계");
        assertNotNull(find(a.root,"한빛기획"));assertNull(find(a.root,"중고 판매"));
        assertNull(find(a.root,"다음 주 월급"));assertNull(find(a.root,"기본 월 예산"));
        tap(a,"거래 추가");assertTrue(a.edit.salary());assertFalse(a.edit.canAdd());
    }
    @Test public void savingsFromAnotherSourceIsReviewed(){
        Entry saved=put(SAVING,"여행 통장",80000,5,false);
        Entry candidate=new Entry(saved);candidate.kind=INCOME;candidate.id=0;
        History.Index imported=new History.Index(Collections.singletonList(saved));
        assertTrue(imported.possible(candidate));
        candidate.kind=SPEND;assertTrue(imported.possible(candidate));
        candidate.at+=86400000;assertFalse(imported.possible(candidate));
    }
    @Test public void customCycleAndFuture()throws Exception{
        a.pref.edit().putInt("start",25).commit();a.refresh();a.db.setLimit(a.period,700000);
        Entry e=put(INCOME,"정산",70000,3,true);put(INCOME,"추가 수입",27000,-1,true);
        assertEquals(70000,sum().extra);assertEquals(27000,sum().upcoming);
        assertEquals(97000,new Summary(a.db.list(a.period),a.today.plusDays(1)).extra);
        e.at=epoch(a.period.to);a.db.save(e,false);
        assertEquals(0,sum().extra);Span next=cycle(a.period.to,25);
        assertEquals(70000,new Summary(a.db.list(next),next.from).extra);
        a.pref.edit().putInt("start",1).commit();a.refresh();
        assertEquals(97000,new Summary(a.db.list(a.period),next.from).extra);
        assertEquals("—",sum().wageShare(500));assertEquals(0,sum().savings);
        a.tab(2);assertNotNull(find(a.root,"수입 내역에서 월급 선택"));
        Summary tiny=sum();tiny.salary=300000;assertEquals("150%",tiny.wageShare(450000));
        assertEquals("33.3%",tiny.wageShare(100000));assertEquals("<0.1%",tiny.wageShare(1));
    }
    @Test public void linkedPairIsOneSaving(){
        Entry out=ExtrasTest.bank(true,"신한은행","나의통장",epoch(a.today)+3700000);
        Entry in=ExtrasTest.bank(false,"우리은행","적금통장",out.at+10000);in.addToBudget=true;
        a.db.save(out,false);a.db.save(in,false);
        a.tab(0);tap(a,"내 계좌 이체 후보 1쌍");tap(a,"저축으로 묶기");
        assertEquals(500000,sum().savings);assertEquals(0,sum().income);
        assertEquals(0,sum().spent);assertEquals(0,sum().extra);
        assertFalse(a.db.setBudgetIncome(in,true));
        a.db.unlink(out.id);
        assertEquals(0,sum().savings);assertEquals(500000,sum().income);
        assertEquals(500000,sum().extra);assertEquals(500000,sum().spent);
        assertTrue(a.db.pair(a.db.candidates(a.period).get(0),true,true));
        a.db.remove(out.id);assertEquals(INCOME,a.db.find(in.id).kind);
        assertEquals(0,sum().savings);
    }
    @Test public void backupAndReviewDoNotDoubleCount()throws Exception{
        pay();put(INCOME,"정산",120000,1,true);put(SAVING,"목돈 통장",800000,2,false);
        StringWriter csv=new StringWriter();a.writeCsv(csv,a.period);
        History backup=Statement.read(HistoryTest.input(csv.toString()),a.period);
        assertTrue(backup.backup);assertEquals(0,backup.invalid);
        Summary restored=new Summary(backup.items,a.today);
        assertEquals(120000,restored.extra);assertEquals(3000000,restored.salary);
        assertEquals(800000,restored.savings);
        clean(a);
        History data=Statement.read(HistoryTest.input("거래일자,거래내용,입금액,은행명,예산반영\n2026-12-14,추가 정산,120000,우리은행,1\n"),a.period);
        History.Plan plan=new History.Plan(data,a.db.raw(a.period));assertFalse(plan.chosen().get(0).addToBudget);
        a.history.plan=plan;a.go("history");tap(a,"추가 정산 수입 분류");
        ListView choices=ShadowAlertDialog.getLatestAlertDialog().getListView();
        choices.performItemClick(choices.getAdapter().getView(1,null,choices),1,1);
        assertTrue(plan.chosen().get(0).addToBudget);
        assertEquals(1,a.db.importSelected(plan,plan.chosen()));
        assertEquals(0,a.db.importSelected(plan,plan.chosen()));assertEquals(120000,sum().extra);
    }
    @Test public void notificationRestartAndWidget()throws Exception{
        a.today=LocalDate.now();a.refresh();a.db.setLimit(a.period,800000);
        a.pref.edit().putStringSet("apps",Collections.singleton("bank")).commit();
        String[] raw={"카카오뱅크 입금","30,000원 정산금"};long now=System.currentTimeMillis();
        assertTrue(MoneyListener.process(a,"bank","demo",raw,now));
        assertFalse(MoneyListener.process(a,"bank","demo",raw,now));
        Entry tx=sum().items.get(0);assertEquals(0,sum().extra);
        assertTrue(a.db.setBudgetIncome(tx,true));assertEquals(830000,BudgetWidget.Data.current(a).limit);
        a.db.close();Book.single=null;a.db=Book.open(a);assertTrue(a.db.find(tx.id).budgetIncome());
        assertEquals(830000,BudgetWidget.Data.current(a).limit);
        tx=a.db.find(tx.id);tx.kind=MOVE;a.db.save(tx,false);
        assertEquals(800000,BudgetWidget.Data.current(a).limit);
        tx.kind=INCOME;a.db.save(tx,false);assertFalse(a.db.find(tx.id).addToBudget);
    }
    @Test public void upgradeFrom062(){
        Entry dep=put(INCOME,"정산",375000,4,false);
        put(SPEND,"동네 마트",55000,2,false);
        a.db.saveCard(new Billing.Card("한빛카드",22,9),null);
        // Recreate the v5 layout before income switches and independent budget increases.
        SQLiteDatabase old=a.db.getWritableDatabase();
        old.execSQL("DROP TABLE budget_increase");old.execSQL("ALTER TABLE tx DROP COLUMN budget_income");old.setVersion(5);
        a.db.close();Book.single=null;a.db=Book.open(a);
        assertEquals(10,a.db.getReadableDatabase().getVersion());
        assertEquals(375000,sum().income);assertEquals(55000,sum().spent);
        assertEquals(1500000,a.db.limit(a.period));assertEquals(1,a.db.cards().size());
        assertEquals(0,sum().extra);assertFalse(a.db.find(dep.id).addToBudget);
        assertTrue(a.db.setBudgetIncome(a.db.find(dep.id),true));
        assertEquals(375000,sum().extra);
    }
}
