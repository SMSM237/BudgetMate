package kr.smsm.budgetmateplus;

import android.app.*;
import android.content.*;
import android.os.*;
import android.service.notification.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import static kr.smsm.budgetmateplus.Ledger.*;

public final class MoneyListener extends NotificationListenerService {
    static final String CHANGED="kr.smsm.budgetmateplus.LEDGER_CHANGED";
    static final ExecutorService worker=Executors.newSingleThreadExecutor();
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("options",Context.MODE_PRIVATE);}
    static Set<String> sources(Context c){return new HashSet<>(Book.open(c).prefs.getStringSet("apps",Collections.emptySet()));}
    static boolean access(Context c){
        return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(new ComponentName(c,MoneyListener.class));
    }
    private static volatile MoneyListener current;
    @Override public void onListenerConnected(){current=this;signal(this);}
    @Override public void onListenerDisconnected(){if(current==this)current=null;signal(this);}
    @Override public void onDestroy(){if(current==this)current=null;super.onDestroy();}
    // Only called by the explicit "남아 있는 알림 확인" action.
    static StatusBarNotification[] active(){
        MoneyListener listener=current;
        if(listener==null)return null;
        try{return listener.getActiveNotifications();}catch(RuntimeException e){return null;}
    }
    static History inspect(Context ctx,Span range,StatusBarNotification[] notifications,Set<String> allowed,long now){
        History result=new History(range,"남아 있는 알림");
        for(StatusBarNotification sbn:notifications){
            if(sbn==null)continue;
            String pkg=sbn.getPackageName();
            if(pkg==null||pkg.equals(ctx.getPackageName())||!allowed.contains(pkg))continue;
            long at=sbn.getPostTime();
            if(at>now||!range.has(dateOf(at)))continue;
            Notification n=sbn.getNotification();
            if(n==null||(n.flags&(Notification.FLAG_GROUP_SUMMARY|Notification.FLAG_ONGOING_EVENT))!=0)continue;
            try{
                Entry e=parse(ctx,pkg,sbn.getKey(),contents(n),at);
                if(e!=null)result.add(e);
            }catch(Exception ignored){/* Skip malformed notification extras. */}
        }
        return result;
    }
    static void signal(Context c){c.sendBroadcast(new Intent(CHANGED).setPackage(c.getPackageName()));}
    static String nameOf(Context c,String pkg){
        try{return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg,0)).toString();}
        catch(Exception ex){return pkg;}
    }
    private static String field(Bundle b,String key){
        CharSequence s=b.getCharSequence(key);return s==null?"":s.toString().trim();
    }
    static String[] contents(Notification n){
        Bundle b=n.extras;
        if(b==null)return new String[]{"",""};
        String title=field(b,Notification.EXTRA_TITLE),body=field(b,Notification.EXTRA_BIG_TEXT);
        if(body.isEmpty())body=field(b,Notification.EXTRA_TEXT);
        Parcelable[] messages=b.getParcelableArray(Notification.EXTRA_MESSAGES);
        if(messages!=null&&messages.length>0&&messages[messages.length-1] instanceof Bundle){
            String last=field((Bundle)messages[messages.length-1],"text");if(!last.isEmpty())body=last;
        }else if(body.isEmpty()){
            CharSequence[] lines=b.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if(lines!=null&&lines.length==1&&lines[0]!=null)body=lines[0].toString();
        }
        if(body.contains(title)&&NoticeParser.MONEY.matcher(title).find())title="";
        // Some wallets show the holder only in the collapsed notification.
        // Keep the original two fields unchanged for 0.8.1 deduplication.
        String extra=field(b,Notification.EXTRA_SUB_TEXT)+"\n"+field(b,Notification.EXTRA_TITLE_BIG);
        if(messages==null)extra+="\n"+field(b,Notification.EXTRA_TEXT);
        if(extra.length()<=2500&&CardHint.hasHolder(extra))return new String[]{title,body,extra};
        return new String[]{title,body};
    }
    static String identity(String pkg,String key,String title,String body) throws Exception {
        byte[] digest=MessageDigest.getInstance("SHA-256").digest((pkg+"\n"+key+"\n"+title+"\n"+body).getBytes(StandardCharsets.UTF_8));
        return android.util.Base64.encodeToString(digest,android.util.Base64.NO_WRAP);
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn){
        if(sbn==null)return;
        String pkg=sbn.getPackageName();
        if(pkg==null||pkg.equals(getPackageName())||!sources(this).contains(pkg))return;
        Notification n=sbn.getNotification();
        if(n==null||(n.flags&(Notification.FLAG_GROUP_SUMMARY|Notification.FLAG_ONGOING_EVENT))!=0)return;
        try{
            String[] data=contents(n);
            String key=sbn.getKey();
            long stamp=sbn.getPostTime();
            Context c=getApplicationContext();
            worker.execute(()->process(c,pkg,key,data,stamp));
        }catch(RuntimeException ignored){/* Nonstandard notification extras are not retained. */}
    }
    private static Entry parse(Context ctx,String pkg,String key,String[] data,long stamp)throws Exception{
        NoticeParser.Parsed p=NoticeParser.parse(data[0],data[1],nameOf(ctx,pkg),stamp);
        if(p==null)return null;
        Entry t=p.entry;t.pkg=pkg;t.signature=identity(pkg,key,data[0],data[1]);
        if(data.length>2&&p.rail==NoticeParser.CARD)
            t.cardTail=CardHint.tail(data[0]+"\n"+data[1]+"\n"+data[2]);
        return t;
    }
    static boolean process(Context ctx,String pkg,String key,String[] data,long stamp){
        if(!sources(ctx).contains(pkg))return false;
        try{
            Entry t=parse(ctx,pkg,key,data,stamp);
            if(t==null)return false;
            if(!sources(ctx).contains(pkg))return false;
            Semantic model=null;
            if((t.kind==SPEND||t.kind==REFUND)&&UN.equals(t.category)&&!LocalAI.broad(t.name))
                model=ModelHost.get(ctx);
            if(!sources(ctx).contains(pkg))return false;
            boolean inserted=Book.open(ctx).accept(t,prefs(ctx).getBoolean("dedup",true),model);
            if(inserted){signal(ctx);BudgetWidget.refresh(ctx);}
            return inserted;
        }catch(Exception invalid){return false;}
    }
}
