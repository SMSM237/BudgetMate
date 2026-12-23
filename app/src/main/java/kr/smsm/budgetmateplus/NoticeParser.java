package kr.smsm.budgetmateplus;

import static kr.smsm.budgetmateplus.Ledger.*;
import java.util.*;
import java.util.regex.*;

/** Parse only positive KRW payment events. No full notification text leaves this method. */
final class NoticeParser {
    static final int CARD=1,BANK=2;
    static final Pattern STOP=Pattern.compile("인증|일회용|보안코드|할부전환완료|할부변경완료|할부청구안내|결제가능|이용가능금액|결제시적립|결제시포인트|결제하면|사용시적립|결제시할인|결제이벤트|결제취소예정|잔액안내|오픈뱅킹등록|이체한도|이체요청|카드이용한도|이체실패|출금동의|잔액이부족|확인코드|비밀코드|검증코드|본인확인코드|보안번호|본인확인|본인인증|비밀번호|로그인|OTP|본인확인|광고|이벤트|혜택|응모|할인쿠폰|연체안내|결제예정|출금예정|입금예정|납부예정|승인거절|잔액부족|승인실패|결제실패|가능한도|청구예정|결제요청|취소요청|송금요청|수신거부|도착했어요|비정상접근|인증번호|거절|실패|이용불가|청구금액안내|예정금액|납부안내|미결제|차단|안심번호|놓치지마세요|혜택안내|결제일안내|지출리포트|월간리포트|미납|예상금액|가상계좌안내|입금요청|거래정지|대출한도|결제대기|결제전|요청중|해외승인|해외결제|US\\$|USD|EUR|JPY|CNY|승인예정|이체예정|예정입니다|출금될|거래내역조회|본인아님|변경안내|카드발급|차단해제",Pattern.CASE_INSENSITIVE);
    static final Pattern MONEY=Pattern.compile("(?<![\\d.,])([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,12})\\s*원|[₩￦]\\s*([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,12})(?![\\d,.])");
    static final Pattern SIGNAL=Pattern.compile("승인|결제|출금|입금|송금|받았|보냈|들어왔|빠져나|이체|환불|취소|체크사용|카드사용|사용완료|일시불|카드이용|사용하셨|지급완료|사용했|체크국내|자동납부|입출내역");
    static final Pattern CREDIT=Pattern.compile("(?<!출)입금|받았|들어왔|송금받|이체받|입금완료|급여입금");
    static final Pattern REVERSAL=Pattern.compile("승인취소|매입취소|결제취소|부분취소|취소완료|환불|이용취소|카드취소|취소승인|체크취소|취소금액");
    static final Pattern INTERNAL=Pattern.compile("카드대금|카드결제대금|신용카드대금|카드값|카드자동납부|카드청구분|본인계좌|내계좌로|내계좌간|내통장으로|내계좌이체|자기앞이체|계좌간대체");
    static final Pattern BRAND=Pattern.compile("(?i)(?:KB국민|국민|우리|신한|삼성|현대|롯데|하나|외환|농협|NH농협|IBK기업|기업|SC제일|BC|비씨|수협|부산|광주|경남|대구|제주|새마을금고|신협|케이|토스|카카오|한국씨티|씨티|우체국)\\s*(?:은행|카드|체크|뱅크|페이북)|K뱅크|KB스타뱅킹");
    static final Pattern BALANCE=Pattern.compile("잔액|잔고|잔여한도|누적|이용가능|사용가능|이용한도|누계|누적금액|승인합계|결제예정금액|남은금액|포인트잔액|출금가능액|통장잔액|이달사용|한도잔여|사용합계");
    static final Pattern EXPLICIT=Pattern.compile("(?:가맹점명?|사용처|이용처|보낸분|보내신분|받는분|거래처|적요|입금자)\\s*[:：]?\\s*([^\\n|·]{1,50})");
    static final String PAYOFF="카드 할부 상환";
    static boolean installmentSettlement(String description,String source){
        String t=LocalAI.norm(description);
        if(!(t.contains("카드")||source.contains("카드"))||!t.contains("할부"))return false;
        if(t.matches(".*(카드론|대출|현금서비스|수수료만|수수료출금|상환수수료|취소|예정|신청|요청|안내|가능|거절|실패).*"))return false;
        return t.matches(".*(할부(?:대금|금|잔액|원금)?(?:일부|전액)?(?:중도상환|조기상환|선결제|중도완납)|(?:중도상환|조기상환|선결제)할부).*");
    }
    static class Parsed {
        Entry entry; int rail;
        Parsed(Entry t,int r){entry=t;rail=r;}
    }
    static String strip(String s){
        s=s.replaceAll("(?i)\\[?web발신\\]?|\\[?국제발신\\]?"," ")
           .replaceAll("(?<!\\d)(?:20\\d{2}[./-])?\\d{1,2}[./-]\\d{1,2}(?!\\d)|\\d{1,2}:\\d\\d(?::\\d\\d)?|\\d+월\\s*\\d+일|\\d+시\\s*\\d+분"," ")
           .replaceAll("(?i)\\d{2,}[-*xX•●0-9]{2,}|[*•●]{1,}[-*•●0-9]{1,}|[가-힣][*●•][가-힣]님?|[가-힣]{2,4}님(?=\\s|$)|\\d+개월"," ");
        s=s.replaceAll("할부\\s*[:：(/-]?\\s*\\d{1,2}(?:회)?\\)?|\\d{1,2}\\s*개\\s*월"," ");
        s=MONEY.matcher(s).replaceAll(" ");
        s=BRAND.matcher(s).replaceAll(" ");
        s=s.replaceAll("가맹점명?|이용처|사용처|입금자명?|보낸분|받는분|거래처|본인|가족카드|자동이체|자동납부|승인취소|일시불|체크카드|신용카드|체크|신용|무이자|할부|본인카드|거래알림|이용알림|입출금알림|국내|이용내역|거래내역|승인내역|알림|출금액|입금액|금액|이체|출금|입금|사용완료|이용금액|이용|카드결제|결제|송금|취소|환불|완료|승인|체크승인|결제처|계좌번호|하였습니다|되었습니다|됐어요|했어요|되었어요|입니다|하셨습니다|출금계좌|확인하기|카드번호|되었습니다|우리WON뱅킹|어플|상세보기|받았어요|보냈어요|빠져나갔어요|들어왔어요|은행명|오전|오후"," ")
          .replaceAll("[\\[\\](){}<>【】|※:：*#=,•●]"," ").replaceAll("\\s+"," ").trim()
          .replaceAll("^(에서|에게서|으로|을|를|에|이|가|원|로|에게|번)(\\s+|$)","")
          .replaceFirst("(에서|님으로부터|님께|에게|으로|으로부터|에서의|에게서|님이)$","").trim();
        return s.length()<2||s.matches("[0-9./ +\\-]+")?"":s.substring(0,Math.min(s.length(),45));
    }
    static String candidate(String raw,boolean last){
        String[] lines=raw.split("[\\n|·]");
        for(int i=0;i<lines.length;i++){
            String k=strip(lines[last?lines.length-1-i:i]);
            if(!k.isEmpty()&&!k.equals("은행")&&!k.equals("카드")&&!k.equals("계좌")&&!k.equals("입출")&&!k.equals("체크")&&!k.equals("금융")&&!k.equals("거래"))return k;
        }
        return "";
    }
    static Parsed parse(String title,String body,String source,long time){
        String raw=(title+"\n"+body).replace('\u00a0',' ').replace('\r','\n').trim();
        if(raw.isEmpty()||raw.length()>2500)return null;
        String t=raw.replaceAll("\\s+","");
        boolean payoff=installmentSettlement(t,source);
        if(STOP.matcher(t).find()||!payoff&&!SIGNAL.matcher(t).find())return null;
        boolean refund=REVERSAL.matcher(t).find()||t.contains("취소")&&(t.contains("카드")||t.contains("승인"));
        boolean credit=CREDIT.matcher(t.replace("입출금","")).find();
        if(t.matches(".*님이[0-9,]+원을?보냈.*")||t.contains("님이보낸")||t.contains("님으로부터"))credit=true;
        boolean card=t.matches(".*(일시불|할부|카드사용|카드이용|카드승인|체크승인|체크결제|카드결제|승인|체크국내).*");
        boolean internal=payoff||INTERNAL.matcher(t).find()||t.matches(".*(출금|납부).*(카드대금|카드일시납|카드결제일|카드결제출금).*")||t.matches(".*출금[0-9,]+원(삼성|현대|신한|롯데|하나|우리|비씨|KB국민|BC|국민|농협)카드(결제)?(잔액.*)?$");
        if(t.contains("취소")&&!refund)return null;
        if(!credit&&!internal&&!refund&&!card&&!t.matches(".*(출금|결제완료|결제했|결제금액|이체|송금|보냈|빠져나|사용완료|결제|자동납부).*"))return null;
        Matcher m=MONEY.matcher(raw); int a=-1,b=-1;long amount=0;
        while(m.find()){
            String before=raw.substring(Math.max(0,m.start()-26),m.start()).replaceAll("[\\s:：]","");
            if(before.matches(".*(잔액|잔고|누적|누계|적립|포인트|할인|한도|수수료|캐시백|사용가능|승인합계|누적금액|이용가능|남은금액|출금가능액|결제예정금액|잔여한도|이달사용|이번달사용|실적|합계|잔액은|남은금액은)$"))continue;
            if(before.matches(".*(잔액|잔고|누적|누계|이용가능|결제예정금액|사용합계)[\\(\\)\\[\\]원￦]*$"))continue;
            long n=digits(m.group());
            if(n<=0)continue;
            if(a>=0)return null; // several independent amounts cannot be attributed safely
            a=m.start();b=m.end();amount=n;
        }
        if(a<0)return null;
        String pre=raw.substring(0,a),post=raw.substring(b);
        if(a>1&&pre.endsWith("잔액"))return null;
        post=post.replaceAll("(?:잔액|잔고|누적|이용가능|사용가능|이용한도|누계|누적금액|승인합계|결제예정금액|남은금액|포인트잔액|출금가능액|통장잔액|이달사용|한도잔여|사용합계)[^\\n]*"," ");
        if((post.trim().startsWith("이상")||post.trim().startsWith("까지")||post.trim().startsWith("이하"))&&!refund)return null;
        String name="";
        Matcher ex=EXPLICIT.matcher(pre+"\n"+post);
        if(ex.find())name=strip(ex.group(1));
        if(name.isEmpty())name=candidate(post,false);
        if(name.isEmpty())name=candidate(pre,true);
        if(name.equals(source)||name.matches("(신한|삼성|현대|국민|카카오|우리|토스|농협|하나|계좌|카드|은행|국내|KB|NH|[0-9]+)"))name="";
        if(payoff)name=PAYOFF;
        else if(internal&&t.contains("카드"))name="카드 대금";
        else if(internal)name="내 계좌 이체";
        int k=internal?MOVE:refund?REFUND:credit&&!card?INCOME:SPEND;
        if(name.isEmpty())name=internal?"계좌 이체·카드 대금":k==INCOME?"입금":card?"카드 결제":"출금";
        Entry e=new Entry();e.name=name;e.amount=amount;e.kind=k;e.source=source;e.at=time;
        if(k==SPEND&&card){
            e.months=Installments.parse(raw,false);
            if(e.months>e.amount)e.months=0;
        }
        if(k==SPEND||k==REFUND)e.category=LocalAI.classify(name).cat;
        else e.category=k==MOVE?"이체":"수입";
        int rail=card&&!internal?CARD:BANK;
        CardHint.attach(e,raw,pre,rail==CARD);
        return new Parsed(e,rail);
    }
}
