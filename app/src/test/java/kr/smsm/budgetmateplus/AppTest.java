package kr.smsm.budgetmateplus;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.junit.*;
import org.junit.runner.RunWith;
import static kr.smsm.budgetmateplus.Ledger.*;
import static org.junit.Assert.*;
import java.io.*;
import java.time.*;
import java.util.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppTest {
    @Before public void separateDatabases(){if(Book.single!=null){Book.single.close();Book.single=null;}}
    static void settle() throws Exception{
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(350));
        ModelHost.worker.submit(()->{}).get(25,java.util.concurrent.TimeUnit.SECONDS);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    static void render(MainActivity a,boolean large,String key)throws Exception{
        int w=large?2448:1248,h=large?1848:1972;
        a.getWindow().setLayout(w,h);a.contentWidth=w;a.show();if(a.page.equals("search")||a.page.equals("edit")&&!a.edit.memo.isEmpty())settle();
        if(a.page.equals("home"))Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(875));
        View root=a.root;
        root.setPadding(0,72,0,50);
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        root.layout(0,0,w,h);
         root.getViewTreeObserver().dispatchOnPreDraw(); Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        try(FileOutputStream f=new FileOutputStream("build/robo/pictures/"+key+".png")){b.compress(Bitmap.CompressFormat.PNG,100,f);}
        b.recycle();assertEquals(large,a.wide);
    }
    static void add(MainActivity a,String name,long price,String cat,String source,int kind,int hour,int minutes,int ago){
        Entry e=new Entry();e.name=name;e.amount=price;e.source=source;e.kind=kind;e.category=cat;
        e.at=a.today.minusDays(ago).atTime(hour,minutes).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();a.db.save(e,false);
    }
    @Test public void systemLabelsAreIndependentOfTheVersion()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        try{
            MainActivity a=ctl.get();
            android.content.pm.PackageManager pm=a.getPackageManager();
            String name="예산메이트+";
            assertEquals(name,a.getApplicationInfo().loadLabel(pm).toString());
            assertEquals(name,pm.getActivityInfo(a.getComponentName(),0).loadLabel(pm).toString());
            assertEquals(name,pm.getServiceInfo(new ComponentName(a,MoneyListener.class),0).loadLabel(pm).toString());
            assertEquals(name,pm.getReceiverInfo(new ComponentName(a,BudgetWidget.class),0).loadLabel(pm).toString());
            String version=pm.getPackageInfo(a.getPackageName(),0).versionName;
            assertNotNull(version);
            a.go("settings");
            assertNotNull(find(a.root,"앱 버전 "+version+"   ·   SMSM"));
        }finally{ctl.pause().stop().destroy();}
    }
    @Test public void launch()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();assertEquals("home",a.page);clean(a);
        render(a,false,"empty");
        a.today=LocalDate.of(2026,12,20);a.anchor=a.today;a.refresh();
        a.db.setLimit(a.period,1500000);
        add(a,"모퉁이커피",5200,"카페","삼성카드",0,17,42,0);
        add(a,"네이버페이",21000,UN,"신한카드",0,14,28,0);
        add(a,"김하늘",80000,"수입","우리은행",1,13,5,0);
        add(a,"소담식당",12000,"식비","삼성카드",0,12,18,0);
        add(a,"한강주유소",45000,"교통","신한카드",0,19,23,1);
        add(a,"삼성카드 대금",375000,"이체","우리은행",2,10,2,1);
        add(a,"마트",115200,"생활","우리은행",0,13,0,2);
        add(a,"가족 식사",48400,"식비","삼성카드",0,12,0,4);
        add(a,"의류",220800,"쇼핑","삼성카드",0,12,0,7);
        add(a,"저녁",266000,"식비","우리은행",0,12,0,9);
        add(a,"급여",3200000,"수입","우리은행",1,9,10,10);
        add(a,"티머니",108600,"교통","신한카드",0,10,0,11);
        add(a,"커피",71600,"카페","삼성카드",0,11,0,15);
        add(a,"기타",46200,"기타","우리은행",0,13,0,16);
        render(a,false,"home");render(a,true,"inner");a.previousHome=-1;a.previousKey="";a.db.setLimit(a.period,9600000L);render(a,false,"ten");render(a,true,"tenFold");a.db.setLimit(a.period,1500000);a.refresh();a.openBudget();render(a,false,"budget");
        render(a,true,"wideBudget");a.openPad(false);render(a,false,"pad");a.back();a.startPicker();render(a,false,"day");
        a.tab(0);a.tab(2);render(a,false,"stats");render(a,true,"wideStats");
        a.tab(3);a.runSearch("이번 주 카페에서 얼마 썼어?");render(a,false,"search");
        a.tab(0);a.begin(a.db.list(a.period).get(1));render(a,false,"editor");render(a,true,"wideEditor");
        a.tab(0);a.go("settings");render(a,false,"settings");a.openNotices();render(a,false,"alerts");clean(a);
        ctl.pause().stop().destroy();
    }
    static View find(View v,String label) {
        if((v instanceof TextView&&((TextView)v).getText().toString().equals(label))||
            (v.getContentDescription()!=null&&v.getContentDescription().toString().equals(label)))return v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){
            View x=find(g.getChildAt(i),label);if(x!=null)return x;
        }}
        return null;
    }
    static void tap(MainActivity a,String name){
        View v=find(a.root,name);assertNotNull(name+" on "+a.page,v);
        while(v!=null&&!v.isClickable())v=v.getParent() instanceof View?(View)v.getParent():null;
        assertNotNull(name+" clickable",v);assertTrue(name+" click",v.performClick());
    }
    static void clean(MainActivity a){
        a.db.getWritableDatabase().delete("tx",null,null);a.db.getWritableDatabase().delete("budget",null,null);
        a.db.getWritableDatabase().delete("budget_increase",null,null);
        a.db.getWritableDatabase().delete("issuer_rule",null,null);
        a.db.clearLabels();a.pref.edit().clear().commit();a.tab(0);
    }
    @Test public void inputAndRestart()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();clean(a);
        tap(a,"월 예산 설정 · "+a.current.left(a.today)+"일 남음 · 예산 변경");
        assertEquals("budget",a.page);tap(a,"+100만 원");tap(a,"+10만 원");tap(a,"+5만 원");assertEquals(1150000,a.budgetDraft);
        tap(a,"직접 입력");tap(a,"+1만 원");tap(a,"+1천 원");assertEquals("1161000",a.entry);
        tap(a,"입력 완료");assertEquals(1161000,a.budgetDraft);
        tap(a,"처음부터 입력");for(String s:new String[]{"1","5","6","3","00","0"})tap(a,s);
        assertEquals("1563000",a.entry);
        tap(a,"한 자리 지우기");tap(a,"0");tap(a,"입력 완료");tap(a,"예산 저장");assertEquals(1563000,a.limit);
        tap(a,"설정");tap(a,"월 시작일");tap(a,"25");tap(a,"매월 25일로 저장");assertEquals(25,a.start);
        assertEquals(1563000,a.db.limit(a.current));
        a.db.setLimit(a.current,1987000);assertEquals(1987000,a.db.limit(cycle(a.current.to,a.start)));a.db.setLimit(a.current,1563000);
        a.tab(0);tap(a,"거래 추가");assertEquals("edit",a.page);
        a.edit.name="네이버페이";a.edit.amount=21000;a.edit.memo="고양이 모래 샀어요";a.show();settle();
        assertEquals("반려동물",a.edit.category);tap(a,"거래 저장");assertEquals(21000,new Summary(a.db.list(a.current)).spent);
        a.begin(a.db.list(a.current).get(0));a.edit.amount=18000;tap(a,"변경 저장");
        ctl.pause().stop().destroy();
        Book.single.close();Book.single=null;
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();
        assertEquals(1563000,a.limit);assertEquals(25,a.start);assertEquals(18000,new Summary(a.db.list(a.current)).spent);
        a.db.remove(a.db.list(a.current).get(0).id);assertTrue(a.db.list(a.current).isEmpty());
        clean(a);ctl.pause().stop().destroy();
    }
    @Test public void sourcesAndDuplicates()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();clean(a);
        long t=System.currentTimeMillis();
        String[] body={"신한카드 승인","모퉁이커피 일시불 5,200원 10:38"};
        assertFalse(MoneyListener.process(a,"issuer","key",body,t));
        a.pref.edit().putStringSet("apps",new HashSet<>(Arrays.asList("issuer","wallet"))).commit();
        assertTrue(MoneyListener.process(a,"issuer","key",body,t));
        assertFalse(MoneyListener.process(a,"issuer","key",body,t+5000));
        assertFalse(MoneyListener.process(a,"unknown","key",body,t));
        assertTrue(MoneyListener.process(a,"wallet","mirror",body,t+3000));
        List<Entry> entries=a.db.query(t-1,t+5001);
        assertEquals(2,entries.size());assertEquals(HOLD,entries.get(0).kind);assertEquals("카페",entries.get(1).category);
        assertEquals(5200,new Summary(entries).spent);
        assertTrue(MoneyListener.process(a,"issuer","key",new String[]{"승인취소","모퉁이커피 5,200원"},t+6000));
        assertTrue(MoneyListener.process(a,"issuer","income",new String[]{"카카오뱅크 입금","30,000원 김하늘"},t+11000));
        assertFalse(MoneyListener.process(a,"issuer","otp",new String[]{"인증번호","결제 5,000원 123456"},t+18000));
        Summary s=new Summary(a.db.query(t-1,t+21000));assertEquals(30000,s.income);assertEquals(0,s.spent);
        Notification n=new Notification();n.extras=new android.os.Bundle();n.extras.putString(Notification.EXTRA_TITLE,body[0]);
        n.extras.putString(Notification.EXTRA_TEXT,"더보기");n.extras.putString(Notification.EXTRA_BIG_TEXT,body[1]);
        assertArrayEquals(body,MoneyListener.contents(n));
        Entry correction=new Entry();correction.name="테스트상점";correction.amount=14500;correction.category="문화·여가";a.db.save(correction,true);
        assertEquals("문화·여가",LocalAI.suggest("테스트상점","",a.db.labels()).cat);
        a.db.clearLabels();assertEquals(0,a.db.labels().size());
        clean(a);ctl.pause().stop().destroy();
    }
}
