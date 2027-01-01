package kr.smsm.budgetmateplus;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.security.*;
import java.time.LocalDate;
import java.util.*;
import static kr.smsm.budgetmateplus.Art.*;
import static kr.smsm.budgetmateplus.R.drawable.*;

final class BackupPage {
    static final int SAVE=211,OPEN=212;
    final MainActivity a;
    final LegacySettings legacy;
    LedgerBackup.Preview plan;
    String status="",work="";
    boolean warning;
    BackupPage(MainActivity activity){a=activity;legacy=new LegacySettings(a);}
    boolean active(){return !a.isFinishing()&&!a.isDestroyed()&&a.page.equals("backup");}
    boolean back(){
        if(!work.isEmpty())return true;
        if(plan!=null){plan.erase();plan=null;a.show();return true;}
        status="";return false;
    }
    void draw(){
        a.layout(plan==null?"백업 및 복원":"복원할 내용 확인",true,-1);
        if(!work.isEmpty()){
            LinearLayout waiting=a.card(a.first);
            a.heading(waiting,work,null);a.space(waiting,14);
            a.full(waiting,new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal)).setIndeterminate(true);
            a.space(waiting,10);a.message(waiting,"화면을 닫지 말고 잠시 기다려 주세요.");return;
        }
        if(plan!=null){review();return;}
        if(!status.isEmpty()){
            LinearLayout note=a.card(a.first,14);
            a.full(note,a.text(status,14,warning?RED:GREEN,true));
        }
        boolean empty=a.history.emptyBook();
        if(empty&&!a.wide)migration(a.first);
        LinearLayout card=a.card(a.first);
        a.heading(card,"전체 장부 백업",null);a.space(card,8);
        android.database.sqlite.SQLiteDatabase db=a.db.getReadableDatabase();
        a.meta(card,"모든 기간의 거래",Ledger.fmt(android.database.DatabaseUtils.queryNumEntries(db,"tx"))+"건",INK);
        a.meta(card,"카드별 결제일과 마감일",a.db.cards().size()+"개",INK);
        a.meta(card,"카드사 자동 지정",android.database.DatabaseUtils.queryNumEntries(db,"issuer_rule")+"개",INK);
        a.meta(card,"직접 저장한 분류 규칙",android.database.DatabaseUtils.queryNumEntries(db,"labels")+"개",INK);
        a.space(card,6);a.line(card);a.space(card,12);
        a.message(card,"할부·할인·중도상환, 이체 연결, 월 예산과 증액, 월 시작일, 월급일과 메인 카드, 알림 앱 선택, 테마와 위젯 설정까지 한 파일에 담아요.");
        a.space(card,14);a.full(card,a.button("암호를 걸어 백업하기",false,()->pick(SAVE)));
        a.space(card,9);a.full(card,a.button("백업 파일 열기",true,()->pick(OPEN)));
        a.space(card,10);a.message(card,"0.8.0부터 만든 .bmb 파일을 열 수 있어요. 암호를 잊으면 복원할 수 없으니 따로 보관하세요.");
        if(!empty||a.wide)migration(a.second);
    }
    void migration(LinearLayout parent){
        LinearLayout old=a.card(parent);
        a.heading(old,"기존 앱에서 옮기기",null);a.space(old,9);
        a.message(old,"0.7.0 이하는 설정에서 월별 CSV를 내보내고, 설정 화면과 등록한 카드 목록도 보관하세요. 거래를 먼저 옮긴 다음 카드를 확인하세요.");
        a.space(old,8);
        a.setting(old,ic_list,"이전 버전 CSV 옮기기","여러 달의 거래를 한 번에 선택",()->{a.go("history");a.history.migrate();});
        a.line(old);a.setting(old,ic_credit,"카드 및 설정 복구","거래에서 찾기 · 설정 TXT · 붙여넣기",legacy::open);
        a.space(old,8);a.message(old,"기존 앱은 복구 결과를 확인할 때까지 지우지 마세요. 알림·문자 권한과 홈 화면 위젯 배치는 기기에서 다시 지정해야 해요.");
    }
    void pick(int request){
        Intent i=new Intent(request==SAVE?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(request==SAVE?"application/octet-stream":"*/*");
        if(request==SAVE)i.putExtra(Intent.EXTRA_TITLE,"BudgetMate-"+LocalDate.now()+".bmb");
        try{a.startActivityForResult(i,request);}
        catch(ActivityNotFoundException ex){a.toast("파일 선택 앱을 찾지 못했어요.");}
    }
    EditText secret(LinearLayout box,String hint){
        EditText e=a.full(box,a.field("",hint,false));
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);e.setSaveEnabled(false);
        e.setContentDescription(hint);return e;
    }
    void result(int request,int code,Intent data){
        if(!active()||code!=Activity.RESULT_OK||!work.isEmpty()||plan!=null)return;
        Uri uri=data==null?null:data.getData();
        if(uri==null||!"content".equals(uri.getScheme())){a.toast("파일을 다시 선택하세요.");return;}
        boolean save=request==SAVE;
        LinearLayout box=a.col();a.pad(box,22,10);
        a.message(box,save?"8자 이상의 암호를 정하세요. 분실하면 복구할 수 없어요.":"이 파일을 저장할 때 정한 암호를 입력하세요. 확인 후 복원 범위를 고를 수 있어요.");
        a.space(box,12);EditText first=secret(box,"백업 암호");a.space(box,8);
        EditText again=save?secret(box,"암호 다시 입력"):null;
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(save?"전체 장부 백업":"백업 열기")
            .setView(box).setPositiveButton(save?"백업 저장":"내용 확인",null).setNegativeButton("취소",null).create();
        dialog.setOnDismissListener(d->{first.setText("");if(again!=null)again.setText("");});
        dialog.show();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(first.length()<8){first.setError("8자 이상 입력하세요.");return;}
            if(again!=null&&!android.text.TextUtils.equals(first.getText(),again.getText())){again.setError("암호가 다릅니다.");return;}
            char[] secret=new char[first.length()];first.getText().getChars(0,secret.length,secret,0);
            dialog.dismiss();process(uri,secret,save);
        });
    }
    void finish(String message,boolean problem,LedgerBackup.Preview next){
        a.runOnUiThread(()->{
            if(!active()){if(next!=null)next.erase();return;}
            work="";status=message;warning=problem;plan=next;a.show();
        });
    }
    void process(Uri uri,char[] password,boolean save){
        work=save?"장부 백업 중":"백업 파일 확인 중";a.show();
        HistoryPage.worker.execute(()->{
            try{
                ContentResolver resolver=a.getContentResolver();
                if(save){
                    MessageDigest digest=MessageDigest.getInstance("SHA-256");
                    try(OutputStream raw=resolver.openOutputStream(uri,"wt")){
                        if(raw==null)throw new IOException();
                        LedgerBackup.export(a.db,new DigestOutputStream(raw,digest),password);
                    }
                    byte[] expected=digest.digest();
                    try(InputStream file=resolver.openInputStream(uri)){
                        if(file==null)throw new IOException();
                        byte[] buf=new byte[16384];int total=0;
                        for(int n;(n=file.read(buf))!=-1;){
                            if((total+=n)>25*1024*1024)throw new IOException();
                            digest.update(buf,0,n);
                        }
                        if(!MessageDigest.isEqual(expected,digest.digest()))throw new IOException();
                    }
                    finish("장부와 설정을 백업하고 저장한 파일을 확인했어요.",false,null);
                }else{
                    LedgerBackup.Preview next;
                    try(InputStream file=resolver.openInputStream(uri)){
                        if(file==null)throw new IOException();
                        next=LedgerBackup.preview(a.db,file,password);
                    }
                    finish("",false,next);
                }
            }catch(LedgerBackup.TooLarge ex){finish("백업 한도를 넘었어요. 기존 장부는 그대로예요.",true,null);}
            catch(Exception|OutOfMemoryError ex){
                finish(save?"백업 파일을 저장하거나 검증하지 못했어요. 다른 위치를 선택하세요.":"암호가 다르거나 올바른 백업 파일이 아니에요. 기존 장부는 그대로예요.",true,null);
            }finally{Arrays.fill(password,'\0');}
        });
    }
    void review(){
        LedgerBackup.Preview p=plan;
        LinearLayout card=a.card(a.first);a.heading(card,"백업에 담긴 내용",null);a.space(card,8);
        a.meta(card,"전체 거래",Ledger.fmt(p.counts[4])+"건",INK);
        a.meta(card,"월 예산 변경 · 일회성 증액",p.counts[1]+"건 · "+p.counts[2]+"건",INK);
        a.meta(card,"월 시작일","매월 "+p.options.start+"일",INK);
        a.meta(card,"월급일",p.options.salaryDay>0?"매월 "+p.options.salaryDay+"일":"설정 안 함",INK);
        if(!p.options.mainCard.isEmpty())a.meta(card,"메인 카드",p.options.mainCard,INK);
        a.meta(card,"분류 규칙 · 알림 앱",p.counts[3]+"개 · "+p.options.apps.size()+"개",INK);
        a.meta(card,"카드사 자동 지정",p.counts[6]+"개",INK);
        a.meta(card,"등록 카드",p.counts[0]+"개",INK);
        for(String s:p.cards){a.space(card,6);a.message(card,s);}
        if(p.counts[0]>p.cards.size())a.message(card,"외 "+(p.counts[0]-p.cards.size())+"개");
        LinearLayout choice=a.card(a.second);a.heading(choice,"복원 범위 선택",null);a.space(choice,10);
        a.message(choice,"현재 기기에 거래 "+Ledger.fmt(p.existing)+"건이 있어요. 기존 장부를 보관하려면 먼저 백업하세요.");
        a.space(choice,14);a.full(choice,a.button("거래 유지하고 설정만 복원",true,()->confirm(true)));
        a.space(choice,8);a.message(choice,"현재 거래는 유지해요. 등록 카드와 카드사 자동 지정, 예산, 증액, 분류 규칙, 알림 앱 선택, 테마와 위젯 설정은 교체해요.");
        a.space(choice,16);a.full(choice,a.button("거래와 설정 모두 복원",false,()->confirm(false)));
        a.space(choice,8);a.message(choice,"기존 거래와 설정을 모두 백업 시점으로 되돌려요. 알림·문자 권한은 별도로 허용해야 해요.");
        a.space(choice,12);a.full(choice,a.button("취소",true,a::back));
    }
    void confirm(boolean settings){
        LedgerBackup.Preview p=plan;
        new AlertDialog.Builder(a).setTitle(settings?"현재 설정을 교체할까요?":"기존 장부 전체를 교체할까요?")
            .setMessage((settings?"거래 "+p.existing+"건을 유지하고 카드·예산·분류 규칙 등 설정을 교체해요.":
                "현재 거래 "+p.existing+"건과 설정이 지워지고 백업 거래 "+p.counts[4]+"건과 설정으로 교체돼요.")+" 이 작업은 취소할 수 없어요.")
            .setNegativeButton("취소",null).setPositiveButton(settings?"설정 교체":"전체 교체",(d,i)->{
                if(plan!=p||!work.isEmpty())return;
                work="장부 복원 중";a.show();
                HistoryPage.worker.execute(()->{
                    try{
                        LedgerBackup.apply(a.db,p,settings);
                        a.runOnUiThread(()->{
                            BudgetWidget.refresh(a.getApplicationContext());
                            if(active()){a.selectedMonth=null;a.anchor=a.today;a.history.clear();a.checked=null;}
                            finish(settings?"현재 거래는 그대로 두고 설정을 복원했어요.":"거래와 설정을 모두 복원했어요.",false,null);
                        });
                    }catch(LedgerBackup.Changed ex){finish("확인하는 동안 새 거래나 설정 변경이 생겼어요. 다시 파일을 열어 주세요.",true,null);}
                    catch(LedgerBackup.Pending ex){finish("장부는 복원했어요. 설정 적용을 마치려면 저장 공간을 확보하고 앱을 다시 시작하세요.",true,null);}
                    catch(Exception|OutOfMemoryError ex){finish("복원을 중단했어요. 기존 장부를 확인해 주세요.",true,null);}
                    finally{p.erase();}
                });
            }).show();
    }
}
