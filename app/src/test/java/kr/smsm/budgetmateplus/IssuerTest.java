package kr.smsm.budgetmateplus;

import android.app.*;
import android.database.sqlite.SQLiteDatabase;
import android.service.notification.StatusBarNotification;
import android.widget.*;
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
import static kr.smsm.budgetmateplus.AppTest.*;
import static kr.smsm.budgetmateplus.Ledger.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class IssuerTest {
    ActivityController<MainActivity> ctl;
    MainActivity a;
    long noon;
    static final String PKG="test.wallet";
    @Before public void start(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();clean(a);
        a.today=LocalDate.of(2026,12,23);a.anchor=a.today;a.show();noon=epoch(a.today)+43200000;
        a.db.getWritableDatabase().delete("card_schedule",null,null);
        android.content.pm.PackageInfo wallet=new android.content.pm.PackageInfo();wallet.packageName=PKG;
        wallet.applicationInfo=new android.content.pm.ApplicationInfo();wallet.applicationInfo.packageName=PKG;
        wallet.applicationInfo.nonLocalizedLabel="간편결제";Shadows.shadowOf(a.getPackageManager()).installPackage(wallet);
        a.pref.edit().putStringSet("apps",new HashSet<>(Arrays.asList(PKG,"test.other"))).commit();
    }
    @After public void stop(){
        clean(a);ctl.pause().stop().destroy();
    }
    void reopen(){a.db.close();Book.single=null;a.db=Book.open(a);a.tab(0);}
    Entry tx(String title,String text,long at,String pkg){
        Entry e=NoticeParser.parse(title,text,"간편결제",at).entry;
        e.pkg=pkg;e.signature="test/"+at;assertTrue(a.db.accept(e,false));return a.db.find(e.id);
    }
    Entry spend(int n,String tail){
        return tx("카드("+tail+") 승인","5,200원 일시불 모퉁이커피",noon-n*86400000L,PKG);
    }
    void choose(String name){
        tap(a,"카드사 지정");AlertDialog dlg=ShadowAlertDialog.getLatestAlertDialog();
        ListView list=dlg.getListView();
        for(int i=0;i<list.getAdapter().getCount();i++){
            if(!list.getAdapter().getItem(i).toString().startsWith(name))continue;
            assertTrue(list.performItemClick(list.getAdapter().getView(i,null,list),i,i));
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();return;
        }
        fail("Missing issuer "+name);
    }
    @Test public void suffixesAndRejectedNumbers(){
        for(String s:new String[]{"신한카드(0123)승인","카드 끝 4자리 0123 승인","[삼성카드] ****-0123 결제",
            "카드번호: 0123 승인","신용카드 0123 승인","현대카드 본인0123 승인","롯데(0123) 승인","카드승인 (0123)",
            "신한0123 승인","카드 1234-****-****-0123 승인","카드 4444 8888 1111 0123 승인","승인 · ●●●●0123",
            "모바일카드 승인\n카드 뒷자리 0123","카드 승인\n여행전용(0123) 승인","카드 0123 승인 12/23 09:12"}){
            Entry e=NoticeParser.parse(s,"5,200원 일시불 모퉁이커피","예시",noon).entry;
            assertEquals(s,"0123",e.cardTail);assertFalse(e.name.contains("0123"));
        }
        for(String s:new String[]{"카드 2026.12.23 승인","카드 승인 12:34","카드 승인 2026년 12월 23일",
            "카드 승인번호 0123","카드 승인 8,000원","카드 승인 계좌 ****0123","카드 승인 010-****-0123",
            "카드 승인 0123원","카드 승인 0123  원","카드 12** 승인","카드(0123) 카드(9898) 승인",
            "승인번호 12345678","승인 20:12 승인번호 0077","카드 승인 1234-****-****-**23",
            "카드 승인 주문번호(0123)","카드 승인 0000-1111-****-****","카드 2026/12/22 승인"}){
            assertEquals(s,"",CardHint.tail(s));
        }
        assertEquals("",NoticeParser.parse("우리은행","출금 ****0123 9,800원 한빛식당","은행",noon).entry.cardTail);
        assertEquals("",NoticeParser.parse("카드 대금 출금","카드(0123) 9,800원","은행",noon).entry.cardTail);
        assertNull(NoticeParser.parse("카드 승인 인증번호 0123","9,800원 예시상점","은행",noon));
    }
    @Test public void oneEditAllMonthsFutureRefundAndCollisions()throws Exception{
        Entry seed=spend(0,"0123"),previous=spend(38,"0123"),other=spend(3,"0124");
        previous.memo="메모 보존";previous.category="생활";previous.confirmed=true;a.db.save(previous,false);
        Entry diff=tx("카드(0123) 승인","7,900원 소담식당",noon-500000,"test.other");
        Entry explicit=tx("현대카드(0123) 승인","9,900원 한빛서점",noon-600000,PKG);
        Entry noId=tx("카드 승인","9,900원 한빛서점",noon-700000,PKG);
        Entry refund=tx("카드(0123) 승인취소","3,200원 한빛서점",noon-800000,PKG);
        a.db.saveCard(new Billing.Card("신한카드",14,31),null);
        a.tab(0);a.begin(seed);choose("신한카드");
        CheckBox check=(CheckBox)find(a.root,"같은 카드에 자동 적용");assertTrue(check.isChecked());
        assertEquals("간편결제",a.db.find(previous.id).source);assertTrue(CardLinks.rules(a.db).isEmpty());
        render(a,true,"issuerWide");render(a,false,"issuerCover");
        tap(a,"변경 저장");assertEquals(1,CardLinks.rules(a.db).size());
        reopen();
        for(long id:new long[]{seed.id,previous.id,refund.id})assertEquals("신한카드",a.db.find(id).source);
        assertEquals(14,a.db.find(previous.id).payDay);assertEquals(31,a.db.find(seed.id).closeDay);
        assertEquals(0,a.db.find(refund.id).payDay);assertEquals("생활",a.db.find(previous.id).category);
        assertEquals("메모 보존",a.db.find(previous.id).memo);
        assertEquals("현대카드",a.db.find(explicit.id).source);
        for(long id:new long[]{other.id,diff.id,noId.id})assertEquals("간편결제",a.db.find(id).source);
        String[] msg={"지갑 카드 승인","****0123 8,700원 일시불 모퉁이커피"};
        assertTrue(MoneyListener.process(a,PKG,"new",msg,noon+300000));
        assertFalse(MoneyListener.process(a,PKG,"new",msg,noon+301000));
        Entry fresh=a.db.query(noon+300000,noon+310000).get(0);
        assertEquals("신한카드",fresh.source);assertEquals(14,fresh.payDay);
        assertEquals("신한카드",tx("카드(0123) 승인취소","8,700원 모퉁이커피",noon+500000,PKG).source);
        assertEquals("삼성카드",tx("삼성카드 0123 승인","8,700원 모퉁이커피",noon+600000,PKG).source);
        a.cards.open();render(a,true,"issuerRules");tap(a,"신한카드 끝 0123 자동 지정 해제");
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(CardLinks.rules(a.db).isEmpty());assertEquals("신한카드",a.db.find(seed.id).source);
        assertEquals("간편결제",spend(9,"0123").source);
    }
    @Test public void oneOnlyAndManualBillingProtected(){
        Entry one=spend(0,"3456"),two=spend(1,"3456"),three=spend(2,"3456");
        Entry four=spend(3,"3456");
        three.firstBill=three.date().plusDays(17).toEpochDay();three.discountType=Billing.RATE;three.discountValue=300;
        a.db.save(three,false);
        four.payDay=18;four.closeDay=3;a.db.save(four,false);
        a.db.saveCard(new Billing.Card("삼성카드",14,31),null);
        a.db.saveCard(new Billing.Card("현대카드",16,2),null);
        a.begin(one);choose("롯데카드");((CheckBox)find(a.root,"같은 카드에 자동 적용")).performClick();
        tap(a,"변경 저장");assertTrue(CardLinks.rules(a.db).isEmpty());assertTrue(a.db.find(one.id).issuerPinned);
        a.begin(two);choose("삼성카드");tap(a,"변경 저장");assertEquals(14,a.db.find(two.id).payDay);
        assertEquals("롯데카드",a.db.find(one.id).source);assertEquals(three.firstBill,a.db.find(three.id).firstBill);
        assertEquals(300,a.db.find(three.id).discountValue);assertEquals(18,a.db.find(four.id).payDay);
        a.begin(a.db.find(two.id));choose("현대카드");tap(a,"변경 저장");
        assertEquals(16,a.db.find(two.id).payDay);assertEquals(18,a.db.find(four.id).payDay);
        assertEquals("현대카드",spend(9,"3456").source);assertEquals("롯데카드",a.db.find(one.id).source);
    }
    @Test public void manualDigitsOrSingleOnly(){
        Entry one=tx("카드 승인","3,200원 한빛서점",noon,PKG);
        Entry two=tx("카드 승인","5,900원 한빛서점",noon-300000,PKG);
        a.begin(one);choose("롯데카드");assertNull(find(a.root,"같은 카드에 자동 적용"));tap(a,"변경 저장");
        assertEquals("롯데카드",a.db.find(one.id).source);assertEquals("간편결제",a.db.find(two.id).source);
        assertTrue(CardLinks.rules(a.db).isEmpty());Entry other=spend(4,"0008");
        a.begin(two);choose("우리카드");tap(a,"끝 4자리 입력  〉");
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();EditText f=(EditText)find(d.getWindow().getDecorView(),"카드 끝 4자리 입력");
        f.setText("08");d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();assertTrue(d.isShowing());
        f.setText("0008");d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();tap(a,"변경 저장");
        assertEquals("우리카드",a.db.find(other.id).source);assertEquals("0008",a.db.find(two.id).cardTail);
        assertEquals("우리카드",spend(6,"0008").source);
    }
    @Test public void migrationAndExplicitRecovery()throws Exception{
        StatusBarNotification sbn=HistoryTest.notice(PKG,3,"카드(4532) 승인","5,200원 모퉁이커피",0,noon);
        History h=MoneyListener.inspect(a,a.current,new StatusBarNotification[]{sbn},Collections.singleton(PKG),noon);
        Entry before=new Entry(h.items.get(0));before.cardTail="";a.db.save(before,false);
        SQLiteDatabase db=a.db.getWritableDatabase();db.execSQL("DROP TRIGGER forget_card");db.execSQL("DROP TABLE tx_card");db.execSQL("DROP TABLE issuer_rule");db.setVersion(7);
        reopen();assertEquals(8,a.db.getReadableDatabase().getVersion());assertEquals(5200,a.db.find(before.id).amount);
        a.go("history");a.history.load(()->h);HistoryTest.waitForPage();
        assertEquals(1,a.history.plan.known);assertEquals(1,a.history.plan.cardDetails.size());assertEquals("",a.db.find(before.id).cardTail);
        tap(a,"기존 1건에 카드 정보 보완");HistoryTest.waitForPage();
        assertEquals("4532",a.db.find(before.id).cardTail);assertEquals(1,a.db.raw(a.current).size());
        assertTrue(new History.Plan(h,a.db.raw(a.current)).cardDetails.isEmpty());
        a.db.remove(before.id);assertEquals(0,android.database.DatabaseUtils.queryNumEntries(a.db.getWritableDatabase(),"tx_card"));
    }
    @Test public void smsPreviewAndSettingsRoundTrip()throws Exception{
        History pasted=SmsInbox.paste("12/23 11:00 카드(0977) 승인 5,200원 모퉁이커피",a.current,a.today);
        Entry initial=pasted.items.get(0);a.db.save(initial,false);
        a.begin(initial);choose("하나카드");tap(a,"변경 저장");
        History sms=new History(a.current,SmsInbox.SOURCE);
        SmsInbox.add(sms,"[Web발신] 카드 0977 승인 13,500원 일시불 소담식당",noon,"sms",123);
        a.go("history");a.history.load(()->sms);HistoryTest.waitForPage();
        assertEquals("하나카드",a.history.plan.rows.get(0).entry.source);
        tap(a,"1건 저장");HistoryTest.waitForPage();assertEquals("하나카드",a.db.raw(a.current).get(0).source);
        char[] pw="test-only-081".toCharArray();
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();LedgerBackup.export(a.db,bytes,pw);
        clean(a);Entry keep=spend(2,"0977");
        LedgerBackup.Preview p=LedgerBackup.preview(a.db,new ByteArrayInputStream(bytes.toByteArray()),pw);
        assertEquals(2,p.counts[5]);assertEquals(1,p.counts[6]);LedgerBackup.apply(a.db,p,true);
        assertEquals(1,CardLinks.rules(a.db).size());assertEquals("간편결제",a.db.find(keep.id).source);
        assertEquals("0977",a.db.find(keep.id).cardTail);assertEquals(1,a.db.raw(a.current).size());
        clean(a);LedgerBackup.apply(a.db,LedgerBackup.preview(a.db,new ByteArrayInputStream(bytes.toByteArray()),pw),false);
        reopen();assertEquals(2,a.db.raw(a.current).size());assertEquals("0977",a.db.find(initial.id).cardTail);
        assertEquals("하나카드",CardLinks.rules(a.db).get("local.sms/0977").name);
    }
    @Test public void uncertainMatchesAndCanceledDraft(){
        Entry one=spend(0,"1324"),other=spend(1,"1324");
        a.begin(one);choose("롯데카드");a.back();
        assertTrue(CardLinks.rules(a.db).isEmpty());assertEquals("간편결제",a.db.find(one.id).source);
        a.begin(one);choose("롯데카드");tap(a,"변경 저장");
        assertEquals("롯데카드",a.db.find(other.id).source);
        assertEquals("신한카드",tx("신한(1324) 승인","8,900원 모퉁이커피",noon+500000,PKG).source);
        assertEquals("롯데카드",tx("결제 완료","****1324 8,900원 모퉁이커피",noon+600000,PKG).source);
        assertEquals("간편결제",tx("은행 출금","계좌 ****1324 8,900원 모퉁이커피",noon+700000,PKG).source);
        assertEquals("간편결제",tx("카드 1324 카드 5544 승인","8,900원 모퉁이커피",noon+800000,PKG).source);
    }
    @Test public void separateCardsAndRepaymentProtection(){
        Entry first=spend(3,"1000");
        Entry second=NoticeParser.parse("카드(2000) 승인","5,200원 일시불 모퉁이커피","간편결제",first.at+100).entry;
        second.pkg=PKG;second.signature="another";assertTrue(a.db.accept(second,true));assertEquals(SPEND,second.kind);
        first.months=3;first.payDay=14;first.closeDay=31;first.discountType=Billing.RATE;first.discountValue=300;
        first.advances=Collections.singletonList(Repayments.Advance.includingFirst(first.date().plusDays(1),2300,0,false));
        a.db.save(first,false);
        long before=Repayments.balanceOn(first,1,a.today);
        a.db.saveCard(new Billing.Card("신한카드",21,4),null);
        Entry seed=spend(6,"1000");a.begin(seed);choose("신한카드");tap(a,"변경 저장");
        Entry saved=a.db.find(first.id);assertTrue(Repayments.sameTerms(first,saved));assertEquals(before,Repayments.balanceOn(saved,1,a.today));
        assertEquals("신한카드",saved.source);assertEquals("간편결제",a.db.find(second.id).source);
        Entry refund=new Entry(first);refund.at=noon;refund.id=50;refund.kind=REFUND;refund.cardTail="2000";
        for(Entry r:Installments.project(Arrays.asList(first,refund),a.current,1))assertEquals(0,r.reversalOf);
    }
    @Test public void oldBackupStillOpens()throws Exception{
        // Test-only data exported by 0.8.0. No real messages or signing credentials.
        byte[] v1=Base64.getDecoder().decode("Qk1CAZpQQvY86+QDMvikUBxgwnYA52zODad4ts/RFLSTwWiW90eKfg587b3dGyQSSu9j23sq60IjvX5tmP3uzjqe9NeQLOMVzLrQS+c5Kr6ge0cGjTc5TBIyx5AU0LWUzGVsd1XBNLqKm4EdOuaiTPWLX6IvtB73HiyMZgyOKMmtOS7ulDR5TixdpMjy9od9A8kZe1p76kp2SaCmyoVPIN0oHUTQ5xYAOlWH7kswzSFiJ3vgaPWjp2ccKdeHI6/ZVqX4RtO9Z1nI5Hx/+GXobDiHPU77fr4JNynQoig/6El15aLgVq0J6oYIHSFxKyQlSlZQB7IL2RjRJDT3/L468p4C6SJbRN0orYqyoLmkF5vAoWvgt9Rt//z1fuKCMhi09FetSEL+dsZdHHpPnPJ5ANiJwqOxfHpSP0Y/UUNO0UFEZ0UAJcgcDVSqlcM5N8RmnitJxJEF5+3LZaloDZse+Q==");
        Entry seed=spend(1,"3456");a.begin(seed);choose("우리카드");tap(a,"변경 저장");
        LedgerBackup.Preview p=LedgerBackup.preview(a.db,new ByteArrayInputStream(v1),"example-only".toCharArray());
        assertTrue(p.legacy);assertEquals(1,p.counts[4]);LedgerBackup.apply(a.db,p,false);
        assertTrue(CardLinks.rules(a.db).isEmpty());assertEquals(1,a.db.cards().size());
        Entry e=a.db.raw(a.current).get(0);assertEquals(7300,e.amount);assertEquals("예시서점",e.name);assertEquals("",e.cardTail);
    }
}
