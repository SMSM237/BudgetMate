package kr.smsm.budgetmateplus;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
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
import static kr.smsm.budgetmateplus.PaymentTest.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ExtrasTest {
    ActivityController<MainActivity> activity;
    MainActivity a;
    @Before public void init(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        activity=Robolectric.buildActivity(MainActivity.class).setup();a=activity.get();AppTest.clean(a);
        a.today=LocalDate.of(2026,12,20);a.refresh();a.db.setLimit(a.period,1500000);
    }
    @After public void finish(){AppTest.clean(a);activity.pause().stop().destroy();}
    static void save(Bitmap b,String name)throws Exception{
        try(OutputStream f=new FileOutputStream("build/robo/pictures/"+name+".png")){
            b.compress(Bitmap.CompressFormat.PNG,100,f);
        }
    }
    @Test public void hiddenWidgetAndRemoteView()throws Exception{
        assertTrue(BudgetWidget.hidden(a));
        BudgetWidget.Data one=new BudgetWidget.Data(1500000,960000,12);
        BudgetWidget.Data two=new BudgetWidget.Data(3000000,1920000,12);
        Art.Hero masked=one.view(a,true),other=two.view(a,true),shown=one.view(a,false);
        assertEquals(masked.getContentDescription(),other.getContentDescription());
        assertFalse(masked.getContentDescription().toString().contains("540,000"));
        assertTrue(masked.getContentDescription().toString().contains("64%"));
        assertTrue(shown.getContentDescription().toString().contains("540,000"));
        Bitmap m=BudgetWidget.render(masked,920),n=BudgetWidget.render(other,920),v=BudgetWidget.render(shown,920);
        assertTrue(m.sameAs(n));assertFalse(m.sameAs(v));save(m,"widgetPrivate");save(v,"widgetPublic");
        RemoteViews rv=BudgetWidget.build(a,one,true,720);
        View root=rv.apply(a,new FrameLayout(a));ImageView image=root.findViewById(R.id.widget_card);
        assertNotNull(image.getDrawable());assertEquals(masked.getContentDescription(),image.getContentDescription());
        assertTrue(image.performClick());assertEquals(BudgetWidget.OPEN,Shadows.shadowOf(a).getNextStartedActivity().getAction());
        // The widget reads the real current cycle. Seed the same cycle even
        // when this test is run after the December 2026 sample ledger.
        a.today=LocalDate.now();a.refresh();a.db.setLimit(a.period,one.limit);
        AppTest.add(a,"예시 구매",960000,"쇼핑","국민카드",SPEND,10,0,0);
        a.go("settings");AppTest.tap(a,"예산 위젯");AppTest.render(a,false,"widgetOptions");
        Switch toggle=(Switch)AppTest.find(a.root,"위젯 금액 숨기기");assertTrue(toggle.isChecked());
        toggle.performClick();assertFalse(BudgetWidget.hidden(a));
        AppTest.render(a,true,"widgetWide");AppTest.tap(a,"금액 숨기기");assertTrue(BudgetWidget.hidden(a));
        AppWidgetManager manager=AppWidgetManager.getInstance(a);
        int id=Shadows.shadowOf(manager).createWidget(BudgetWidget.class,R.layout.budget_widget);
        new BudgetWidget().onUpdate(a,manager,new int[]{id});
        View w=Shadows.shadowOf(manager).getViewFor(id);assertNotNull(w);
        assertTrue(w.findViewById(R.id.widget_card).getContentDescription().toString().contains("금액 숨김"));
        a.pref.edit().putBoolean("hideWidget",false).commit();BudgetWidget.refresh(a);
        View visible=Shadows.shadowOf(manager).getViewFor(id);
        assertTrue(visible.findViewById(R.id.widget_card).getContentDescription().toString().contains("540,000"));
    }
    @Test public void ongoingAndInterest()throws Exception{
        Entry plan=purchase(at(2026,12,10),1200000,12);plan.first=5;plan.rate=Installments.readRate("12.0%");
        assertEquals(1200,plan.rate);assertEquals(800000,Installments.outstanding(plan,4));
        assertEquals(8153,Installments.fee(plan,4));assertEquals(108153,plan.spend());
        assertEquals(0,Installments.fee(plan,3));assertEquals(0,Installments.fee(plan,12));
        assertEquals(1250,Installments.readRate("12,5"));assertEquals("12.5%",Installments.percent(1250));
        for(String invalid:new String[]{"-1","12.333","100.99","x"})try{Installments.readRate(invalid);fail();}catch(IllegalArgumentException ok){}
        a.db.save(plan,false);
        assertEquals(0,sum(a.db,2026,11,1));assertEquals(108153,sum(a.db,2026,12,1));
        assertEquals(107134,sum(a.db,2027,1,1));assertEquals(105523,sum(a.db,2027,2,1));
        assertEquals(0,sum(a.db,2027,8,1));
        List<Entry> rows=a.db.list(new Span(LocalDate.of(2026,1,1),LocalDate.of(2028,1,1)));
        assertEquals(8,rows.size());assertEquals(12,rows.get(0).part);assertEquals(5,rows.get(7).part);
        long principal=0;for(Entry t:rows)principal+=t.amount-t.fee;
        assertEquals(800000,principal);
        Entry stored=rows.get(0).original();assertEquals(5,stored.first);assertEquals(1200,stored.rate);assertEquals(plan.at,stored.at);
        a.begin(rows.get(5));AppTest.render(a,false,"interest");AppTest.render(a,true,"interestFold");
        AppTest.tap(a,"12%  〉");
        AlertDialog dlg=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(dlg);
        EditText field=(EditText)AppTest.find(dlg.getWindow().getDecorView(),"연 이율 입력");
        field.setText("14.75");dlg.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals(1475,a.edit.rate);AppTest.tap(a,"변경 저장");
        assertEquals(1475,a.db.raw(a.period).get(0).rate);
        History read=Statement.read(HistoryTest.input("날짜,시간,종류,금액(원),사용처,카테고리,결제수단,메모,할부개월,연이율(%),시작회차\n2026-12-10,09:00,지출,1200000,한빛전자,쇼핑,삼성카드,,12,12%,5\n"),a.period);
        assertEquals(108153,read.items.get(0).spend());
    }
    static Entry bank(boolean out,String source,String name,long time){
        Entry t=new Entry();t.at=time;t.name=name;t.source=source;t.amount=500000;
        t.kind=out?SPEND:INCOME;t.category=out?"기타":"수입";return t;
    }
    @Test public void transferChoiceAndUndo()throws Exception{
        long t=at(2026,12,19);
        Entry out=bank(true,"신한은행","저축통장",t),in=bank(false,"우리은행","생활비통장",t+49000);
        a.db.save(out,false);a.db.save(in,false);
        List<Transfers.Pair> candidates=a.db.candidates(a.period);assertEquals(1,candidates.size());
        Summary raw=new Summary(a.db.list(a.period));assertEquals(500000,raw.spent);assertEquals(500000,raw.income);
        a.tab(0);AppTest.tap(a,"내 계좌 이체 후보 1쌍");
        AppTest.render(a,false,"transfers");AppTest.render(a,true,"transfersFold");
        AppTest.tap(a,"내 계좌 이체로 묶기");assertTrue(a.db.candidates(a.period).isEmpty());
        Summary linked=new Summary(a.db.list(a.period));assertEquals(0,linked.spent);assertEquals(0,linked.income);assertEquals(2,linked.items.size());
        assertEquals(MOVE,linked.items.get(0).kind);a.begin(linked.items.get(0));
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(500000,new Summary(a.db.list(a.period)).spent);assertEquals(1,a.db.candidates(a.period).size());
        AppTest.tap(a,"서로 다른 거래");assertTrue(a.db.candidates(a.period).isEmpty());
        assertEquals(500000,new Summary(a.db.list(a.period)).income);
        a.db.remove(in.id);assertEquals(0,a.db.raw(a.period).get(0).peer);
    }
    @Test public void rejectAmbiguityAndStalePairs(){
        long t=at(2026,12,19);
        Entry out=bank(true,"KB국민은행","저축",t),in=bank(false,"우리은행","생활",t+120000);
        a.db.save(out,false);a.db.save(in,false);
        assertTrue(Transfers.compatible(out,in));
        Transfers.Pair first=a.db.candidates(a.period).get(0);
        Entry extra=bank(false,"토스뱅크","생활비",t+15000);a.db.save(extra,false);
        assertTrue(a.db.candidates(a.period).isEmpty());
        a.db.remove(extra.id);in.at++;assertFalse(Transfers.compatible(out,in));
        in.at=t+60000;in.source="KB스타뱅킹";assertFalse(Transfers.compatible(out,in));
        in.source="삼성카드";assertFalse(Transfers.compatible(out,in));
        in.source="토스뱅크";in.amount++;a.db.save(in,false);
        assertFalse(a.db.pair(first,true));assertTrue(a.db.candidates(a.period).isEmpty());
        in.amount--;in.at=epoch(a.today);out.at=in.at+2500;assertFalse(Transfers.compatible(out,in));
        in.at=t+1000;out.at=t;out.months=3;assertFalse(Transfers.compatible(out,in));
    }
}
