package kr.smsm.budgetmateplus;
import android.app.*;
import android.content.*;
import android.database.sqlite.*;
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
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.AppTest.*;
import static kr.smsm.budgetmateplus.PaymentTest.*;
import static kr.smsm.budgetmateplus.Repayments.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BillingTest {
    ActivityController<MainActivity> ctl;
    MainActivity a;
    LocalDate today=LocalDate.of(2026,12,22);
    @Before public void launch(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();clean(a);
        a.db.getWritableDatabase().delete("card_schedule",null,null);
        a.today=today;a.anchor=today;a.refresh();
    }
    @After public void finish(){clean(a);a.db.getWritableDatabase().delete("card_schedule",null,null);ctl.pause().stop().destroy();}
    void choice(int i){
        ListView list=ShadowAlertDialog.getLatestAlertDialog().getListView();
        list.performItemClick(list.getAdapter().getView(i,null,list),i,i);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    void field(String label,String value){((EditText)find(a.root,label)).setText(value);}
    void pressOk(){RepaymentTest.accept();}
    long statement(int y,int m){return new Summary(a.cards.billed(YearMonth.of(y,m))).spent;}
    @Test public void cardSetupNewPurchaseAndCorrection()throws Exception{
        a.go("settings");tap(a,"카드별 결제일");assertEquals("cards",a.page);
        field("카드 이름","삼성카드");tap(a,"결제일 저장");
        field("카드 이름","현대카드");tap(a,"14일  〉");choice(21);
        tap(a,"말일  〉");choice(7);tap(a,"결제일 저장");
        assertEquals(2,a.db.cards().size());
        a.db.saveCard(new Billing.Card("신한카드",25,10),null);
        a.cards.edit(a.db.cards().get("현대카드"));render(a,false,"cards");render(a,true,"cardsWide");
        a.tab(0);a.begin(null);
        a.edit.at=at(2026,12,22);a.edit.name="한빛전자";a.edit.amount=120000;a.edit.category="쇼핑";a.automatic=false;a.show();
        tap(a,"카드 결제일 · 청구할인");tap(a,"결제 카드 선택");choice(0);
        assertEquals(14,a.billing.draft.payDay);
        assertEquals(LocalDate.of(2027,1,14),Billing.first(a.billing.draft));
        tap(a,"정률 할인");field("할인율","10");field("최대 할인액","8000");
        assertNotNull(find(a.root,"112,000원"));
        render(a,false,"discount");render(a,true,"discountWide");
        tap(a,"거래에 적용");assertEquals("edit",a.page);
        render(a,false,"netEdit");tap(a,"거래 저장");assertEquals("home",a.page);
        assertEquals(112000,sum(a.db,2026,12,1));assertEquals(0,sum(a.db,2027,1,1));
        assertEquals(112000,new Summary(a.db.list(day(today))).spent);
        assertEquals(0,new Summary(a.db.list(day(LocalDate.of(2027,1,14)))).spent);
        assertEquals(0,statement(2026,12));assertEquals(112000,statement(2027,1));
        assertEquals(0,sum(a.db,2027,2,1));assertEquals("2026-12",a.period.monthKey());
        List<Entry> list=a.db.list(a.period);
        assertEquals(1,list.size());Entry bill=list.get(0);
        assertEquals(120000,bill.original().amount);assertEquals(at(2026,12,22),bill.original().at);
        assertEquals("쇼핑",bill.category);
        a.tab(1);render(a,false,"billList");
        a.begin(bill);tap(a,"카드 결제일 · 청구할인");tap(a,"정액 할인");field("할인 금액","120001");
        assertFalse(find(a.root,"거래에 적용").isEnabled());
        field("할인 금액","15000");assertNotNull(find(a.root,"105,000원"));
        render(a,false,"fixedDiscount");tap(a,"거래에 적용");tap(a,"변경 저장");
        assertEquals(105000,sum(a.db,2026,12,1));assertEquals(105000,statement(2027,1));assertEquals(1,a.db.raw(month(YearMonth.of(2026,12),1)).size());
        a.begin(a.db.list(a.period).get(0));tap(a,"카드 결제일 · 청구할인");tap(a,"없음");tap(a,"거래에 적용");tap(a,"변경 저장");
        assertEquals(120000,sum(a.db,2026,12,1));assertEquals(120000,statement(2027,1));
    }
    @Test public void targetMonthPickTwoAndOnePartial()throws Exception{
        Entry e=purchase(at(2026,9,10),1200000,12);e.rate=1200;e.payDay=14;e.closeDay=31;
        e.discountType=Billing.RATE;e.discountValue=500;e.discountCap=30000;a.db.save(e,false);
        List<Entry> initial=schedule(e,1);assertEquals(12,initial.size());
        long regular=sum(a.db,2026,12,1);
        assertEquals(initial.get(0).amount-30000,sum(a.db,2026,9,1));
        assertEquals(initial.get(0).amount-30000,statement(2026,10));
        a.tab(1);a.begin(a.db.list(a.period).get(0));tap(a,"중도상환");tap(a,"회차 선택");
        choice(2);choice(4);pressOk();assertEquals(bit(6)|bit(8),a.repayment.targetMask);
        assertEquals(200000,a.repayment.targetLimit);
        assertEquals("200,000",((EditText)find(a.root,"상환할 원금")).getText().toString());
        field("정산 이자 및 수수료","1400");
        render(a,false,"pickParts");render(a,true,"pickPartsWide");
        tap(a,"중도상환 기록");pressOk();
        Entry updated=a.db.find(e.id);
        assertEquals(statement(2027,1)+201400,sum(a.db,2026,12,1));
        assertEquals(0,sum(a.db,2027,2,1));assertEquals(0,sum(a.db,2027,4,1));
        assertEquals(0,statement(2027,3));assertEquals(0,statement(2027,5));
        List<Entry> march=a.db.list(month(YearMonth.of(2027,3),1));
        assertEquals(1,march.size());assertEquals(7,march.get(0).part);
        assertEquals(100000,march.get(0).amount-march.get(0).fee);
        assertTrue(march.get(0).fee<initial.get(6).fee);
        assertEquals(statement(2027,4),march.get(0).amount);
        assertEquals(1200000,RepaymentTest.capital(schedule(updated,1)));
        tap(a,"회차 선택");choice(0);pressOk();assertEquals(bit(4),a.repayment.targetMask);
        field("상환할 원금","30000");tap(a,"중도상환 기록");pressOk();
        Entry jan=a.cards.billed(YearMonth.of(2027,1)).get(0);
        assertEquals(4,jan.part);assertEquals(70000,jan.amount-jan.fee);
        assertEquals(jan.amount,new Summary(a.db.list(day(LocalDate.of(2026,12,10)))).spent);
        assertEquals(1200000,RepaymentTest.capital(schedule(a.db.find(e.id),1)));
        tap(a,"최근 기록 되돌리기");pressOk();assertEquals(1,a.db.find(e.id).advances.size());
        tap(a,"최근 기록 되돌리기");pressOk();assertEquals(0,a.db.find(e.id).advances.size());
        assertEquals(regular,sum(a.db,2026,12,1));
    }
    @Test public void cutoffOverridesAndEndOfMonth(){
        Entry e=purchase(at(2027,1,8),99999,6);
        Billing.Card card=new Billing.Card("현대카드",22,8);card.use(e);
        assertEquals(LocalDate.of(2027,1,22),Billing.first(e));
        e.at=at(2027,1,9);assertEquals(LocalDate.of(2027,2,22),Billing.first(e));
        e.at=at(2027,12,31);e.payDay=31;e.closeDay=31;
        assertEquals(LocalDate.of(2028,1,31),Billing.first(e));
        assertEquals(LocalDate.of(2028,2,29),Billing.due(e,1));
        assertEquals(LocalDate.of(2028,3,31),Billing.due(e,2));
        e.firstBill=LocalDate.of(2028,1,28).toEpochDay();
        assertEquals(LocalDate.of(2028,1,28),Billing.first(e));
        assertEquals(LocalDate.of(2028,2,29),Billing.due(e,1));
        e.discountType=Billing.RATE;e.discountValue=1255;
        assertEquals(12549,Billing.discount(e));
        assertEquals(99999-12549,new Summary(Billing.charges(e,25)).spent);
        e.discountValue=10000;assertEquals(0,new Summary(Billing.charges(e,25)).spent);
        e.discountValue=10001;assertThrows(IllegalArgumentException.class,()->Billing.validate(e));
        e.firstBill=e.date().minusDays(1).toEpochDay();assertFalse(Billing.problem(e).isEmpty());
        for(int month=1;month<=12;month++)for(int pay=1;pay<=31;pay++)for(int last=1;last<=31;last++){
            e.at=epoch(YearMonth.of(2028,month).atEndOfMonth());e.firstBill=0;e.payDay=pay;e.closeDay=last;
            assertFalse(Billing.first(e).isBefore(e.date()));
            assertTrue(Billing.due(e,2).isAfter(Billing.due(e,1)));
        }
    }
    @Test public void advanceSelectedBeforeFirstBillAndAfterGaps(){
        Entry t=purchase(at(2026,12,8),600000,6);t.payDay=14;t.closeDay=31;t.rate=1300;
        t.discountType=Billing.FIXED;t.discountValue=140000;
        t=with(t,new Advance(today,0,200000,1700,false,bit(1)|bit(3)));
        List<Entry> list=Billing.charges(t,1);
        assertEquals(6,list.size());assertEquals(201700,list.get(0).amount);
        assertEquals(Billing.CREDIT,list.get(1).part);assertEquals(140000,list.get(1).amount);
        assertEquals(SPEND,list.get(1).original().kind);assertEquals(t.at,list.get(1).original().at);
        assertEquals(2,list.get(2).part);
        assertEquals(400000+Installments.fee(t,1,400000)-300000,list.get(2).amount);
        Quote q=new Quote(t,schedule(t,1),LocalDate.of(2027,3,20),true);
        assertEquals(2,q.through);assertEquals(300000,q.balance);
        Entry changed=with(t,new Advance(LocalDate.of(2027,3,20),q.through,60000,0,false));
        long total=0,fees=0;
        for(Entry row:Billing.charges(changed,1)){
            assertNotEquals(3,row.part);total+=row.spend();fees+=row.fee;
        }
        assertEquals(600000-140000,total-fees);
        Entry copy=new Entry(t);
        assertThrows(IllegalArgumentException.class,()->schedule(with(copy,new Advance(today,0,100,0,false,bit(1))),1));
        assertThrows(IllegalArgumentException.class,()->schedule(with(copy,new Advance(today,0,100001,0,false,bit(2))),1));
        assertThrows(IllegalArgumentException.class,()->schedule(with(copy,new Advance(today,0,100,0,false,bit(12))),1));
        assertEquals(encode(t.advances),encode(decode(encode(t.advances))));
        assertThrows(IllegalArgumentException.class,()->new Advance(today,3,10000,0,false,bit(3)));
    }
    @Test public void cancellationBeforeAndAfterBill(){
        Entry e=purchase(at(2026,12,22),40000,1);e.payDay=14;e.closeDay=31;e.discountType=Billing.FIXED;e.discountValue=4500;
        Entry refund=purchase(at(2026,12,26),40000,1);refund.kind=REFUND;
        a.db.save(e,false);a.db.save(refund,false);
        assertEquals(0,sum(a.db,2026,12,1));assertEquals(0,sum(a.db,2027,1,1));
        assertEquals(0,statement(2027,1));
        refund.at=at(2027,1,3);a.db.save(refund,false);
        assertEquals(35500,sum(a.db,2026,12,1));assertEquals(-35500,sum(a.db,2027,1,1));
        assertEquals(0,statement(2027,1));
        refund.at=at(2027,2,10);a.db.save(refund,false);
        assertEquals(35500,sum(a.db,2026,12,1));assertEquals(0,sum(a.db,2027,1,1));
        assertEquals(35500,statement(2027,1));assertEquals(-35500,sum(a.db,2027,2,1));
        assertEquals(40000,a.db.list(month(YearMonth.of(2027,2),1)).get(0).original().amount);
    }
    @Test public void captureImportAndPreserveSnapshots()throws Exception{
        Billing.Card c=new Billing.Card("삼성카드",14,31);a.db.saveCard(c,null);
        Entry e=purchase(at(2026,12,10),40000,1);
        assertTrue(a.db.accept(e,true));assertEquals(14,a.db.find(e.id).payDay);
        assertEquals(40000,sum(a.db,2026,12,1));assertEquals(40000,statement(2027,1));
        a.db.saveCard(new Billing.Card("삼성카드",23,10),null);
        assertEquals(14,a.db.find(e.id).payDay);
        assertEquals(1,a.db.saveCard(new Billing.Card("삼성카드",23,10),a.period));
        assertEquals(40000,sum(a.db,2026,12,1));
        e=a.db.find(e.id);e.firstBill=LocalDate.of(2027,2,15).toEpochDay();a.db.save(e,false);
        assertEquals(0,a.db.saveCard(c,a.period));
        assertEquals(40000,sum(a.db,2026,12,1));assertEquals(40000,statement(2027,2));
        a.go("history");
        String csv="승인일자,가맹점명,승인금액,카드사,청구할인율,할인한도\n2026-12-12,한강식당,24000,삼성카드,12.5%,1500\n2026-12-13,상점,9000,우리카드,110%,\n";
        a.history.load(()->Statement.read(HistoryTest.input(csv),a.period));HistoryTest.waitForPage();
        assertNotNull(a.history.plan);assertEquals(1,a.history.plan.data.invalid);
        Entry item=a.history.plan.chosen().get(0);assertEquals(14,item.payDay);assertEquals(1500,Billing.discount(item));
        a.history.commit();HistoryTest.waitForPage();
        assertEquals(62500,sum(a.db,2026,12,1));assertEquals(0,sum(a.db,2027,1,1));
        assertEquals(22500,statement(2027,1));assertEquals(40000,statement(2027,2));
    }
    @Test public void transferPreviousLedgerAndRoundtrip()throws Exception{
        a.go("history");render(a,false,"migrate");
        tap(a,"이전 버전 CSV 옮기기");
        assertTrue(Shadows.shadowOf(a).getNextStartedActivityForResult().intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false));
        String header="날짜,시간,종류,금액(원),사용처,카테고리,결제수단,메모,할부개월,연이율(%),시작회차,중도상환기록\n";
        String x=header+"2026-09-10,09:00,지출,1200000,한빛전자,쇼핑,삼성카드,,12,12%,1,2026-12-18/4/200000/1000/1\n";
        String y=header+"2026-12-14,12:00,지출,13000,소담식당,식비,우리카드,,1,0%,1,\n";
        Uri old=Uri.parse("content://budget/september.csv"),current=Uri.parse("content://budget/december.csv");
        Shadows.shadowOf(a.getContentResolver()).registerInputStream(old,HistoryTest.input(x));
        Shadows.shadowOf(a.getContentResolver()).registerInputStream(current,HistoryTest.input(y));
        ClipData data=ClipData.newRawUri("9월",old);data.addItem(new ClipData.Item(current));Intent i=new Intent();i.setClipData(data);
        a.onActivityResult(HistoryPage.MIGRATE,Activity.RESULT_OK,i);HistoryTest.waitForPage();
        assertNotNull(a.history.error,a.history.plan);assertEquals(2,a.history.plan.chosen().size());
        assertTrue(a.db.raw(a.period).isEmpty());tap(a,"2건 저장");HistoryTest.waitForPage();
        assertEquals(2,a.db.raw(new Span(today.minusYears(1),today)).size());
        assertEquals(201000,new Summary(a.db.list(day(LocalDate.of(2026,12,18)))).spent);
        Entry bill=purchase(at(2026,12,22),800000,8);bill.payDay=31;bill.closeDay=31;bill.firstBill=LocalDate.of(2027,1,25).toEpochDay();
        bill.discountType=Billing.RATE;bill.discountValue=1234;bill.discountCap=50000;
        bill=with(bill,new Advance(today,0,200000,1000,false,bit(2)|bit(6)));a.db.save(bill,false);
        a.exportSpan=a.period;ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        Uri uri=Uri.parse("content://budget/new.csv");Shadows.shadowOf(a.getContentResolver()).registerOutputStream(uri,buffer);
        a.onActivityResult(208,Activity.RESULT_OK,new Intent().setData(uri));
        History h=Statement.read(new ByteArrayInputStream(buffer.toByteArray()),a.period);
        assertEquals(0,h.invalid);assertEquals(2,h.items.size());
        Entry reimport=h.items.get(0);assertTrue(sameTermsForFile(bill,reimport));
        assertEquals(50000,Billing.discount(reimport));
        assertEquals(new Summary(Billing.charges(bill,1)).spent,new Summary(Billing.charges(reimport,1)).spent);
    }
    boolean sameTermsForFile(Entry e,Entry other){
        Entry tmp=new Entry(other);tmp.id=e.id;return sameTerms(e,tmp);
    }
    @Test public void calendarStatementAndSourceEditing()throws Exception{
        Billing.Card samsung=new Billing.Card("삼성카드",14,31);
        Billing.Card hyundai=new Billing.Card("현대카드",22,8);
        a.db.saveCard(samsung,null);a.db.saveCard(hyundai,null);
        Entry e=purchase(at(2026,12,22),120000,1);samsung.use(e);e.discountType=Billing.RATE;e.discountValue=1000;e.discountCap=8000;
        a.db.save(e,false);
        Entry coffee=purchase(at(2026,12,19),5500,1);coffee.name="모퉁이커피";coffee.category="카페";samsung.use(coffee);a.db.save(coffee,false);
        Entry travel=purchase(at(2026,12,16),480000,4);travel.name="제주항공";travel.category="여행";travel.source=hyundai.name;hyundai.use(travel);
        travel.discountType=Billing.FIXED;travel.discountValue=20000;a.db.save(travel,false);
        Entry advanced=purchase(at(2026,12,11),600000,6);samsung.use(advanced);
        advanced=with(advanced,new Advance(today,0,100000,0,false,bit(1)));a.db.save(advanced,false);
        a.tab(1);tap(a,"카드 청구");assertEquals(YearMonth.of(2027,1),a.cards.statementMonth);
        assertEquals(217500,new Summary(a.cards.billed(a.cards.statementMonth)).spent);
        assertNotNull(find(a.root,"217,500원"));assertNotNull(find(a.root,"−28,000원"));
        render(a,false,"statement");render(a,true,"statementWide");
        tap(a,"다음 달");assertEquals(220000,new Summary(a.cards.billed(a.cards.statementMonth)).spent);
        tap(a,"이전 달");tap(a,"제주항공");assertEquals("edit",a.page);assertEquals(480000,a.edit.amount);
        assertEquals(20000,a.edit.discountValue);a.back();assertEquals("bills",a.page);
    }

    @Test public void spendingAndStatementShowEachOthersDates()throws Exception{
        Billing.Card card=new Billing.Card("한빛카드",14,31);
        a.db.setLimit(a.period,900000);
        String[] names={"온기식당","모퉁이커피","시내버스","한빛전자","새봄약국","다온서점"};
        String[] cats={"식비","카페","교통","쇼핑","건강","교육"};
        int[] amounts={15000,5200,3200,120000,7600,29000};
        int[] hours={18,15,13,12,11,10};
        long total=-8000;
        for(int i=0;i<names.length;i++){
            Entry e=purchase(epoch(today)+hours[i]*3600000L+60000*(11+4*i),amounts[i],1);
            e.source=card.name;e.name=names[i];e.category=cats[i];card.use(e);
            if(i==3){e.discountType=Billing.FIXED;e.discountValue=8000;}
            a.db.save(e,false);total+=e.amount;
        }
        assertEquals(total,sum(a.db,2026,12,1));assertEquals(0,sum(a.db,2027,1,1));
        assertEquals(total,new Summary(a.db.list(day(today))).spent);
        assertEquals(total,new Summary(a.db.list(week(today))).spent);
        List<Entry> dec=a.db.list(a.period);
        assertEquals(6,dec.size());assertEquals(0,statement(2026,12));assertEquals(total,statement(2027,1));
        for(Entry row:dec){
            assertEquals(today,row.date());assertEquals(LocalDate.of(2027,1,14),dateOf(row.billAt));
            assertEquals(0,row.original().billAt);assertEquals(row.at,row.original().at);
        }
        assertEquals(5200,new Summary(LocalAI.query("이번 달 카페",today,1,a.period).filter(dec)).spent);
        a.tab(0);render(a,false,"approvalHome");
        a.tab(1);render(a,false,"approvalList");render(a,true,"approvalWide");
        assertNotNull(find(a.root,"1월 14일 청구"));
        tap(a,"카드 청구");assertEquals(YearMonth.of(2027,1),a.cards.statementMonth);
        assertNotNull(find(a.root,"12월 22일 사용"));render(a,true,"separateStatement");
        tap(a,"모퉁이커피");assertEquals(today,a.edit.date());assertEquals(15,a.edit.time().getHour());
        tap(a,"변경 저장");assertEquals("bills",a.page);assertEquals("2026-12",a.period.monthKey());
        a.back();assertEquals("2026-12",a.period.monthKey());
        StringWriter csv=new StringWriter();a.writeCsv(csv,a.period);
        assertEquals(6,Statement.read(HistoryTest.input(csv.toString()),a.period).items.size());
        assertEquals(0,a.db.raw(month(YearMonth.of(2027,1),1)).size());
    }
    @Test public void januaryDebitDoesNotDuplicateDecemberApproval(){
        a.db.saveCard(new Billing.Card("삼성카드",14,31),null);
        Entry purchase=NoticeParser.parse("삼성카드 승인","5,200원 일시불 12/22 17:42 모퉁이커피","삼성카드",at(2026,12,22)).entry;
        Entry payment=NoticeParser.parse("한빛은행 출금","삼성카드 대금 5,200원","한빛은행",at(2027,1,14)).entry;
        assertEquals(MOVE,payment.kind);assertTrue(a.db.accept(purchase,true));assertTrue(a.db.accept(payment,true));
        assertEquals(5200,sum(a.db,2026,12,1));assertEquals(0,sum(a.db,2027,1,1));assertEquals(5200,statement(2027,1));
        assertEquals(1,a.db.list(day(LocalDate.of(2027,1,14))).size());
        assertEquals(MOVE,a.db.list(day(LocalDate.of(2027,1,14))).get(0).kind);
    }
    @Test public void savedCardSettingsAffectStatementOnly(){
        a.pref.edit().putInt("start",25).commit();a.refresh();
        Entry e=purchase(at(2026,12,24),39000,1);a.db.save(e,false);
        Entry other=purchase(at(2026,12,25),18000,1);a.db.save(other,false);
        assertEquals(1,a.db.saveCard(new Billing.Card("삼성카드",14,31),a.period));
        assertEquals(39000,new Summary(a.db.list(a.period)).spent);
        assertEquals(18000,sum(a.db,2026,12,25));
        assertEquals(39000,statement(2027,1));
        assertEquals(1,a.db.saveCard(new Billing.Card("삼성카드",28,25),a.period));
        assertEquals(39000,statement(2026,12));assertEquals(0,statement(2027,1));
        assertEquals(39000,new Summary(a.db.list(a.period)).spent);
        assertEquals(e.at,a.db.find(e.id).at);
        assertEquals(39000,new Summary(a.db.list(day(e.date()))).spent);
    }
    @Test public void sheetKeepsApprovalColumnSeparate()throws Exception{
        Span december=month(YearMonth.of(2026,12),1);
        for(String dates:new String[]{"결제일,날짜","카드결제일,거래일자","청구일,승인일","납부일,이용일자"}){
            History data=Statement.read(HistoryTest.input(dates+",가맹점명,승인금액,카드사\n"+
                "2027-01-14,2026-12-22,서점,15000,한빛카드\n"+
                "14일,2026-12-22,도서관,3000,한빛카드\n"),december);
            assertEquals(0,data.invalid);assertEquals(2,data.items.size());
            for(Entry e:data.items){
                assertEquals(today,e.date());assertEquals(LocalDate.of(2027,1,14),Billing.first(e));
            }
            assertEquals(18000,new Summary(Installments.project(data.items,december,1)).spent);
            assertEquals(0,new Summary(Installments.statement(data.items,december,1)).spent);
        }
        History lone=Statement.read(HistoryTest.input("결제일,가맹점명,승인금액\n2026-12-22,서점,15000\n"),december);
        assertEquals(today,lone.items.get(0).date());assertFalse(Billing.assigned(lone.items.get(0)));
    }
    @Test public void widgetUsesTransactionPeriodAfterRestart(){
        LocalDate now=LocalDate.now();Entry e=purchase(epoch(now),35000,1);
        e.discountType=Billing.FIXED;e.discountValue=1900;e.firstBill=now.plusMonths(2).toEpochDay();
        a.db.save(e,false);a.db.close();Book.single=null;a.db=Book.open(a);
        assertEquals(33100,BudgetWidget.Data.current(a).spent);
        assertEquals(33100,new Summary(a.db.statement(YearMonth.from(now.plusMonths(2)))).spent);
        assertEquals(0,new Summary(a.db.list(cycle(now.plusMonths(2),1))).spent);
        a.db.remove(e.id);assertEquals(0,BudgetWidget.Data.current(a).spent);
        assertTrue(a.db.statement(YearMonth.from(now.plusMonths(2))).isEmpty());
    }
    @Test public void monthlyPartsAndReversalBeforeFirstDebit(){
        Entry e=purchase(at(2026,12,31),300000,3);
        e.payDay=14;e.closeDay=31;e.rate=980;e.discountType=Billing.FIXED;e.discountValue=15000;
        a.db.save(e,false);
        List<Entry> charges=Billing.charges(e,1);
        for(int i=0;i<3;i++){
            Entry row=a.db.list(day(e.date().plusMonths(i))).get(0);
            assertEquals(i+1,row.part);assertEquals(charges.get(i).amount,row.amount);
            assertEquals(Billing.due(e,i),dateOf(row.billAt));
            assertEquals(row.amount,new Summary(a.db.statement(YearMonth.from(dateOf(row.billAt)))).spent);
        }
        Entry refund=purchase(at(2027,1,3),300000,1);refund.kind=REFUND;a.db.save(refund,false);
        assertEquals(0,statement(2027,1));assertEquals(0,statement(2027,2));
        assertEquals(0,sum(a.db,2026,12,1)+sum(a.db,2027,1,1));assertEquals(0,sum(a.db,2027,2,1));
    }
}
