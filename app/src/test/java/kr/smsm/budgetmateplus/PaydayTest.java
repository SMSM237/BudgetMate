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
        a.db.savePayday(on?salary:0);a.refresh();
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
    @Test public void everyApprovalWithTheSameBillUsesOneBudgetAcrossYearEnd(){
        // Reproduce the 0.8.5 split at Dec 21, even with both old switches on.
        a.pref.edit().putInt("start",5).putInt("salaryDay",21).putString("mainCard","신한카드")
                .putBoolean("alwaysDeferSub",true).putBoolean("deferFromPayday",true).commit();
        a.refresh();
        Span previous=month(YearMonth.of(2026,12),5),current=month(YearMonth.of(2027,1),5);
        for(int day:new int[]{10,20,21,22,31}){
            Entry e=card("신한카드",14,10000+day);
            e.at=at(2026,12,day);a.db.save(e,false);
            assertEquals(LocalDate.of(2027,1,14),Billing.first(e));
            assertEquals(previous.from,a.cardBudget.first(e,a.start));
        }
        card("현대카드",14,30000);
        assertEquals(80104,spent(previous));assertEquals(0,spent(current));
        assertEquals(6,a.db.list(previous).size());
        LocalAI.Query december=LocalAI.query("2026년 12월 지출",a.today,5,current,true);
        assertTrue(december.budgetPeriod);assertEquals(previous.from,december.span.from);
        assertEquals(80104,new Summary(december.filter(a.db.list(december.span))).spent);
        assertFalse(LocalAI.query("2026년 12월 21일 지출",a.today,5,current,true).budgetPeriod);
        assertFalse(LocalAI.query("2026년 12월부터 오늘까지",a.today,5,current,true).budgetPeriod);
        assertFalse(LocalAI.query("2026년 12월 지출",a.today,5,current,false).budgetPeriod);
        for(Entry row:a.db.list(previous)){
            assertEquals(LocalDate.of(2027,1,14),row.date());
            assertEquals(previous.from,row.accountingDate());
            assertEquals(a.db.find(row.id).at,row.original().at);
            assertNull(row.original().budgetStart);
        }
        a.db.removeCard("신한카드");assertTrue(a.db.byPayday());assertEquals(80104,spent(previous));
        assertEquals(5,a.start);assertEquals(21,a.db.salaryDay());
    }
    @Test public void earlyJanuaryPurchaseAndVoidCanAffectDecemberWithoutMovingCash(){
        mode(21,true);
        Entry e=purchase(at(2027,1,5),56000,1);e.payDay=14;e.closeDay=8;a.db.save(e,false);
        Entry cash=purchase(at(2027,1,6),9000,1);cash.source="현금";a.db.save(cash,false);
        assertEquals(56000,spent(dec));assertEquals(9000,spent(jan));
        assertEquals(65000,new Summary(a.db.byUse(jan)).spent);
        assertTrue(LocalAI.query("지난달 지출",a.today,1,jan).eligible(a.db.list(dec).get(0)));
        Entry cancel=purchase(at(2027,1,13),56000,1);cancel.kind=REFUND;a.db.save(cancel,false);
        assertTrue(a.db.list(dec).isEmpty());assertEquals(9000,spent(jan));
        assertTrue(a.db.statement(YearMonth.of(2027,1)).isEmpty());
        cancel.at=at(2027,1,16);a.db.save(cancel,false);
        assertEquals(56000,spent(dec));assertEquals(-47000,spent(jan));
    }
    @Test public void firstBillWithoutIssuerAndStartAfterPayday(){
        a.pref.edit().putInt("start",25).commit();mode(21,true);
        Entry e=purchase(at(2026,12,28),22000,1);e.source="직접 입력";
        e.firstBill=LocalDate.of(2027,1,21).toEpochDay();a.db.save(e,false);
        assertEquals(0,sum(a.db,2026,12,25));assertEquals(22000,sum(a.db,2027,1,25));
        e.firstBill=LocalDate.of(2027,3,20).toEpochDay();a.db.save(e,false);
        assertEquals(0,sum(a.db,2027,1,25));assertEquals(22000,sum(a.db,2027,2,25));
        assertEquals(0,sum(a.db,2027,3,25));
        assertEquals(25,a.start);assertEquals(21,a.db.salaryDay());
    }
    @Test public void eachInstallmentFollowsItsOwnDueDateAndDiscount(){
        mode(21,true);
        Entry plan=purchase(at(2026,12,28),300000,3);
        plan.payDay=20;plan.closeDay=31;plan.firstBill=LocalDate.of(2027,1,21).toEpochDay();
        plan.discountType=Billing.FIXED;plan.discountValue=120000;a.db.save(plan,false);
        // First and second debits are both in the Jan 21 to Feb 20 window.
        assertEquals(0,spent(dec));assertEquals(80000,spent(jan));
        assertEquals(100000,sum(a.db,2027,2,1));assertEquals(0,sum(a.db,2027,3,1));
        assertEquals(-20000,new Summary(a.db.statement(YearMonth.of(2027,1))).spent);
        assertEquals(100000,new Summary(a.db.statement(YearMonth.of(2027,2))).spent);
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
        assertEquals(43000,spent(dec));assertEquals(24000,spent(jan));assertEquals(0,sum(a.db,2027,2,1));
        Summary s=new Summary(a.db.list(jan),a.today);assertEquals(2100000,s.salary);
        assertEquals(300000,s.savings);assertEquals(976000,s.remaining(1000000));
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
                CardBudget rule=new CardBudget(day);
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
        Entry e=purchase(epoch(active.from.minusDays(4)),45200,1);e.firstBill=active.from.plusDays(20).toEpochDay();a.db.save(e,false);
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
        tap(a,"설정");tap(a,"카드 예산 기준");tap(a,"납부일 기준");
        assertFalse(a.db.byPayday());assertEquals(1,a.start);a.back();
        tap(a,"카드 예산 기준");assertFalse(a.payday.enabled);tap(a,"납부일 기준");
        tap(a,"21일  〉");choose(19);assertEquals(20,a.payday.day);
        tap(a,"20일  〉");choose(20);assertEquals(21,a.payday.day);
        tap(a,"이전 달");assertEquals(YearMonth.of(2026,12),a.payday.example);tap(a,"다음 달");
        assertNotNull(find(a.root,"1월 20일 납부 예정"));assertNotNull(find(a.root,"1월 21일 납부 예정"));
        assertNotNull(find(a.root,"2026년 12월 예산"));assertNotNull(find(a.root,"2027년 1월 예산"));
        render(a,false,"paydayCover");render(a,true,"paydayWide");
        tap(a,"설정 저장");assertEquals(1,a.start);assertTrue(a.db.byPayday());assertEquals(21,a.db.salaryDay());
        assertEquals(425200,spent(a.period));assertEquals(5200,new Summary(a.db.byUse(a.period)).spent);
        a.tab(0);assertNotNull(find(a.root,"모퉁이커피"));assertNotNull(find(a.root,"425,200원 사용"));
        render(a,true,"paydayHome");tap(a,"최근 내역");assertTrue(a.listByUse);assertNull(find(a.root,"한빛전자"));
        tap(a,"월 예산 · 납부일");assertNotNull(find(a.root,"한빛전자"));
        tap(a,"카드 청구");assertNotNull(find(a.root,"2026년 12월 예산에 반영"));assertNotNull(find(a.root,"2027년 1월 예산에 반영"));
        assertNotNull(find(a.root,"420,000원"));render(a,true,"paydayStatement");
        a.tab(2);assertNotNull(find(a.root,"425,200원"));assertNotNull(find(a.root,"14.2%"));
        assertNotNull(find(a.root,"카드 납부액"));assertNotNull(find(a.root,"420,000원"));
        render(a,false,"paydayStats");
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
        mode(20,true);ByteArrayOutputStream bytes=new ByteArrayOutputStream();LedgerBackup.export(a.db,bytes,sample);
        mode(17,false);
        LedgerBackup.Preview plan=LedgerBackup.preview(a.db,new ByteArrayInputStream(bytes.toByteArray()),sample);
        assertEquals(20,plan.options.salaryDay);LedgerBackup.apply(a.db,plan,true);a.refresh();
        assertTrue(a.db.byPayday());assertEquals(21,a.start);assertEquals(20,a.db.salaryDay());
        assertEquals(20,a.db.cardBudget().salaryDay);
        assertEquals(34000,sum(a.db,2027,1,21));assertEquals(0,sum(a.db,2026,12,21));
    }
    @Test public void restore085DiscardsBothDeferralOptionsButRetainsSchedules()throws Exception{
        // Synthetic 0.8.5 export. Both cards are due Jan 14. Both retired options were on.
        byte[] v4=Base64.getDecoder().decode("Qk1CBFLGIRcYVfZLAuvK1jjDEzwk0QLZIo0RXdebvurUse7mTCb0HCkSkNeAhtCk0J4yqGg936RV3QYRZbJYvBPOOvdWeaoYNyrrhN6JFU92xgMx0ULXYjtwfrx9RXA7k+f71W7ltVtnRHSsRY1ndXneOVuitOOOC+0L2vtkFJtzjd93QVYMdbcSV533/vrmTjP496EH0YRzAByu3B/i3KMdMNOZ46g3b50/baKYuUy5H9n4MG84TOnwLT2FFKEqcKS91+z7plwxurA6CxNuQaWLtBkIT4EVyc5okFEaE0MaJkWTMkHAxO2hbNaKjGIsrWulRx8zTzKpgKdldIqQzJxO0Hm90GVFZzcap1NXee2r0aVpgLTprIpxjHnRJB2y+a21xYL2PPGj11CqKRL+H5gWgueDGdKewhsGXCICUzme6BUoCkV3rAIlCCW1FzybTNhOj4p3u62AhNVXPDYSTt1WADzTdG8T3J4bVzLYUc7UeceCBGzX0D7dlDgfunsw7QeUYiwa0M/w8zCn8OI9iJROzgJ/GHpqLRr3Qj32+2h/7XMzyimC5vMRzji92su/P5OgbmaNeGDT9XpmyQ2CobqE7+Sigmxvk50gYxI9hRAuiyEARX8tCH5fEOxA9bGrDRk2OOciPh5VKztIgY/kmPihvUuK/a07wcJvL5EzKfPOwYOe+1N9mqurb/BtGDWpe3DgDjG8UEzLVU71B1V4ulxSRnPLW/ukGH0fvJhJrWffVgFjBtuJsLH/oS8R/ETCC9UwmnqHUyvAGpE03jrzWuE=");
        LedgerBackup.Preview plan=LedgerBackup.preview(a.db,new ByteArrayInputStream(v4),"sample85".toCharArray());
        assertTrue(plan.hasPayday);assertEquals(21,plan.options.salaryDay);
        LedgerBackup.apply(a.db,plan,false);a.refresh();
        assertEquals(5,a.start);assertEquals(21,a.db.salaryDay());assertEquals(2,a.db.cards().size());
        assertEquals(60000,sum(a.db,2026,12,5));assertEquals(0,sum(a.db,2027,1,5));
        assertEquals(60000,new Summary(a.db.statement(YearMonth.of(2027,1))).spent);
        assertFalse(a.pref.contains("mainCard"));assertFalse(a.pref.contains("alwaysDeferSub"));
    }
}
