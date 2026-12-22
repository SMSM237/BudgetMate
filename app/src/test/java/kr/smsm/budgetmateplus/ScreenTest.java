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
public class ScreenTest {
    @Test public void compare() throws Exception {
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();AppTest.clean(a);
        a.today=LocalDate.of(2026,12,20);a.anchor=a.today;a.refresh();
        int nq=0,nc=0;
        ArrayList<Entry> entries=new ArrayList<>();entries.add(null);
        for(String row:java.nio.file.Files.readAllLines(java.nio.file.Path.of("tests/cases/ledger.txt"))){
            String[] r=row.split("[|]",-1);
            Entry e=new Entry();
            e.at=LocalDateTime.parse("2026-"+r[1]+"T"+r[2]).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            e.name=r[3];e.memo=r[4];e.category=r[5];e.amount=Long.parseLong(r[6]);e.kind=e.category.equals("수입")?INCOME:SPEND;
            e.source=e.kind==INCOME?"신한은행":"신한카드";
            a.db.save(e,false);entries.add(e);
        }
        List<String> results=java.nio.file.Files.readAllLines(java.nio.file.Path.of("build/results.tsv"));
        a.go("model");
        AppTest.render(a,true,"model");
        AppTest.tap(a,"모델로 분류해 보기");
        AppTest.settle();System.out.println("ONNX "+ModelHost.status());
        assertNotNull("Cannot load packaged E5: "+ModelHost.failure,ModelHost.ready);
        assertNotNull(AppTest.find(a.root,"식비"));
        a.tab(3);
        for(String row:results){
            String[] r=row.split("\t",-1);
            if(!r[0].equals("Q"))continue;
            a.searchBox.setText(r[2]);AppTest.tap(a,"검색 실행");AppTest.settle();
            int n=r[4].isEmpty()?0:r[4].split(", ").length;
            if(n==0){
                assertNotNull(r[2],AppTest.find(a.root,"일치하는 내역을 찾지 못했어요."));
                nq++;continue;
            }
            assertNotNull(r[2]+" sum "+r[6],AppTest.find(a.root,r[6]));
            assertNotNull(r[2]+" count "+n,AppTest.find(a.root,n+"건을 찾았어요."+(r[2].contains("미분류")||r[2].contains("분류하지")?"  ·  거래를 눌러 분류해 주세요.":"")));
            if(n>0)for(String i:r[4].split(", ")){
                Entry e=entries.get(Integer.parseInt(i));
                assertNotNull(r[2]+" merchant "+e.name,AppTest.find(a.root,e.name));
                assertNotNull(r[2]+" line item "+e.signed(),AppTest.find(a.root,e.signed()));
                assertNotNull(r[2]+" time "+e.time(),AppTest.find(a.root,e.time().format(DATES.time)));
            }
            nq++;
        }
        a.tab(0);
        for(String row:results){
            String[] r=row.split("\t",-1);
            if(!r[0].equals("C")||r[1].equals("저장 메모")) continue;
            a.begin(null);a.edit.name=r[2];a.edit.amount=12100;a.edit.memo=r[3];a.show();AppTest.settle();
            assertEquals(r[2]+r[3],r[5],a.edit.category);
            assertNotNull(r[2]+r[3],AppTest.find(a.root,"카테고리    "+r[5]+"   〉"));
            a.back();nc++;
        }
        Entry t=new Entry();t.name="네이버페이";t.memo="냥이 화장실에 깔 벤토나이트";t.amount=11000;t.source="신한카드";t.at=epoch(a.today.minusDays(45));t.category="반려동물";
        a.db.save(t,true);
        for(String name:new String[]{"쿠팡","네이버페이"})for(String note:new String[]{t.memo,t.memo+" 2개","출근할 때 입을 재킷 한 벌","달리기용 운동화 한 켤레",""}){
            a.begin(null);a.edit.name=name;a.edit.amount=25000;a.edit.memo=note;a.show();AppTest.settle();
            if(note.isEmpty())assertEquals(UN,a.edit.category);
            else if(note.startsWith("냥이"))assertEquals("반려동물",a.edit.category);
            else assertEquals("쇼핑",a.edit.category);
            System.out.println("MEM\t"+name+"\t"+note+"\t"+a.edit.category);
            a.back();
        }
        System.out.println("MATCHED QUERY UI="+nq+" CATEGORY UI="+nc);
        assertEquals(48,nq);assertEquals(78,nc);
        assertFalse(a.db.labels().containsKey("m/네이버페이"));
        a.begin(null);a.edit.name="네이버페이";a.edit.memo="출근할 때 입을 재킷 한 벌";a.show();AppTest.settle();
        assertEquals("쇼핑",a.edit.category);a.back();
        a.tab(3);a.runSearch("이번 주에 커피 마신 돈 전부");
        AppTest.render(a,false,"coffee");AppTest.render(a,true,"coffeeWide");
        a.runSearch("이번 달에 냥이 화장실 모래 산 내역");AppTest.render(a,false,"catSearch");
        a.tab(0);a.begin(null);a.edit.name="네이버페이";a.edit.at=epoch(a.today)+16*3600000;a.edit.amount=29000;a.edit.memo="주말에 뮤지컬 두 자리 예매";
        AppTest.render(a,true,"semantic");assertEquals("문화·여가",a.edit.category);
        a.back();a.tab(3);a.runSearch("이번 달에서 카페 제외한 지출");a.runSearch("오늘 지출");AppTest.settle();
        assertNotNull(AppTest.find(a.root,"30,600원"));
        a.runSearch("이번 달 수입 1억원 이상");AppTest.settle();
        assertNotNull(AppTest.find(a.root,"일치하는 내역을 찾지 못했어요."));
        a.runSearch("13월 지출");AppTest.settle();
        assertNotNull(AppTest.find(a.root,"질문에서 조건을 읽지 못했어요. 날짜와 금액을 확인해 주세요."));
        assertEquals("",ModelHost.failure);
        AppTest.clean(a);ctl.pause().stop().destroy();
    }
}
