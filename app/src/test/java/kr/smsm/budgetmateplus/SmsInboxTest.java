package kr.smsm.budgetmateplus;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.*;
import android.net.Uri;
import android.provider.Telephony;
import android.widget.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.PaymentTest.at;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SmsInboxTest {
    static String card="[Web발신]\n삼성카드 1234 승인 홍*동님\n300,000원 무이자 3개월 할부\n12/10 09:00 한빛전자\n누적 854,700원";
    static String debit="[Web발신]\n신한은행 출금 5,200원 12/09 09:00 모퉁이커피 잔액 1,000,000원";
    static String credit="[Web발신]\n우리은행 입금 80,000원\n김하늘\n잔액 1,234,500원";
    static long now=at(2026,12,20);
    static Span span=new Span(LocalDate.of(2026,12,1),LocalDate.of(2026,12,21));
    @Before public void reset(){if(Book.single!=null){Book.single.close();Book.single=null;}}
    public static class Inbox extends ContentProvider {
        int scans;
        @Override public boolean onCreate(){return true;}
        @Override public String getType(Uri uri){return null;}
        @Override public int update(Uri uri,ContentValues values,String where,String[] args){throw new AssertionError();}
        @Override public int delete(Uri uri,String where,String[] args){throw new AssertionError();}
        @Override public Uri insert(Uri uri,ContentValues values){throw new AssertionError();}
        @Override public Cursor query(Uri uri,String[] columns,String where,String[] args,String order){
            MatrixCursor result=new MatrixCursor(columns);scans++;
            if(uri.equals(Telephony.Sms.Inbox.CONTENT_URI)){
                assertArrayEquals(new String[]{"_id","date","body"},columns);
                assertTrue(where.contains("date>=? AND date<?"));assertEquals(""+epoch(span.from),args[0]);
                assertEquals(""+(now+1),args[1]);
                result.addRow(new Object[]{1,at(2026,12,10),card});
                result.addRow(new Object[]{2,at(2026,12,9),debit});
                result.addRow(new Object[]{3,at(2026,12,8),credit});
                result.addRow(new Object[]{4,at(2026,11,30),credit});
                result.addRow(new Object[]{5,now+500,card});
                result.addRow(new Object[]{6,now,"[Web발신] 신한카드 30,000원 결제 인증번호 000000"});
                result.addRow(new Object[]{7,now,"[광고] 카드 승인하면 12,000원 증정"});
                result.addRow(new Object[]{8,now,"어제 12,000원 입금했어?"});
            }else if(uri.equals(Telephony.Mms.Inbox.CONTENT_URI)){
                assertArrayEquals(new String[]{"_id","date"},columns);assertEquals(""+epoch(span.from)/1000,args[0]);
                result.addRow(new Object[]{99,at(2026,12,7)/1000});
                result.addRow(new Object[]{98,at(2026,11,30)/1000});
            }else if(uri.equals(Telephony.Mms.Part.CONTENT_URI)){
                assertArrayEquals(new String[]{"mid","text"},columns);assertArrayEquals(new String[]{"text/plain","99"},args);
                result.addRow(new Object[]{99,"[Web발신] 현대카드 승인 12,000원 일시불 소담식당"});
                result.addRow(new Object[]{98,card});
            }else fail("unexpected URI");
            return result;
        }
    }
    static Inbox inbox(){
        Inbox fake=new Inbox();ProviderInfo info=new ProviderInfo();info.authority="sms;mms";
        fake.attachInfo(RuntimeEnvironment.getApplication(),info);
        ShadowContentResolver.registerProviderInternal("sms",fake);
        ShadowContentResolver.registerProviderInternal("mms",fake);
        return fake;
    }
    @Test public void restrictedAndExplicitOnly()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();AppTest.clean(a);
        ShadowApplication app=Shadows.shadowOf(a.getApplication());app.denyPermissions(SmsInbox.PERMISSION);
        Inbox fake=inbox();a.today=LocalDate.of(2026,12,20);a.show();
        AppTest.tap(a,"이전 내역 가져오기");
        assertEquals(0,fake.scans);AppTest.tap(a,"받은 문자 확인");
        AlertDialog primer=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(primer);
        assertEquals(0,fake.scans);primer.dismiss();
        try{SmsInbox.read(a,span,now);fail();}catch(SecurityException expected){}
        a.history.messages.requested=span;
        a.onRequestPermissionsResult(SmsInbox.REQUEST,new String[]{SmsInbox.PERMISSION},new int[]{PackageManager.PERMISSION_DENIED});
        assertEquals(0,fake.scans);assertTrue(a.history.error.contains("붙여넣기"));
        assertNotNull(AppTest.find(a.root,"문자 붙여넣기"));assertTrue(a.db.raw(span).isEmpty());
        AppTest.tap(a,"문자 붙여넣기");AlertDialog paste=ShadowAlertDialog.getLatestAlertDialog();
        EditText input=null;for(android.view.View v:paste.getWindow().getDecorView().getFocusables(android.view.View.FOCUS_FORWARD))
            if(v instanceof EditText)input=(EditText)v;
        assertNotNull(input);input.setText(card+"\n\n"+debit);
        paste.getButton(AlertDialog.BUTTON_POSITIVE).performClick();HistoryTest.waitForPage();
        assertNotNull(a.history.error,a.history.plan);assertEquals(2,a.history.plan.rows.size());
        assertEquals(0,fake.scans);assertTrue(a.db.raw(span).isEmpty());a.back();
        a.history.messages.requested=null;app.grantPermissions(SmsInbox.PERMISSION);
        a.onRequestPermissionsResult(SmsInbox.REQUEST,new String[]{SmsInbox.PERMISSION},new int[]{PackageManager.PERMISSION_GRANTED});
        assertEquals(0,fake.scans);
        AppTest.clean(a);ctl.pause().stop().destroy();
    }
    @Test public void inboxPreviewAndLiveDedup()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();AppTest.clean(a);Inbox fake=inbox();
        a.today=LocalDate.of(2026,12,20);a.show();a.go("history");
        Shadows.shadowOf(a.getApplication()).grantPermissions(SmsInbox.PERMISSION);
        assertEquals(0,fake.scans);
        History data=SmsInbox.read(a,span,now);
        assertEquals(3,fake.scans);assertEquals(4,data.items.size());
        Entry e=data.items.get(0);
        assertEquals(300000,e.amount);assertEquals("삼성카드",e.source);assertEquals("한빛전자",e.name);
        assertEquals(3,e.months);assertEquals(100000,e.spend());
        assertEquals("모퉁이커피",data.items.get(1).name);assertEquals("김하늘",data.items.get(2).name);
        assertEquals(117200,new Summary(data.items).spent);assertEquals(80000,new Summary(data.items).income);
        assertTrue(a.db.raw(span).isEmpty());
        a.history.load(()->data);HistoryTest.waitForPage();assertNotNull(a.history.error,a.history.plan);
        AppTest.render(a,false,"smsReview");AppTest.render(a,true,"smsReviewFold");
        AppTest.tap(a,"4건 저장");HistoryTest.waitForPage();assertEquals("home",a.page);
        assertEquals(117200,new Summary(a.db.list(span)).spent);
        assertEquals(100000,PaymentTest.sum(a.db,2027,1,1));
        assertEquals(100000,PaymentTest.sum(a.db,2027,2,1));
        assertEquals(4,new History.Plan(SmsInbox.read(a,span,now),a.db.raw(span)).known);
        History h=new History(span,"알림");
        h.add(NoticeParser.parse("삼성카드 승인","한빛전자 300,000원 할부 3개월","카드",e.at+9000).entry);
        assertTrue(new History.Plan(h,a.db.raw(span)).chosen().isEmpty());
        a.db.setLimit(a.period,1200000);
        AppTest.render(a,false,"smsHome");AppTest.render(a,true,"smsHomeFold");
        AppTest.clean(a);ctl.pause().stop().destroy();
    }
    @Test public void rejectedMessagesAndPaste()throws Exception{
        for(String m:new String[]{"[Web발신] 국민카드 OTP 승인 39,000원 123456","신한은행 출금예정 10,000원",
            "[Web발신] KB국민카드 승인거절 32,000원","[Web발신] 본인확인 카드 승인 100,000원",
            "팀원 3명에게 20,000원 입금해","[Web발신] 카드 결제 99,000원 로그인 http://example.invalid",
            "[Web발신] 현대카드 승인 3,000원 4,000원","[Web발신] 신한카드 결제 9,000원 해외결제",
            "신한은행 잔액 10,000원","[Web발신] 신한은행 입금 계좌번호 0000 **** 잔액 500,000원"})
            assertNull(m,SmsInbox.parse(m,now,false));
        assertEquals(REFUND,SmsInbox.parse("[Web발신] 현대카드 승인취소 9,000원 택시",now,false).kind);
        assertEquals(MOVE,SmsInbox.parse("우리은행 출금 125,000원 카드대금",now,false).kind);
        String all=card+"\n"+debit+"\n\n"+credit+"\n\n[Web발신] 신한은행 출금 8,500원 11/10 13:45 세탁소";
        History h=SmsInbox.paste(all,span,span.to.minusDays(1));
        assertEquals(3,h.items.size());assertEquals(1,h.outside);
        assertEquals(at(2026,12,10),h.items.get(0).at);assertEquals(at(2026,12,9),h.items.get(1).at);
        assertEquals(span.to.minusDays(1),h.items.get(2).date());
        Span winter=new Span(LocalDate.of(2026,12,25),LocalDate.of(2027,1,10));
        assertEquals(LocalDate.of(2027,1,5),dateOf(SmsInbox.pastedAt("01/05 10:30",winter,winter.from)));
    }
}
