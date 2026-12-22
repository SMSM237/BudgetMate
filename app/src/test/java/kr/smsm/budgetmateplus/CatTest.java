package kr.smsm.budgetmateplus;
import android.graphics.*;
import android.view.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.util.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,qualifiers="ko-rKR-w416dp-h657dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CatTest {
    @Before public void fresh(){if(Book.single!=null){Book.single.close();Book.single=null;}}
    static void touch(Art.Hero h,float x,float y){
        long now=android.os.SystemClock.uptimeMillis();
        for(int op:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent e=MotionEvent.obtain(now,now,op,x,y,0);
            assertTrue(h.dispatchTouchEvent(e));e.recycle();
            if(op==MotionEvent.ACTION_UP)Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        }
    }
    @Test public void gestureAndFilm()throws Exception{
        ActivityController<MainActivity> ctl=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=ctl.get();AppTest.clean(a);
        Art.Hero h=new Art.Hero(a,true);h.motion=true;h.bind(1500000,150000,12,false);
        final int[] edits={0};a.press(h,()->edits[0]++);
        a.setContentView(h);h.measure(View.MeasureSpec.makeMeasureSpec(1152,View.MeasureSpec.EXACTLY),0);
        h.layout(0,0,1152,483);
        touch(h,h.actorX()*3,360);
        assertTrue(h.touchedAt>=0);assertEquals(0,edits[0]);
        touch(h,505,90);assertEquals(1,edits[0]);
        h.motion=false;touch(h,165,366);assertEquals(2,edits[0]);h.motion=true;
        if("1".equals(System.getenv("BM_VIDEO"))){
            h=new Art.Hero(a,true);h.measure(View.MeasureSpec.makeMeasureSpec(1152,View.MeasureSpec.EXACTLY),0);h.layout(0,0,1152,483);
            File output=new File("build/robo/walk");output.mkdirs();
            Bitmap b=Bitmap.createBitmap(1152,484,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(b);
            for(int i=0;i<168;i++){
                long ms=i*1000/24;
                float progress=Math.max(0f,Math.min(1,(ms-4100)/750f));
                float arc=(float)((1-Math.cos(Math.PI*progress))*.5);
                h.bind(1500000,ms<4100?150000:960000,12,false);
                h.position=.10f+.54f*arc;
                long tap=ms>=5270?ms-5270:ms>=1850?ms-1850:-1;
                c.drawColor(Color.WHITE);
                h.drawScene(c,ms,tap,progress>0&&progress<1);
                try(FileOutputStream f=new FileOutputStream(new File(output,String.format(Locale.ROOT,"%03d.png",i)))){
                    b.compress(Bitmap.CompressFormat.PNG,100,f);
                }
            }
            b.recycle();
        }
        ctl.pause().stop().destroy();
    }
}
