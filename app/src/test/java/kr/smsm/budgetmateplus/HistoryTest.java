package kr.smsm.budgetmateplus;
import android.app.*;
import android.content.*;
import android.service.notification.StatusBarNotification;
import android.net.Uri;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import java.io.*;
import java.time.*;
import java.nio.charset.*;
import java.util.*;
import java.util.zip.*;
import java.util.concurrent.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HistoryTest {
    static final LocalDate today=LocalDate.of(2026,12,20);
    static final Span window=new Span(LocalDate.of(2026,11,25),today.plusDays(1));
    static final String FILE="\ufeff거래내역 조회\r\n거래일시,거래내용,출금액(원),입금액(원),거래후잔액,은행명\r\n"+
        "2026-12-20 13:05:22,김하늘,,\"80,000\",606110,우리은행\r\n"+
        "2026-12-19 17:42:03,모퉁이커피,\"5,200\",,605000,우리은행\r\n"+
        "2026-12-18 19:30,\"한강식당, 본점\",\"25,000\",0,620000,우리은행\r\n"+
        "2026-12-17 09:10,카드 대금,375000,,1000000,우리은행\r\n"+
        "2026-11-25 21:00,지하철,1800,,1500000,우리은행\r\n"+
        "2026-11-24 10:00,편의점,7000,,1400000,우리은행\r\n"+
        "2026-12-21 20:02,약국,5500,,650000,우리은행\r\n"+
        "2026-11-31,잘못된날짜,1000,,300000,우리은행\r\n"+
        "2026-12-04,양방향,800,1200,190000,우리은행\r\n";
    @Before public void fresh(){if(Book.single!=null){Book.single.close();Book.single=null;}}
    static ByteArrayInputStream input(String s){return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));}
    static void waitForPage()throws Exception{
        HistoryPage.worker.submit(()->{}).get(40,TimeUnit.SECONDS);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    @Test public void csvAmountsTimeAndRoundTrip()throws Exception{
        History data=Statement.read(input(FILE),window);
        assertEquals(5,data.items.size());assertEquals(2,data.outside);assertEquals(2,data.invalid);
        Summary sums=new Summary(data.items);assertEquals(32000,sums.spent);assertEquals(80000,sums.income);
        assertEquals(LocalTime.of(13,5,22),data.items.get(0).time());assertEquals(MOVE,data.items.get(3).kind);
        assertEquals("한강식당, 본점",data.items.get(2).name);
        String export="날짜,시간,종류,금액(원),사용처,카테고리,결제수단,메모\n"+
            "2026-12-12,09:07,지출,3900,\"커피, 카페\",\"카페\",\"삼성카드\",\"친구와 \"\"커피\"\"\"\n"+
            "2026-12-12,09:09,환불,3900,\"커피, 카페\",\"카페\",\"삼성카드\",\"\"\n";
        History own=Statement.read(input(export),window);
        assertEquals(2,own.items.size());assertEquals("친구와 \"커피\"",own.items.get(0).memo);
        assertEquals("카페",own.items.get(0).category);assertEquals(0,new Summary(own.items).spent);
        History card=Statement.read(input("승인일자,승인시간,가맹점명,승인금액,승인구분,통화\n"+
                "20261207,150320,카페,5800,승인,KRW\n2026.12.08,오후 1:10,카페,-5800,취소,원\n"+
                "2026/12/13,11:00,식당,200,승인,USD\n2026-12-04,10:00,잡화,1000,승인거절,원\n"),window);
        assertEquals(2,card.items.size());assertEquals(2,card.invalid);
        assertEquals(LocalTime.of(15,3,20),card.items.get(0).time());assertEquals(REFUND,card.items.get(1).kind);
        assertEquals(LocalTime.of(13,10),card.items.get(1).time());
        String split="거래일자\t입출금구분\t거래금액\t적요\t잔액\n2026년 12월 7일\t출금\t-1,800\t버스\t200000\n";
        assertEquals(1800,Statement.read(new ByteArrayInputStream(split.getBytes("MS949")),window).items.get(0).amount);
        String bad="거래일,거래금액,적요,잔액\n2026-12-08,2500,미상,500000\n";
        assertEquals(0,Statement.read(input(bad),window).items.size());
        String shifted="승인일시,승인금액,가맹점명\n2026-12-08,5,200,식당\n";
        assertEquals(1,Statement.read(input(shifted),window).invalid);
        String status="승인일시,승인금액,가맹점명,취소여부\n2026-12-08,5200,식당,미취소\n";
        assertEquals(SPEND,Statement.read(input(status),window).items.get(0).kind);
        try{Statement.read(input("날짜,사용처,잔액\n2026-12-08,미상,500000\n"),window);fail();}catch(SheetReader.Problem expected){}
    }
    static void part(ZipOutputStream stream,String path,String content)throws IOException{
        stream.putNextEntry(new ZipEntry(path));stream.write(content.getBytes(StandardCharsets.UTF_8));stream.closeEntry();
    }
    static ByteArrayInputStream xlsx(String xml)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(bytes)){
            part(z,"xl/workbook.xml","<workbook><workbookPr date1904=\"0\"/></workbook>");
            part(z,"xl/sharedStrings.xml","<sst><si><t>승인일시</t></si><si><t>가맹점명</t></si><si><t>승인금액</t></si></sst>");
            part(z,"xl/worksheets/sheet1.xml",xml);
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }
    @Test public void excelDatesAndGuards()throws Exception{
        long serial=LocalDate.of(2026,12,8).toEpochDay()-LocalDate.of(1899,12,30).toEpochDay();
        String xml="<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData><row>"+
            "<c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"C1\" t=\"s\"><v>1</v></c><c r=\"D1\" t=\"s\"><v>2</v></c></row>"+
            "<row><c r=\"A2\"><v>"+serial+".5</v></c><c r=\"C2\" t=\"inlineStr\"><is><t>모퉁이커피</t></is></c><c r=\"D2\"><v>4500.00</v></c></row>"+
            "<row><c r=\"A3\"><v>"+serial+".25</v></c><c r=\"C3\" t=\"inlineStr\"><is><t>이름</t></is></c><c r=\"D3\"><f>1+1</f><v>2</v></c></row>"+
            "</sheetData></worksheet>";
        History h=Statement.read(xlsx(xml),window);
        assertEquals(1,h.items.size());assertEquals(1,h.invalid);Entry e=h.items.get(0);
        assertEquals(4500,e.amount);assertEquals("모퉁이커피",e.name);assertEquals(LocalTime.NOON,e.time());
        try{Statement.read(xlsx("<!DOCTYPE worksheet>"+xml),window);fail();}catch(SheetReader.Problem expected){}
        try{Statement.read(new ByteArrayInputStream(new byte[4*1024*1024+1]),window);fail();}catch(SheetReader.Problem expected){}
    }
    @Test public void previewAndDedupAcrossScreens()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();AppTest.clean(a);a.today=today;a.pref.edit().putInt("start",25).commit();a.show();
        AppTest.tap(a,"이전 내역 가져오기");assertEquals("history",a.page);
        assertEquals(window.from,a.history.range().from);assertEquals(window.to,a.history.range().to);
        AppTest.render(a,false,"history");AppTest.render(a,true,"historyFold");
        AppTest.tap(a,"CSV · 엑셀 파일 선택");
        Intent intent=Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
        assertEquals(Intent.ACTION_OPEN_DOCUMENT,intent.getAction());
        AppTest.add(a,"모퉁이커피",5200,"카페","카드",SPEND,17,42,1);
        Uri uri=Uri.parse("content://test.local/ledger.csv");
        Shadows.shadowOf(a.getContentResolver()).registerInputStream(uri,input(FILE));
        a.onActivityResult(HistoryPage.PICK,Activity.RESULT_OK,new Intent().setData(uri));waitForPage();
        assertNotNull(a.history.error,a.history.plan);
        assertEquals(1,a.db.list(window).size());assertEquals(1,a.history.plan.possible);assertEquals(4,a.history.plan.chosen().size());
        AppTest.render(a,false,"review");AppTest.render(a,true,"reviewFold");
        android.widget.CheckBox coffee=(android.widget.CheckBox)AppTest.find(a.root,"모퉁이커피 5,200원");
        assertFalse(coffee.isChecked());coffee.performClick();
        assertTrue(coffee.isChecked());assertEquals(5,a.history.plan.chosen().size());
        AppTest.tap(a,"모퉁이커피");assertFalse(coffee.isChecked());assertEquals(4,a.history.plan.chosen().size());
        AppTest.tap(a,"선택 해제");assertEquals(0,a.history.plan.chosen().size());AppTest.tap(a,"새 거래 선택");
        assertEquals(4,a.history.plan.chosen().size());
        AppTest.tap(a,"4건 저장");waitForPage();assertEquals("home",a.page);
        List<Entry> saved=a.db.list(window);assertEquals(5,saved.size());
        assertEquals(32000,new Summary(saved).spent);assertEquals(80000,new Summary(saved).income);
        History.Plan again=new History.Plan(Statement.read(input(FILE),window),saved);
        assertEquals(4,again.known);assertEquals(1,again.possible);assertTrue(again.chosen().isEmpty());
        AppTest.tap(a,"설정");AppTest.tap(a,"이전 내역 가져오기");
        a.history.load(()->Statement.read(input(FILE),window));waitForPage();a.back();assertNull(a.history.plan);
        a.back();assertEquals("settings",a.page);assertEquals(5,a.db.list(window).size());
        AppTest.clean(a);ctl.pause().stop().destroy();
    }
    static StatusBarNotification notice(String pkg,int id,String title,String body,int flags,long at){
        Notification n=new Notification();n.extras=new android.os.Bundle();
        n.extras.putString(Notification.EXTRA_TITLE,title);n.extras.putString(Notification.EXTRA_TEXT,body);
        n.flags=flags;
        return new StatusBarNotification(pkg,pkg,id,"tag",1000,0,0,n,android.os.Process.myUserHandle(),at);
    }
    @Test public void rollbackAndNewNotification()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();AppTest.clean(a);a.today=today;a.show();
        History.Plan preview=new History.Plan(Statement.read(input(FILE),window),a.db.list(window));
        List<Entry> chosen=preview.chosen();
        Entry invalid=new Entry(chosen.get(2));invalid.amount=0;invalid.signature="";
        chosen.add(invalid);
        try{a.db.importSelected(preview,chosen);fail();}catch(IllegalArgumentException expected){}
        assertTrue(a.db.list(window).isEmpty());
        AppTest.add(a,"모퉁이커피",5200,"카페","카드",SPEND,17,42,1);
        assertEquals(4,a.db.importSelected(preview,preview.chosen()));
        assertEquals(32000,new Summary(a.db.list(window)).spent);
        AppTest.clean(a);ctl.pause().stop().destroy();
    }
    @Test public void visibleNotificationsOnlyAndLiveRace()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();AppTest.clean(a);a.today=today;a.show();
        Set<String> allowed=Collections.singleton("bank");
        a.pref.edit().putStringSet("apps",allowed).commit();
        long t=epoch(today)+1000000;
        String title="신한카드 승인",text="모퉁이커피 일시불 5,200원 10:38";
        StatusBarNotification good=notice("bank",10,title,text,0,t);
        StatusBarNotification[] notices={good,notice("bank",11,title,text,Notification.FLAG_GROUP_SUMMARY,t),
            notice("other",12,title,text,0,t),notice("bank",13,"본인인증","카드 결제 2,000원 123456",0,t),
            notice("bank",14,title,text,0,epoch(window.from)-1),notice("bank",15,title,text,0,t+10000),
            notice("bank",16,title,text,Notification.FLAG_ONGOING_EVENT,t),notice("bank",17,"광고",text,0,t)};
        History data=MoneyListener.inspect(a,window,notices,allowed,t);
        assertEquals(1,data.items.size());assertTrue(a.db.list(window).isEmpty());
        History.Plan preview=new History.Plan(data,a.db.list(window));assertEquals(1,preview.chosen().size());
        assertTrue(MoneyListener.process(a,"bank",good.getKey(),new String[]{title,text},t));
        assertEquals(0,a.db.importSelected(preview,preview.chosen()));
        assertEquals(1,new History.Plan(data,a.db.list(window)).known);
        assertEquals(5200,new Summary(a.db.list(window)).spent);
        a.db.getWritableDatabase().delete("tx",null,null);
        assertEquals(1,a.db.importSelected(preview,preview.chosen()));
        assertFalse(MoneyListener.process(a,"bank",good.getKey(),new String[]{title,text},t));
        assertEquals(1,a.db.list(window).size());
        AppTest.clean(a);ctl.pause().stop().destroy();
    }
}
