package kr.smsm.budgetmateplus;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.service.notification.StatusBarNotification;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

/** Only a user-initiated scan or a single document selected via the system picker is read. */
final class HistoryPage {
    static final int PICK=209,MIGRATE=210;
    static final ExecutorService worker=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"StatementImport");t.setDaemon(true);return t;
    });
    final MainActivity a;
    Future<?> pending;
    History.Plan plan;
    int ticket,offset;
    boolean busy,saving,calendar;
    final MessageImport messages;
    String error="";
    Map<String,String> savedLabels=Collections.emptyMap();
    String feedback="";
    HistoryPage(MainActivity a){this.a=a;messages=new MessageImport(this);}
    Span range(){
        LocalDate until=a.today.plusDays(1);
        if(calendar&&a.period.has(a.today))return new Span(a.today.withDayOfMonth(1),until);
        return new Span(a.period.from,a.period.to.isBefore(until)?a.period.to:until);
    }
    void clear(){
        ticket++;messages.requested=null;feedback="";savedLabels=Collections.emptyMap();
        if(pending!=null&&!saving)pending.cancel(true);
        pending=null;plan=null;offset=0;busy=false;saving=false;error="";
    }
    boolean back(){
        if(saving)return true;
        boolean handled=plan!=null||busy||!error.isEmpty();
        clear();if(handled)a.show();else calendar=false;return handled;
    }
    private boolean live(int id){
        return id==ticket&&a.page.equals("history")&&!a.isFinishing()&&!a.isDestroyed();
    }
    void draw(){
        a.layout(plan==null?"이전 내역 가져오기":"저장할 거래 선택",true,-1);
        if(busy||saving){
            LinearLayout c=a.card(a.first);
            a.heading(c,saving?"거래 저장 중":"거래 확인 중",null);a.space(c,14);
            a.full(c,new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal)).setIndeterminate(true);
            a.space(c,12);a.message(c,saving?"선택한 거래를 장부에 반영하고 있어요.":"기기에서 기존 내역과 비교하고 분류하고 있어요.");
            if(!saving){a.space(c,14);a.full(c,a.button("취소",true,a::back));}
            return;
        }
        if(plan!=null){review();return;}
        Span span=range();
        LinearLayout c=a.card(a.first);
        if(emptyBook()){
            LinearLayout migrate=a.card(a.first);
            source(migrate,ic_list,"기존 예산메이트에서 옮기기","기존 앱을 지우지 마세요. 기존 앱에서 월별로 설정 → CSV 내보내기를 누른 뒤 여기서 파일을 함께 선택하세요. 가져온 뒤 카드별 일정과 설정을 확인하세요.");
            a.full(migrate,a.button("이전 버전 CSV 옮기기",true,this::migrate));
            a.space(migrate,9);a.full(migrate,a.button("카드 및 설정 복구",true,a.backup.legacy::open));
        }
        if(!span.to.isAfter(span.from)){
            a.heading(c,"아직 시작하지 않은 기간이에요",null);a.space(c,9);a.message(c,"홈에서 이번 달이나 지난달을 선택해 주세요.");return;
        }
        if(a.start!=1&&a.period.has(a.today)){
            a.segment(c,new String[]{"예산 시작일부터","이번 달 1일부터"},calendar?1:0,i->{calendar=i==1;error="";a.show();});
            a.space(c,12);
        }
        a.heading(c,span.from.getYear()+"년 "+span.title(),null);
        a.space(c,7);a.message(c,"이 기간의 거래를 미리 보고 저장할 내역을 고르세요.");
        if(!error.isEmpty()){a.space(c,10);a.full(c,a.text(error,13,RED,true));}
        a.space(c,16);a.line(c);a.space(c,14);
        source(c,ic_credit,"받은 문자에서 찾기","이 기간에 받은 카드 승인·취소와 은행 입출금 문자를 찾아요. 문자 원문은 저장하지 않아요.");
        a.full(c,a.button("받은 문자 확인",false,messages::request));
        a.space(c,8);a.full(c,a.button("문자 붙여넣기",true,messages::paste));
        a.space(c,10);a.message(c,"문자 권한이 없어도 직접 붙여넣을 수 있어요.");
        c=a.card(a.second);
        source(c,ic_bell,"알림창에서 찾기","선택한 은행·카드 앱에서 아직 지우지 않은 거래 알림을 확인해요.");
        boolean ready=MoneyListener.access(a)&&!MoneyListener.sources(a).isEmpty();
        a.full(c,a.button(ready?"남아 있는 알림 확인":"알림 연결하기",false,ready?this::scan:a::openNotices));
        if(ready){a.space(c,7);a.full(c,a.button("읽을 앱 변경",true,a::openNotices));}
        c=a.card(a.second);
        source(c,ic_list,"거래 파일에서 찾기","은행·카드사의 CSV나 암호 없는 엑셀(.xlsx)을 선택하세요. 예산메이트 CSV도 읽을 수 있어요.");
        a.full(c,a.button("CSV · 엑셀 파일 선택",false,this::choose));
        a.space(c,12);a.message(c,"날짜, 사용처와 금액이 필요해요. 은행 내역은 입금·출금 구분이나 입금액·출금액 열을 포함해 주세요.");
        a.space(c,9);a.message(c,"4MB 이하 · 원화 · 엑셀 첫 시트 · 최대 5,000행");
        if(!emptyBook()){a.space(c,12);a.full(c,a.button("이전 버전 CSV 옮기기",true,this::migrate));}
    }
    private void source(LinearLayout box,int icon,String title,String note){
        LinearLayout header=a.full(box,a.row());a.emblem(header,icon,INK,a.pale,34);
        a.space(header,10);a.flex(header,a.text(title,16,INK,true));
        a.space(box,10);a.message(box,note);a.space(box,14);
    }
    void scan(){
        Set<String> selected=MoneyListener.sources(a);
        if(selected.isEmpty()||!MoneyListener.access(a)){a.openNotices();return;}
        StatusBarNotification[] snapshot=MoneyListener.active();
        if(snapshot==null){error="알림 서비스 연결을 기다리고 있어요. 잠시 후 다시 확인해 주세요.";a.show();return;}
        Span span=range();long now=System.currentTimeMillis();
        load(()->MoneyListener.inspect(a,span,snapshot,selected,now));
    }
    boolean emptyBook(){
        try(android.database.Cursor c=a.db.getReadableDatabase().rawQuery("SELECT 1 FROM tx LIMIT 1",null)){return !c.moveToFirst();}
    }
    void migrate(){
        try{
            a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),MIGRATE);
        }catch(ActivityNotFoundException ex){a.toast("파일 선택 앱을 찾지 못했어요.");}
    }
    void restore(Intent result){
        Set<Uri> files=new LinkedHashSet<>();
        if(result.getClipData()!=null){
            ClipData data=result.getClipData();
            for(int i=0;i<data.getItemCount();i++)files.add(data.getItemAt(i).getUri());
        }else files.add(result.getData());
        if(files.size()>36||files.isEmpty()){a.toast("한 번에 CSV 1~36개를 선택하세요.");return;}
        for(Uri u:files)if(u==null||!"content".equals(u.getScheme())){a.toast("파일을 다시 선택하세요.");return;}
        load(()->{
            Span range=new Span(LocalDate.of(1900,1,1),LocalDate.of(2200,1,1));
            List<Entry> all=new ArrayList<>();LocalDate first=range.to,last=range.from;int invalid=0;
            for(Uri u:files){
                History h;
                try(InputStream in=a.getContentResolver().openInputStream(u)){h=Statement.read(in,range);}
                if(!h.backup)throw new SheetReader.Problem("이전 예산메이트에서 내보낸 CSV만 선택해 주세요.");
                invalid+=h.invalid+h.outside;
                for(Entry e:h.items){
                    if(e.date().isBefore(first))first=e.date();
                    if(e.date().isAfter(last))last=e.date();
                    all.add(e);if(all.size()>10000)throw new SheetReader.Problem("한 번에 10,000건까지 옮길 수 있어요. 파일을 나눠서 선택하세요.");
                }
            }
            if(all.isEmpty())throw new SheetReader.Problem("옮길 수 있는 원거래가 없어요.");
            History h=new History(new Span(first,last.plusDays(1)),"이전 장부 "+files.size()+"개");
            h.items.addAll(all);h.invalid=invalid;h.backup=true;
            h.notice="승인일 "+first+" ~ "+last+" · 거래 저장 후 카드와 설정을 복구할 수 있어요.";
            return h;
        });
    }
    void choose(){
        try{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"text/*","application/csv","application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","application/octet-stream"});
            a.startActivityForResult(i,PICK);
        }catch(ActivityNotFoundException ex){a.toast("파일 선택 앱을 찾지 못했어요.");}
    }
    void read(Uri uri){
        if(uri==null||!"content".equals(uri.getScheme())){a.toast("기기의 파일 선택기에서 다시 골라 주세요.");return;}
        Span span=range();
        load(()->{try(InputStream in=a.getContentResolver().openInputStream(uri)){return Statement.read(in,span);}});
    }
    void load(Callable<History> request){
        if(busy||saving)return;
        clear();busy=true;a.show();int id=ticket;
        pending=worker.submit(()->{
            try{
                History data=request.call();
                Map<String,Billing.Card> cards=a.db.cards();
                Map<String,CardLinks.Rule> rules=CardLinks.rules(a.db);
                for(Entry e:data.items)CardLinks.prepare(e,rules,cards);
                History.Plan preview=new History.Plan(data,a.db.raw(data.range));
                Map<String,String> labels=a.db.labels();
                Map<String,String> cache=new HashMap<>();
                int lookups=0;
                for(History.Row row:preview.rows){
                    if(Thread.currentThread().isInterrupted())return;
                    Entry e=row.entry;
                    if(data.backup||e.kind!=SPEND&&e.kind!=REFUND||!UN.equals(e.category)&&e.pkg.isEmpty())continue;
                    String key=e.name+"\n"+e.memo;
                    String category=cache.get(key);
                    if(category==null){
                        category=LocalAI.suggest(e.name,e.memo,labels).cat;
                        if(UN.equals(category)&&(!LocalAI.broad(e.name)||!e.memo.isEmpty())&&lookups++<40)
                            category=ModelHost.infer(a,e.name,e.memo,labels).cat;
                        cache.put(key,category);
                    }
                    e.category=category;row.base=category;
                    if(ImportCategories.file(e))e.autoCategory=true;
                }
                a.runOnUiThread(()->{if(live(id)){busy=false;savedLabels=labels;plan=preview;a.show();}});
            }catch(Exception|OutOfMemoryError ex){
                String message=ex instanceof SecurityException?"접근이 제한됐어요. 거래 문자를 붙여넣거나 파일을 다시 선택해 주세요.":ex instanceof SheetReader.Problem?ex.getMessage():"내역을 읽지 못했어요. 거래 문자를 붙여넣거나 파일 형식과 접근 권한을 확인해 주세요.";
                a.runOnUiThread(()->{if(live(id)){busy=false;error=message;a.show();}});
            }
        });
    }
    /** A static check mark stays visible even with system animations turned off. */
    static final class Tick extends CheckBox {
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float density;
        Tick(MainActivity a){
            super(a);density=a.density;setButtonDrawable(null);setBackground(null);setPadding(0,0,0,0);
            pen.setStrokeJoin(Paint.Join.ROUND);pen.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override protected void onDraw(Canvas canvas){
            canvas.save();canvas.translate(0,getHeight()*.5f);canvas.scale(density,density);
            pen.setStyle(Paint.Style.FILL);pen.setColor(isChecked()?GREEN:WHITE);
            canvas.drawRoundRect(1,-10,21,10,5,5,pen);
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(isChecked()?2.2f:1.5f);
            if(isChecked()){
                pen.setColor(WHITE);canvas.drawLine(6,-.1f,9.4f,3.4f,pen);canvas.drawLine(9.4f,3.4f,16,-4,pen);
            }else{
                pen.setColor(0xffaab0b8);canvas.drawRoundRect(1,-10,21,10,5,5,pen);
            }
            canvas.restore();
        }
    }
    void chooseCategory(History.Row row){
        if(!row.selected){a.toast("먼저 저장할 거래를 체크해 주세요.");return;}
        CategoryIcons.choose(a,row.entry.name,row.entry.category,picked->{
            if(plan==null||saving)return;
            Entry e=row.entry;e.category=picked;e.confirmed=true;e.autoCategory=false;
            refreshCategories(e);
        });
    }
    void refreshCategories(Entry direct){
        if(direct==null)savedLabels=a.db.labels();
        int n=plan.refresh(savedLabels);
        feedback=n>0?"다른 거래 "+n+"건의 분류를 갱신했어요.":direct==null?"추가로 바뀔 분류가 없어요.":"선택한 거래에만 반영했어요.";
        int top=a.scroll.getScrollY(),side=a.other.getScrollY();
        a.show();ScrollView left=a.scroll,right=a.other;
        left.post(()->{left.scrollTo(0,top);right.scrollTo(0,side);});
        a.toast(feedback);
    }
    void chooseIncome(History.Row row){
        if(!row.selected){a.toast("먼저 저장할 거래를 체크해 주세요.");return;}
        Entry e=row.entry;
        String[] choices={"일반 수입","일반 수입 · 예산에 더하기","월급","저축"};
        int current=e.kind==SAVING?3:e.salary()?2:e.budgetIncome()?1:0;
        new AlertDialog.Builder(a).setTitle(e.name+" · "+won(e.amount))
            .setSingleChoiceItems(choices,current,(d,i)->{
                d.dismiss();if(saving||plan==null)return;
                e.setIncomeType(i<=1?0:i-1);e.addToBudget=i==1;
                int top=a.scroll.getScrollY(),side=a.other.getScrollY();
                a.show();ScrollView l=a.scroll,r=a.other;
                l.post(()->{l.scrollTo(0,top);r.scrollTo(0,side);});
            }).setNegativeButton("취소",null).show();
    }
    void review(){
        History data=plan.data;
        LinearLayout c=a.card(a.first);
        a.heading(c,data.origin,null);a.space(c,6);
        a.full(c,a.text(data.range.from.getYear()+"년 "+data.range.title(),13,SUB,false));
        for(Entry tx:data.items)if(Billing.active(tx)){a.space(c,5);a.message(c,a.db.byPayday()?"카드 지출은 납부일이 속한 월급 주기의 예산에 반영해요. 사용일과 예산 월이 다를 수 있어요.":"가계부는 사용일 기준으로 할인 후 지출을 계산해요. 카드 청구일은 따로 표시해요.");break;}
        a.space(c,9);
        if(!data.notice.isEmpty()){a.message(c,data.notice);a.space(c,8);}
        ArrayList<String> captions=new ArrayList<>();
        if(plan.known>0)captions.add("이미 저장 "+plan.known+"건");
        if(data.outside>0)captions.add("기간 밖 "+data.outside+"건");
        if(data.invalid>0)captions.add("인식 불가 "+data.invalid+"건");
        if(!captions.isEmpty()){a.message(c,String.join("  ·  ",captions));a.space(c,8);}
        if(!plan.cardDetails.isEmpty()){
            a.message(c,"같은 시각과 금액으로 이미 저장된 거래에서 카드 번호 표시를 찾았어요. 연결한 카드사가 있으면 함께 적용하며, 거래를 추가하지 않아요.");
            a.space(c,9);
            a.full(c,a.button("기존 "+plan.cardDetails.size()+"건에 카드 정보 보완",true,this::recoverCards));
            a.space(c,12);
        }
        if(plan.rows.isEmpty()){
            if(data.backup){a.space(c,9);a.full(c,a.button("카드 및 설정 복구",true,a.backup.legacy::open));}
            a.line(c);a.space(c,12);
            a.message(c,plan.known>0?"새로 저장할 거래가 없어요.":data.origin.equals(SmsInbox.SOURCE)?"기간 내 받은 문자에서 거래를 찾지 못했어요. 장문 문자나 채팅 메시지는 직접 붙여넣어 보세요.":data.origin.equals(SmsInbox.PASTE)?"금액과 승인·입출금 표시, 날짜를 확인해 주세요. 여러 문자는 빈 줄로 나눠 주세요.":data.origin.equals("남아 있는 알림")?
                "가져올 수 있는 알림이 없어요. 이미 지웠거나 내용이 가려진 거래는 파일로 가져오세요.":
                "이 기간에 읽을 수 있는 거래가 없어요. 날짜와 입출금 구분을 확인해 주세요.");
            a.space(c,14);a.full(c,a.button("다른 내역 가져오기",true,a::back));return;
        }
        a.line(c);a.space(c,10);
        TextView totals=a.full(c,a.text("",15,INK,true));
        a.space(c,8);
        String explanation=plan.possible>0?"중복 의심 "+plan.possible+"건은 제외했어요. 별도 거래면 선택하세요.":"선택한 거래만 저장해요. 이체는 합계에서 제외해요.";
        a.message(c,explanation);
        for(History.Row r:plan.rows)if(r.entry.kind==INCOME||r.entry.kind==SAVING){
            a.space(c,7);a.message(c,"수입 옆의 분류를 눌러 예산 반영 여부, 월급 또는 저축을 선택하세요.");break;
        }
        boolean files=false;
        for(History.Row r:plan.rows)if(ImportCategories.file(r.entry)){files=true;break;}
        if(files){
            a.space(c,10);
            LinearLayout head=a.full(c,a.row());
            a.flex(head,a.one("같은 사용처 자동 분류",14,INK,true));
            TextView again=a.fit(head,a.chip("분류 새로고침",a.primary,a.pale));
            again.setMinHeight(a.dp(36));a.press(again,()->refreshCategories(null));
            a.space(c,5);
            a.message(c,"분류를 누르면 사용처와 메모가 같은 거래에 적용해요. 직접 정한 분류와 파일에 적힌 분류는 유지해요.");
            if(!feedback.isEmpty()){a.space(c,5);a.full(c,a.text(feedback,13,GREEN,true));}
        }
        boolean split=false,unclear=false;
        for(History.Row row:plan.rows){if(row.entry.months>1)split=true;if(row.entry.months==0)unclear=true;}
        if(split){a.space(c,6);a.message(c,"할부는 회차별로 나눠요. 이율과 시작 회차는 저장한 거래에서 변경하세요.");}
        if(unclear){a.space(c,6);a.message(c,"개월 수를 선택해야 할부가 합계에 들어가요. 저장 후에도 수정할 수 있어요.");}
        a.space(c,12);
        TextView save=a.full(c,a.button("",false,this::commit));
        List<Entry> before=a.db.window(data.range);
        CardBudget budget=a.db.cardBudget();
        long already=new Summary(Installments.project(before,data.range,a.start,budget)).spent;
        Map<History.Row,TextView> chips=new LinkedHashMap<>();
        Runnable update=()->{
            List<Entry> selected=plan.chosen();Summary sums=new Summary(selected,a.today);
            if(!selected.isEmpty()){
                List<Entry> combined=new ArrayList<>(before);combined.addAll(selected);
                sums.spent=new Summary(Installments.project(combined,data.range,a.start,budget)).spent-already;
            }
            totals.setText("순지출 "+won(sums.spent)+"  ·  수입 "+won(sums.income)+
                (sums.savings>0?"\n저축 "+won(sums.savings):"")+(sums.extra>0?"\n예산에 더할 수입 +"+won(sums.extra):""));
            save.setText(selected.size()+"건 저장");save.setEnabled(!selected.isEmpty());save.setAlpha(selected.isEmpty()?.42f:1f);
        };
        update.run();
        LinearLayout rows=a.card(a.second,15);
        LinearLayout head=a.heading(rows,"거래 "+plan.rows.size()+"건",null);
        TextView batch=a.fit(head,a.chip(plan.chosen().isEmpty()?"새 거래 선택":"선택 해제",INK,a.pale));
        a.press(batch,()->{
            boolean select=plan.chosen().isEmpty();
            for(History.Row r:plan.rows)r.selected=select&&!r.duplicate&&r.entry.kind!=HOLD;
            plan.refresh(savedLabels);feedback="";a.show();
        });
        a.space(rows,8);
        int end=Math.min(plan.rows.size(),offset+35);
        for(int i=offset;i<end;i++){
            History.Row row=plan.rows.get(i);Entry e=row.entry;
            LinearLayout item=a.full(rows,a.row());item.setMinimumHeight(a.dp(67));
            CheckBox check=a.add(item,new Tick(a),28,48,0);check.setChecked(row.selected);check.setContentDescription(e.name+" "+won(e.amount));
            a.space(item,4);LinearLayout body=a.flex(item,a.col());
            LinearLayout top=a.full(body,a.row());a.flex(top,a.one(e.name,14.5f,INK,true));a.space(top,5);
            a.fit(top,a.one(e.signed(),14.2f,e.excluded()?MUTE:e.kind==INCOME||e.kind==REFUND?GREEN:INK,true));
            a.space(body,3);
            String when=e.date().getMonthValue()+"."+e.date().getDayOfMonth()+(e.time().equals(LocalTime.MIDNIGHT)?"":" "+e.time().format(DATES.time));
            if(Billing.active(e)){
                a.full(body,a.one("청구 "+Billing.first(e)+(Billing.discount(e)>0?" · 할인 "+won(Billing.discount(e)):""),12,GREEN,true));
            }
            String duplicate=row.duplicate?"중복 의심 · ":"";
            if(e.kind==INCOME||e.kind==SAVING){
                LinearLayout meta=a.full(body,a.row());
                a.flex(meta,a.one(duplicate+when+" · "+e.source,12,row.duplicate?0xffa45100:MUTE,false));
                a.space(meta,4);
                TextView tag=a.fit(meta,a.chip((e.budgetIncome()?"예산 반영":e.label())+"  〉",GREEN,0xffe8f7f1));
                CategoryIcons.of(e).attach(a,tag,16);tag.setContentDescription(e.name+" 수입 분류");tag.setMinHeight(a.dp(37));
                a.press(tag,()->chooseIncome(row));item.setMinimumHeight(a.dp(76));
            }else if(ImportCategories.file(e)){
                LinearLayout meta=a.full(body,a.row());
                a.flex(meta,a.one(duplicate+when+(e.source.isEmpty()?"":" · "+e.source),12,row.duplicate?0xffa45100:MUTE,row.duplicate));
                a.space(meta,4);
                TextView tag=a.fit(meta,a.chip("",INK,a.pale));
                tag.setMinHeight(a.dp(35));chips.put(row,tag);
                bind(row,tag);a.press(tag,()->chooseCategory(row));
                item.setMinimumHeight(a.dp(76));
            }else{
                TextView label=a.full(body,a.one(duplicate+when+" · "+e.label()+(e.source.isEmpty()?"":" · "+e.source),12,row.duplicate?0xffa45100:MUTE,row.duplicate));
                CategoryIcons.of(e).attach(a,label,16);
            }
            if(e.kind==SPEND&&e.months!=1){
                a.space(body,4);
                TextView term=a.full(body,a.one(Installments.note(e)+"  〉",12,e.months==0?0xffa45100:GREEN,true));
                term.setMinHeight(a.dp(32));a.press(term,()->{if(e.advances.isEmpty())PaymentEditor.pick(a,e,a::show);else PaymentEditor.preview(a,e);});
                item.setMinimumHeight(a.dp(92));
            }
            check.setOnCheckedChangeListener((v,on)->{
                row.selected=on;v.invalidate();
                if(!chips.isEmpty()){plan.refresh(savedLabels);chips.forEach(this::bind);}
                update.run();batch.setText(plan.chosen().isEmpty()?"새 거래 선택":"선택 해제");
            });
            a.press(item,check::toggle);if(i+1<end)a.line(rows);
        }
        if(offset>0||end<plan.rows.size()){
            a.space(rows,10);LinearLayout pages=a.full(rows,a.row());
            if(offset>0){a.flex(pages,a.button("이전",true,()->{offset-=35;a.show();}));a.space(pages,8);}
            a.fit(pages,a.one((offset+1)+"–"+end+" / "+plan.rows.size(),12,SUB,true));
            if(end<plan.rows.size()){a.space(pages,8);a.flex(pages,a.button("다음",true,()->{offset+=35;a.show();}));}
        }
        if(!a.wide&&end-offset>=7){
            a.space(rows,10);a.full(rows,a.button("선택한 거래와 합계 보기",true,()->a.scroll.smoothScrollTo(0,0)));
        }
    }
    void bind(History.Row row,TextView tag){
        Entry e=row.entry;
        tag.setText((e.confirmed?"✓  ":"")+e.category+"  〉");
        CategoryIcons art=CategoryIcons.of(e);art.attach(a,tag,16);
        tag.setTextColor(dark(art.color));
        tag.setBackground(a.shape(tint(art.color,.11f),16,0));
        tag.setContentDescription(e.name+" "+won(e.amount)+" 분류");
        tag.setAlpha(row.selected?1f:.45f);
    }
    void recoverCards(){
        if(saving||busy||plan==null||plan.cardDetails.isEmpty())return;
        History.Plan reviewed=plan;int id=ticket;saving=true;a.show();
        pending=worker.submit(()->{
            try{
                int n=CardLinks.recover(a.db,reviewed.cardDetails);
                a.runOnUiThread(()->{
                    if(!live(id))return;
                    reviewed.cardDetails.clear();saving=false;BudgetWidget.refresh(a);
                    if(reviewed.rows.isEmpty()){clear();a.tab(0);}else a.show();
                    a.toast("기존 "+n+"건의 카드 정보를 보완했어요.");
                });
            }catch(RuntimeException failed){
                a.runOnUiThread(()->{if(live(id)){saving=false;a.show();a.toast("카드 정보를 보완하지 못했어요.");}});
            }
        });
    }
    void commit(){
        if(saving||busy||plan==null)return;
        History.Plan reviewed=plan;List<Entry> selected=reviewed.chosen();if(selected.isEmpty())return;
        int id=ticket;saving=true;a.show();
        pending=worker.submit(()->{
            try{
                int n=a.db.importSelected(reviewed,selected);
                a.runOnUiThread(()->{
                    if(!live(id))return;
                    clear();calendar=false;BudgetWidget.refresh(a);a.tab(0);
                    if(reviewed.data.backup)new AlertDialog.Builder(a).setTitle("카드 일정도 가져올까요?")
                        .setMessage("거래에 남은 결제일과 이용 마감일을 확인할 수 있어요. 기존 앱 설정 화면에서 복사한 글자도 사용할 수 있어요.")
                        .setNegativeButton("나중에",null).setPositiveButton("카드 및 설정 확인",(d,i)->a.backup.legacy.open()).show();
                    a.toast(n+"건을 저장했어요."+(n<selected.size()?" 새로 겹친 "+(selected.size()-n)+"건은 제외했어요.":""));
                });
            }catch(RuntimeException failed){
                a.runOnUiThread(()->{if(live(id)){saving=false;a.show();a.toast("저장하지 못했어요. 저장 공간을 확인해 주세요.");}});
            }
        });
    }
}
