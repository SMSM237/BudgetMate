package kr.smsm.budgetmateplus;

import android.database.sqlite.SQLiteDatabase;
import android.widget.*;
import java.io.StringWriter;
import java.time.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
import static kr.smsm.budgetmateplus.AppTest.*;
import static kr.smsm.budgetmateplus.Ledger.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class IncreaseTest {
    MainActivity a;
    ActivityController<MainActivity> ctl;
    @Before public void open(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();clean(a);
        a.today=LocalDate.of(2026,12,22);a.anchor=a.today;a.refresh();
        a.db.setLimit(a.period,1500000);a.tab(0);
    }
    @After public void close(){clean(a);ctl.pause().stop().destroy();}
    void reopen(){a.db.close();Book.single=null;a.db=Book.open(a);a.tab(0);}
    Summary summary(){return new Summary(a.db.list(a.period),a.today);}
    @Test public void oneTimeNoIncomeAndNoCarry()throws Exception{
        add(a,"집세",910000,"주거·통신","한빛은행",SPEND,10,0,11);
        add(a,"겨울 여행",590000,"여행","한빛카드",SPEND,18,5,3);
        add(a,"모퉁이커피",5000,"카페","한빛카드",SPEND,12,30,0);
        a.tab(0);tap(a,"이번 달만 증액");assertEquals(0,a.increaseDraft);
        tap(a,"+10만 원");tap(a,"+5만 원");
        assertNotNull(find(a.root,"1,650,000원"));assertNotNull(find(a.root,"145,000원"));
        assertEquals(1500000,a.db.allowance(a.period));
        render(a,false,"increasePhone");render(a,true,"increaseWide");
        tap(a,"증액 저장");reopen();
        assertNotNull(find(a.root,"예산 1,650,000원"));assertEquals(1500000,a.limit);
        assertEquals(0,summary().income);assertEquals(0,summary().extra);assertEquals(3,summary().items.size());
        assertEquals(1505000,summary().spent);assertEquals(0,summary().savings);
        assertEquals(150000,a.db.increase(a.period));assertEquals(1500000,a.db.allowance(cycle(a.period.to,a.start)));
        render(a,false,"increasedHome");render(a,true,"increasedWide");
        a.tab(2);assertNotNull(find(a.root,"일회성 증액"));assertNotNull(find(a.root,"1,650,000원"));
        a.shift(1);assertNull(find(a.root,"일회성 증액"));
        a.selectedMonth=YearMonth.of(2027,1);a.tab(0);assertNotNull(find(a.root,"예산 1,500,000원"));
    }
    @Test public void editRepeatCancelAndBack(){
        a.openBudget();tap(a,"이번 달만 증액");tap(a,"+10만 원");tap(a,"증액분 입력");
        tap(a,"+1만 원");tap(a,"+1천 원");tap(a,"입력 완료");
        assertEquals(111000,a.increaseDraft);tap(a,"증액 저장");
        tap(a,"이번 달만 증액");assertEquals(111000,a.increaseDraft);tap(a,"증액 저장");
        assertEquals(111000,a.db.increase(a.period));
        tap(a,"이번 달만 증액");tap(a,"+5만 원");tap(a,"증액 저장");assertEquals(161000,a.db.increase(a.period));
        tap(a,"이번 달만 증액");tap(a,"처음부터 입력");for(String n:new String[]{"7","3","0","00"})tap(a,n);
        tap(a,"입력 완료");tap(a,"증액 저장");assertEquals(73000,a.db.increase(a.period));
        tap(a,"이번 달만 증액");tap(a,"증액 지우기");a.back();assertEquals(73000,a.db.increase(a.period));
        tap(a,"이번 달만 증액");tap(a,"증액 지우기");tap(a,"증액 취소");
        assertEquals(0,a.db.increase(a.period));assertEquals(1500000,a.db.allowance(a.period));
    }
    @Test public void bothDraftsAndSelectedIncomeRemainIndependent()throws Exception{
        Entry e=new Entry();e.at=epoch(a.today);e.kind=INCOME;e.name="판매 대금";e.amount=80000;e.addToBudget=true;e.category="수입";
        a.db.save(e,false);a.tab(0);StringWriter before=new StringWriter();a.writeCsv(before,a.period);
        a.openBudget();tap(a,"+10만 원");tap(a,"이번 달만 증액");tap(a,"+5만 원");
        tap(a,"기본 월 예산");assertEquals(1600000,a.budgetDraft);assertEquals(50000,a.increaseDraft);
        assertNotNull(find(a.root,"1,730,000원"));tap(a,"두 항목 저장");
        assertEquals(1600000,a.db.limit(a.period));assertEquals(1600000,a.db.allowance(cycle(a.period.to,1)));
        assertEquals(80000,summary().income);assertEquals(0,summary().salary);
        assertNotNull(find(a.root,"예산 1,730,000원"));tap(a,"이번 달 수입");
        assertNotNull(find(a.root,"+50,000원"));assertNotNull(find(a.root,"1,730,000원"));
        StringWriter after=new StringWriter();a.writeCsv(after,a.period);assertEquals(before.toString(),after.toString());
        assertTrue(a.db.setBudgetIncome(e,false));a.tab(0);assertNotNull(find(a.root,"예산 1,650,000원"));
        a.db.remove(e.id);assertEquals(50000,a.db.increase(a.period));assertEquals(0,summary().income);
    }
    @Test public void widgetRestartAndRollOver(){
        a.today=LocalDate.now();a.refresh();a.db.setLimit(a.period,700000);
        a.db.saveBudget(a.period,a.today,700000,55000);reopen();
        assertEquals(755000,BudgetWidget.Data.current(a).limit);assertEquals(0,BudgetWidget.Data.current(a).spent);
        a.selectedMonth=YearMonth.from(a.period.to);a.tab(0);
        tap(a,"이 기간만 증액");tap(a,"+5만 원");tap(a,"증액 저장");
        assertEquals(750000,a.db.allowance(a.period));assertEquals(755000,BudgetWidget.Data.current(a).limit);
        assertEquals(700000,a.db.allowance(cycle(a.period.to,a.start)));
        a.db.setLimit(a.current,800000);assertEquals(850000,a.db.allowance(a.period));
    }
    @Test public void startDayAndYearBoundary(){
        a.openBudget(true);tap(a,"+100만 원");tap(a,"증액 저장");
        a.startPicker();tap(a,"25");tap(a,"매월 25일로 저장");
        assertEquals(LocalDate.of(2026,11,25),a.period.from);assertEquals(2500000,a.db.allowance(a.period));
        Span next=cycle(a.period.to,25);
        assertEquals(1500000,a.db.allowance(next));
        a.db.saveBudget(next,LocalDate.of(2027,1,10),1500000,80000);
        assertEquals(1580000,a.db.allowance(cycle(LocalDate.of(2027,1,24),25)));
        assertEquals(1500000,a.db.allowance(cycle(LocalDate.of(2027,1,25),25)));
        assertEquals(1500000,a.db.allowance(cycle(LocalDate.of(2027,12,25),25)));
    }
    @Test public void noMonthlyBudgetAndLeapMonth(){
        clean(a);a.today=LocalDate.of(2028,2,29);a.pref.edit().putInt("start",31).commit();a.tab(0);
        tap(a,"이번 달만 증액");tap(a,"+10만 원");tap(a,"증액 저장");
        assertEquals(0,a.db.limit(a.period));assertEquals(100000,a.db.allowance(a.period));
        assertEquals(100000,a.db.allowance(cycle(LocalDate.of(2028,3,30),31)));
        assertEquals(0,a.db.allowance(cycle(LocalDate.of(2028,3,31),31)));
        tap(a,"이번 달만 증액");tap(a,"증액 지우기");tap(a,"증액 취소");
        assertEquals(0,a.db.allowance(a.period));assertTrue(a.db.raw(a.period).isEmpty());
    }
    @Test public void migrate064AndAddOnce()throws Exception{
        String csv="\ufeff날짜,시간,종류,금액(원),사용처,카테고리,결제수단,메모,할부개월,연이율(%),시작회차,중도상환기록,카드결제일,이용마감일,첫결제일,청구할인액,청구할인율,할인한도,예산반영\r\n"+
            "2026-12-03,09:00,수입,3000000,한빛기획,월급,한빛은행,,1,0%,1,,,,,,,,0\r\n"+
            "2026-12-06,08:00,저축,900000,예시 적금,저축,한빛은행,,1,0%,1,,,,,,,,0\r\n"+
            "2026-12-08,10:00,수입,50000,중고 판매,수입,한빛은행,,1,0%,1,,,,,,,,1\r\n"+
            "2026-12-21,11:00,지출,200000,전자상가,쇼핑,한빛카드,,1,0%,1,,14,31,,10000,,,0\r\n";
        android.net.Uri input=android.net.Uri.parse("content://example/ledger-064.csv");
        Shadows.shadowOf(a.getContentResolver()).registerInputStream(input,HistoryTest.input(csv));
        a.go("settings");tap(a,"이전 내역 가져오기");tap(a,"이전 버전 CSV 옮기기");
        a.onActivityResult(HistoryPage.MIGRATE,android.app.Activity.RESULT_OK,new android.content.Intent().setData(input));
        HistoryTest.waitForPage();assertNotNull(a.history.error,a.history.plan);assertEquals(4,a.history.plan.chosen().size());
        tap(a,"4건 저장");HistoryTest.waitForPage();a.tab(0);
        tap(a,"이번 달만 증액");tap(a,"+10만 원");tap(a,"증액 저장");
        assertEquals(3000000,summary().salary);assertEquals(900000,summary().savings);assertEquals(50000,summary().extra);
        assertEquals(190000,summary().spent);assertNotNull(find(a.root,"예산 1,650,000원"));
        assertEquals(190000,new Summary(a.db.statement(YearMonth.of(2027,1))).spent);
        assertEquals(0,new Summary(a.db.list(cycle(a.period.to,1))).spent);
    }
    @Test public void existingBudgetUnaffectedBySchemaUpgrade(){
        add(a,"서점",20500,"교육","한빛카드",SPEND,10,30,1);
        SQLiteDatabase db=a.db.getWritableDatabase();db.execSQL("DROP TABLE budget_increase");db.setVersion(6);
        reopen();assertEquals(10,a.db.getReadableDatabase().getVersion());
        assertEquals(0,a.db.increase(a.period));assertEquals(1500000,a.db.allowance(a.period));assertEquals(20500,summary().spent);
        for(long invalid:new long[]{-1,MAX+1}){
            try{a.db.saveBudget(a.period,a.today,1000000,invalid);fail();}catch(IllegalArgumentException expected){}
        }
        assertEquals(1500000,a.db.allowance(a.period));assertEquals(0,a.db.increase(a.period));
    }
}
