package kr.smsm.budgetmateplus;

import android.app.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

/** Changes in this panel are drafts until the transaction's normal save action. */
final class IssuerEditor {
    final MainActivity a;
    boolean selected,apply;
    String original;
    final Set<Long> extra=new LinkedHashSet<>();
    IssuerEditor(MainActivity a){this.a=a;}
    void start(Entry e){original=e.source;selected=false;apply=true;extra.clear();}
    static String channel(MainActivity a,String pkg){
        if(CardLinks.FILE.equals(pkg))return "거래 파일";
        if(CardLinks.LOCAL.equals(pkg))return "직접 입력";
        return CardLinks.channel(pkg).equals(CardLinks.SMS)?"문자":MoneyListener.nameOf(a,pkg);
    }
    boolean changed(){
        return CardLinks.eligible(a.edit)&&(selected||!a.edit.source.trim().equals(original));
    }
    boolean linking(){
        return changed()&&apply&&!CardLinks.scope(a.edit).isEmpty()&&CardLinks.validName(a.edit.source.trim());
    }
    void choose(){choose(this::select);}
    void choose(java.util.function.Consumer<String> onPick){
        LinkedHashMap<String,String> names=new LinkedHashMap<>();
        List<String> labels=new ArrayList<>();
        for(Billing.Card card:a.db.cards().values()){
            names.put(Billing.key(card.name),card.name);
            labels.add(card.name+"  ·  매월 "+card.day+"일");
        }
        for(String name:a.cards.issuers){
            if(name.equals("직접 입력")||names.containsKey(Billing.key(name)))continue;
            names.put(Billing.key(name),name);labels.add(name);
        }
        labels.add("직접 입력");
        List<String> options=new ArrayList<>(names.values());
        new AlertDialog.Builder(a).setTitle("카드사 지정").setItems(labels.toArray(new String[0]),(dialog,i)->{
            if(i<options.size())onPick.accept(options.get(i));else custom(onPick);
        }).setNegativeButton("취소",null).show();
    }
    void select(String name){
        if(!CardLinks.validName(name)){a.toast("카드사 이름이나 별칭을 확인해 주세요.");return;}
        extra.clear();CardLinks.assign(a.edit,name,a.db.cards());selected=true;
        a.hide();a.show();
    }
    void custom(java.util.function.Consumer<String> onPick){
        LinearLayout box=a.col();a.pad(box,22,10);
        EditText name=a.full(box,a.field("","카드사 또는 등록한 별칭",false));
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(44)});
        a.space(box,8);a.message(box,"카드 번호는 입력하지 마세요.");
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("카드사 직접 입력").setView(box)
            .setNegativeButton("취소",null).setPositiveButton("선택",null).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String s=name.getText().toString().trim();
            if(!CardLinks.validName(s)){name.setError("카드사 이름이나 별칭을 입력하세요.");return;}
            dialog.dismiss();onPick.accept(s);
        });a.focus(name);
    }
    void enterTail(){
        LinearLayout box=a.col();a.pad(box,22,10);
        a.message(box,"알림에 적힌 대로 0123 또는 본인123*처럼 입력하세요. 가려진 자리는 *로 두세요. 전체 카드 번호는 입력하지 마세요.");
        a.space(box,10);
        EditText input=a.full(box,a.field(a.edit.cardTail,"예) 본인123* 또는 0123",false));
        input.setContentDescription("카드 끝 4자리 입력");
        input.setSaveEnabled(false);input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("카드 끝 4자리").setView(box)
            .setNegativeButton("취소",null).setPositiveButton("확인",null).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String s=CardHint.manual(input.getText().toString());
            if(!CardLinks.validTail(s)){input.setError("숫자 4자리 또는 한 자리가 가려진 카드 표시를 입력하세요.");return;}
            dialog.dismiss();a.edit.cardTail=s;extra.clear();apply=true;
            a.hide();a.show();
            if(!changed())choose();
        });a.focus(input);
    }
    // Only an explicit selection can attach a transaction with no surviving ID.
    void pickMissing(List<Entry> rows){
        String[] labels=new String[rows.size()];boolean[] checked=new boolean[rows.size()];
        for(int i=0;i<rows.size();i++){
            Entry e=rows.get(i);
            labels[i]=md(e.date())+" "+e.time().format(DATES.time)+"  ·  "+e.signed()+"\n"+e.name+"  ·  "+channel(a,CardLinks.origin(e))+"  ·  "+e.source;
            checked[i]=extra.contains(e.id);
        }
        String card=a.edit.cardTail.isEmpty()?a.edit.source:a.edit.cardTail;
        new AlertDialog.Builder(a).setTitle(card+" · 해당 거래만 선택\n같은 예산 기간 · 문자와 앱 알림")
            .setMultiChoiceItems(labels,checked,(d,i,on)->checked[i]=on)
            .setNegativeButton("취소",null).setPositiveButton("선택 완료",(d,b)->{
                extra.clear();
                for(int i=0;i<rows.size();i++)if(checked[i])extra.add(rows.get(i).id);
                a.show();
            }).show();
    }
    static String description(String tail){
        return tail.contains("*")?"카드 "+tail:"카드 끝 "+tail;
    }
    void bind(LinearLayout box,EditText source){
        Entry e=a.edit;
        if(e.id<=0||!CardLinks.eligible(e))return;
        a.space(box,9);
        LinearLayout panel=a.full(box,a.col());
        panel.setBackground(a.shape(a.warm?0xfffff9eb:0xfff4f8ff,14,LINE));a.pad(panel,13,10);
        LinearLayout line=a.full(panel,a.row());
        a.emblem(line,ic_credit,INK,a.pale,32);a.space(line,8);
        LinearLayout info=a.flex(line,a.col());
        a.full(info,a.one(e.cardTail.isEmpty()?"카드 번호 미확인":description(e.cardTail),14.5f,INK,true));
        a.space(info,2);
        a.full(info,a.one(e.cardTail.isEmpty()?"끝 4자리 입력  〉":channel(a,CardLinks.origin(e))+"  〉",12.5f,SUB,false));
        a.press(info,this::enterTail);info.setMinimumHeight(a.dp(44));
        TextView pick=a.fit(line,a.chip("카드사 지정",INK,a.pale));pick.setMinHeight(a.dp(41));a.press(pick,this::choose);
        LinearLayout below=a.full(panel,a.col());
        CardLinks.Rule current=CardLinks.resolve(e,CardLinks.rules(a.db));
        boolean live=CardLinks.live(CardLinks.origin(e));
        Runnable refresh=()->{
            below.removeAllViews();
            if(!changed()){
                if(current!=null&&current.matches(e)){
                    a.space(below,5);a.message(below,current.name+" 자동 지정 중");
                }else if(!e.cardTail.isEmpty()){
                    a.space(below,5);a.message(below,live?"문자와 앱 알림의 카드 표시가 같으면 함께 적용해요.":"같은 출처의 카드 표시가 일치하면 함께 적용해요.");
                }
                return;
            }
            if(!CardLinks.validName(e.source.trim())){
                a.space(below,6);a.message(below,"자동 지정하려면 카드사 이름이나 별칭을 선택하세요.");return;
            }
            List<Entry> candidates=selected?CardLinks.unmarked(a.db,e,cycle(e.date(),a.start)):Collections.emptyList();
            if(!extra.isEmpty()){
                Set<Long> available=new HashSet<>();
                for(Entry candidate:candidates)available.add(candidate.id);
                extra.retainAll(available);
            }
            if(!e.cardTail.isEmpty()){
                CheckBox check=a.full(below,new CheckBox(a));check.setTextColor(INK);check.setTextSize(13.5f);
                check.setText("같은 카드에 자동 적용");check.setChecked(apply);check.jumpDrawablesToCurrentState();check.setMinHeight(a.dp(43));
                check.setOnCheckedChangeListener((v,on)->{apply=on;extra.clear();a.show();});
                if(!apply){a.message(below,"이 거래만 변경하고 기존 자동 지정 규칙은 유지해요.");return;}
                int n=1+new CardLinks.Matches(e,new CardLinks.Rule(e)).count(a.db)+extra.size();
                String prior=current!=null&&!current.name.equals(e.source.trim())?"기존 "+current.name+" 규칙을 바꿔요. ":"";
                a.message(below,prior+e.source.trim()+" · 이 거래 포함 총 "+fmt(n)+"건\n"+(live?"문자와 앱 알림의 ":"같은 출처의 ")+e.cardTail+" 거래에도 적용해요.");
            }else{
                a.space(below,6);
                a.message(below,(extra.isEmpty()?"이 거래만 바뀌어요.":"직접 고른 거래까지 총 "+(1+extra.size())+"건을 변경해요.")+
                    " 새 거래에도 적용하려면 위에서 본인123*처럼 입력하세요.");
            }
            if(!candidates.isEmpty()){
                a.space(below,6);
                TextView add=a.fit(below,a.chip("번호 없는 거래 직접 선택"+(extra.isEmpty()?"":" · "+extra.size()+"건"),INK,a.pale));
                add.setMinHeight(a.dp(42));a.press(add,()->pickMissing(candidates));
            }
        };
        a.watch(source,value->{extra.clear();selected=false;refresh.run();});refresh.run();
    }
    static void manage(MainActivity a){
        Map<String,CardLinks.Rule> rules=CardLinks.rules(a.db);
        if(rules.isEmpty())return;
        LinearLayout box=a.card(a.second);
        a.heading(box,"카드사 자동 지정 "+rules.size()+"개",null);a.space(box,8);
        a.message(box,"문자와 앱 알림의 카드 표시가 일치하면 함께 적용해요. 다른 카드사가 확인된 내역은 그대로 둬요.");
        for(CardLinks.Rule r:rules.values()){
            a.space(box,8);a.line(box);a.space(box,8);
            LinearLayout row=a.full(box,a.row());
            LinearLayout text=a.flex(row,a.col());
            a.full(text,a.one(r.name,15,INK,true));a.space(text,5);
            a.full(text,a.one(channel(a,r.channel())+(CardLinks.live(r.channel())?(CardLinks.channel(r.channel()).equals(CardLinks.SMS)?" + 앱 알림":" + 문자"):"")+"  ·  "+description(r.tail()),13,SUB,false));
            TextView remove=a.fit(row,a.chip("해제",RED,FAINT));remove.setMinHeight(a.dp(42));
            remove.setContentDescription(r.name+(r.tail().contains("*")?" ":" 끝 ")+r.tail()+" 자동 지정 해제");
            a.press(remove,()->new AlertDialog.Builder(a).setTitle("자동 지정을 해제할까요?")
                .setMessage(r.name+" · "+description(r.tail())+" 규칙만 삭제해요. 이미 저장한 거래와 결제일은 유지해요.")
                .setNegativeButton("취소",null).setPositiveButton("해제",(d,i)->{CardLinks.remove(a.db,r);a.show();}).show());
        }
    }
}
