package kr.smsm.budgetmateplus;

import android.app.*;
import android.content.pm.PackageManager;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.Art.*;

/** All inbox reads originate in an explicit foreground action. Permissions are optional. */
final class MessageImport {
    final MainActivity a;
    final HistoryPage owner;
    Span requested;
    MessageImport(HistoryPage owner){this.owner=owner;a=owner.a;}
    void request(){
        if(owner.busy||owner.saving||requested!=null)return;
        Span span=owner.range();
        if(SmsInbox.allowed(a)){scan(span);return;}
        new AlertDialog.Builder(a).setTitle("받은 문자에서 거래를 찾을까요?")
            .setMessage("문자 읽기 권한을 허용하면 앱이 문자함을 읽을 수 있어요. 예산메이트는 이 버튼을 누를 때만 "+span.title()+"에 받은 문자에서 거래를 찾아요.\n\n문자 원문과 발신 번호는 저장하지 않아요. 선택한 내역의 날짜, 금액, 사용처, 금융사와 카드 끝 4자리와 가려진 경우 본인·가족 표시 등을 기기에 저장해요.")
            .setNegativeButton("취소",null).setNeutralButton("직접 붙여넣기",(d,i)->paste())
            .setPositiveButton("권한 요청",(d,i)->{
                if(!a.page.equals("history"))return;
                requested=span;
                try{a.requestPermissions(new String[]{SmsInbox.PERMISSION},SmsInbox.REQUEST);}
                catch(RuntimeException denied){requested=null;unavailable();}
            }).show();
    }
    void unavailable(){
        if(!a.page.equals("history"))return;
        owner.error="문자 읽기를 허용하지 않았거나 기기에서 제한하고 있어요. 아래 ‘문자 붙여넣기’도 이용할 수 있어요.";
        a.show();
    }
    void permission(String[] names,int[] results){
        Span span=requested;requested=null;
        if(span==null||!a.page.equals("history")||a.isFinishing()||a.isDestroyed())return;
        if(names.length==1&&SmsInbox.PERMISSION.equals(names[0])&&results.length==1&&results[0]==PackageManager.PERMISSION_GRANTED&&SmsInbox.allowed(a))
            scan(span);
        else unavailable();
    }
    private void scan(Span span){
        long now=System.currentTimeMillis();
        owner.load(()->SmsInbox.read(a,span,now));
    }
    void paste(){
        Span span=owner.range();
        LinearLayout box=a.col();a.pad(box,21,10);
        a.message(box,"거래 문자를 복사해 붙여넣으세요. 여러 건은 빈 줄로 구분하세요. 인증번호와 계좌번호는 지워 주세요.");
        a.space(box,9);
        EditText field=a.full(box,a.field("","12/08 13:30 삼성카드 승인\n120,000원 3개월 할부 가전매장",false));
        field.setSaveEnabled(false);field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        field.setSingleLine(false);field.setGravity(Gravity.TOP|Gravity.START);
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setMinLines(4);field.setMaxLines(7);field.setFilters(new InputFilter[0]);
        LocalDate[] fallback={span.to.minusDays(1)};
        a.space(box,10);a.message(box,"날짜가 없는 문자에 적용할 날짜");
        a.space(box,5);TextView date=a.full(box,a.button(fallback[0].toString(),true,()->{}));
        a.press(date,()->{
            LocalDate dt=fallback[0];
            DatePickerDialog picker=new DatePickerDialog(a,(v,y,m,d)->{
                fallback[0]=LocalDate.of(y,m+1,d);date.setText(fallback[0].toString());
            },dt.getYear(),dt.getMonthValue()-1,dt.getDayOfMonth());
            picker.getDatePicker().setMinDate(epoch(span.from));
            picker.getDatePicker().setMaxDate(epoch(span.to)-1);picker.show();
        });
        ScrollView scroller=new ScrollView(a);scroller.addView(box);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("문자 붙여넣기").setView(scroller)
            .setNegativeButton("취소",null).setPositiveButton("거래 확인",null).create();
        dialog.setOnDismissListener(d->field.setText(""));
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String raw=field.getText().toString().trim();
            if(raw.isEmpty()){field.setError("확인할 문자를 붙여넣어 주세요.");return;}
            dialog.dismiss();a.hide();owner.load(()->SmsInbox.paste(raw,span,fallback[0]));
        });
    }
}
