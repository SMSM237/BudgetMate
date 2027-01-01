package kr.smsm.budgetmateplus;

import java.io.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import android.widget.ListView;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.AppTest.*;
import static kr.smsm.budgetmateplus.PaymentTest.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PaydayTest {
    ActivityController<MainActivity> ctl;
    MainActivity a;
    final Span dec=month(YearMonth.of(2026,12),1),jan=month(YearMonth.of(2027,1),1);
    @Before public void open(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();clean(a);
        a.db.getWritableDatabase().delete("card_schedule",null,null);
        a.today=LocalDate.of(2027,1,23);a.anchor=a.today;a.refresh();
    }
    @After public void close(){
        clean(a);a.db.getWritableDatabase().delete("card_schedule",null,null);ctl.pause().stop().destroy();
    }
    void mode(int salary,boolean on){
        if(on&&!a.db.cards().containsKey("신한카드"))a.db.saveCard(new Billing.Card("신한카드",14,31),null);
        a.db.savePayday(on?salary:0,on?"신한카드":"",false,true);a.refresh();
    }
    void choose(int index){
        ListView list=ShadowAlertDialog.getLatestAlertDialog().getListView();
        list.performItemClick(list.getAdapter().getView(index,null,list),index,index);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    Entry card(String issuer,int payment,long amount){
        Billing.Card c=new Billing.Card(issuer,payment,31);a.db.saveCard(c,null);
        Entry e=purchase(at(2026,12,10),amount,1);e.source=issuer;
        Billing.defaults(e,a.db.cards());a.db.save(e,false);return e;
    }
    long spent(Span span){return new Summary(a.db.list(span)).spent;}

    @Test public void existingSchedulesSplitOneStatementWithoutMovingApprovals(){
        mode(21,false);
        Entry before=card("신한카드",20,90000),same=card("삼성카드",21,100000),after=card("현대카드",25,200000);
        before.discountType=Billing.FIXED;before.discountValue=10000;a.db.save(before,false);
        assertEquals(380000,spent(dec));assertEquals(0,spent(jan));
        mode(21,true);
        assertEquals(80000,spent(dec));assertEquals(300000,spent(jan));
        assertEquals(380000,new Summary(a.db.statement(YearMonth.of(2027,1))).spent);
        assertEquals(380000,new Summary(a.db.byUse(day(before.date()))).spent);
        assertEquals(3,a.db.raw(dec).size());assertTrue(a.db.raw(jan).isEmpty());
        Entry row=a.db.list(jan).get(1);
        assertEquals(same.id,row.id);assertEquals(same.at,row.original().at);
        assertEquals(at(2027,1,21),row.at);assertEquals(row.at,row.billAt);
        assertEquals(90000,a.db.list(dec).get(0).original().amount);
        mode(25,true);assertEquals(180000,spent(dec));assertEquals(200000,spent(jan));
        assertEquals(1,a.start);assertEquals(25,a.db.salaryDay());
        mode(21,false);assertEquals(380000,spent(dec));assertEquals(0,spent(jan));
        assertEquals(after.at,a.db.find(after.id).at);
    }
    @Test public void mainAndSubOnPaydayMoveExactlyOnceWithoutMovingTheStart(){
        a.pref.edit().putInt("start",5).commit();mode(21,true);
        Span previous=month(YearMonth.of(2026,12),5),current=month(YearMonth.of(2027,1),5);
        Entry e=card("신한카드",14,100000);
        e.at=at(2026,12,20);a.db.save(e,false);
        assertEquals(100000,spent(previous));assertEquals(0,spent(current));
        e.at=at(2026,12,21);a.db.save(e,false);
        Entry sub=card("현대카드",25,300000);sub.at=at(2026,12,21);a.db.save(sub,false);
        add(a,"집세",45000,"주거·통신","은행",SPEND,12,23,33);
        assertEquals(45000,spent(previous));assertEquals(400000,spent(current));
        assertEquals(0,sum(a.db,2027,2,5));
        assertEquals(5,a.start);assertEquals(21,a.db.salaryDay());assertEquals(e.at,a.db.find(e.id).at);
        a.db.savePayday(21,"신한카드",false,false);
        assertEquals(145000,spent(previous));assertEquals(300000,spent(current));
        a.db.savePayday(21,"현대카드",true,false);
        assertEquals(345000,spent(previous));assertEquals(100000,spent(current));
        a.db.removeCard("현대카드");assertFalse(a.db.byPayday());assertEquals(445000,spent(previous));
    }
    @Test public void cutoffOverrideAndNonCardRowsUseTheirOwnDates(){
        mode(21,true);
        Entry early=purchase(at(2027,1,8),20000,1);early.payDay=22;early.closeDay=8;a.db.save(early,false);
        Entry late=purchase(at(2027,1,9),30000,1);late.payDay=22;late.closeDay=8;a.db.save(late,false);
        assertEquals(20000,spent(jan));assertEquals(30000,sum(a.db,2027,2,1));
        late.firstBill=LocalDate.of(2027,1,20).toEpochDay();a.db.save(late,false);
        add(a,"꽃집",13000,"생활","현금",SPEND,17,2,28);
        add(a,"서점",4000,"문화","미등록카드",SPEND,10,10,1);
        add(a,"월급",2100000,SALARY,"한빛은행",INCOME,13,23,2);
        add(a,"적금",300000,"저축","한빛은행",SAVING,14,15,2);
        add(a,"카드 대금",20000,"이체","한빛은행",MOVE,15,0,1);
        assertEquals(13000,spent(dec));assertEquals(54000,spent(jan));assertEquals(0,sum(a.db,2027,2,1));
        Summary s=new Summary(a.db.list(jan),a.today);assertEquals(2100000,s.salary);
        assertEquals(300000,s.savings);assertEquals(946000,s.remaining(1000000));
    }
    @Test public void installmentsCreditsAndEarlyPayoffKeepTheActualSchedule(){
        mode(21,true);
        Entry plan=purchase(at(2026,12,24),300000,3);plan.payDay=25;plan.closeDay=31;
        plan.discountType=Billing.RATE;plan.discountValue=300;a.db.save(plan,false);
        assertEquals(0,spent(dec));assertEquals(91000,spent(jan));assertEquals(100000,sum(a.db,2027,2,1));
        assertEquals(100000,sum(a.db,2027,3,1));
        plan.advances=Collections.singletonList(Repayments.Advance.includingFirst(LocalDate.of(2027,1,19),140000,0,false));
        a.db.save(plan,false);
        assertEquals(0,spent(dec));assertEquals(140000,spent(jan));
        assertEquals(151000,sum(a.db,2027,2,1)+sum(a.db,2027,3,1));
        assertTrue(a.db.statement(YearMonth.of(2027,1)).isEmpty());
        assertEquals(Repayments.EARLY,a.db.list(jan).get(0).part);
    }
    @Test public void cancellationBeforeTheBillLeavesNoPhantomCredit(){
        mode(21,true);
        Entry e=card("삼성카드",25,80000);e.discountType=Billing.FIXED;e.discountValue=5000;a.db.save(e,false);
        Entry refund=purchase(at(2027,1,20),80000,1);refund.kind=REFUND;a.db.save(refund,false);
        assertTrue(a.db.list(dec).isEmpty());assertTrue(a.db.list(jan).isEmpty());
        assertTrue(a.db.statement(YearMonth.of(2027,1)).isEmpty());
        refund.at=at(2027,2,23);a.db.save(refund,false);
        assertEquals(75000,spent(jan));assertEquals(-75000,sum(a.db,2027,2,1));
    }
    @Test public void latePaydaysAndShortFebruaryCompareActualDates(){
        for(int year:new int[]{2027,2028}){
            YearMonth feb=YearMonth.of(year,2);LocalDate last=feb.atEndOfMonth();
            for(int day:new int[]{29,30,31}){
                Entry plan=purchase(at(year,1,12),120000,3);plan.payDay=31;plan.closeDay=31;
                CardBudget rule=new CardBudget(day,new Billing.Card("신한카드",14,31),false,true);
                List<Entry> input=Collections.singletonList(plan);
                assertEquals(last,Billing.first(plan));assertEquals(last,cycle(last,day).from);
                assertTrue(Installments.project(input,month(feb.minusMonths(1),1),1,rule).isEmpty());
                for(int i=0;i<3;i++){
                    List<Entry> rows=Installments.project(input,month(feb.plusMonths(i),1),1,rule);
                    assertEquals(1,rows.size());assertEquals(i+1,rows.get(0).part);
                    assertEquals(40000,rows.get(0).amount);
                }
            }
        }
    }
    @Test public void widgetAndSearchUseSameMonthlyBasisAndKeepDailyResults(){
        LocalDate today=LocalDate.now();mode(21,true);Span active=cycle(today,1);
        Entry e=purchase(epoch(active.from.minusDays(4)),45200,1);e.firstBill=active.from.toEpochDay();a.db.save(e,false);
        Entry next=purchase(epoch(active.from),27000,1);next.firstBill=active.to.plusDays(24).toEpochDay();a.db.save(next,false);
        assertEquals(45200,BudgetWidget.Data.current(a).spent);
        for(String q:new String[]{"이번 달 지출","지난달 지출","지지난달 지출","식비"})
            assertTrue(q,LocalAI.query(q,today,1,active).budgetPeriod);
        for(String q:new String[]{"오늘 지출","이번 주 지출","1월 21일 지출","전체 기간 지출"})
            assertFalse(q,LocalAI.query(q,today,1,active).budgetPeriod);
        mode(21,false);assertEquals(27000,BudgetWidget.Data.current(a).spent);
    }
    @Test public void settingsPreviewCancelSaveAndReturnToUse()throws Exception{
        card("신한카드",20,80000);card("삼성카드",21,140000);card("현대카드",25,280000);
        add(a,"모퉁이커피",5200,"카페","현금",SPEND,10,25,0);
        add(a,"급여",3000000,SALARY,"한빛은행",INCOME,9,10,2);
        a.db.setLimit(dec,1500000);a.tab(0);
        tap(a,"설정");tap(a,"월급일과 카드 이월");tap(a,"월급일 기준");tap(a,"메인 카드 선택");choose(0);
        assertFalse(a.db.byPayday());assertEquals(1,a.start);a.back();
        tap(a,"월급일과 카드 이월");assertFalse(a.payday.enabled);tap(a,"월급일 기준");
        tap(a,"메인 카드 선택");choose(0);assertEquals("신한카드",a.payday.main);
        tap(a,"21일  〉");choose(20);assertEquals(21,a.payday.day);
        tap(a,"월급일 당일부터 쓴 금액도 이월");assertFalse(a.payday.fromPayday);
        tap(a,"월급일 당일부터 쓴 금액도 이월");assertTrue(a.payday.fromPayday);
        a.payday.example=LocalDate.of(2026,12,10);a.show();
        assertNotNull(find(a.root,"1월 20일 납부 예정"));assertNotNull(find(a.root,"1월 21일 납부 예정"));
        assertNotNull(find(a.root,"2026년 12월 예산"));assertNotNull(find(a.root,"2027년 1월 예산"));
        render(a,false,"paydayCover");render(a,true,"paydayWide");
        tap(a,"설정 저장");assertEquals(1,a.start);assertTrue(a.db.byPayday());assertEquals(21,a.db.salaryDay());
        assertEquals(425200,spent(a.period));assertEquals(5200,new Summary(a.db.byUse(a.period)).spent);
        a.tab(0);assertNotNull(find(a.root,"모퉁이커피"));assertNotNull(find(a.root,"425,200원 사용"));
        render(a,true,"paydayHome");tap(a,"최근 내역");assertTrue(a.listByUse);assertNull(find(a.root,"한빛전자"));
        tap(a,"월 예산 · 이월 반영");assertNotNull(find(a.root,"한빛전자"));
        tap(a,"카드 청구");assertNotNull(find(a.root,"2026년 12월 예산에 반영"));assertNotNull(find(a.root,"2027년 1월 예산에 반영"));
        assertNotNull(find(a.root,"420,000원"));render(a,true,"paydayStatement");
        a.tab(2);assertNotNull(find(a.root,"425,200원"));assertNotNull(find(a.root,"14.2%"));
        assertNotNull(find(a.root,"지출 중 전월 이월액"));assertNotNull(find(a.root,"420,000원"));
        tap(a,"일간");assertNotNull(find(a.root,"5,200원"));tap(a,"5,200원");
        assertTrue(a.groupByUse);assertNotNull(find(a.root,"모퉁이커피"));
        a.tab(0);a.startPicker();tap(a,"5");tap(a,"매월 5일로 저장");
        assertEquals(21,a.db.salaryDay());assertEquals(5,a.start);
        a.payday.open();assertTrue(a.payday.enabled);tap(a,"사용일 기준");tap(a,"설정 저장");
        assertFalse(a.db.byPayday());assertEquals(5,a.start);assertEquals(5200,spent(a.period));
    }
    @Test public void oldBackupRestoresUseAndNewBackupKeepsPayday()throws Exception{
        // Synthetic .bmb written by 0.8.4, one fictional purchase, no user data.
        byte[] v3=Base64.getDecoder().decode("Qk1CA9S6fiFh2QJMF+/ebLSgMTH6DNjS94D0iGh4Oa38LLe1CW0OJ5iq4+U1BYebg7OYSxavsWqknO3OwFSf81mH8QnoiyUAXWuKhiwl8rkmCCefNzyaEFyC/rQqqSDojgnoC5eoIZAvipq0c1mcfGYJjwOatvgD2WpZwZkgi1PWZiyZcpJ1/Fr+6XS5G4vCB8yOg3z4wJo+2v/IivRehhHQ0bPGDbph8fmjTWpDCBK8I421QI+RpsNO/1fjwEkU3ymvkr8Af1EKZgyVdyf9XB28VT0at0Ir6HuLneDs+Vclo2PDylkCAX/CD8hGcKleTmojGbBnH0lWsvpWr7Iz4u0hnggdEdI0YzmjQ55cJ9M4BQev6CBC7ZlTCdG6dnitxAVwiezc1wr/HPctgBCJV2V9pL3y+Hkze8WxN1X4faTvtqWTJcjyMzuRIJFYMOAJW1As2dfVmD6Cm9MwwM6tvgIXIC1SXQxwUzkU3ALxeeo+QLCiyZbbbG7zz8hLrFcrD4PY8+0=");
        char[] sample="sample84".toCharArray();mode(14,true);
        LedgerBackup.Preview old=LedgerBackup.preview(a.db,new ByteArrayInputStream(v3),sample);
        assertTrue(old.hasCardState);assertFalse(old.hasPayday);assertEquals(0,old.options.salaryDay);
        LedgerBackup.apply(a.db,old,false);a.refresh();
        assertFalse(a.db.byPayday());assertEquals(21,a.start);assertEquals(34000,sum(a.db,2026,12,21));
        assertEquals(1,a.db.cards().size());assertTrue(MoneyListener.sources(a).contains("example.card"));
        mode(20,true);a.db.savePayday(20,"신한카드",true,false);ByteArrayOutputStream bytes=new ByteArrayOutputStream();LedgerBackup.export(a.db,bytes,sample);
        mode(17,false);
        LedgerBackup.Preview plan=LedgerBackup.preview(a.db,new ByteArrayInputStream(bytes.toByteArray()),sample);
        assertEquals(20,plan.options.salaryDay);LedgerBackup.apply(a.db,plan,true);a.refresh();
        assertTrue(a.db.byPayday());assertEquals(21,a.start);assertEquals(20,a.db.salaryDay());
        assertEquals("신한카드",a.db.mainCard());assertTrue(a.db.cardBudget().alwaysDefer);assertFalse(a.db.cardBudget().fromPayday);
        assertEquals(34000,sum(a.db,2027,1,21));assertEquals(0,sum(a.db,2026,12,21));
    }
}
