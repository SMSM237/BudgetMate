package kr.smsm.budgetmateplus;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.AppTest.*;
import static kr.smsm.budgetmateplus.PaymentTest.*;
import static kr.smsm.budgetmateplus.Repayments.*;
import static kr.smsm.budgetmateplus.RepaymentTest.accept;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RepaymentDateTest {
    ActivityController<MainActivity> ctl;
    MainActivity a;
    LocalDate approved=LocalDate.of(2026,12,10),today=LocalDate.of(2026,12,22),bill=LocalDate.of(2027,1,14);
    @Before public void launch(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();clean(a);
        a.db.getWritableDatabase().delete("card_schedule",null,null);
        a.today=today;a.anchor=today;a.refresh();
    }
    @After public void finish(){clean(a);ctl.pause().stop().destroy();}
    Entry sample(){
        Entry e=purchase(at(2026,12,10),2400100,24);e.source="예시카드";
        e.payDay=14;e.closeDay=31;e.discountType=Billing.RATE;e.discountValue=300;
        return e;
    }
    void open(Entry e){a.db.save(e,false);a.begin(e);tap(a,e.advances.isEmpty()?"중도상환":"중도상환 관리");}
    void select(String action,LocalDate date,LocalDate from,LocalDate to){
        tap(a,action);
        DatePickerDialog dlg=(DatePickerDialog)ShadowDialog.getLatestDialog();
        assertTrue(dlg.isShowing());
        assertEquals(from,dateOf(dlg.getDatePicker().getMinDate()));
        assertEquals(to,dateOf(dlg.getDatePicker().getMaxDate()));
        dlg.updateDate(date.getYear(),date.getMonthValue()-1,date.getDayOfMonth());
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    void move(LocalDate day){select("상환일 수정",day,approved,bill);accept();}
    void fill(String label,String value){((EditText)find(a.root,label)).setText(value);}
    @Test public void actualCalendarBothEndpointsAndFuture()throws Exception{
        Entry e=sample();open(e);
        fill("실제 납부액","650000");
        select("상환일 선택",approved,approved,bill);assertEquals(approved,a.repayment.date);
        select("상환일 선택",bill,approved,bill);assertEquals(bill,a.repayment.date);
        assertNotNull(find(a.root,"1,678,097원"));assertEquals("650,000",a.repayment.capital);
        tap(a,"상환 예정 저장");accept();
        Entry saved=a.db.find(e.id);
        assertEquals(1,saved.advances.size());assertEquals(bill,last(saved).date);
        assertEquals(2400100,balanceOn(saved,1,today));assertEquals(1678097,balanceOn(saved,1,bill));
        assertEquals(0,sum(a.db,2026,12,1));assertEquals(650000+72961,sum(a.db,2027,1,1));
        assertTrue(a.cards.billed(YearMonth.from(bill)).isEmpty());
        assertEquals(72961,sum(a.db,2027,2,1));assertNotNull(find(a.root,"상환일 수정"));
        move(approved);
        assertEquals(650000,sum(a.db,2026,12,1));assertEquals(72961,sum(a.db,2027,1,1));
        assertEquals(1678097,balanceOn(a.db.find(e.id),1,today));
        move(bill.minusDays(5));
        assertEquals(0,sum(a.db,2026,12,1));assertEquals(650000+72961,sum(a.db,2027,1,1));
        assertEquals(1,a.db.find(e.id).advances.size());
        move(today);assertEquals(650000,sum(a.db,2026,12,1));assertEquals(72961,sum(a.db,2027,1,1));
        a.db.close();Book.single=null;a.db=Book.open(a);
        Entry restored=a.db.find(e.id);
        assertEquals(today,last(restored).date);assertEquals(1,restored.advances.size());
        assertTrue(firstSettled(restored));assertEquals(72003,Billing.discount(restored));
        assertEquals(1678097,Billing.charges(restored,1).get(0).remaining);
        assertEquals(2328097,new Summary(a.db.list(new Span(approved,approved.plusYears(3)))).spent);
        a.exportSpan=month(YearMonth.from(approved),1);
        ByteArrayOutputStream output=new ByteArrayOutputStream();Uri uri=Uri.parse("content://test.local/editDate.csv");
        Shadows.shadowOf(a.getContentResolver()).registerOutputStream(uri,output);
        a.onActivityResult(208,Activity.RESULT_OK,new Intent().setData(uri));
        History h=Statement.read(new ByteArrayInputStream(output.toByteArray()),a.exportSpan);
        assertEquals(1,h.items.size());
        assertEquals(encode(restored.advances),encode(h.items.get(0).advances));
    }
    @Test public void legacyRecordCancellationAndNoDuplication(){
        Entry e=with(sample(),Advance.includingFirst(today,650000,0,false));open(e);
        select("상환일 수정",bill,approved,bill);
        AlertDialog confirmation=(AlertDialog)ShadowDialog.getLatestDialog();
        confirmation.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertEquals(today,last(a.db.find(e.id)).date);
        assertEquals(650000,sum(a.db,2026,12,1));move(bill);
        assertEquals(1,a.db.find(e.id).advances.size());assertEquals(0,sum(a.db,2026,12,1));
        tap(a,"최근 기록 되돌리기");accept();assertTrue(a.db.find(e.id).advances.isEmpty());
        assertEquals(28002,sum(a.db,2026,12,1));assertEquals(100005,sum(a.db,2027,1,1));
        assertEquals(28002,new Summary(a.cards.billed(YearMonth.of(2027,1))).spent);
    }
    @Test public void earlierAndLaterBoundedByNeighbours(){
        Entry e=with(sample(),Advance.includingFirst(approved.plusDays(2),650000,0,false));
        e=with(e,new Advance(approved.plusDays(5),0,25000,400,false,bit(4)));
        e=with(e,new Advance(today,0,35000,82,true));open(e);
        final Entry saved=e;
        assertThrows(IllegalArgumentException.class,()->reschedule(saved,0,approved.minusDays(1),1));
        assertThrows(IllegalArgumentException.class,()->reschedule(saved,0,today,1));
        assertThrows(IllegalArgumentException.class,()->reschedule(saved,1,today.plusDays(1),1));
        select("2026-12-15 상환일 수정",today.minusDays(1),approved.plusDays(2),today);accept();
        Entry edited=a.db.find(e.id);assertEquals(3,edited.advances.size());
        assertEquals(approved.plusDays(2),edited.advances.get(0).date);
        Advance p=edited.advances.get(1);assertEquals(25000,p.cash);assertEquals(400,p.extra);
        assertEquals(bit(4),p.targets);assertEquals(today.minusDays(1),p.date);
        assertTrue(last(edited).shorten);assertEquals(today,last(edited).date);
        assertEquals(new Summary(Billing.charges(saved,1)).spent,new Summary(Billing.charges(edited,1)).spent);
    }
    @Test public void regularPaymentDayAndManualOverride(){
        Entry e=sample();e.firstBill=LocalDate.of(2027,1,23).toEpochDay();
        Dates range=newDates(e,1,today);assertEquals(approved,range.from);assertEquals(LocalDate.of(2027,1,23),range.to);
        Entry t=with(e,new Advance(range.to,1,200000,0,false));
        Entry pre=reschedule(t,0,approved.plusDays(7),1);
        assertEquals(0,last(pre).through);assertEquals(200000,last(pre).paid());
        assertEquals(2328097,new Summary(Billing.charges(pre,1)).spent);
        assertThrows(IllegalArgumentException.class,()->reschedule(t,0,range.to.plusDays(1),1));
        Entry noCard=sample();noCard.closeDay=noCard.payDay=0;
        Entry u=with(noCard,Advance.includingFirst(today,650000,0,true));
        assertEquals(1678097,balanceAfter(reschedule(u,0,approved,25),0,25));
        assertEquals(1678097,balanceAfter(reschedule(u,0,approved.plusDays(26),25),0,25));
    }
    @Test public void fullRepaymentRemainsEditable(){
        Entry e=with(sample(),Advance.includingFirst(today,2328097,0,false));open(e);
        move(bill);assertEquals(2400100,balanceOn(a.db.find(e.id),1,today));
        assertEquals(2328097,sum(a.db,2027,1,1));assertEquals(0,sum(a.db,2027,2,1));
        move(today.minusDays(1));assertEquals(0,balanceOn(a.db.find(e.id),1,today));
        assertEquals(2328097,sum(a.db,2026,12,1));assertEquals(0,sum(a.db,2027,1,1));
    }
    @Test public void moveImported061PaymentAcrossBudgetPeriods()throws Exception{
        a.pref.edit().putInt("start",25).commit();a.refresh();a.go("history");
        tap(a,"이전 버전 CSV 옮기기");
        String csv="\ufeff날짜,시간,종류,금액(원),사용처,카테고리,결제수단,메모,할부개월,연이율(%),시작회차,중도상환기록,카드결제일,이용마감일,첫결제일,청구할인액,청구할인율,할인한도\r\n"+
            "2026-12-10,09:00,지출,2400100,가상 상점,쇼핑,예시카드,,24,0%,1,2026-12-22/0/650000/0/0/0/F,14,31,,,3%,\r\n";
        Uri u=Uri.parse("content://test.local/legacy061.csv");
        Shadows.shadowOf(a.getContentResolver()).registerInputStream(u,HistoryTest.input(csv));
        a.onActivityResult(HistoryPage.MIGRATE,Activity.RESULT_OK,new Intent().setData(u));HistoryTest.waitForPage();
        assertNotNull(a.history.error,a.history.plan);tap(a,"1건 저장");HistoryTest.waitForPage();
        Entry e=a.db.raw(cycle(approved,25)).get(0);assertTrue(firstSettled(e));
        assertEquals(650000,sum(a.db,2026,11,25));assertEquals(72961,sum(a.db,2026,12,25));
        a.begin(a.db.list(day(today)).get(0));tap(a,"중도상환 관리");move(today.plusDays(3));
        assertEquals(0,sum(a.db,2026,11,25));assertEquals(650000+72961,sum(a.db,2026,12,25));
        Entry updated=a.db.find(e.id);
        assertEquals(1678097,balanceAfter(updated,0,25));
        assertEquals(650000,last(updated).paid());assertEquals(1,updated.advances.size());
    }
    @Test public void screenshots()throws Exception{
        Entry e=sample();e.amount=1200000;e.months=12;open(e);fill("실제 납부액","300000");
        select("상환일 선택",bill.minusDays(4),approved,bill);
        render(a,false,"chooseDate");render(a,true,"chooseDateWide");
        tap(a,"상환 예정 저장");accept();
        render(a,false,"savedDate");render(a,true,"savedDateWide");
        move(today);render(a,false,"movedDate");render(a,true,"movedDateWide");
    }
}
