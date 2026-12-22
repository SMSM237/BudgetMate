package kr.smsm.budgetmateplus;
import android.app.*;
import android.content.*;
import android.widget.*;
import android.net.Uri;
import java.io.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.AppTest.*;
import static kr.smsm.budgetmateplus.PaymentTest.*;
import static kr.smsm.budgetmateplus.Repayments.*;
import static kr.smsm.budgetmateplus.RepaymentTest.accept;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FirstPaymentTest {
    ActivityController<MainActivity> ctl;
    MainActivity a;
    LocalDate today=LocalDate.of(2026,12,22);
    @Before public void launch(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();clean(a);
        a.db.getWritableDatabase().delete("card_schedule",null,null);
        a.today=today;a.anchor=today;a.refresh();
    }
    @After public void finish(){clean(a);ctl.pause().stop().destroy();}
    Entry sample(boolean card){
        Entry e=purchase(at(2026,12,10),2400100,24);e.source="예시카드";
        if(card){e.payDay=14;e.closeDay=31;}
        e.discountType=Billing.RATE;e.discountValue=300;
        return e;
    }
    void fill(String label,String n){
        EditText input=(EditText)find(a.root,label);assertNotNull(label,input);input.setText(n);
    }
    void open(Entry e){
        a.db.save(e,false);a.begin(e);tap(a,"중도상환");assertEquals("repay",a.page);
    }
    void save(){tap(a,"중도상환 기록");accept();}
    void has(String label){assertNotNull(label,find(a.root,label));}
    @Test public void bundledDebitUpdatesBudgetAndRoundtrips()throws Exception{
        Entry e=sample(true);open(e);
        assertTrue(find(a.root,"1회차 포함").isSelected());has("2,328,097원");
        fill("실제 납부액","28001");assertFalse(find(a.root,"중도상환 기록").isEnabled());
        fill("실제 납부액","2328098");assertFalse(find(a.root,"중도상환 기록").isEnabled());
        fill("실제 납부액","650000");has("1,678,097원");has("23회");has("72,961원");
        assertEquals("650,000",((EditText)find(a.root,"실제 납부액")).getText().toString());
        tap(a,"기간 단축");has("1,678,097원");has("17회");
        tap(a,"월 원금 줄이기");has("1,678,097원");has("23회");
        save();has("1,678,097원");assertNull(find(a.root,"1회차 포함"));
        assertEquals(650000,sum(a.db,2026,12,1));assertEquals(72961,sum(a.db,2027,1,1));
        assertEquals(72961,sum(a.db,2027,2,1));
        assertTrue(a.cards.billed(YearMonth.of(2027,1)).isEmpty());
        assertEquals(72961,new Summary(a.cards.billed(YearMonth.of(2027,2))).spent);
        List<Entry> dec=a.db.list(a.period);assertEquals(1,dec.size());
        assertEquals(650000,new Summary(LocalAI.query("이번 달 중도상환 내역",today,1,a.period).filter(dec)).spent);
        Entry early=dec.get(0);assertEquals(72003,early.appliedDiscount);
        assertEquals(2400100,early.original().amount);assertTrue(early.includesFirst);
        assertEquals(1678097,early.remaining);assertEquals(today,early.date());
        assertEquals(2328097,new Summary(a.db.list(new Span(e.date(),e.date().plusYears(3)))).spent);
        a.db.close();Book.single=null;a.db=Book.open(a);
        Entry stored=a.db.find(e.id);assertTrue(firstSettled(stored));assertEquals(650000,last(stored).paid());
        a.exportSpan=month(YearMonth.of(2026,12),1);
        ByteArrayOutputStream output=new ByteArrayOutputStream();Uri uri=Uri.parse("content://test.local/roundtrip.csv");
        Shadows.shadowOf(a.getContentResolver()).registerOutputStream(uri,output);
        a.onActivityResult(208,Activity.RESULT_OK,new Intent().setData(uri));
        History h=Statement.read(new ByteArrayInputStream(output.toByteArray()),a.exportSpan);
        assertEquals(1,h.items.size());Entry imported=h.items.get(0);
        assertEquals(encode(stored.advances),encode(imported.advances));
        assertEquals(1678097,Billing.charges(imported,1).get(0).remaining);
        assertEquals(650000,Billing.charges(imported,1).get(0).amount);
        tap(a,"최근 기록 되돌리기");accept();
        assertEquals(28002,sum(a.db,2026,12,1));assertEquals(100005,sum(a.db,2027,1,1));
        assertEquals(100005,sum(a.db,2027,2,1));assertFalse(firstSettled(a.db.find(e.id)));
    }
    @Test public void noPayDayAndSubsequentDebits(){
        Entry t=sample(false);open(t);assertTrue(a.repayment.includeFirst);
        fill("실제 납부액","650000");has("1,678,097원");
        tap(a,"별도 상환");has("1,650,095원");
        tap(a,"1회차 포함");has("1,678,097원");save();
        assertEquals(650000,sum(a.db,2026,12,1));assertEquals(72961,sum(a.db,2027,1,1));
        fill("상환할 원금","100000");has("1,578,097원");save();
        assertEquals(750000,sum(a.db,2026,12,1));assertEquals(2,a.db.find(t.id).advances.size());
        List<Entry> rows=Billing.charges(a.db.find(t.id),1);
        assertEquals(2,rows.get(2).part);assertEquals(2328097,new Summary(rows).spent);
        tap(a,"최근 기록 되돌리기");accept();has("1,678,097원");
        tap(a,"전액 상환");save();assertEquals(2328097,sum(a.db,2026,12,1));assertEquals(0,sum(a.db,2027,1,1));
    }
    @Test public void separateSameDayAndFullWithFees(){
        Entry e=sample(true);e.firstBill=today.toEpochDay();e.rate=1200;open(e);
        assertFalse(a.repayment.includeFirst);has("상환일의 정기 납부액을 이미 냈어요");
        tap(a,"1회차 포함");assertNull(find(a.root,"상환일의 정기 납부액을 이미 냈어요"));
        fill("실제 납부액","652000");fill("정산 이자 및 수수료","2000");has("1,678,097원");
        save();assertEquals(652000,sum(a.db,2026,12,1));
        tap(a,"최근 기록 되돌리기");accept();tap(a,"1회차 포함");tap(a,"전액 상환");
        fill("정산 이자 및 수수료","2000");has("−2,330,097원");save();
        assertEquals(2330097,sum(a.db,2026,12,1));assertEquals(0,sum(a.db,2027,1,1));
        assertEquals(1,Billing.charges(a.db.find(e.id),1).size());
    }
    @Test public void changeDiscountAfterDebitAndRefund(){
        Entry e=sample(true);open(e);fill("실제 납부액","650000");save();a.back();
        tap(a,"카드 결제일 · 청구할인");
        fill("할인율","100");assertFalse(find(a.root,"거래에 적용").isEnabled());
        tap(a,"정액 할인");fill("할인 금액","60000");
        tap(a,"거래에 적용");tap(a,"변경 저장");
        Entry newE=a.db.find(e.id);
        assertEquals(1690100,Billing.charges(newE,1).get(0).remaining);
        assertEquals(650000,sum(a.db,2026,12,1));
        Entry refund=purchase(at(2026,12,23),e.amount,1);refund.kind=REFUND;refund.source=e.source;
        a.db.save(refund,false);assertEquals(0,sum(a.db,2026,12,1));
        assertEquals(0,sum(a.db,2027,1,1));assertEquals(0,sum(a.db,2027,2,1));
    }
    @Test public void correctLegacyPaymentBeforeFirstBill(){
        Entry old=with(sample(true),new Advance(today,0,650000,0,false));
        a.db.save(old,false);a.begin(old);tap(a,"중도상환 관리");has("1,750,100원");
        tap(a,"1회차 포함으로 수정");accept();
        has("1,678,097원");assertNull(find(a.root,"1회차 포함으로 수정"));
        Entry e=a.db.find(old.id);assertTrue(firstSettled(e));assertEquals(1,e.advances.size());
        assertEquals(650000,sum(a.db,2026,12,1));assertEquals(72961,sum(a.db,2027,1,1));
        assertEquals(72961,sum(a.db,2027,2,1));
    }
    @Test public void correctLegacyDebitWhenFirstAssumedPaid(){
        Entry old=with(sample(false),new Advance(today,1,650000,0,false));
        a.db.save(old,false);a.begin(old);tap(a,"중도상환 관리");has("1,650,095원");
        assertEquals(678002,sum(a.db,2026,12,1));
        tap(a,"1회차 포함으로 수정");
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertFalse(firstSettled(a.db.find(old.id)));assertEquals(678002,sum(a.db,2026,12,1));
        tap(a,"1회차 포함으로 수정");accept();
        has("1,678,097원");assertEquals(650000,sum(a.db,2026,12,1));
        assertEquals(72961,sum(a.db,2027,1,1));
        assertNull(correctedFirst(with(old,new Advance(today,1,10000,0,false)),1));
        assertNull(correctedFirst(with(sample(false),new Advance(today,1,50000,0,false,bit(3))),1));
    }
    @Test public void exampleOnBothScreens()throws Exception{
        Entry e=sample(true);e.amount=1200000;e.months=12;
        open(e);fill("실제 납부액","300000");has("864,000원");
        render(a,false,"combined");render(a,true,"combinedWide");
        tap(a,"회차 선택");
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().dismiss();
        tap(a,"1회차 포함 금액 입력  〉");fill("실제 납부액","300000");
        save();assertEquals(300000,sum(a.db,2026,12,1));assertEquals(78546,sum(a.db,2027,1,1));
        a.back();a.tab(1);render(a,false,"combinedList");
    }
}
