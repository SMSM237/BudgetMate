package kr.smsm.budgetmateplus;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.View;
import android.widget.*;
import java.time.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Art.*;

/** The host flips transparent character poses over one redacted or visible budget card.
 * No timer, alarm or continuously running app service is required for animation. */
public final class BudgetWidget extends AppWidgetProvider {
    static final String OPEN="kr.smsm.budgetmateplus.OPEN_BUDGET";
    static boolean hidden(Context c){return MoneyListener.prefs(c).getBoolean("hideWidget",true);}
    static boolean car(Context c){return MoneyListener.prefs(c).getBoolean("widgetCar",false);}
    static boolean motion(Context c){return MoneyListener.prefs(c).getBoolean("widgetMotion",true);}
    static final int[] FRAMES={
        R.id.pose_0,R.id.pose_1,R.id.pose_2,R.id.pose_3,R.id.pose_4,R.id.pose_5,R.id.pose_6,R.id.pose_7,
        R.id.pose_8,R.id.pose_9,R.id.pose_10,R.id.pose_11,R.id.pose_12,R.id.pose_13,R.id.pose_14,R.id.pose_15
    };
    static ComponentName name(Context c){return new ComponentName(c,BudgetWidget.class);}
    static final class Data {
        final long limit,spent;
        final int left;
        Data(long limit,long spent,int left){this.limit=limit;this.spent=spent;this.left=left;}
        static Data current(Context c){
            LocalDate today=LocalDate.now();
            Span cycle=cycle(today,MoneyListener.prefs(c).getInt("start",1));
            Book db=Book.open(c);
            Summary summary=new Summary(db.list(cycle),today);
            return new Data(summary.budget(db.allowance(cycle)),summary.usage(),cycle.left(today));
        }
        Hero view(Context c,boolean hide){
            Hero h=new Hero(c,!car(c));h.motion=motion(c);h.widget=true;h.masked=hide;h.bind(limit,spent,left,false);
            return h;
        }
    }
    static Bitmap render(Hero h,int width){return background(h,width,true);}
    static Bitmap background(Hero h,int width,boolean actor){
        int height=Math.round(width*165f/384f);
        h.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),0);
        h.layout(0,0,width,height);
        Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);
        h.drawScene(canvas,650,-1,false,actor);
        return b;
    }
    static RemoteViews build(Context c,Data data,boolean hide,int pixels){
        return build(c,data,hide,pixels,motion(c)&&android.animation.ValueAnimator.areAnimatorsEnabled());
    }
    static Bitmap pose(Hero h,int width,int index){
        Bitmap layer=Bitmap.createBitmap(width,Math.round(width*165f/384),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(layer);canvas.scale(width/384f,width/384f);
        h.actorArt.draw(canvas,h.actorX(),150L*index,-1,false);
        return layer;
    }
    static int frameWidth(Context c,int pixels){
        android.util.DisplayMetrics display=c.getResources().getDisplayMetrics();
        // Leave space for the HD background and launcher overhead, including small screens.
        double room=(double)display.widthPixels*display.heightPixels-pixels*(double)pixels*165/384;
        return Math.min(512,(int)Math.sqrt(Math.max(0,room)*384/(165*FRAMES.length)));
    }
    static RemoteViews build(Context c,Data data,boolean hide,int pixels,boolean animate){
        Hero view=data.view(c,hide);
        int width=frameWidth(c,pixels);animate=animate&&width>=176;
        RemoteViews rv=new RemoteViews(c.getPackageName(),animate?R.layout.budget_widget_motion:R.layout.budget_widget);
        rv.setImageViewBitmap(R.id.widget_card,background(view,pixels,!animate));
        if(animate)for(int i=0;i<FRAMES.length;i++)rv.setImageViewBitmap(FRAMES[i],pose(view,width,i));
        rv.setContentDescription(R.id.widget_card,view.getContentDescription());
        Intent launch=new Intent(c,MainActivity.class).setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        rv.setOnClickPendingIntent(R.id.widget_card,PendingIntent.getActivity(c,401,launch,
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        return rv;
    }
    static void update(Context c,AppWidgetManager manager,int[] ids){
        if(ids==null||ids.length==0)return;
        try{
            Data data=Data.current(c);boolean hide=hidden(c);
            int display=c.getResources().getDisplayMetrics().widthPixels;
            int width=Math.max(320,Math.min(920,display));
            try{manager.updateAppWidget(ids,build(c,data,hide,width));}
            catch(RuntimeException|OutOfMemoryError unsupported){
                manager.updateAppWidget(ids,build(c,data,hide,Math.min(640,width),false));
            }
        }catch(RuntimeException|OutOfMemoryError error){
            // Never leave a visible balance behind if a new hidden view cannot be delivered.
            try{manager.updateAppWidget(ids,new RemoteViews(c.getPackageName(),R.layout.budget_widget));}
            catch(RuntimeException ignored){}
        }
    }
    static void refresh(Context context){
        Context app=context.getApplicationContext();
        if(Looper.myLooper()!=Looper.getMainLooper()){new Handler(Looper.getMainLooper()).post(()->refresh(app));return;}
        try{
            AppWidgetManager manager=AppWidgetManager.getInstance(app);
            if(manager!=null)update(app,manager,manager.getAppWidgetIds(name(app)));
        }catch(RuntimeException ignored){}
    }
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){update(c,m,ids);}
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options){
        update(c,m,new int[]{id});
    }
    @Override public void onReceive(Context c,Intent intent){
        String action=intent.getAction();
        if(Intent.ACTION_DATE_CHANGED.equals(action)||Intent.ACTION_TIME_CHANGED.equals(action)||
            Intent.ACTION_TIMEZONE_CHANGED.equals(action)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(action))refresh(c);
        else super.onReceive(c,intent);
    }
    static void pin(MainActivity a){
        try{
            AppWidgetManager manager=AppWidgetManager.getInstance(a);
            if(manager!=null&&manager.isRequestPinAppWidgetSupported()&&manager.requestPinAppWidget(name(a),null,null))return;
        }catch(RuntimeException ignored){}
        a.toast("홈 화면을 길게 누르고 위젯에서 예산메이트를 선택하세요.");
    }
    private static void option(MainActivity a,LinearLayout control,String label,String key,boolean enabled){
        LinearLayout row=a.full(control,a.row());row.setMinimumHeight(a.dp(51));
        a.flex(row,a.one(label,15,INK,true));
        Switch toggle=IncomeBudget.toggle(a,row,enabled);toggle.setContentDescription("위젯 "+label);
        toggle.setOnCheckedChangeListener((button,on)->{
            MoneyListener.prefs(a).edit().putBoolean(key,on).apply();refresh(a);a.show();
        });
        a.press(row,toggle::toggle);
    }
    static void settings(MainActivity a){
        a.layout("예산 위젯",true,-1);
        LinearLayout c=a.card(a.first);a.heading(c,"홈 화면 미리보기",null);a.space(c,10);
        boolean hide=hidden(a);Data data=Data.current(a);
        Hero view=a.full(c,data.view(a,hide));a.press(view,()->a.tab(0));
        a.space(c,13);a.message(c,"위젯을 누르면 가계부가 열려요. 앱 테마와 별개로 모든 예산 위젯에 적용돼요.");
        LinearLayout control=a.card(a.second);a.heading(control,"위젯 캐릭터",null);a.space(control,10);
        a.segment(control,new String[]{"고양이","자동차"},car(a)?1:0,i->{
            MoneyListener.prefs(a).edit().putBoolean("widgetCar",i==1).apply();refresh(a);a.show();
        });
        a.space(control,5);
        option(a,control,"움직임","widgetMotion",motion(a));a.line(control);
        option(a,control,"금액 숨기기","hideWidget",hide);
        a.message(control,hide?"금액 대신 매일 다른 응원 문구를 보여 줘요. 사용률과 남은 일수는 그대로예요.":"남은 예산과 하루 사용 가능액을 표시해요.");
        a.space(control,15);a.full(control,a.button("홈 화면에 위젯 추가",false,()->pin(a)));
        a.space(control,12);a.message(control,"기본 크기는 4 × 2예요. 홈 앱이나 절전 설정에 따라 움직임이 제한될 수 있어요.");
    }
}
