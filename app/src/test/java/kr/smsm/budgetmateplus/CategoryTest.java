package kr.smsm.budgetmateplus;
import android.app.*;
import android.content.*;
import android.database.sqlite.*;
import android.widget.*;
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
import static kr.smsm.budgetmateplus.AppTest.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CategoryTest {
    ActivityController<MainActivity> ctl;
    MainActivity a;
    @Before public void launch(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();clean(a);
        a.today=LocalDate.of(2026,12,21);a.anchor=a.today;a.refresh();
    }
    @After public void finish(){clean(a);ctl.pause().stop().destroy();}
    static void pick(String label){
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(d);int i=catIndex(label);ListView list=d.getListView();
        assertTrue(list.performItemClick(list.getAdapter().getView(i,null,list),i,i));
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    static Entry file(int n,String shop,String cat){
        Entry e=PaymentTest.purchase(PaymentTest.at(2026,12,10)+n*100000,1000+n,1);
        e.category=cat;e.name=shop;e.signature="file:test"+n;return e;
    }
    @Test public void excelAcrossPagesAndSave()throws Exception{
        long serial=LocalDate.of(2026,12,20).toEpochDay()-LocalDate.of(1899,12,30).toEpochDay();
        StringBuilder xml=new StringBuilder("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData><row>"+
            "<c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c><c r=\"C1\" t=\"s\"><v>2</v></c></row>");
        String[] names={"오후정원","오후정원","한강주유소","오후정원","소담식당","온누리약국","오후정원"};
        int[] amount={5200,4300,55000,7400,13000,4100,5800};
        for(int i=0;i<38;i++){
            int n=i+2;String shop=i==37?"오후정원":i<names.length?names[i]:"소담식당";
            xml.append("<row><c r=\"A"+n+"\"><v>"+(serial-i/3.0+.75)+"</v></c><c r=\"B"+n+"\" t=\"inlineStr\"><is><t>"+shop+"</t></is></c><c r=\"C"+n+"\"><v>"+(i<amount.length?amount[i]:6100+i)+"</v></c></row>");
        }
        History history=Statement.read(HistoryTest.xlsx(xml+"</sheetData></worksheet>"),a.period);
        assertEquals(38,history.items.size());
        a.go("history");a.history.load(()->history);HistoryTest.waitForPage();
        History.Plan plan=a.history.plan;assertNotNull(a.history.error,plan);
        assertEquals(38,plan.chosen().size());
        long total=new Summary(plan.chosen()).spent;
        render(a,false,"categoryBefore");
        tap(a,"오후정원 5,200원 분류");pick("카페");
        assertTrue(plan.rows.get(0).entry.confirmed);
        assertEquals("카페",plan.rows.get(37).entry.category);
        assertEquals(38,plan.chosen().size());assertEquals(total,new Summary(plan.chosen()).spent);
        assertTrue(a.db.raw(a.period).isEmpty());assertTrue(a.db.labels().isEmpty());
        render(a,false,"categoryAfter");render(a,true,"categoryAfterFold");
        tap(a,"다음");assertEquals(35,a.history.offset);tap(a,"분류 새로고침");assertEquals(35,a.history.offset);
        tap(a,"38건 저장");HistoryTest.waitForPage();
        assertEquals("home",a.page);assertEquals(total,new Summary(a.db.list(a.period)).spent);
        assertEquals("카페",a.db.raw(a.period).get(37).category);
        assertEquals(38,new History.Plan(history,a.db.raw(a.period)).known);
        assertEquals(0,a.db.refreshImported(a.period,null));
    }
    @Test public void savePropagationAndExplicitRefresh()throws Exception{
        Entry first=file(1,"나무정원",UN),sibling=file(2,"나무 정원",UN),other=file(3,"나무정원","생활");
        other.autoCategory=true;
        Entry fromFile=file(4,"나무정원","건강"),manual=file(5,"나무정원",UN),linked=file(6,"나무정원",UN);
        manual.confirmed=true;Entry credit=file(7,"나무정원","수입");credit.kind=INCOME;
        Entry nonfile=file(8,"나무정원",UN);nonfile.signature="paste:file:abc";
        Entry different=file(9,"나무정원",UN);different.memo="다른 물건";
        Entry past=file(10,"나무정원",UN);past.at=PaymentTest.at(2026,11,30);
        for(Entry e:Arrays.asList(first,sibling,other,fromFile,manual,linked,credit,nonfile,different,past))a.db.save(e,false);
        a.db.getWritableDatabase().execSQL("UPDATE tx SET peer=24 WHERE id="+linked.id);
        long before=new Summary(a.db.list(a.period)).spent;
        a.tab(1);a.begin(first);tap(a,"카테고리    미분류   〉");pick("카페");tap(a,"변경 저장");
        assertEquals("카페",a.db.find(sibling.id).category);assertEquals("카페",a.db.find(other.id).category);
        assertFalse(a.db.find(sibling.id).confirmed);
        for(Entry e:Arrays.asList(fromFile,manual,linked,credit,nonfile,different,past))assertEquals(e.category,a.db.find(e.id).category);
        assertEquals(before,new Summary(a.db.list(a.period)).spent);
        Entry more=file(11,"나무정원",UN);a.db.save(more,false);
        a.show();tap(a,"분류 새로고침");ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("카페",a.db.find(more.id).category);
        assertEquals(0,a.db.refreshImported(a.period,null));assertTrue(a.db.labels().isEmpty());
        a.begin(a.db.find(first.id));tap(a,"카테고리    카페   〉");pick("식비");
        CheckBox auto=(CheckBox)find(a.root,"이 예산 기간에 가져온 같은 사용처도 분류");assertTrue(auto.isChecked());auto.performClick();assertFalse(a.applyImported);tap(a,"변경 저장");
        assertEquals("카페",a.db.find(more.id).category);assertEquals("식비",a.db.find(first.id).category);
    }
    @Test public void conflictsAndCancel(){
        for(String shop:new String[]{"쿠팡","네이버페이","출금","알수없음","(주)","xx"}){
            Entry first=file(1,shop,"쇼핑"),second=file(2,shop,UN),conflict=file(3,shop,"생활");
            first.confirmed=conflict.confirmed=true;
            if(!shop.equals("xx"))assertTrue(ImportCategories.changes(Arrays.asList(first,second),Collections.emptyMap(),null).isEmpty());
            assertTrue(ImportCategories.changes(Arrays.asList(first,second,conflict),Collections.singletonMap("m/xx","카페"),null).isEmpty());
        }
        History h=new History(a.period,"CSV 거래 내역");
        Entry src=file(1,"쿠팡","생활"),same=file(2,"쿠팡",UN),other=file(3,"쿠팡",UN);
        src.memo=same.memo="주방 세제";src.confirmed=true;other.memo="여행 가방";
        h.add(src);h.add(same);h.add(other);a.go("history");
        History.Plan plan=new History.Plan(h,Collections.emptyList());a.history.plan=plan;
        assertEquals(1,plan.refresh(Collections.emptyMap()));assertEquals("생활",same.category);assertEquals(UN,other.category);
        plan.rows.get(2).selected=false;plan.refresh(Collections.emptyMap());assertEquals(UN,same.category);
        a.back();assertNull(a.history.plan);assertTrue(a.db.raw(a.period).isEmpty());assertTrue(a.db.labels().isEmpty());
    }

    @Test public void distinctIconsAndReclassification()throws Exception{
        int[] expected={R.drawable.cat_food,R.drawable.cat_shopping,R.drawable.cat_transit,R.drawable.cat_living,
            R.drawable.cat_coffee,R.drawable.cat_housing,R.drawable.cat_health,R.drawable.cat_culture,
            R.drawable.cat_pet,R.drawable.cat_education,R.drawable.cat_trip,R.drawable.cat_occasion,
            R.drawable.cat_other,R.drawable.cat_unknown};
        Set<Integer> resources=new HashSet<>(),colors=new HashSet<>();
        assertEquals(CATS.length,expected.length);
        String[] shops={"온기식당","다온백화점","시내버스","생활마트","모퉁이커피","휴대폰 요금","새봄약국",
            "영화관","동물병원","다온서점","항공권","축의금","회비","거래 확인"};
        for(int i=0;i<CATS.length;i++){
            Entry e=PaymentTest.purchase(epoch(a.today)+3600000L*(21-i),1000*(18-i),1);
            e.name=shops[i];e.category=CATS[i];e.confirmed=true;a.db.save(e,false);
            CategoryIcons art=CategoryIcons.of(e);assertEquals(CATS[i],expected[i],art.icon);
            assertTrue(resources.add(art.icon));assertTrue(colors.add(art.color));
            e.kind=REFUND;assertEquals(art,CategoryIcons.of(e));assertNotNull(a.getDrawable(art.icon));
        }
        assertEquals(CategoryIcons.UNKNOWN,CategoryIcons.named("추가 분류"));
        Entry special=new Entry();special.setIncomeType(1);assertEquals(CategoryIcons.SALARY_PAY,CategoryIcons.of(special));
        special.setIncomeType(2);assertEquals(CategoryIcons.SAVINGS,CategoryIcons.of(special));
        a.tab(1);render(a,true,"categoryRows");render(a,false,"categoryPhone");
        tap(a,"온기식당");tap(a,"카테고리    식비   〉");
        ListView picker=ShadowAlertDialog.getLatestAlertDialog().getListView();
        assertEquals(CATS.length,picker.getCount());
        for(int i=0;i<CATS.length;i++){
            TextView row=(TextView)picker.getAdapter().getView(i,null,picker);
            assertEquals(CATS[i],row.getText().toString());
            assertNotNull(row.getCompoundDrawablesRelative()[0]);assertEquals(i==0,row.isSelected());
        }
        pick("교육");
        TextView category=(TextView)find(a.root,"카테고리    교육   〉");
        assertNotNull(category.getCompoundDrawablesRelative()[0]);
        long id=a.edit.id;tap(a,"변경 저장");
        assertEquals(CategoryIcons.EDUCATION,CategoryIcons.of(a.db.find(id)));
        assertEquals("교육",new Summary(a.db.list(a.period)).categories().get(0));
        assertEquals(CategoryIcons.SHOPPING,CategoryIcons.named("쇼핑"));
    }
}
