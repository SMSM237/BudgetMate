package kr.smsm.budgetmateplus;

import android.app.*;
import android.content.*;
import android.database.sqlite.*;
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

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PaymentTest {
    @Before public void reset(){if(Book.single!=null){Book.single.close();Book.single=null;}}
    static long at(int year,int month,int day){return epoch(LocalDate.of(year,month,day))+3600000L*9;}
    static Entry purchase(long at,long amount,int months){
        Entry t=new Entry();t.at=at;t.kind=SPEND;t.name="한빛전자";t.category="쇼핑";
        t.source="삼성카드";t.amount=amount;t.months=months;return t;
    }
    static long sum(Book db,int year,int month,int start){
        return new Summary(db.list(Ledger.month(YearMonth.of(year,month),start))).spent;
    }
    @Test public void oldDatabasePreserved()throws Exception{
        Context ctx=RuntimeEnvironment.getApplication();
        ctx.deleteDatabase("budget.db");
        SQLiteDatabase old=ctx.openOrCreateDatabase("budget.db",0,null);
        old.execSQL("CREATE TABLE tx(id INTEGER PRIMARY KEY, stamp INTEGER NOT NULL, amount INTEGER NOT NULL, kind INTEGER NOT NULL, title TEXT NOT NULL, source TEXT, category TEXT, memo TEXT, pkg TEXT, signature TEXT, confirmed INTEGER NOT NULL DEFAULT 0)");
        old.execSQL("CREATE TABLE labels(token TEXT PRIMARY KEY,category TEXT)");
        old.execSQL("CREATE TABLE budget(period TEXT PRIMARY KEY,amount INTEGER)");
        old.execSQL("INSERT INTO tx VALUES(10,?,16500,0,'소담식당','카드','식비','점심','','saved',1)",new Object[]{at(2026,12,9)});
        old.execSQL("INSERT INTO labels VALUES('m/소담식당','식비')");
        old.execSQL("INSERT INTO budget VALUES('2026-12',2000000)");old.setVersion(1);old.close();
        Book db=Book.open(ctx);
        Span span=month(YearMonth.of(2026,12),1);
        Entry e=db.list(span).get(0);
        assertEquals(1,e.months);assertEquals(10,e.id);assertEquals(16500,e.amount);assertEquals("점심",e.memo);
        assertEquals("saved",e.signature);assertEquals("식비",db.labels().get("m/소담식당"));assertEquals(2000000,db.limit(span));
        assertEquals(10,db.getReadableDatabase().getVersion());
        db.close();Book.single=null;ctx.deleteDatabase("budget.db");
    }
    @Test public void datesAndExactWon(){
        int checks=0;
        for(int start:new int[]{1,15,25,28,29,30,31}){
            for(LocalDate d=LocalDate.of(2026,1,1);d.getYear()<=2028;d=d.plusDays(1)){
                Span first=cycle(d,start);
                for(int j:new int[]{0,1,2,5,11,23,59}){
                    LocalDate date=Installments.due(d,j,start);
                    assertTrue(month(YearMonth.from(first.from).plusMonths(j),start).has(date));checks++;
                }
            }
        }
        for(int n=2;n<=60;n++)for(long value:new long[]{n,300000,100000,123456789,MAX}){
            long total=0;for(int k=0;k<n;k++)total+=Installments.payment(value,n,k);
            assertEquals(value,total);
        }
        assertEquals(LocalDate.of(2028,2,29),Installments.due(LocalDate.of(2028,1,31),1,1));
        assertEquals(LocalDate.of(2028,3,31),Installments.due(LocalDate.of(2028,1,31),2,1));
        System.out.println("Installment calendar cases "+checks+" / 295 totals");
    }
    @Test public void scheduleEditSearchAndReverse()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();AppTest.clean(a);a.today=LocalDate.of(2026,12,20);a.refresh();
        Entry buy=purchase(at(2026,12,9),100000,3);a.db.save(buy,false);
        assertEquals(33334,sum(a.db,2026,12,1));assertEquals(33333,sum(a.db,2027,1,1));
        assertEquals(33333,sum(a.db,2027,2,1));assertEquals(0,sum(a.db,2027,3,1));
        Span jan=month(YearMonth.of(2027,1),1);
        Entry next=a.db.list(jan).get(0);assertEquals(2,next.part);assertEquals(100000,next.original().amount);
        assertEquals(buy.at,next.original().at);assertTrue(a.db.raw(jan).isEmpty());
        assertEquals(33333,new Summary(a.db.list(day(LocalDate.of(2027,1,9)))).spent);
        assertEquals(33333,new Summary(a.db.list(week(LocalDate.of(2027,1,9)))).spent);
        a.begin(next);assertEquals(100000,a.edit.amount);assertEquals(3,a.edit.months);
        AppTest.render(a,false,"payEdit");AppTest.render(a,true,"payEditFold");
        a.edit.months=4;AppTest.tap(a,"변경 저장");assertEquals(25000,sum(a.db,2027,3,1));
        AppTest.add(a,"식당",7500,"식비","카드",SPEND,14,31,1);
        List<Entry> list=a.db.list(a.period);
        for(String q:new String[]{"이번 달 할부 얼마야","이번 달 4개월 할부 내역","할부만 보여줘"}){
            List<Entry> found=LocalAI.query(q,a.today,1,a.period).filter(list);
            assertEquals(q,1,found.size());assertEquals(25000,found.get(0).amount);
        }
        assertEquals(7500,new Summary(LocalAI.query("이번 달 할부 제외 지출",a.today,1,a.period).filter(list)).spent);
        Entry refund=purchase(at(2027,1,15),100000,1);refund.kind=REFUND;a.db.save(refund,false);
        assertEquals(-25000,sum(a.db,2027,1,1));assertEquals(0,sum(a.db,2027,2,1));assertEquals(0,sum(a.db,2027,3,1));
        assertEquals(50000,a.db.list(jan).get(0).amount);
        a.db.remove(refund.id);assertEquals(25000,sum(a.db,2027,2,1));
        a.db.remove(buy.id);assertEquals(0,sum(a.db,2027,2,1));
        AppTest.clean(a);ctl.pause().stop().destroy();
    }
    @Test public void importsAndCardMessages()throws Exception{
        for(String term:new String[]{"무이자 3개월","할부 03개월","03개월 할부","3개월 무이자","할부(03)","할부 3회","03개월"}){
            Entry e=NoticeParser.parse("삼성카드 승인","120,000원 "+term+"\n12/09 10:30 한빛전자\n누적 546,000원","삼성카드",at(2026,12,9)).entry;
            assertEquals(term,3,e.months);assertEquals(term,40000,e.spend());assertEquals(term,"한빛전자",e.name);
        }
        assertEquals(1,Installments.parse("일시불 12/19 15:23",false));
        assertEquals(6,Installments.parse("06회",true));
        Entry plan=purchase(at(2026,12,1),120000,3);
        Entry single=purchase(at(2026,12,2),120000,1);
        Entry reversal=purchase(at(2026,12,3),120000,1);reversal.kind=REFUND;
        assertEquals(40000,new Summary(Installments.project(Arrays.asList(plan,single,reversal),HistoryTest.window,1)).spent);
        assertEquals(0,new Summary(Installments.project(Arrays.asList(plan,reversal),HistoryTest.window,1)).spent);
        assertEquals(0,Installments.parse("할부 12/19",false));
        assertEquals(0,Installments.parse("할부 720,000원",false));
        assertEquals(0,Installments.parse("할부 03개월 / 2회차",false));
        assertEquals(0,Installments.parse("할부 3개월 6개월",false));
        Entry hold=NoticeParser.parse("카드 승인","한빛전자 할부 120,000원","카드",at(2026,12,9)).entry;
        assertTrue(hold.pending());assertEquals(0,hold.spend());
        History csv=Statement.read(HistoryTest.input("승인일자,가맹점명,승인금액,할부개월수\n2026-12-10,한빛전자,120000,03\n2026-12-15,한식당,20000,00\n"),HistoryTest.window);
        assertEquals(3,csv.items.get(0).months);assertEquals(60000,new Summary(csv.items).spent);
        History own=Statement.read(HistoryTest.input("날짜,시간,종류,금액(원),사용처,카테고리,결제수단,메모,할부개월\n2026-12-10,12:00,지출,120000,한빛전자,쇼핑,삼성카드,,6\n"),HistoryTest.window);
        assertEquals(6,own.items.get(0).months);assertEquals(20000,own.items.get(0).spend());
    }
}
