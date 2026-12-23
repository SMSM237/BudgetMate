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
import static kr.smsm.budgetmateplus.Repayments.*;
import static kr.smsm.budgetmateplus.PaymentTest.*;
import static kr.smsm.budgetmateplus.AppTest.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RepaymentTest {
    @Before public void fresh(){if(Book.single!=null){Book.single.close();Book.single=null;}}
    static long capital(List<Entry> payments){
        long n=0;for(Entry e:payments){assertTrue(e.amount>0);n+=e.amount-e.fee;}return n;
    }
    static List<Entry> series(Entry e){
        return Installments.project(Collections.singletonList(e),new Span(e.date(),e.date().plusYears(6)),1);
    }
    static void accept(){
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertTrue(d.isShowing());
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    @Test public void partialFullUndoAndExport()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();clean(a);a.today=LocalDate.of(2026,12,21);a.refresh();
        Entry e=purchase(at(2026,9,10),1200000,12);e.rate=1200;a.db.save(e,false);
        long nov=sum(a.db,2026,11,1),dec=sum(a.db,2026,12,1);
        a.tab(1);a.begin(a.db.list(a.period).get(0));
        tap(a,"중도상환");assertEquals("repay",a.page);
        assertNotNull(find(a.root,"800,000원"));
        EditText amount=(EditText)find(a.root,"상환할 원금");amount.setText("800001");
        assertFalse(find(a.root,"중도상환 기록").isEnabled());
        amount.setText("240000");assertEquals("240,000",amount.getText().toString());
        ((EditText)find(a.root,"정산 이자 및 수수료")).setText("1300");
        assertNotNull(find(a.root,"560,000원"));assertNotNull(find(a.root,"241,300원"));
        render(a,false,"partial");render(a,true,"partialFold");
        tap(a,"중도상환 기록");accept();assertEquals(1,a.db.find(e.id).advances.size());
        assertEquals(nov,sum(a.db,2026,11,1));assertEquals(dec+241300,sum(a.db,2026,12,1));
        List<Entry> decRows=a.db.list(a.period);
        List<Entry> found=LocalAI.query("이번 달 중도상환 내역",a.today,1,a.period).filter(decRows);
        assertEquals(1,found.size());assertEquals(EARLY,found.get(0).part);assertEquals(e.amount,found.get(0).original().amount);
        assertEquals(241300,new Summary(found).spent);assertEquals(560000,found.get(0).remaining);
        assertEquals(2,LocalAI.query("이번 달 할부",a.today,1,a.period).filter(decRows).size());
        assertEquals(70000+Installments.fee(e,4,560000),sum(a.db,2027,1,1));
        assertEquals(1200000,capital(series(a.db.find(e.id))));
        a.back();assertEquals("edit",a.page);
        render(a,false,"afterPartial");tap(a,"중도상환 관리");
        tap(a,"전액 상환");render(a,true,"fullFold");
        tap(a,"중도상환 기록");accept();
        assertEquals(2,a.db.find(e.id).advances.size());
        render(a,false,"paidOff");render(a,true,"paidOffFold");
        assertEquals(dec+801300,sum(a.db,2026,12,1));assertEquals(0,sum(a.db,2027,1,1));
        assertEquals(0,sum(a.db,2027,8,1));assertEquals(1200000,capital(series(a.db.find(e.id))));
        assertEquals(801300,new Summary(a.db.list(day(a.today))).spent);
        a.back();a.back();render(a,true,"paidList");
        a.exportSpan=month(YearMonth.of(2026,9),1);
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        Uri uri=Uri.parse("content://test.local/export.csv");
        Shadows.shadowOf(a.getContentResolver()).registerOutputStream(uri,buffer);
        a.onActivityResult(208,Activity.RESULT_OK,new Intent().setData(uri));
        History h=Statement.read(new ByteArrayInputStream(buffer.toByteArray()),a.exportSpan);
        assertEquals(1,h.items.size());assertEquals(2,h.items.get(0).advances.size());
        assertEquals(encode(a.db.find(e.id).advances),encode(h.items.get(0).advances));
        assertEquals(1200000,capital(series(h.items.get(0))));
        a.db.close();Book.single=null;a.db=Book.open(a);assertEquals(2,a.db.find(e.id).advances.size());
        a.begin(a.db.find(e.id));tap(a,"중도상환 관리");tap(a,"최근 기록 되돌리기");accept();
        assertEquals(1,a.db.find(e.id).advances.size());
        assertEquals(dec+241300,sum(a.db,2026,12,1));assertTrue(sum(a.db,2027,1,1)>0);
        tap(a,"최근 기록 되돌리기");accept();assertTrue(a.db.find(e.id).advances.isEmpty());
        assertEquals(dec,sum(a.db,2026,12,1));clean(a);ctl.pause().stop().destroy();
    }
    @Test public void shiftOrShortenAndRefund(){
        Entry e=purchase(at(2026,12,10),1200000,12);e.first=5;e.rate=1200;
        List<Entry> original=schedule(e,1);LocalDate date=e.date().plusDays(8);
        Entry shortened=with(e,new Advance(date,5,250000,1350,true));
        Entry stretched=with(e,new Advance(date,5,250000,1350,false));
        assertEquals(7,series(shortened).size());assertEquals(9,series(stretched).size());
        List<Entry> rows=schedule(shortened,1);
        assertEquals(original.get(0).amount,rows.get(0).amount);assertEquals(251350,rows.get(1).amount);
        assertEquals(100000,rows.get(2).amount-rows.get(2).fee);
        assertEquals(50000,rows.get(6).amount-rows.get(6).fee);
        assertEquals(800000,capital(series(shortened)));assertEquals(800000,capital(series(stretched)));
        Entry refund=purchase(at(2027,1,8),1200000,1);refund.kind=REFUND;
        List<Entry> projected=Installments.project(Arrays.asList(shortened,refund),new Span(e.date(),e.date().plusYears(1)),1);
        assertEquals(3,projected.size());assertEquals(350000,projected.get(0).amount);
        assertEquals(original.get(0).fee+1350,new Summary(projected).spent);
        assertThrows(IllegalArgumentException.class,()->schedule(with(shortened,new Advance(date,5,450001,0,true)),1));
        assertThrows(IllegalArgumentException.class,()->schedule(with(shortened,new Advance(date.minusDays(1),5,1,0,true)),1));
        assertThrows(IllegalArgumentException.class,()->decode("2026-12-25/4/-20/0/0"));
        assertThrows(IllegalArgumentException.class,()->decode("2026-12-25/4/800000/0/0;"));
    }
    @Test public void sameDayAndRounding(){
        Entry e=purchase(at(2026,12,10),100001,3);e.rate=1250;
        Quote before=new Quote(e,schedule(e,1),e.date(),false),after=new Quote(e,schedule(e,1),e.date(),true);
        assertTrue(before.regularToday);assertEquals(100001,before.balance);assertEquals(66667,after.balance);
        Entry one=with(e,new Advance(e.date(),before.through,before.balance,320,false));
        assertEquals(1,series(one).size());assertEquals(100321,series(one).get(0).amount);
        Entry two=with(e,new Advance(e.date(),after.through,after.balance,0,false));
        assertEquals(2,series(two).size());assertEquals(100001,capital(series(two)));
        int tests=0;
        for(int term:new int[]{2,3,5,12,18,36,60})for(int first:new int[]{1,term/2+1,term})
            for(long total:new long[]{term,term+1,123457,MAX})for(int start:new int[]{1,15,28,29,30,31}){
                Entry plan=purchase(at(2028,1,30),total,term);plan.first=first;plan.rate=1275;
                List<Entry> unmodified=schedule(plan,start);
                long left=Installments.outstanding(plan,first-1);assertEquals(left,capital(unmodified));
                for(Entry row:unmodified)assertEquals(Installments.charge(plan,row.part-1),row.amount);
                for(boolean shortTerm:new boolean[]{false,true}){
                    Entry changed=with(plan,new Advance(plan.date(),first-1,Math.max(1,left/3),0,shortTerm));
                    for(int reload:new int[]{start,1,30}){
                        List<Entry> result=schedule(changed,reload);
                        assertEquals(left,capital(result));assertEquals(0,result.get(result.size()-1).remaining);
                        tests++;
                    }
                }
            }
        System.out.println("Prepayment cases "+tests);
    }
    @Test public void cardSettlementIsNotASecondSpend()throws Exception{
        long t=at(2026,12,15);
        for(String text:new String[]{"삼성카드 할부 일부 중도상환 완료 150,000원","현대카드 할부금 선결제 150,000원 출금","KB국민카드 할부 전액 조기상환 150,000원"}){
            NoticeParser.Parsed n=NoticeParser.parse("",text,"카드",t);
            assertNotNull(text,n);assertEquals(MOVE,n.entry.kind);assertEquals(0,n.entry.spend());
        }
        assertFalse(NoticeParser.installmentSettlement("대출 할부 중도상환","은행"));
        assertFalse(NoticeParser.installmentSettlement("카드 할부 중도상환 수수료 출금","카드"));
        assertFalse(NoticeParser.installmentSettlement("무이자 3개월 할부 승인","신한카드"));
        History h=Statement.read(HistoryTest.input("거래일자,거래내용,출금액,입금액,은행명\n2026-12-15,신한카드 할부 중도상환,150000,,우리은행\n"),HistoryTest.window);
        assertEquals(1,h.items.size());assertEquals(MOVE,h.items.get(0).kind);
        Context ctx=RuntimeEnvironment.getApplication();ctx.deleteDatabase("budget.db");
        Book db=Book.open(ctx);Entry buy=purchase(at(2026,12,2),300000,6);db.save(buy,false);
        Entry undo=purchase(at(2026,12,10),300000,1);undo.kind=REFUND;db.save(undo,false);
        assertTrue(db.refunded(buy,dateOf(t)));
        assertFalse(db.replaceAdvances(buy,with(buy,new Advance(dateOf(t),1,50000,0,false))));
        assertEquals(0,sum(db,2026,12,1));assertTrue(db.find(buy.id).advances.isEmpty());
        db.close();Book.single=null;ctx.deleteDatabase("budget.db");
    }
    @Test public void upgrade040(){
        Context ctx=RuntimeEnvironment.getApplication();ctx.deleteDatabase("budget.db");
        SQLiteDatabase old=ctx.openOrCreateDatabase("budget.db",0,null);
        old.execSQL("CREATE TABLE tx(id INTEGER PRIMARY KEY,stamp INTEGER,amount INTEGER,kind INTEGER,title TEXT,source TEXT,category TEXT,memo TEXT,pkg TEXT,signature TEXT,confirmed INTEGER,months INTEGER,first_part INTEGER,annual_bp INTEGER,peer INTEGER)");
        old.execSQL("CREATE TABLE labels(token TEXT PRIMARY KEY,category TEXT)");old.execSQL("CREATE TABLE budget(period TEXT PRIMARY KEY,amount INTEGER)");
        old.execSQL("INSERT INTO tx VALUES(1,?,1200000,0,'무지개','카드','생활','','','file:one',1,12,5,1200,0)",new Object[]{at(2026,12,10)});
        old.execSQL("INSERT INTO tx VALUES(2,?,10000,0,'무지개','카드','미분류','','','file:two',0,1,1,0,0)",new Object[]{at(2026,12,12)});
        old.execSQL("INSERT INTO tx VALUES(3,?,23000,0,'무지개','카드','건강','','','file:three',0,1,1,0,0)",new Object[]{at(2026,12,15)});
        old.setVersion(3);old.close();
        Book db=Book.open(ctx);assertEquals(10,db.getReadableDatabase().getVersion());
        Entry saved=db.find(1);
        assertEquals(5,saved.first);assertEquals(1200,saved.rate);assertTrue(saved.advances.isEmpty());
        assertEquals(1,db.refreshImported(month(YearMonth.of(2026,12),1),null));
        assertEquals("생활",db.find(2).category);assertEquals("건강",db.find(3).category);
        assertTrue(db.replaceAdvances(saved,with(saved,new Advance(LocalDate.of(2026,12,15),5,700000,0,false))));
        assertFalse(db.replaceAdvances(saved,with(saved,new Advance(LocalDate.of(2026,12,15),5,1000,0,false))));
        assertEquals(0,sum(db,2027,1,1));
        db.close();Book.single=null;ctx.deleteDatabase("budget.db");
    }
}
