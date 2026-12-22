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

/** A launcher snapshot, redacted before the bitmap and speech label leave the app. */
public final class BudgetWidget extends AppWidgetProvider {
    static final String OPEN="kr.smsm.budgetmateplus.OPEN_BUDGET";
    static boolean hidden(Context c){return MoneyListener.prefs(c).getBoolean("hideWidget",true);}
    static ComponentName name(Context c){return new ComponentName(c,BudgetWidget.class);}
    static final class Data {
        final long limit,spent;
        final int left;
        Data(long limit,long spent,int left){this.limit=limit;this.spent=spent;this.left=left;}
        static Data current(Context c){
            LocalDate today=LocalDate.now();
            Span cycle=cycle(today,MoneyListener.prefs(c).getInt("start",1));
            Book db=Book.open(c);
            return new Data(db.limit(cycle),new Summary(db.list(cycle)).usage(),cycle.left(today));
        }
        Hero view(Context c,boolean hide){
            Hero h=new Hero(c,true);h.widget=true;h.masked=hide;h.bind(limit,spent,left,false);
            return h;
        }
    }
    static Bitmap render(Hero h,int width){
        int height=Math.round(width*165f/384f);
        h.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),0);
        h.layout(0,0,width,height);
        Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);
        h.drawScene(canvas,650,-1,false);
        return b;
    }
    static RemoteViews build(Context c,Data data,boolean hide,int pixels){
        Hero view=data.view(c,hide);
        RemoteViews rv=new RemoteViews(c.getPackageName(),R.layout.budget_widget);
        rv.setImageViewBitmap(R.id.widget_card,render(view,pixels));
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
            RemoteViews views=build(c,data,hide,width);
            manager.updateAppWidget(ids,views);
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
    static void settings(MainActivity a){
        a.layout("고양이 위젯",true,-1);
        LinearLayout c=a.card(a.first);a.heading(c,"홈 화면 미리보기",null);a.space(c,10);
        boolean hide=hidden(a);Data data=Data.current(a);
        Hero view=a.full(c,data.view(a,hide));a.press(view,()->a.tab(0));
        a.space(c,13);a.message(c,"현재 예산 기간의 사용률과 남은 일수를 보여 줘요. 위젯을 누르면 가계부가 열려요.");
        LinearLayout control=a.card(a.second);LinearLayout row=a.heading(control,"금액 숨기기",null);
        Switch toggle=a.fit(row,new Switch(a));toggle.setContentDescription("위젯 금액 숨기기");toggle.setChecked(hide);
        toggle.setOnCheckedChangeListener((button,on)->{
            MoneyListener.prefs(a).edit().putBoolean("hideWidget",on).apply();
            view.masked=on;view.bind(data.limit,data.spent,data.left,false);refresh(a);
        });
        a.press(row,toggle::toggle);
        a.space(control,8);a.message(control,"모든 고양이 위젯에 적용돼요. 남은 금액과 하루 사용 가능액을 가리고, 사용률과 남은 날은 표시해요.");
        a.space(control,15);a.full(control,a.button("홈 화면에 위젯 추가",false,()->pin(a)));
        a.space(control,12);a.message(control,"홈 화면을 길게 눌러 위젯 목록에서 ‘예산메이트’를 고를 수도 있어요. 기본 크기는 4 × 2예요.");
    }
}
