package kr.smsm.budgetmateplus;

import android.app.*;
import android.content.*;
import android.database.sqlite.*;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import static kr.smsm.budgetmateplus.AppTest.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.RepaymentTest.accept;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BackupTest {
    MainActivity a;
    ActivityController<MainActivity> ctl;
    char[] password="테스트용 암호 123".toCharArray();
    @Before public void start(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();reset();
        a.today=LocalDate.of(2026,12,23);a.anchor=a.today;a.refresh();
    }
    void reset(){a.db.getWritableDatabase().delete("card_schedule",null,null);clean(a);}
    @After public void stop(){reset();ctl.pause().stop().destroy();}
    void reopen(){a.db.close();Book.single=null;a.db=Book.open(a);a.tab(0);}
    byte[] backup()throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        LedgerBackup.export(a.db,bytes,password);return bytes.toByteArray();
    }
    LedgerBackup.Preview load(byte[] b)throws Exception{
        return LedgerBackup.preview(a.db,new ByteArrayInputStream(b),password);
    }
    Entry buy(String card,int day,int cutoff){
        Entry e=new Entry();e.source=card;e.name="예시문구점";e.kind=SPEND;e.amount=32000;
        e.at=epoch(a.today.minusDays(4));e.payDay=day;e.closeDay=cutoff;e.category="쇼핑";a.db.save(e,false);return e;
    }
    Entry seed(){
        a.pref.edit().putInt("start",17).putBoolean("car",true).putBoolean("carMotion",false).putBoolean("motion",false)
            .putBoolean("dedup",false).putStringSet("apps",new HashSet<>(Arrays.asList("test.bank","test.wallet")))
            .putBoolean("widgetCar",true).putBoolean("hideWidget",false).putBoolean("widgetMotion",false).commit();
        a.refresh();a.db.setLimit(month(YearMonth.of(2026,9),17),900000);
        a.db.saveBudget(a.current,a.today,1500000,120000);
        a.db.saveCard(new Billing.Card("한빛카드",14,31),null);
        a.db.saveCard(new Billing.Card("여행 전용",7,21),null);
        Entry e=buy("한빛카드",14,31);e.amount=2400100;e.months=24;e.discountType=Billing.RATE;e.discountValue=300;
        e.firstBill=LocalDate.of(2027,1,15).toEpochDay();e.memo="겨울 선물\n두 번째 줄";e.confirmed=true;
        e.signature="notice-example";e.pkg="test.wallet";
        e.advances=Collections.singletonList(Repayments.Advance.includingFirst(a.today,650000,0,false));
        a.db.save(e,true);assertFalse(a.db.labels().isEmpty());
        add(a,"사과농장",20000,"식비","현금",SPEND,11,0,100);
        add(a,"중고 판매",13000,"수입","한빛은행",INCOME,13,25,0);
        Entry income=a.db.read("title='중고 판매'",null).get(0);a.db.setBudgetIncome(income,true);
        add(a,"정기 적금",50000,"기타","한빛은행",SPEND,11,25,1);
        add(a,"정기 적금",50000,"수입","새벽은행",INCOME,11,26,1);
        assertTrue(a.db.pair(a.db.candidates(a.current).get(0),true,true));
        return e;
    }
    void verifySettings(){
        assertEquals(17,a.start);assertEquals(1620000,a.db.allowance(a.current));
        assertEquals(1500000,a.db.allowance(cycle(a.current.to,a.start)));
        assertEquals(900000,a.db.limit(month(YearMonth.of(2026,10),17)));
        assertEquals(2,a.db.cards().size());assertEquals(7,a.db.cards().get("여행전용").day);
        assertEquals(21,a.db.cards().get("여행전용").close);assertFalse(a.db.labels().isEmpty());
        assertTrue(a.pref.getBoolean("car",false));assertTrue(BudgetWidget.car(a));assertFalse(BudgetWidget.hidden(a));
        assertFalse(BudgetWidget.motion(a));assertFalse(a.pref.getBoolean("motion",true));assertFalse(a.pref.getBoolean("carMotion",true));
        assertFalse(a.pref.getBoolean("dedup",true));assertEquals(2,MoneyListener.sources(a).size());
    }
    @Test public void completeRoundTripIncludesUnusedCardPeerAndHistory()throws Exception{
        Entry e=seed();byte[] b=backup();assertFalse(Arrays.equals(b,backup()));
        assertFalse(new String(b,StandardCharsets.UTF_8).contains("여행 전용"));
        reset();LedgerBackup.Preview p=load(b);
        assertTrue(a.db.cards().isEmpty());assertEquals(0,a.db.limit(a.current));assertTrue(a.db.read("1",null).isEmpty());
        assertEquals(2,p.counts[0]);assertEquals(2,p.counts[1]);assertEquals(1,p.counts[2]);assertEquals(5,p.counts[4]);
        LedgerBackup.apply(a.db,p,false);reopen();verifySettings();
        Entry restored=a.db.find(e.id);assertEquals(e.memo,restored.memo);assertEquals(e.signature,restored.signature);
        assertEquals(e.firstBill,restored.firstBill);assertEquals(e.discountValue,restored.discountValue);
        assertEquals(1678097,Billing.charges(restored,a.start).get(0).remaining);assertTrue(restored.confirmed);
        assertEquals(5,a.db.read("1",null).size());assertEquals(2,a.db.read("peer>0",null).size());
        assertEquals(50000,new Summary(a.db.list(a.period)).savings);assertEquals(13000,new Summary(a.db.list(a.period)).extra);
    }
    @Test public void settingsOnlyKeepsEvenCollidingTransactionIds()throws Exception{
        seed();byte[] b=backup();reset();Entry other=buy("새 카드",23,10);
        LedgerBackup.apply(a.db,load(b),true);reopen();verifySettings();
        assertEquals(1,a.db.read("1",null).size());assertEquals(23,a.db.find(other.id).payDay);
        assertEquals("새 카드",a.db.find(other.id).source);
    }
    @Test public void wrongPassphraseCorruptionAndTruncationDoNotChangeData()throws Exception{
        Entry e=seed();byte[] b=backup();
        assertThrows(GeneralSecurityException.class,()->LedgerBackup.preview(a.db,new ByteArrayInputStream(b),"incorrect".toCharArray()));
        assertThrows(GeneralSecurityException.class,()->load(Arrays.copyOf(b,b.length-1)));
        b[b.length/2]^=1;assertThrows(GeneralSecurityException.class,()->load(b));
        b[b.length/2]^=1;
        // A forged but supported version must fail authentication. An unknown version
        // must be rejected while reading the header, before any restore is attempted.
        b[3]=2;assertThrows(GeneralSecurityException.class,()->load(b));
        b[3]=0;assertThrows(IOException.class,()->load(b));verifySettings();assertNotNull(a.db.find(e.id));
    }
    @Test public void arrivalAfterPreviewBlocksOverwrite()throws Exception{
        seed();LedgerBackup.Preview p=load(backup());
        Entry other=buy("다른카드",15,30);
        assertThrows(LedgerBackup.Changed.class,()->LedgerBackup.apply(a.db,p,false));
        assertEquals(6,a.db.read("1",null).size());assertNotNull(a.db.find(other.id));
        LedgerBackup.Preview second=load(backup());a.pref.edit().putInt("start",21).commit();
        assertThrows(LedgerBackup.Changed.class,()->LedgerBackup.apply(a.db,second,true));
        assertEquals(21,a.pref.getInt("start",1));
    }
    @Test public void transactionFailureRollsBackAllTablesAndOptions()throws Exception{
        seed();byte[] b=backup();reset();Entry original=buy("봄카드",12,30);a.db.saveCard(new Billing.Card("봄카드",12,30),null);
        LedgerBackup.Preview p=load(b);
        SQLiteDatabase db=a.db.getWritableDatabase();db.execSQL("CREATE TRIGGER fail_tx BEFORE INSERT ON tx BEGIN SELECT RAISE(ABORT,'test'); END");
        try{assertThrows(SQLiteException.class,()->LedgerBackup.apply(a.db,p,false));}
        finally{db.execSQL("DROP TRIGGER fail_tx");}
        reopen();assertEquals(1,a.start);assertEquals(1,a.db.cards().size());assertEquals(12,a.db.cards().get("봄카드").day);
        assertEquals(0,a.db.limit(a.period));assertEquals("봄카드",a.db.find(original.id).source);assertTrue(a.db.labels().isEmpty());
    }
    @Test public void optionsJournalResumesOnceAfterProcessRestart()throws Exception{
        seed();ByteArrayOutputStream opts=new ByteArrayOutputStream();
        new LedgerBackup.Options(a.pref).write(new DataOutputStream(opts));
        SQLiteDatabase db=a.db.getWritableDatabase();db.execSQL("CREATE TABLE IF NOT EXISTS restore_pending(id INTEGER PRIMARY KEY,options BLOB NOT NULL)");
        db.execSQL("INSERT OR REPLACE INTO restore_pending VALUES(1,?)",new Object[]{opts.toByteArray()});
        a.pref.edit().clear().commit();reopen();verifySettings();
        a.pref.edit().putInt("start",25).commit();reopen();assertEquals(25,a.start);
    }
    @Test public void csvAndPastedTextRecoverUnusedCardsWithoutOverwriting()throws Exception{
        Entry first=buy("신한카드",14,31);buy("신한쏠페이",14,31);
        buy("여름카드",23,10);buy("여름카드",24,9);
        buy("가을카드",12,2);buy("현금",14,31);buy("이름만 있는 카드",0,0);
        a.db.saveCard(new Billing.Card("가을카드",18,3),null);
        a.go("settings");tap(a,"백업 및 복원");tap(a,"카드 및 설정 복구");
        LegacySettings l=a.backup.legacy;l.scan("월 예산\n기본 1,400,000원  ·  증액 100,000원\n월 시작일 매월 15일  ·  12월 15일 ~ 1월 14일\n예산 위젯\n자동차 · 응원 문구\n고양이 움직임\n등록한 카드 2개\n겨울 전용\n매월 7일 결제  ·  말일 마감\n수정 삭제\n오류카드 매월 39일 결제 · 10일 마감");
        assertEquals(2,l.chosen().size());assertEquals(1,l.ignored);assertEquals(0,l.groups.get("여름카드").selected);
        assertEquals(2,l.groups.get("신한카드").choices.get(14*32+31).count);assertFalse(l.useSettings);
        a.show();render(a,true,"backupLegacy");l.useSettings=true;
        assertEquals(2,l.save(l.chosen()));reopen();assertEquals(0,l.save(l.chosen()));
        assertEquals(3,a.db.cards().size());assertEquals(18,a.db.cards().get("가을카드").day);
        assertNull(a.db.cards().get("여름카드"));assertEquals(31,a.db.cards().get("겨울전용").close);
        assertEquals(7,a.db.cards().get("겨울전용").day);assertEquals(14,a.db.find(first.id).payDay);
        assertEquals(15,a.start);assertEquals(1500000,a.db.allowance(a.current));assertTrue(BudgetWidget.hidden(a));
        assertTrue(BudgetWidget.car(a));assertFalse(a.pref.getBoolean("car",true));
    }
    @Test public void olderCsvCanRestoreCardEvenAfterRepeatImport()throws Exception{
        String csv="\ufeff날짜,시간,종류,금액(원),사용처,카테고리,결제수단,메모,할부개월,연이율(%),시작회차,중도상환기록,카드결제일,이용마감일,첫결제일,청구할인액,청구할인율,할인한도,예산반영\r\n"+
            "2026-12-17,10:00,지출,200000,서점,교육,한빛카드,,1,0%,1,,14,31,2027-01-15,10000,,,0\r\n";
        Uri u=Uri.parse("content://example/old.csv");
        for(int j=0;j<2;j++){
            Shadows.shadowOf(a.getContentResolver()).registerInputStream(u,HistoryTest.input(csv));
            a.go("history");a.onActivityResult(HistoryPage.MIGRATE,Activity.RESULT_OK,new Intent().setData(u));HistoryTest.waitForPage();
            if(j==0){tap(a,"1건 저장");HistoryTest.waitForPage();ShadowAlertDialog.getLatestAlertDialog().dismiss();}
            else{assertEquals(1,a.history.plan.known);tap(a,"카드 및 설정 복구");}
        }
        tap(a,"선택한 내용 확인");accept();assertEquals(14,a.db.cards().get("한빛카드").day);
        assertEquals(31,a.db.cards().get("한빛카드").close);assertEquals(1,a.db.read("1",null).size());
        assertEquals(LocalDate.of(2027,1,15),Billing.first(a.db.read("1",null).get(0)));
    }
    @Test public void backupScreenAndConfirmOnlyAfterPreview()throws Exception{
        seed();a.go("settings");tap(a,"백업 및 복원");render(a,false,"backupHome");render(a,true,"backupWide");
        byte[] b=backup();reset();a.go("backup");Uri uri=Uri.parse("content://example/saved.bmb");
        Shadows.shadowOf(a.getContentResolver()).registerInputStream(uri,new ByteArrayInputStream(b));
        a.onActivityResult(BackupPage.OPEN,Activity.RESULT_OK,new Intent().setData(uri));
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        ((EditText)find(d.getWindow().getDecorView(),"백업 암호")).setText(new String(password));accept();
        HistoryTest.waitForPage();assertNotNull(a.backup.status,a.backup.plan);assertTrue(a.db.cards().isEmpty());
        render(a,true,"backupPreview");tap(a,"거래 유지하고 설정만 복원");
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertTrue(a.db.cards().isEmpty());tap(a,"거래와 설정 모두 복원");accept();HistoryTest.waitForPage();
        assertNull(a.backup.plan);verifySettings();assertEquals(5,a.db.read("1",null).size());
    }

    @Test public void companionSettingsAreOptionalAndIndependent(){
        LegacySettings l=a.backup.legacy;
        l.scan("\ufeff겨울 전용\n매월 2일 결제 · 말일 마감\n\n월 예산\n기본 2,000,000원 · 증액 35,000원\n\n월 시작일\n매월 24일\n\n홈 캐릭터 자동차\n위젯 캐릭터 고양이\n위젯 금액 응원 문구\n중복 알림 검토 끔\n위젯 움직임 끔\n고양이 움직임 켬\n자동차 움직임 끔");
        assertEquals(7,l.flags.size());assertEquals(1,l.chosen().size());assertFalse(l.useSettings);
        l.useSettings=true;l.save(l.chosen());reopen();
        assertEquals(24,a.start);assertEquals(2035000,a.db.allowance(a.current));assertTrue(a.pref.getBoolean("car",false));
        assertFalse(BudgetWidget.car(a));assertTrue(BudgetWidget.hidden(a));assertFalse(BudgetWidget.motion(a));
        assertFalse(a.pref.getBoolean("dedup",true));assertFalse(a.pref.getBoolean("carMotion",true));
        l.scan("위젯 캐릭터 자동차\n고양이 움직임 끔");assertFalse(l.flags.containsKey("car"));assertEquals(2,l.flags.size());
        assertFalse(l.settingsText().isEmpty());assertFalse(l.useSettings);
    }

    @Test public void saveDialogChecksPasswordAndVerifiesDocument()throws Exception{
        seed();a.go("backup");Uri uri=Uri.parse("content://example/written.bmb");
        ByteArrayOutputStream target=new ByteArrayOutputStream(){
            public void close()throws IOException{
                super.close();
                Shadows.shadowOf(a.getContentResolver()).registerInputStream(uri,new ByteArrayInputStream(toByteArray()));
            }
        };
        Shadows.shadowOf(a.getContentResolver()).registerOutputStream(uri,target);
        a.onActivityResult(BackupPage.SAVE,Activity.RESULT_OK,new Intent().setData(uri));
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        EditText pass=(EditText)find(d.getWindow().getDecorView(),"백업 암호");
        EditText repeat=(EditText)find(d.getWindow().getDecorView(),"암호 다시 입력");
        pass.setText(new String(password));repeat.setText("다른 테스트용 암호");accept();
        assertTrue(d.isShowing());assertEquals(0,target.size());
        repeat.setText(new String(password));accept();HistoryTest.waitForPage();
        assertFalse(a.backup.status,a.backup.warning);assertEquals(2,load(target.toByteArray()).counts[0]);
        assertEquals(0,pass.length());assertEquals(0,repeat.length());
    }

    @Test public void migrationOpensSettingsFileAndKeepsOriginalApprovals()throws Exception{
        tap(a,"이전 앱에서 옮기기");assertEquals("backup",a.page);
        render(a,false,"migrateStart");render(a,true,"migrateWide");
        String header="\ufeff날짜,시간,종류,금액(원),사용처,카테고리,결제수단,메모,할부개월,연이율(%),시작회차,중도상환기록,카드결제일,이용마감일,첫결제일,청구할인액,청구할인율,할인한도,예산반영\r\n";
        String[] csv={
            header+"2026-11-30,10:00,지출,18000,서점,교육,한빛카드,,1,0%,1,,14,31,2026-12-15,1000,,,0\r\n",
            header+"2026-12-21,16:20,지출,5800,커피,카페,한빛카드,,1,0%,1,,14,31,,,,,0\r\n"};
        tap(a,"이전 버전 CSV 옮기기");
        Uri u=Uri.parse("content://example/nov.csv"),v=Uri.parse("content://example/dec.csv");
        Shadows.shadowOf(a.getContentResolver()).registerInputStream(u,HistoryTest.input(csv[0]));
        Shadows.shadowOf(a.getContentResolver()).registerInputStream(v,HistoryTest.input(csv[1]));
        ClipData clip=ClipData.newRawUri("1",u);clip.addItem(new ClipData.Item(v));
        Intent files=new Intent();files.setClipData(clip);
        a.onActivityResult(HistoryPage.MIGRATE,Activity.RESULT_OK,files);
        HistoryTest.waitForPage();tap(a,"2건 저장");HistoryTest.waitForPage();accept();
        assertEquals("legacy",a.page);assertEquals(1,a.backup.legacy.chosen().size());
        Uri text=Uri.parse("content://example/BudgetMate-Settings.txt");
        String note="\ufeff여행 전용\n매월 7일 결제 · 21일 마감\n\n월 예산\n기본 1,500,000원 · 증액 120,000원\n\n월 시작일\n매월 17일\n\n홈 캐릭터 고양이\n\n위젯 캐릭터 자동차\n\n위젯 금액 응원 문구\n";
        Shadows.shadowOf(a.getContentResolver()).registerInputStream(text,HistoryTest.input(note));
        tap(a,"설정 TXT 열기");a.onActivityResult(LegacySettings.TEXT,Activity.RESULT_OK,new Intent().setData(text));
        HistoryTest.waitForPage();assertEquals(0,a.db.cards().size());assertEquals(2,a.backup.legacy.chosen().size());
        assertFalse(a.backup.legacy.useSettings);assertEquals(1,a.start);
        CheckBox apply=(CheckBox)find(a.root,"표시된 설정도 적용");
        assertFalse(apply.isChecked());apply.performClick();
        assertTrue(apply.isChecked());assertTrue(a.backup.legacy.useSettings);render(a,true,"migrationSettings");
        tap(a,"선택한 내용 확인");accept();reopen();
        assertEquals(2,a.db.cards().size());assertEquals(14,a.db.cards().get("한빛카드").day);
        assertEquals(21,a.db.cards().get("여행전용").close);
        assertTrue(BudgetWidget.car(a));assertTrue(BudgetWidget.hidden(a));assertEquals(17,a.start);
        assertEquals(1620000,a.db.allowance(a.current));assertEquals(2,a.db.read("1",null).size());
        assertEquals(5800,new Summary(a.db.list(a.current)).spent);
        Entry prior=a.db.read("title='서점'",null).get(0);
        assertEquals(1000,prior.discountValue);assertEquals(LocalDate.of(2026,12,15),Billing.first(prior));
    }
    @Test public void settingsTextRejectsBinaryLargeAndTransactionFiles()throws Exception{
        assertThrows(IOException.class,()->LegacySettings.readText(new ByteArrayInputStream(new byte[]{0,12,35})));
        assertThrows(IOException.class,()->LegacySettings.readText(new ByteArrayInputStream(new byte[65537])));
        assertThrows(IOException.class,()->LegacySettings.readText(HistoryTest.input("\ufeff날짜,시간,종류,금액(원),사용처\n")));
        assertThrows(IOException.class,()->LegacySettings.readText(new ByteArrayInputStream(new byte[]{-1,-1,-1})));
        a.backup.legacy.open();Uri u=Uri.parse("content://example/invalid.txt");
        Shadows.shadowOf(a.getContentResolver()).registerInputStream(u,HistoryTest.input("잘못된 설정 파일"));
        a.onActivityResult(LegacySettings.TEXT,Activity.RESULT_OK,new Intent().setData(u));
        HistoryTest.waitForPage();assertTrue(a.backup.legacy.notice.contains("찾지 못했어요"));
        assertTrue(a.db.cards().isEmpty());assertEquals(0,a.db.limit(a.period));
    }
}
