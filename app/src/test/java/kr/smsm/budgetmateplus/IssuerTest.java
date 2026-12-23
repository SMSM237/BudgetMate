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
    @Test public void maskedApprovalFromRecentAppliesToOtherShops(){
        Entry first=tx("본인123* 승인","7,500원 일시불 한빛서점",noon,PKG);
        Entry another=tx("승인","본인 123* 5,200원 모퉁이커피",noon-86400000L,PKG);
        a.tab(0);tap(a,"한빛서점");choose("신한카드");tap(a,"변경 저장");
        assertEquals("신한카드",a.db.find(first.id).source);
        assertEquals("신한카드",a.db.find(another.id).source);
        assertNotNull(find(a.root,"신한카드 본인123*  ·  카페"));
    }
    @Test public void savedVisibleMarkerFromVersionEightLinksAcrossMonths()throws Exception{
        SQLiteDatabase db=a.db.getWritableDatabase();
        // In 0.8.1 the display text could be the only remaining identifier.
        for(int i=0;i<5;i++){
            String[] title={"본인123*","한빛서점","가족123*","본인1234","본인123*"};
            db.execSQL("INSERT INTO tx(id,stamp,amount,kind,title,source,category,memo,pkg,signature) VALUES(?,?,?,?,?,?,?,?,?,?)",
                new Object[]{100+i,noon-(i==1?35:i)*86400000L,5200+i,SPEND,title[i],i==1?"본인 (123＊)":"간편결제","카페","기존 메모",i==4?"test.other":PKG,"old/"+i});
        }
        db.execSQL("INSERT INTO tx_card(tx_id,tail,issuer,pinned,auto_bill) VALUES(100,'','',1,0)");
        db.setVersion(8);reopen();
        tap(a,"본인123*");choose("신한카드");
        assertTrue(((CheckBox)find(a.root,"같은 카드에 자동 적용")).isChecked());
        assertNotNull(find(a.root,"신한카드 · 이 거래 포함 총 2건\n문자와 앱 알림의 본인123* 거래에도 적용해요."));
        render(a,true,"issuerMaskedWide");render(a,false,"issuerMaskedCover");
        tap(a,"변경 저장");reopen();
        for(int i:new int[]{100,101}){
            Entry e=a.db.find(i);assertEquals("신한카드",e.source);assertEquals("본인123*",e.cardTail);
            assertEquals("기존 메모",e.memo);assertEquals(5200+i-100,e.amount);
        }
        for(int i:new int[]{102,103,104})assertEquals("간편결제",a.db.find(i).source);
        assertTrue(MoneyListener.process(a,PKG,"next",new String[]{"본인123● 승인","8,200원 일시불 소담식당"},noon+300000));
        assertEquals("신한카드",a.db.query(noon+300000,noon+300001).get(0).source);
        assertEquals("신한카드",tx("본인123* 승인취소","8,200원 소담식당",noon+700000,PKG).source);
        assertEquals("간편결제",tx("본인1234 승인","5,000원 한빛서점",noon+900000,PKG).source);
        assertEquals("간편결제",tx("가족123* 승인","5,000원 한빛서점",noon+1000000,PKG).source);
        assertEquals("현대카드",tx("현대카드 본인123* 승인","5,000원 한빛서점",noon+1100000,PKG).source);
    }
    @Test public void maskedPaymentColumnInExistingAndNewStatements()throws Exception{
        String header="승인일,가맹점명,승인금액,이용카드\n";
        String rows="2026-12-23,한빛서점,4900,본인123*\n2026-12-21,소담식당,8200,본인 123＊\n2026-12-20,다른상점,7900,가족123*\n";
        History h=Statement.read(new ByteArrayInputStream((header+rows).getBytes("UTF-8")),a.current);
        for(Entry e:h.items)a.db.save(e,false);
        SQLiteDatabase db=a.db.getWritableDatabase();db.delete("tx_card",null,null);db.setVersion(8);reopen();
        tap(a,"한빛서점");choose("삼성카드");tap(a,"변경 저장");
        assertEquals("삼성카드",a.db.find(h.items.get(1).id).source);
        assertEquals("가족123*",a.db.find(h.items.get(2).id).source);
        assertEquals("간편결제",tx("본인123* 승인","4,300원 소담식당",noon,PKG).source);
        History next=Statement.read(new ByteArrayInputStream((header+rows+"2026-12-22,모퉁이커피,5200,본인123*\n").getBytes("UTF-8")),a.current);
        History.Plan plan=new History.Plan(next,a.db.raw(a.current));assertEquals(3,plan.known);
        assertEquals(1,a.db.importSelected(plan,plan.chosen()));
        assertEquals("삼성카드",a.db.query(noon-129600000L,noon-129600000L+1).get(0).source);
    }
    @Test public void maskedVariantsAmbiguityAndNonCardRejections(){
        for(String s:new String[]{"본인123*","[본인 123＊]","신한카드 본인(123*) 승인","본인 123X 일시불",
                "본인카드 123● 승인","KB 본인123• 이용","본인123* 12/23 09:15","본인123* 5,200원 승인","본인123* 본인123*"}){
            assertEquals(s,"본인123*",CardHint.tail(s));
        }
        assertEquals("가족123*",CardHint.tail("삼성카드 가족123* 결제"));
        assertEquals("본인12*3",CardHint.tail("본인12*3 승인"));
        assertEquals("본인*123",CardHint.manual("본인 *123"));
        assertEquals("123*",CardHint.tail("카드(123*) 승인"));
        for(String s:new String[]{"본인12** 승인","본인123** 승인","카드 123*  카드 124*","계좌 123* 승인",
                "본인123* 가족123*","승인번호 123* 승인","카드 123*-****-****-**88","본인123*원","본인123*4 승인",
                "승인번호(123*) 승인","카드 1234-****-****-111* 승인","본인123*-4567 승인","전화 010-123*-5678"}){
            assertEquals(s,"",CardHint.tail(s));
        }
        for(String s:new String[]{"123","12**","123**","본인***1","1111222233334444","주문123*","본인1234 승인"}){
            assertEquals("",CardHint.manual(s));assertFalse(CardLinks.validTail(s));
        }
        Entry note=new Entry();note.memo="본인123*";note.name="서점";note.source="간편결제";
        CardHint.fromFields(note);assertEquals("",note.cardTail);
        assertNull(SmsInbox.parse("본인123* 승인 인증번호 123456 5,200원",noon,false));
    }
    @Test public void oldNotificationWithNoNumberCanBeRepairedWithoutChangingIdentity()throws Exception{
        StatusBarNotification n=HistoryTest.notice(PKG,7,"결제 승인","5,200원 일시불 모퉁이커피",0,noon);
        History old=MoneyListener.inspect(a,a.current,new StatusBarNotification[]{n},Collections.singleton(PKG),noon);
        Entry e=old.items.get(0);assertEquals("",e.cardTail);a.db.save(e,false);
        n.getNotification().extras.putString(Notification.EXTRA_SUB_TEXT,"본인123*");
        History current=MoneyListener.inspect(a,a.current,new StatusBarNotification[]{n},Collections.singleton(PKG),noon);
        assertEquals(e.signature,current.items.get(0).signature);
        History.Plan plan=new History.Plan(current,a.db.raw(a.current));
        assertEquals(1,plan.known);assertEquals(0,plan.chosen().size());assertEquals(1,plan.cardDetails.size());
        assertEquals(1,CardLinks.recover(a.db,plan.cardDetails));assertEquals("본인123*",a.db.find(e.id).cardTail);
    }
    @Test public void selectMissingFromEditorAndRetainOnlyCheckedPurchases(){
        Entry one=tx("카드 승인","5,200원 모퉁이커피",noon,PKG);
        Entry two=tx("카드 승인","7,500원 한빛서점",noon-300000,PKG);
        Entry other=tx("카드 승인","8,100원 소담식당",noon-500000,PKG);
        Entry family=tx("가족123* 승인","1,200원 소담식당",noon-600000,PKG);
        tx("카드 승인","9,800원 다른앱",noon-700000,"test.other");
        tx("카드 승인","9,900원 다른달",noon-35*86400000L,PKG);
        a.tab(0);tap(a,"모퉁이커피");choose("롯데카드");tap(a,"끝 4자리 입력  〉");
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        EditText f=(EditText)find(d.getWindow().getDecorView(),"카드 끝 4자리 입력");
        f.setText("본인 123*");d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals("본인123*",a.edit.cardTail);
        tap(a,"번호 없는 거래 직접 선택");d=ShadowAlertDialog.getLatestAlertDialog();
        ListView rows=d.getListView();assertEquals(2,rows.getCount());assertFalse(rows.isItemChecked(0));
        assertTrue(rows.getItemAtPosition(0).toString().contains("한빛서점"));
        rows.performItemClick(rows.getAdapter().getView(0,null,rows),0,0);
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertNotNull(find(a.root,"번호 없는 거래 직접 선택 · 1건"));
        assertEquals("",a.db.find(two.id).cardTail);tap(a,"변경 저장");reopen();
        for(long id:new long[]{one.id,two.id}){
            assertEquals("본인123*",a.db.find(id).cardTail);assertEquals("롯데카드",a.db.find(id).source);
        }
        assertEquals("간편결제",a.db.find(other.id).source);assertEquals("",a.db.find(other.id).cardTail);
        assertEquals("가족123*",a.db.find(family.id).cardTail);
        assertEquals("롯데카드",tx("본인123* 승인","2,500원 한빛서점",noon+900000,PKG).source);
    }
    @Test public void smsAndMaskedBackupRoundTrip()throws Exception{
        History h=new History(a.current,SmsInbox.SOURCE);
        SmsInbox.add(h,"본인123* 승인 5,200원 모퉁이커피",noon,"sms",10);
        SmsInbox.add(h,"[Web발신] 본인 123＊ 승인 8,800원 소담식당",noon-600000,"mms",12);
        assertEquals(2,h.items.size());
        for(Entry e:h.items)a.db.save(e,false);
        a.tab(0);tap(a,"모퉁이커피");choose("하나카드");tap(a,"변경 저장");
        assertEquals("하나카드",a.db.find(h.items.get(1).id).source);
        char[] pw="test-only-082".toCharArray();ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        LedgerBackup.export(a.db,bytes,pw);clean(a);
        LedgerBackup.apply(a.db,LedgerBackup.preview(a.db,new ByteArrayInputStream(bytes.toByteArray()),pw),false);
        reopen();assertEquals("하나카드",CardLinks.rules(a.db).get("local.sms/본인123*").name);
        assertEquals("본인123*",a.db.find(h.items.get(1).id).cardTail);
        Entry paste=SmsInbox.paste("12/23 11:00 본인123* 승인 3,300원 한빛서점",a.current,a.today).items.get(0);
        CardLinks.prepare(paste,CardLinks.rules(a.db),a.db.cards());assertEquals("하나카드",paste.source);
    }
    @Test public void excelRestoreAndLaterFileStayLinked()throws Exception{
        long serial=a.today.toEpochDay()-LocalDate.of(1899,12,30).toEpochDay();
        String xml="<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData><row>"+
            "<c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c><c r=\"C1\" t=\"s\"><v>2</v></c>"+
            "<c r=\"D1\" t=\"inlineStr\"><is><t>결제수단</t></is></c></row>"+
            "<row><c r=\"A2\"><v>"+serial+"</v></c><c r=\"B2\" t=\"inlineStr\"><is><t>한빛서점</t></is></c>"+
            "<c r=\"C2\"><v>5500</v></c><c r=\"D2\" t=\"inlineStr\"><is><t>본인123*</t></is></c></row></sheetData></worksheet>";
        History x=Statement.read(HistoryTest.xlsx(xml),a.current);
        Entry e=x.items.get(0);assertEquals("본인123*",e.cardTail);a.db.save(e,false);
        a.db.getWritableDatabase().delete("tx_card",null,null);
        char[] pw="test-restore".toCharArray();
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();LedgerBackup.export(a.db,bytes,pw);clean(a);
        LedgerBackup.apply(a.db,LedgerBackup.preview(a.db,new ByteArrayInputStream(bytes.toByteArray()),pw),false);
        assertEquals("본인123*",a.db.find(e.id).cardTail);
        a.tab(0);tap(a,"한빛서점");choose("신한카드");tap(a,"변경 저장");
        Entry future=Statement.read(HistoryTest.xlsx(xml.replace("5500","6000")),a.current).items.get(0);
        CardLinks.prepare(future,CardLinks.rules(a.db),a.db.cards());assertEquals("신한카드",future.source);
        LedgerBackup.export(a.db,new ByteArrayOutputStream(),pw);
        assertEquals("신한카드",CardLinks.rules(a.db).get("@file/본인123*").name);
    }
    @Test public void missingWithoutMarkerIsAnExplicitOneOff(){
        Entry one=tx("카드 승인","5,200원 모퉁이커피",noon,PKG);
        Entry two=tx("카드 승인","7,500원 한빛서점",noon-300000,PKG);
        Entry skip=tx("카드 승인","8,800원 소담식당",noon-500000,PKG);
        a.tab(0);tap(a,"모퉁이커피");choose("삼성카드");tap(a,"번호 없는 거래 직접 선택");
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();ListView list=d.getListView();
        list.performItemClick(list.getAdapter().getView(0,null,list),0,0);
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        tap(a,"변경 저장");reopen();
        assertTrue(CardLinks.rules(a.db).isEmpty());assertTrue(a.db.find(two.id).issuerPinned);
        assertEquals("삼성카드",a.db.find(one.id).source);assertEquals("삼성카드",a.db.find(two.id).source);
        assertEquals("간편결제",a.db.find(skip.id).source);
    }
    @Test public void sameCardAcrossTextAndAppDoesNotDependOnCategory(){
        Entry app=tx("본인123* 승인","5,200원 모퉁이커피",noon,PKG);
        Entry sms=tx("본인123* 승인","68,000원 통신요금",noon-86400000L,"local.sms");
        sms.category="주거·통신";sms.confirmed=true;sms.memo="정기 결제";a.db.save(sms,false);
        Entry conflict=tx("현대카드 본인123* 승인","51,000원 전기요금",noon-400000,"local.mms");
        a.tab(0);tap(a,"모퉁이커피");choose("신한카드");tap(a,"변경 저장");reopen();
        Entry updated=a.db.find(sms.id);
        assertEquals("주거·통신",updated.category);assertEquals("정기 결제",updated.memo);
        assertEquals("신한카드",updated.source);assertEquals("현대카드",a.db.find(conflict.id).source);
        assertEquals("신한카드",tx("본인123* 승인취소","5,200원 모퉁이커피",noon+900000,"local.mms").source);
        assertEquals("신한카드",tx("본인123* 승인","1,200원 소담식당",noon+1200000,"com.samsung.android.messaging").source);
        assertEquals("간편결제",tx("가족123* 승인","5,200원 모퉁이커피",noon+1400000,"local.sms").source);
        assertEquals("간편결제",tx("본인123* 승인","5,200원 모퉁이커피",noon+1600000,"test.other").source);
    }
    @Test public void textToAppAndRecoveryAfterCategoryConfirmation(){
        Entry seed=tx("카드 0987 승인","5,200원 모퉁이커피",noon,"local.sms");
        Entry app=tx("카드 0987 승인","64,000원 아파트관리비",noon-700000,PKG);
        Entry old=tx("카드 승인","35,000원 수도요금",noon-900000,PKG);
        old.confirmed=true;old.category="주거·통신";a.db.save(old,false);
        a.begin(seed);choose("하나카드");tap(a,"변경 저장");
        assertEquals("하나카드",a.db.find(app.id).source);
        Entry recovered=new Entry(old);recovered.source="하나카드";recovered.cardTail="0987";recovered.issuerHint="하나카드";
        assertEquals(1,CardLinks.recover(a.db,Collections.singletonMap(old.id,recovered)));
        assertFalse(a.db.find(old.id).issuerPinned);assertEquals("하나카드",a.db.find(old.id).source);
        assertEquals("주거·통신",a.db.find(old.id).category);
        assertEquals("하나카드",tx("카드(0987) 승인","35,900원 도시가스",noon+600000,PKG).source);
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
        reopen();assertEquals(10,a.db.getReadableDatabase().getVersion());assertEquals(5200,a.db.find(before.id).amount);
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
