package kr.smsm.budgetmateplus;

import android.app.*;
import android.database.sqlite.SQLiteDatabase;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static kr.smsm.budgetmateplus.AppTest.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Review.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ReviewTest {
    final IssuerTest t=new IssuerTest();
    MainActivity a;
    static final String PKG=IssuerTest.PKG,SMS="local.sms";
    @Before public void setup(){t.start();a=t.a;}
    @After public void teardown(){t.stop();}
    Entry tx(int days,String shop,int amount,String cat,String pkg,String marker){
        Entry e=t.tx(marker+" 승인",amount+"원 일시불 "+shop,t.noon-86400000L*days,pkg);
        e.name=shop;e.category=cat;e.confirmed=!UN.equals(cat);e.memo="테스트 메모";a.db.save(e,false);return e;
    }
    void done(boolean yes){
        AlertDialog dlg=ShadowAlertDialog.getLatestAlertDialog();assertTrue(dlg.isShowing());
        dlg.getButton(yes?AlertDialog.BUTTON_POSITIVE:AlertDialog.BUTTON_NEGATIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    void pick(String name){
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();ListView list=d.getListView();
        for(int i=0;i<list.getCount();i++)if(list.getItemAtPosition(i).toString().equals(name)){
            list.performItemClick(list.getAdapter().getView(i,null,list),i,i);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();return;
        }
        fail(name);
    }
    @Test public void filterAndAssignFromBothScreens()throws Exception{
        Entry bills=tx(0,"도시가스",61000,"주거·통신",SMS,"본인123*");
        Entry one=tx(1,"오후정원",5200,UN,PKG,"본인123*");
        Entry two=tx(2,"모퉁이커피",4500,UN,SMS,"본인123*");
        Entry kept=tx(3,"한빛서점",9800,UN,PKG,"신한카드(7824)");
        Entry last=tx(4,"소담식당",16000,"식비",PKG,"카드(5432)");
        tx(5,"생활상점",5800,"생활",PKG,"카드");
        tx(6,"푸른약국",6600,"건강",PKG,"카드(5432)");
        tx(40,"지난달",8900,UN,PKG,"본인123*");
        add(a,"내 계좌",5000,UN,"은행",MOVE,9,30,0);
        add(a,"급여",12000,UN,"은행",INCOME,9,45,0);
        add(a,"현금 지출",1000,"기타","현금",SPEND,10,30,0);
        a.tab(0);tap(a,"거래 정리");assertEquals(6,a.review.rows.size());
        assertTrue(a.review.rows.get(0).needsIssuer);assertFalse(a.review.rows.get(0).needsCategory);
        tap(a,"오후정원 5,200원 선택");tap(a,"모퉁이커피 4,500원 선택");
        render(a,true,"reviewWide");render(a,false,"reviewCover");
        assertEquals(2,a.review.selected.size());
        tap(a,"둘 다 필터");assertTrue(a.review.selected.isEmpty());assertEquals(2,a.review.rows.size());
        tap(a,"미분류 필터");assertEquals(3,a.review.rows.size());
        tap(a,"전체 기간");assertEquals(4,a.review.rows.size());tap(a,"전체 기간");
        tap(a,"카드 표시 선택");pick("본인123*");assertEquals(2,a.review.rows.size());
        tap(a,"전체 선택");assertEquals(2,a.review.chosen().size());
        tap(a,"분류 지정");CategoryTest.pick("카페");done(false);
        assertEquals(UN,a.db.find(one.id).category);assertEquals(2,a.review.selected.size());
        tap(a,"분류 지정");CategoryTest.pick("카페");done(true);
        assertEquals(0,a.review.rows.size());
        for(Entry e:new Entry[]{one,two}){
            Entry after=a.db.find(e.id);assertEquals("카페",after.category);assertEquals(e.source,after.source);
            assertFalse(after.issuerPinned);assertTrue(after.confirmed);assertFalse(after.autoCategory);
        }
        assertEquals(UN,a.db.find(kept.id).category);
        tap(a,"카드사 미지정 필터");assertEquals(3,a.review.rows.size());
        tap(a,"출처 선택");pick("문자");assertEquals(2,a.review.rows.size());
        tap(a,"전체 선택");t.choose("삼성카드");done(true);
        assertEquals(0,a.review.rows.size());
        assertEquals("주거·통신",a.db.find(bills.id).category);
        assertEquals("삼성카드",a.db.find(bills.id).source);assertTrue(a.db.find(two.id).issuerPinned);
        assertEquals("간편결제",a.db.find(one.id).source);assertEquals("간편결제",a.db.find(last.id).source);
        a.tab(1);tap(a,"거래 정리");tap(a,"전체 필터");assertEquals(8,a.review.rows.size());
        tap(a,"오후정원 거래 수정");assertEquals(one.id,a.edit.id);
    }
    @Test public void inboxAndAndroidNotificationUseTheSameMarkerInRecentHistory()throws Exception{
        History messages=new History(a.current,SmsInbox.SOURCE);
        SmsInbox.add(messages,"[Web발신] 본인 123＊ 승인 68,000원 일시불 통신요금",t.noon,"sms",11);
        History.Plan plan=new History.Plan(messages,a.db.raw(a.current));
        assertEquals(1,a.db.importSelected(plan,plan.chosen()));
        Entry sms=a.db.raw(a.current).get(0);sms.category="주거·통신";sms.confirmed=true;a.db.save(sms,false);
        android.service.notification.StatusBarNotification n=HistoryTest.notice(PKG,3,"카드 승인","5,200원 일시불 모퉁이커피",0,t.noon-600000);
        n.getNotification().extras.putString(android.app.Notification.EXTRA_SUB_TEXT,"본인(123●)");
        History app=MoneyListener.inspect(a,a.current,new android.service.notification.StatusBarNotification[]{n},Collections.singleton(PKG),t.noon);
        assertEquals("본인123*",app.items.get(0).cardTail);assertEquals("본인123*",sms.cardTail);
        assertTrue(a.db.accept(app.items.get(0),true));
        a.tab(0);tap(a,"모퉁이커피");t.choose("삼성카드");
        assertNotNull(find(a.root,"삼성카드 · 이 거래 포함 총 2건\n문자와 앱 알림의 본인123* 거래에도 적용해요."));
        tap(a,"변경 저장");t.reopen();assertEquals("삼성카드",a.db.find(sms.id).source);
        assertEquals("주거·통신",a.db.find(sms.id).category);assertEquals(2,a.db.raw(a.current).size());
        History next=new History(a.current,SmsInbox.SOURCE);
        SmsInbox.add(next,"본인123* 승인 3,400원 일시불 오후정원",t.noon+900000,"mms",12);
        History.Plan importPlan=new History.Plan(next,a.db.raw(a.current));
        assertEquals(1,a.db.importSelected(importPlan,importPlan.chosen()));
        assertEquals("삼성카드",a.db.raw(a.current).get(0).source);
    }
    @Test public void previousVersionRuleAppliesToExistingSmsAndBackup()throws Exception{
        // Synthetic ledger exported by 0.8.2 with an app-only rule and a categorized SMS.
        byte[] data=Base64.getDecoder().decode("Qk1CAha/Nza+xvfevBx5prj6jn93K1UVjXKF3vxs6VxQPlFp2q5xuJFdIrPy9KglEtKiYRlqxx2Ui+km34OsesqP24IKgCfIWPTTlbaY8EMmYLZJRaB7+Bnpl7pi+oL31HYcA+AH+1+LIuaKtB6uDkE2nMq+y7PSVhxMAXgZbp1N5iNyPZnW0t9xJFa4aXtwb5U6wDb3TCtfHIbeUplIExzn0B4HEIxh/tR36/y0JsLW2DJaMSsKO3Lls9QC9sDdGe8+dCxWUfK75mbaj2invxPzEjuMimBvNinHph4LIgQ6MnT+sgDDAxdCrDLt44C7PzfmYFiyOmESz8t8T6r1lYyAU/XaKlFRqcbK/8NeuoZageVQQBb9DKaFHWoKl60PMTzqO6+ehYDZPMB0EfOqze77gdnWC/9R9xm0KkdpkQt8OHvdEIacQDX7NacT9DnTB1vIUXGWiPUJ9sUKd/nP1Lzet7m65qWl7M5xVdRCagvGn5AIaZLeRcbtoInJ/l1J15pyd5z6S8i1QUaNEl7xaCKKj+HyyexnIgliu5sE1/7dabPU1Lfdae23WrUqAXl725vMemrezYUbuQkalnoTMaBD91w5dh5Ori5tuz+ziuOIeYtSgxPuxSfLY4kp8mSS7URDQEGMEkzRI7LBmavpX0jK79KeTSsz43Owog8xGuqs32xi62BSTNMb53FMJaszBlDaukUDcDqh8G4nYWtBxGsD6PaAYOalNsuSKQacHxekjXPaicFx1U9nPmRDmKUx52CCenmA84hNMW1GIIG5Qk7e82tOKPAIhTmgT2OQfgO1kw+ZV+XyNHRP3JB/wf/hgMJIP6VUyAK6cT2slUpoDmGjm+XdROddBjZ46oaeoMgytOJ7q0PQ2KYcSfof7JKIGRQZm9kJpn8qJwxI/k6fHUiR15DhdxAPy9dZL+D5");char[] pw="sample-only-v2".toCharArray();
        LedgerBackup.Preview p=LedgerBackup.preview(a.db,new ByteArrayInputStream(data),pw);
        assertFalse(p.hasCardState);LedgerBackup.apply(a.db,p,false);
        a.tab(0);tap(a,"거래 정리");assertEquals(1,a.review.rows.size());
        Item sms=a.review.rows.get(0);assertEquals("신한카드",sms.suggested);
        tap(a,"저장한 카드 규칙 적용");done(true);assertTrue(a.review.rows.isEmpty());
        assertEquals("주거·통신",a.db.find(sms.row.id).category);
        assertEquals("신한카드",a.db.find(sms.row.id).source);
        assertEquals(2,a.db.raw(a.current).size());
        Entry noId=tx(1,"소담식당",6300,UN,PKG,"카드");
        ByteArrayOutputStream out=new ByteArrayOutputStream();LedgerBackup.export(a.db,out,pw);clean(a);
        p=LedgerBackup.preview(a.db,new ByteArrayInputStream(out.toByteArray()),pw);assertTrue(p.hasCardState);
        LedgerBackup.apply(a.db,p,false);t.reopen();
        assertEquals(CARD_SET,a.db.find(sms.row.id).cardState);
        assertEquals(CARD_PENDING,a.db.find(noId.id).cardState);
        assertEquals("신한카드",t.tx("본인123* 승인","4,800원 한빛서점",t.noon+500000,SMS).source);
    }
    @Test public void ambiguousRulesAndManualExceptionStayProtected(){
        Entry one=tx(0,"한빛서점",6200,UN,PKG,"본인123*");
        Entry other=tx(1,"소담식당",8800,UN,"test.other","본인123*");
        a.begin(one);t.choose("신한카드");tap(a,"변경 저장");
        a.begin(other);t.choose("하나카드");tap(a,"변경 저장");
        Entry unknown=tx(2,"오후정원",5100,"카페",SMS,"본인123*");assertEquals("간편결제",unknown.source);
        Entry identified=tx(3,"오후정원",5100,"카페",SMS,"하나카드 본인123*");assertEquals("하나카드",identified.source);
        assertEquals("신한카드",a.db.find(one.id).source);assertEquals("하나카드",a.db.find(other.id).source);
        a.tab(0);tap(a,"거래 정리");assertEquals(1,a.review.rows.size());assertEquals("",a.review.rows.get(0).suggested);
        tap(a,"전체 선택");t.choose("롯데카드");done(true);
        a.begin(a.db.find(one.id));t.choose("우리카드");tap(a,"변경 저장");
        assertEquals("롯데카드",a.db.find(unknown.id).source);
    }
    @Test public void staleSelectionRollsBackAndAllPagesUseOriginalRows(){
        Entry first=tx(0,"통신요금",120000,UN,SMS,"본인123*");
        first.months=12;first.payDay=14;first.closeDay=31;first.discountType=Billing.RATE;first.discountValue=300;
        a.db.save(first,false);
        SQLiteDatabase db=a.db.getWritableDatabase();db.beginTransaction();
        try{
            for(int i=0;i<305;i++){
                Entry e=new Entry();e.name="상점 "+i;e.at=t.noon-100000-i*1000;e.amount=4000+i;e.category=UN;
                e.source="현금";a.db.save(e,false);
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        a.tab(1);tap(a,"거래 정리");tap(a,"미분류 필터");tap(a,"전체 선택");
        List<Item> all=a.review.chosen();assertEquals(306,all.size());assertEquals(55,a.review.visible.size());
        a.db.remove(all.get(304).row.id);
        try{Review.apply(a.db,all,SET_CATEGORY,"생활");fail();}catch(Review.Changed expected){}
        assertEquals(UN,a.db.find(first.id).category);
        List<Item> now=Review.load(a.db,a.current);
        assertEquals(305,Review.apply(a.db,now,SET_CATEGORY,"주거·통신"));
        Entry e=a.db.find(first.id);assertEquals("주거·통신",e.category);assertEquals(12,e.months);
        assertEquals(300,e.discountValue);assertEquals(14,e.payDay);assertEquals(first.amount,e.amount);
        assertEquals("본인123*",e.cardTail);assertEquals("테스트 메모",e.memo);
        assertEquals(1,Review.load(a.db,a.current).stream().filter(i->i.needsIssuer).count());
    }
    @Test public void savedRuleRunsOnlyOnSelectedMatchesAndRepairsOnlyLegacyPlaceholders(){
        Entry app=tx(0,"한빛서점",3200,UN,PKG,"본인123*");
        Entry gas=tx(1,"도시가스",62000,"주거·통신",SMS,"본인123*");
        Entry tel=tx(2,"통신요금",29000,"주거·통신",SMS,"본인123*");
        Entry manual=tx(3,"약국",4500,"건강",SMS,"본인123*");
        for(Entry old:new Entry[]{gas,tel,manual}){
            old.source=old==manual?"롯데카드":"문자";old.issuerPinned=true;
            a.db.save(old,false);
        }
        a.begin(app);t.choose("신한카드");tap(a,"변경 저장");
        SQLiteDatabase db=a.db.getWritableDatabase();
        db.execSQL("ALTER TABLE tx_card DROP COLUMN card_state");db.setVersion(9);t.reopen();
        tap(a,"거래 정리");assertEquals(2,a.review.rows.size());
        assertTrue(a.db.find(manual.id).issuerPinned);
        assertTrue(a.review.applyRules.getText().toString().endsWith("2건"));
        tap(a,"도시가스 62,000원 선택");
        assertTrue(a.review.applyRules.getText().toString().endsWith("1건"));
        tap(a,"저장한 카드 규칙 적용");done(true);
        assertEquals("신한카드",a.db.find(gas.id).source);assertEquals("주거·통신",a.db.find(gas.id).category);
        assertEquals("문자",a.db.find(tel.id).source);assertEquals("롯데카드",a.db.find(manual.id).source);
        assertEquals(1,a.review.rows.size());
    }
    @Test public void noMarkerCanBeExplicitlySelectedAcrossChannels(){
        Entry app=tx(0,"오후정원",4200,UN,PKG,"본인123*");
        Entry sms=tx(1,"통신요금",51000,"주거·통신",SMS,"카드");
        Entry other=tx(2,"도시가스",29000,"주거·통신",SMS,"카드");
        a.begin(app);t.choose("신한카드");tap(a,"번호 없는 거래 직접 선택");
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();ListView list=d.getListView();
        assertEquals(2,list.getCount());assertTrue(list.getItemAtPosition(0).toString().contains("문자"));
        list.performItemClick(list.getAdapter().getView(0,null,list),0,0);done(true);tap(a,"변경 저장");
        assertEquals("신한카드",a.db.find(sms.id).source);assertEquals("본인123*",a.db.find(sms.id).cardTail);
        assertEquals("주거·통신",a.db.find(sms.id).category);assertEquals("",a.db.find(other.id).cardTail);
        assertEquals("간편결제",a.db.find(other.id).source);
    }
    @Test public void realV9SchemaAndImportedHousingCategory()throws Exception{
        String csv="승인일,가맹점명,승인금액,이용카드,카테고리\n2026-12-22,아파트관리비,68000,본인123*,주거/통신\n";
        Entry file=Statement.read(new ByteArrayInputStream(csv.getBytes("UTF-8")),a.current).items.get(0);a.db.save(file,false);
        tx(0,"소담식당",6200,UN,PKG,"본인123*");
        SQLiteDatabase db=a.db.getWritableDatabase();
        db.execSQL("ALTER TABLE tx_card DROP COLUMN card_state");db.setVersion(9);t.reopen();
        assertEquals(10,a.db.getReadableDatabase().getVersion());
        assertEquals("주거·통신",a.db.find(file.id).category);
        tap(a,"거래 정리");assertEquals(2,a.review.rows.size());
        tap(a,"출처 선택");pick("거래 파일");assertEquals(1,a.review.rows.size());
        tap(a,"전체 선택");t.choose("신한카드");done(true);
        assertEquals("신한카드",a.db.find(file.id).source);assertEquals("주거·통신",a.db.find(file.id).category);
    }
}
