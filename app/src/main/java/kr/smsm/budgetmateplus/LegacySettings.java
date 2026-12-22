package kr.smsm.budgetmateplus;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import java.util.regex.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Read only schedules saved on approvals and text the owner explicitly pastes.
 * A first bill, a payment amount or a card brand alone says nothing about cutoffs. */
final class LegacySettings {
    static final class Choice {
        final Billing.Card card;
        int count;
        boolean screen;
        Choice(Billing.Card value){card=value;}
    }
    static final class Group {
        final Map<Integer,Choice> choices=new LinkedHashMap<>();
        int selected;
        void add(Billing.Card card,int count){
            int id=card.day*32+card.close;
            Choice choice=choices.computeIfAbsent(id,i->new Choice(card));
            if(count==0)choice.screen=true;else choice.count+=count;
            selected=choices.size()==1?id:0;
        }
    }
    final Map<String,Group> groups=new LinkedHashMap<>();
    final Map<String,Boolean> flags=new LinkedHashMap<>();
    final MainActivity a;
    int day,ignored;
    long base,extra;
    boolean useSettings;
    String pasted="",notice="";
    LegacySettings(MainActivity a){this.a=a;}
    void add(String name,int pay,int close,int count){
        if(name==null||name.trim().matches("직접 입력|카드 내역|카드|현금|거래 파일|출금|입금|수정|삭제|선택")||
            name.contains("…")||name.contains("...")||name.contains("등록한 카드")||name.matches(".*[\\p{Cntrl}].*")){
            if(count==0)ignored++;return;
        }
        try{
            Billing.Card card=new Billing.Card(name,pay,close);
            groups.computeIfAbsent(Billing.key(card.name),k->new Group()).add(card,count);
        }catch(IllegalArgumentException invalid){if(count==0)ignored++;}
    }
    static final Pattern CARD=Pattern.compile("^(.*?)매\\s*월\\s*(\\d{1,2})\\s*일\\s*결\\s*제\\s*[^\\p{L}\\d]*(말\\s*일|\\d{1,2}\\s*일)\\s*마\\s*감.*$");
    static final Pattern BUDGET=Pattern.compile("월\\s*예산\\s*기본\\s*([\\d,]+)\\s*원(?:\\s*[·•.⋅]?\\s*증액\\s*([\\d,]+)\\s*원)?");
    static final Pattern START=Pattern.compile("월\\s*시작일\\s*매월\\s*(\\d{1,2})\\s*일");
    static final Pattern WIDGET=Pattern.compile("예산\\s*위젯\\s*(고양이|자동차)\\s*[·•.⋅]?\\s*(응원\\s*문구|금액\\s*표시)");
    void scan(String text){
        text=text.replace("\ufeff","");groups.clear();flags.clear();ignored=day=0;base=extra=0;pasted=text;notice="";
        SQLiteDatabase db=a.db.getReadableDatabase();
        try(Cursor c=db.rawQuery("SELECT source,pay_day,close_day,count(*) FROM tx WHERE kind=0 AND pay_day BETWEEN 1 AND 31 AND close_day BETWEEN 1 AND 31 GROUP BY source,pay_day,close_day ORDER BY max(stamp) DESC",null)){
            while(c.moveToNext())add(c.getString(0),c.getInt(1),c.getInt(2),c.getInt(3));
        }
        String prev="";
        for(String line:text.replace('\r','\n').replace('\u00a0',' ').split("\n")){
            line=line.trim();if(line.isEmpty()||line.matches("(수정|삭제|선택)(\\s+(수정|삭제|선택))*"))continue;
            Matcher m=CARD.matcher(line);
            if(m.matches()){
                String name=m.group(1).trim();
                if(name.isEmpty())name=prev;
                name=name.replaceAll("^(?:(?:수정|삭제|선택)\\s+)+|(?:\\s+(?:수정|삭제|선택))+$","").trim();
                String cut=m.group(3).replaceAll("\\s+","");
                add(name,Integer.parseInt(m.group(2)),cut.equals("말일")?31:(int)digits(cut),0);
                prev="";
            }else prev=line;
        }
        Matcher bm=BUDGET.matcher(text),start=START.matcher(text),widget=WIDGET.matcher(text);
        if(bm.find()){base=digits(bm.group(1));if(bm.group(2)!=null)extra=digits(bm.group(2));}
        if(start.find()){day=Integer.parseInt(start.group(1));if(day>31)day=0;}
        if(widget.find()){
            flags.put("widgetCar",widget.group(1).equals("자동차"));
            flags.put("hideWidget",widget.group(2).startsWith("응원"));
        }
        if(!text.matches("(?s).*움직임\\s+(켬|끔).*")&&text.contains("고양이 움직임")!=text.contains("자동차 움직임"))
            flags.put("car",text.contains("자동차 움직임"));
        if(text.contains("중복 의심 거래를 합계에서 제외"))flags.put("dedup",true);
        else if(text.contains("다른 앱의 중복 검토 꺼짐"))flags.put("dedup",false);
        // Optional fields in the companion text file. Never assume a switch
        // position from a label alone. A source must include its value.
        option(text,"홈 캐릭터","car","자동차","고양이");
        option(text,"위젯 캐릭터","widgetCar","자동차","고양이");
        option(text,"위젯 금액","hideWidget","응원 문구","금액 표시");
        option(text,"중복 알림 검토","dedup","켬","끔");
        option(text,"위젯 움직임","widgetMotion","켬","끔");
        option(text,"고양이 움직임","motion","켬","끔");
        option(text,"자동차 움직임","carMotion","켬","끔");
        Matcher add=Pattern.compile("이번 달 증액\\s+([\\d,]+)원").matcher(text);
        if(add.find())extra=digits(add.group(1));
        useSettings=false;
        if(!text.trim().isEmpty()){
            int found=0;
            for(Group group:groups.values())for(Choice choice:group.choices.values())if(choice.screen)found++;
            notice="붙여넣은 글에서 카드 일정 "+found+"개 확인"+(ignored>0?" · 이름이나 날짜 확인 필요 "+ignored+"개":"");
        }
    }
    void option(String text,String label,String key,String yes,String no){
        Matcher m=Pattern.compile("(?m)^\\s*"+label+"[ \\t]+("+yes+"|"+no+")\\s*$").matcher(text);
        if(m.find())flags.put(key,m.group(1).equals(yes));
    }
    void open(){scan("");a.go("legacy");}
    void paste(){
        LinearLayout box=a.col();a.pad(box,20,8);
        a.message(box,"이전 앱의 설정 화면이나 ‘카드별 결제일 → 등록한 카드’ 영역에서 추출한 글자를 붙여넣으세요. 한 줄에 한 장씩 직접 적어도 돼요. 카드 번호와 비밀번호는 넣지 마세요.");
        a.space(box,10);
        EditText e=a.full(box,a.field("","한빛카드 매월 14일 결제 · 말일 마감",false));
        e.setSingleLine(false);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setMinLines(3);e.setMaxLines(8);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16000)});
        e.setText(pasted);e.setSelection(e.length());e.setSaveEnabled(false);
        new AlertDialog.Builder(a).setTitle("기존 설정 붙여넣기").setView(box)
            .setNegativeButton("취소",null).setPositiveButton("미리보기",(d,i)->{scan(e.getText().toString());a.show();}).show();
    }
    String settingsText(){
        StringJoiner s=new StringJoiner("\n");
        if(day!=0)s.add("월 시작일  매월 "+day+"일");
        if(base>0)s.add("기본 월 예산  "+won(base));
        if(extra>0)s.add("이번 달 증액  "+won(extra));
        if(flags.containsKey("car"))s.add("홈  "+(flags.get("car")?"자동차":"고양이"));
        if(flags.containsKey("widgetCar"))s.add("위젯  "+(flags.get("widgetCar")?"자동차":"고양이"));
        if(flags.containsKey("hideWidget"))s.add("위젯 금액  "+(flags.get("hideWidget")?"숨김":"표시"));
        if(flags.containsKey("widgetMotion"))s.add("위젯 움직임  "+(flags.get("widgetMotion")?"켬":"끔"));
        if(flags.containsKey("motion"))s.add("고양이 움직임  "+(flags.get("motion")?"켬":"끔"));
        if(flags.containsKey("carMotion"))s.add("자동차 움직임  "+(flags.get("carMotion")?"켬":"끔"));
        if(flags.containsKey("dedup"))s.add("중복 검토  "+(flags.get("dedup")?"켬":"끔"));
        return s.toString();
    }
    List<Billing.Card> chosen(){
        Map<String,Billing.Card> saved=a.db.cards();
        List<Billing.Card> out=new ArrayList<>();
        for(Map.Entry<String,Group> entry:groups.entrySet()){
            if(saved.containsKey(entry.getKey()))continue;
            Group group=entry.getValue();Choice choice=group.choices.get(group.selected);
            if(choice!=null)out.add(choice.card);
        }
        return out;
    }
    void draw(){
        a.layout("카드 및 설정 복구",true,-1);
        LinearLayout intro=a.card(a.first);a.heading(intro,"이전 앱의 설정 가져오기",null);a.space(intro,8);
        a.message(intro,"결제일과 마감일이 있는 거래에서 카드 일정을 찾습니다. 거래가 없는 카드는 기존 앱의 ‘등록한 카드’ 목록에서 이름과 일정이 보이는 글자를 복사해 주세요.");
        a.space(intro,12);a.full(intro,a.button("기존 설정 붙여넣기",true,this::paste));
        a.space(intro,8);a.message(intro,"예시  한빛카드 매월 14일 결제 · 말일 마감");
        if(!notice.isEmpty()){a.space(intro,9);a.full(intro,a.text(notice,13,INK,true));}
        if(!settingsText().isEmpty()){
            LinearLayout prefs=a.card(a.first);a.heading(prefs,"화면에서 찾은 설정",null);a.space(prefs,8);
            a.message(prefs,settingsText());a.space(prefs,7);
            CheckBox cb=a.full(prefs,new CheckBox(a));cb.setTextColor(INK);cb.setText("표시된 설정도 적용");cb.setChecked(useSettings);
            cb.setOnCheckedChangeListener((v,b)->useSettings=b);
            a.message(prefs,"예산과 증액은 오늘이 속한 기간에 적용돼요. 화면의 금액과 날짜가 맞는지 확인하세요.");
        }
        LinearLayout cards=a.card(a.second);a.heading(cards,"카드 일정 확인",null);a.space(cards,8);
        a.message(cards,"같은 카드에서 일정이 여러 개 나오면 하나를 고르세요. 이미 등록한 카드와 과거 거래는 변경하지 않아요.");
        Map<String,Billing.Card> saved=a.db.cards();
        int skipped=0;
        for(Map.Entry<String,Group> item:groups.entrySet()){
            if(saved.containsKey(item.getKey())){skipped++;continue;}
            Group g=item.getValue();a.space(cards,10);a.line(cards);a.space(cards,10);
            if(g.choices.size()>1){a.full(cards,a.text("일정이 달라요. 하나만 선택하세요.",13,RED,true));a.space(cards,6);}
            LinkedHashMap<Integer,CheckBox> checks=new LinkedHashMap<>();
            for(Map.Entry<Integer,Choice> variant:g.choices.entrySet()){
                int id=variant.getKey();Choice option=variant.getValue();
                CheckBox cb=a.full(cards,new CheckBox(a));checks.put(id,cb);
                cb.setText(option.card.name+"  ·  "+(option.screen?"붙여넣기":"거래 "+option.count+"건")+"\n"+option.card.subtitle());
                cb.setMinHeight(a.dp(62));cb.setTextSize(14);cb.setTextColor(INK);cb.setChecked(g.selected==id);cb.jumpDrawablesToCurrentState();
                cb.setOnCheckedChangeListener((v,on)->{
                    if(on){g.selected=id;for(CheckBox other:checks.values())if(other!=cb)other.setChecked(false);}
                    else if(g.selected==id)g.selected=0;
                });
            }
        }
        if(skipped>0){a.space(cards,9);a.message(cards,"이미 등록된 카드 "+skipped+"개는 그대로 둡니다.");}
        if(groups.size()==skipped){a.space(cards,9);a.message(cards,"새로 등록할 카드 일정이 없어요. CSV에 결제일과 마감일이 없다면 화면 글자를 붙여넣으세요.");}
        a.space(cards,14);a.full(cards,a.button("선택한 내용 확인",false,this::confirm));
        a.space(cards,8);a.full(cards,a.button("카드 직접 등록",true,a.cards::open));
    }
    void confirm(){
        List<Billing.Card> chosen=chosen();
        if(chosen.isEmpty()&&!useSettings){a.toast("등록할 카드나 설정을 선택하세요.");return;}
        StringJoiner info=new StringJoiner("\n");
        for(Billing.Card c:chosen)info.add(c.name+" · "+c.subtitle());
        if(useSettings)info.add(settingsText()+"\n표시된 설정은 지금 설정을 대체합니다.");
        new AlertDialog.Builder(a).setTitle("카드 "+chosen.size()+"개"+(useSettings?"와 설정을":"를")+" 적용할까요?")
            .setMessage(info.toString()).setNegativeButton("취소",null)
            .setPositiveButton("적용",(d,i)->{
                try{
                    int added=save(chosen);
                    a.selectedMonth=null;a.anchor=a.today;BudgetWidget.refresh(a);pasted="";a.back();
                    a.toast("카드 "+added+"개 등록"+(useSettings?" · 설정 적용":""));
                }catch(RuntimeException e){a.toast("저장하지 못했어요. 카드 이름과 설정을 확인해 주세요.");}
            }).show();
    }
    int save(List<Billing.Card> cards){
        SQLiteDatabase db=a.db.getWritableDatabase();db.beginTransaction();int count=0;
        try{
            Set<String> saved=new HashSet<>(a.db.cards().keySet());
            for(Billing.Card c:cards)if(saved.add(Billing.key(c.name))){a.db.saveCard(c,null);count++;}
            if(useSettings){
                Span now=cycle(a.today,day==0?a.start:day);
                if(day!=0&&a.start!=day)a.db.moveActiveLimit(a.current,now);
                if(base>0||extra>0)a.db.saveBudget(now,a.today,base>0?base:a.db.limit(now),extra>0?extra:a.db.increase(now));
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        if(useSettings){
            SharedPreferences.Editor editor=a.pref.edit();
            if(day>0)editor.putInt("start",day);
            for(Map.Entry<String,Boolean> f:flags.entrySet())editor.putBoolean(f.getKey(),f.getValue());
            editor.apply();
        }
        return count;
    }
}
