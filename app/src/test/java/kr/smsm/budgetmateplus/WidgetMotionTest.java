package kr.smsm.budgetmateplus;

import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;
import static kr.smsm.budgetmateplus.AppTest.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WidgetMotionTest {
    ActivityController<MainActivity> ctl;
    MainActivity a;
    final BudgetWidget.Data data=new BudgetWidget.Data(1600000,1200000,10);
    @Before public void launch(){
        if(Book.single!=null){Book.single.close();Book.single=null;}
        ctl=Robolectric.buildActivity(MainActivity.class).setup();a=ctl.get();clean(a);
    }
    @After public void finish(){clean(a);ctl.pause().stop().destroy();}
    @Test public void independentOptionsAndCarTouch()throws Exception{
        a.go("settings");tap(a,"도심 드라이브");assertFalse(a.warm);assertFalse(BudgetWidget.car(a));
        a.go("settings");tap(a,"예산 위젯");tap(a,"자동차");assertTrue(BudgetWidget.car(a));
        assertTrue(BudgetWidget.hidden(a));assertTrue(BudgetWidget.motion(a));
        a.db.setLimit(a.current,data.limit);
        add(a,"예시 지출",data.spent,"생활","직접 입력",Ledger.SPEND,11,11,0);
        render(a,false,"carSettings");render(a,true,"carSettingsWide");
        ((Switch)find(a.root,"위젯 움직임")).performClick();assertFalse(BudgetWidget.motion(a));
        View still=BudgetWidget.build(a,data,true,720).apply(a,new FrameLayout(a));
        assertNull(still.findViewById(R.id.widget_motion));
        tap(a,"고양이");assertFalse(BudgetWidget.car(a));a.tab(0);assertFalse(a.warm);
        render(a,false,"driveHome");
        Art.Hero car=new Art.Hero(a,false);car.motion=true;car.bind(1600000,1200000,10,false);
        final int[] clicks={0};a.press(car,()->clicks[0]++);
        a.setContentView(car);car.measure(View.MeasureSpec.makeMeasureSpec(1152,View.MeasureSpec.EXACTLY),0);car.layout(0,0,1152,483);
        CatTest.touch(car,car.actorX()*3,395);
        assertTrue(car.touchedAt>=0);assertEquals(0,clicks[0]);
        CatTest.touch(car,252,69);assertEquals(1,clicks[0]);
        car.motion=false;CatTest.touch(car,car.actorX()*3,395);assertEquals(2,clicks[0]);
    }
    @Test public void automaticFlipInAttachedRemoteViews()throws Exception{
        for(boolean car:new boolean[]{true,false}){
            a.pref.edit().putBoolean("widgetCar",car).commit();
            RemoteViews views=BudgetWidget.build(a,data,true,810);
            View root=views.apply(a,new FrameLayout(a));a.setContentView(root);
            ViewFlipper frames=root.findViewById(R.id.widget_motion);
            assertNotNull(frames);assertTrue(frames.isAutoStart());assertTrue(frames.isFlipping());
            assertEquals(16,frames.getChildCount());
            for(int i=0;i<16;i++)assertNotNull(((ImageView)frames.getChildAt(i)).getDrawable());
            int first=frames.getDisplayedChild();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(180));
            assertNotEquals(first,frames.getDisplayedChild());
            String label=root.findViewById(R.id.widget_card).getContentDescription().toString();
            assertTrue(label.contains("75%"));assertFalse(label.contains("400,000"));
            frames.stopFlipping();
        }
    }
    @Test public void everyFrameMaskedAndThemeSpecific()throws Exception{
        File dir=new File("build/robo/widgets");dir.mkdirs();
        for(boolean car:new boolean[]{true,false}){
            a.pref.edit().putBoolean("widgetCar",car).commit();
            Art.Hero h=data.view(a,true),scaled=new BudgetWidget.Data(3200000,2400000,10).view(a,true);
            assertEquals(!car,h.cat);assertTrue(h.getContentDescription().toString().contains(h.cheer));
            assertFalse(h.getContentDescription().toString().contains("원 "));
            Bitmap bg=BudgetWidget.background(h,768,false);
            Bitmap twin=BudgetWidget.background(scaled,768,false);
            assertTrue(bg.sameAs(twin));twin.recycle();
            Bitmap previous=null;
            String name=car?"drive":"walk";
            for(int i=0;i<16;i++){
                Bitmap pose=BudgetWidget.pose(h,512,i),same=BudgetWidget.pose(scaled,512,i);
                assertTrue(pose.sameAs(same));same.recycle();
                if(previous!=null){assertFalse("motion "+i,pose.sameAs(previous));previous.recycle();}
                previous=pose;
                Bitmap frame=bg.copy(Bitmap.Config.ARGB_8888,true);
                new Canvas(frame).drawBitmap(pose,null,new Rect(0,0,frame.getWidth(),frame.getHeight()),new Paint(Paint.FILTER_BITMAP_FLAG));
                try(FileOutputStream out=new FileOutputStream(new File(dir,name+"-"+i+".png"))){
                    frame.compress(Bitmap.CompressFormat.PNG,100,out);
                }
                frame.recycle();
            }
            bg.recycle();previous.recycle();
            ExtrasTest.save(BudgetWidget.render(h,960),name+"Widget");
            ExtrasTest.save(BudgetWidget.render(data.view(a,false),960),name+"Amounts");
        }
    }
}
