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
    IssuerEditor(MainActivity a){this.a=a;}
    void start(Entry e){original=e.source;selected=false;apply=true;}
    static String channel(MainActivity a,String pkg){
        return CardLinks.channel(pkg).equals(CardLinks.SMS)?"문자":MoneyListener.nameOf(a,pkg);
    }
    boolean changed(){
        return CardLinks.eligible(a.edit)&&(selected||!a.edit.source.trim().equals(original));
    }
    boolean linking(){
        return changed()&&apply&&!CardLinks.scope(a.edit).isEmpty()&&CardLinks.validName(a.edit.source.trim());
    }
    void choose(){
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
            if(i<options.size())select(options.get(i));else custom();
        }).setNegativeButton("취소",null).show();
    }
    void select(String name){
        if(!CardLinks.validName(name)){a.toast("카드사 이름이나 별칭을 확인해 주세요.");return;}
        CardLinks.assign(a.edit,name,a.db.cards());selected=true;
        a.hide();a.show();
    }
    void custom(){
        LinearLayout box=a.col();a.pad(box,22,10);
        EditText name=a.full(box,a.field("","카드사 또는 등록한 별칭",false));
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(44)});
        a.space(box,8);a.message(box,"카드 번호는 입력하지 마세요.");
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("카드사 직접 입력").setView(box)
            .setNegativeButton("취소",null).setPositiveButton("선택",null).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String s=name.getText().toString().trim();
            if(!CardLinks.validName(s)){name.setError("카드사 이름이나 별칭을 입력하세요.");return;}
            dialog.dismiss();select(s);
        });a.focus(name);
    }
    void enterTail(){
        LinearLayout box=a.col();a.pad(box,22,10);
        a.message(box,"카드 승인 알림에 표시된 마지막 네 자리만 입력하세요. 예전 거래에 번호가 없으면 문자나 남은 알림에서 정보를 보완할 수 있어요.");
        a.space(box,10);
        EditText input=a.full(box,a.field(a.edit.cardTail,"끝 4자리",true));
        input.setContentDescription("카드 끝 4자리 입력");
        input.setSaveEnabled(false);input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("카드 끝 4자리").setView(box)
            .setNegativeButton("취소",null).setPositiveButton("확인",null).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String s=input.getText().toString();
            if(!CardLinks.validTail(s)){input.setError("숫자 4자리를 입력하세요.");return;}
            dialog.dismiss();a.edit.cardTail=s;
            a.hide();a.show();
            if(!changed())choose();
        });a.focus(input);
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
        a.full(info,a.one(e.cardTail.isEmpty()?"카드 번호 미확인":"카드 끝 "+e.cardTail,14.5f,INK,true));
        a.space(info,2);
        a.full(info,a.one(e.cardTail.isEmpty()?"끝 4자리 입력  〉":channel(a,e.pkg)+"  〉",12.5f,SUB,false));
        a.press(info,this::enterTail);info.setMinimumHeight(a.dp(44));
        TextView pick=a.fit(line,a.chip("카드사 지정",INK,a.pale));pick.setMinHeight(a.dp(41));a.press(pick,this::choose);
        LinearLayout below=a.full(panel,a.col());
        CardLinks.Rule current=CardLinks.rules(a.db).get(CardLinks.scope(e));
        Runnable refresh=()->{
            below.removeAllViews();
            if(!changed()){
                if(current!=null&&current.matches(e)){
                    a.space(below,5);a.message(below,current.name+" 자동 지정 중");
                }else if(!e.cardTail.isEmpty()){
                    a.space(below,5);a.message(below,"한 번 지정하면 같은 출처와 끝 4자리의 거래에 적용해요.");
                }
                return;
            }
            if(e.cardTail.isEmpty()||!CardLinks.validName(e.source.trim())){
                a.space(below,6);
                a.message(below,e.cardTail.isEmpty()?"번호가 없어 이 거래만 바뀌어요. 끝 4자리를 입력하면 같은 카드를 연결할 수 있어요.":"자동 지정하려면 카드사 이름이나 별칭을 선택하세요.");
                return;
            }
            CheckBox check=a.full(below,new CheckBox(a));check.setTextColor(INK);check.setTextSize(13.5f);
            check.setText("같은 카드에 자동 적용");check.setChecked(apply);check.jumpDrawablesToCurrentState();check.setMinHeight(a.dp(43));
            TextView message=a.message(below,"");
            Runnable update=()->{
                if(!apply){message.setText("이 거래만 변경하고 기존 자동 지정 규칙은 유지해요.");return;}
                int n=1+new CardLinks.Matches(e,new CardLinks.Rule(e)).count(a.db);
                String prior=current!=null&&!current.name.equals(e.source.trim())?"기존 "+current.name+" 규칙을 바꿔요. ":"";
                message.setText(prior+"이 거래 포함 "+fmt(n)+"건과 앞으로 받을 같은 카드 알림에 적용해요.");
            };
            check.setOnCheckedChangeListener((v,on)->{apply=on;update.run();});update.run();
        };
        a.watch(source,value->refresh.run());refresh.run();
    }
    static void manage(MainActivity a){
        Map<String,CardLinks.Rule> rules=CardLinks.rules(a.db);
        if(rules.isEmpty())return;
        LinearLayout box=a.card(a.second);
        a.heading(box,"카드사 자동 지정 "+rules.size()+"개",null);a.space(box,8);
        a.message(box,"같은 알림 앱이나 문자에서 카드 끝 4자리가 일치할 때만 적용해요. 거래를 열어 카드사를 다시 지정할 수 있어요.");
        for(CardLinks.Rule r:rules.values()){
            a.space(box,8);a.line(box);a.space(box,8);
            LinearLayout row=a.full(box,a.row());
            LinearLayout text=a.flex(row,a.col());
            a.full(text,a.one(r.name,15,INK,true));a.space(text,5);
            a.full(text,a.one(channel(a,r.channel())+"  ·  끝 "+r.tail(),13,SUB,false));
            TextView remove=a.fit(row,a.chip("해제",RED,FAINT));remove.setMinHeight(a.dp(42));
            remove.setContentDescription(r.name+" 끝 "+r.tail()+" 자동 지정 해제");
            a.press(remove,()->new AlertDialog.Builder(a).setTitle("자동 지정을 해제할까요?")
                .setMessage(r.name+" · 끝 "+r.tail()+" 규칙만 삭제해요. 이미 저장한 거래와 결제일은 유지해요.")
                .setNegativeButton("취소",null).setPositiveButton("해제",(d,i)->{CardLinks.remove(a.db,r);a.show();}).show());
        }
    }
}
