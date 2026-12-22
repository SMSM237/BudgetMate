package kr.smsm.budgetmateplus;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.R.drawable.*;
import static android.view.ViewGroup.LayoutParams.*;

abstract class BaseScreen extends Activity {
    LinearLayout shell,bar,body,first,second;
    FrameLayout root;
    ScrollView scroll,other;
    boolean wide,warm;
    int primary,accent,pale,contentWidth;
    float density;
    abstract void show();
    abstract void tab(int i);
    abstract void back();
    void prepare(){
        density=getResources().getDisplayMetrics().density;
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root=new FrameLayout(this);root.setBackgroundColor(WHITE);setContentView(root);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=30){
                Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom);
            }
            return insets;
        });
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int width=r-l-v.getPaddingLeft()-v.getPaddingRight();
            if(width>0&&Math.abs(contentWidth-width)>dp(3)){
                contentWidth=width;
                if(wide!=(width>=dp(600)))v.post(()->{if(!isDestroyed())show();});
            }
        });
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::back);
    }
    int dp(float n){return (int)(density*n+.5f);}
    int size(int n){return n<0?n:dp(n);}
    int widthDp(){return contentWidth>0?(int)(contentWidth/density):getResources().getConfiguration().screenWidthDp;}
    int pane(){return wide?(widthDp()-54)/2:widthDp()-32;}
    LinearLayout row(){
        LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);r.setBaselineAligned(false);return r;
    }
    LinearLayout col(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.VERTICAL);return r;}
    void pad(View v,int h,int a){v.setPadding(dp(h),dp(a),dp(h),dp(a));}
    <T extends View>T add(LinearLayout parent,T child,int width,int height,float weight){
        parent.addView(child,new LinearLayout.LayoutParams(size(width),size(height),weight));return child;
    }
    <T extends View>T full(LinearLayout parent,T v){return add(parent,v,MATCH_PARENT,WRAP_CONTENT,0);}
    <T extends View>T fit(LinearLayout parent,T v){return add(parent,v,WRAP_CONTENT,WRAP_CONTENT,0);}
    <T extends View>T flex(LinearLayout parent,T v){return add(parent,v,0,WRAP_CONTENT,1);}
    void space(LinearLayout p,int n){add(p,new Space(this),p.getOrientation()==0?n:1,p.getOrientation()==1?n:1,0);}
    void line(LinearLayout p){
        View v=new View(this);v.setBackgroundColor(0xffece9e4);
        add(p,v,MATCH_PARENT,1,0);
    }
    GradientDrawable shape(int fill,int corners,int edge){
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(corners));
        if(edge!=0)d.setStroke(Math.max(1,dp(1)),edge);return d;
    }
    void press(View v,Runnable run){
        v.setOnClickListener(x->run.run());v.setFocusable(true);
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x18674610),null,shape(WHITE,13,0)));
    }
    TextView text(String val,float sp,int color,boolean bold){
        TextView v=new TextView(this);v.setText(val);v.setTextSize(sp);v.setTextColor(color);
        v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);
        v.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        v.setLetterSpacing(bold?-.035f:-.018f);
        v.setLineSpacing(0,1.08f);return v;
    }
    TextView one(String s,float sp,int color,boolean bold){
        TextView t=text(s,sp,color,bold);t.setSingleLine();t.setHorizontallyScrolling(false);t.setEllipsize(TextUtils.TruncateAt.END);return t;
    }
    TextView center(String s,float sp,int color,boolean bold){
        TextView t=one(s,sp,color,bold);t.setGravity(Gravity.CENTER);return t;
    }
    TextView scale(TextView v,int min,int max){
        v.setSingleLine(true);v.setHorizontallyScrolling(false);v.setAutoSizeTextTypeUniformWithConfiguration(min,max,1,android.util.TypedValue.COMPLEX_UNIT_DIP);return v;
    }
    TextView message(LinearLayout p,String s){
        TextView t=text(s,13,SUB,false);t.setLineSpacing(dp(3),1.05f);return full(p,t);
    }
    ImageView img(int id,int tint){
        ImageView v=new ImageView(this);v.setImageBitmap(bitmap(this,id));
        if(tint!=0)v.setColorFilter(tint,PorterDuff.Mode.SRC_IN);v.setScaleType(ImageView.ScaleType.FIT_CENTER);return v;
    }
    ImageView icon(LinearLayout p,int id,int size,int color){return add(p,img(id,color),size,size,0);}
    ImageView action(LinearLayout p,int id,String name,Runnable r){
        ImageView v=icon(p,id,44,INK);pad(v,9,9);v.setContentDescription(name);press(v,r);return v;
    }
    void emblem(LinearLayout p,int id,int tint,int bg,int width){
        ImageView i=icon(p,id,width,tint);i.setBackground(shape(bg,50,0));pad(i,width/5,width/5);
    }
    TextView button(String text,boolean light,Runnable r){
        TextView v=center(text,light?14:15.5f,light?(warm?0xff694917:BLUE):WHITE,true);
        v.setBackground(shape(light?pale:primary,14,0));v.setMinHeight(dp(48));pad(v,11,7);
        press(v,r);return v;
    }
    TextView chip(String s,int fg,int bg){
        TextView v=center(s,12,fg,true);pad(v,10,6);v.setBackground(shape(bg,24,0));return v;
    }
    LinearLayout card(LinearLayout p,int padding){
        LinearLayout v=col();v.setBackground(shape(WHITE,22,LINE));pad(v,padding,padding);
        v.setClipToOutline(true);full(p,v);space(p,12);return v;
    }
    LinearLayout card(LinearLayout p){return card(p,18);}
    LinearLayout heading(LinearLayout p,String title,Runnable tap){
        LinearLayout h=full(p,row());h.setMinimumHeight(dp(26));
        fit(h,one(title,17,INK,true));if(tap!=null){space(h,3);icon(h,ic_next,17,SUB);press(h,tap);}
        flex(h,new Space(this));return h;
    }
    void meta(LinearLayout p,String label,String value,int color){
        LinearLayout h=full(p,row());h.setMinimumHeight(dp(37));fit(h,one(label,13.4f,SUB,false));space(h,9);
        TextView t=flex(h,one(value,14.3f,color,true));t.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
    }
    void setting(LinearLayout p,int res,String title,String sub,Runnable tap){
        LinearLayout v=full(p,row());v.setMinimumHeight(dp(61));emblem(v,res,INK,pale,35);space(v,12);
        LinearLayout stack=flex(v,col());full(stack,one(title,15,INK,true));if(!sub.isEmpty()){space(stack,2);full(stack,one(sub,12.4f,MUTE,false));}
        icon(v,ic_next,18,MUTE);press(v,tap);
    }
    void segment(LinearLayout p,String[] names,int active,java.util.function.IntConsumer callback){
        LinearLayout s=full(p,row());s.setBackground(shape(0xfff0f2f5,14,0));pad(s,3,3);
        for(int j=0;j<names.length;j++){
            int i=j;TextView b=center(names[j],13.5f,i==active?primary:SUB,true);
            if(i==active)b.setBackground(shape(WHITE,11,0));
            b.setSelected(i==active);add(s,b,0,38,1);press(b,()->callback.accept(i));
        }
    }
    EditText field(String s,String hint,boolean amount){
        EditText e=new EditText(this);e.setSingleLine();e.setHint(hint);e.setHintTextColor(0xff8d8c88);
        e.setBackground(shape(amount?0xfffffaed:0xfff7f8fa,13,amount?0xfff3db92:LINE));
        e.setTextSize(amount?25:15);e.setTextColor(INK);e.setMinHeight(dp(amount?60:48));pad(e,13,7);
        e.setInputType(amount?InputType.TYPE_CLASS_NUMBER:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(amount?12:150)});
        e.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        if(amount){e.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);e.setTypeface(Typeface.DEFAULT_BOLD);}
        if(amount)e.setHorizontallyScrolling(false);e.setText(s);e.setSelection(e.length());return e;
    }
    void focus(EditText e){
        e.requestFocus();e.post(()->getSystemService(InputMethodManager.class).showSoftInput(e,InputMethodManager.SHOW_IMPLICIT));
    }
    void hide(){if(root!=null)getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    ScrollView scrolling(LinearLayout p,LinearLayout child){
        ScrollView sv=new ScrollView(this);sv.setVerticalScrollBarEnabled(false);sv.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        sv.addView(child,new ScrollView.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        add(p,sv,0,MATCH_PARENT,1);return sv;
    }
    void layout(String title,boolean hasBack,int selected){
        density=getResources().getDisplayMetrics().density;
        wide=widthDp()>=600;
        warm=!MoneyListener.prefs(this).getBoolean("car",false);
        primary=warm?0xff2c2924:BLUE;accent=warm?GOLD:BLUE;pale=warm?PALE:0xffe8f2ff;
        shell=col();bar=full(shell,row());bar.setMinimumHeight(dp(56));
        bar.setPadding(dp(hasBack?4:wide?22:20),dp(2),dp(11),dp(2));
        if(hasBack)action(bar,ic_back,"뒤로",this::back);
        TextView label=fit(bar,one(title,hasBack?21:23,INK,true));label.setMinHeight(dp(46));
        body=add(shell,row(),MATCH_PARENT,0,1);body.setGravity(Gravity.TOP);
        int side=wide?18:pane()<318?10:15;
        body.setPadding(dp(side),0,dp(side),0);
        first=col();first.setPadding(0,dp(2),0,dp(3));
        scroll=scrolling(body,first);
        if(wide){
            space(body,16);second=col();second.setPadding(0,dp(2),0,dp(3));other=scrolling(body,second);
        }else{second=first;other=scroll;}
        if(selected>=0){
            line(shell);LinearLayout nav=full(shell,row());pad(nav,wide?38:6,0);
            String[] names={"홈","내역","분석","AI 검색"};
            int[] images={selected==0?ic_home_on:ic_home,ic_list,selected==2?ic_chart_on:ic_chart,selected==3?ic_ai_on:ic_ai};
            for(int j=0;j<names.length;j++){
                int k=j,c=k==selected?primary:0xff817e79;
                LinearLayout n=wide?row():col();n.setGravity(Gravity.CENTER);
                add(nav,n,0,wide?51:58,1);icon(n,images[j],26,c);space(n,wide?5:1);fit(n,center(names[j],wide?14:11.8f,c,true));
                n.setSelected(k==selected);n.setContentDescription(names[j]);press(n,()->tab(k));
            }
        }
        root.removeAllViews();root.addView(shell,new FrameLayout.LayoutParams(MATCH_PARENT,MATCH_PARENT));
    }
    void gap(){flex(bar,new Space(this));}
}
