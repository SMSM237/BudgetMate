package kr.smsm.budgetmateplus;

import java.util.regex.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Only keep an unambiguous four-digit suffix, never the message or a PAN.
 * A merchant, an approval number and an amount are not card identifiers. */
final class CardHint {
    private static final String BRAND="KB국민|국민|신한|우리|현대|하나|삼성|롯데|NH농협|농협|BC|비씨|IBK기업|기업|카카오뱅크|토스뱅크|씨티|수협|우체국";
    private static final String MASK="[*＊xX●•×∙]";
    private static final Pattern ISSUER=Pattern.compile("(?i)("+BRAND+")\\s*(?:신용|체크)?\\s*카드");
    private static final Pattern SHORT=Pattern.compile("(?i)(?:^|[\\s\\[\\]·])("+BRAND+"|KB|NH)(?=\\s*(?:개인|체크|신용|본인|가족)?\\s*[\\[(（]?\\s*(?:[0-9]{4}|"+MASK+"{2,}))");
    // Collapse a complete grouped number before matching a short suffix. This
    // prevents a visible first group from being taken for the end of a hidden PAN.
    private static final Pattern LONG_NUMBER=Pattern.compile("(?<![0-9*])(?:[0-9*]{4}[ -]?){3}([0-9*]{4})(?![0-9*])");
    private static final Pattern TAIL=Pattern.compile("(?i)(?:"+
        "(?:카드(?:\\s*번호)?|체크|신용|(?:카드)?\\s*끝\\s*(?:네|4)?\\s*자리|(?:카드)?\\s*뒷\\s*(?:네|4)?\\s*자리|"+BRAND+")"+
            "(?:\\s*(?:개인|가족|법인|본인|신용|체크|승인취소|승인|결제|이용))?\\s*[:：#]?\\s*[\\[(（]?\\s*"+
        "|(?:승인(?:취소)?|결제|취소|이용)\\s*[\\[(（]\\s*"+
        "|(?<![0-9])"+MASK+"{2,12}[ -]?"+
        "|[\\[(（]\\s*(?=[0-9]{4}[\\])）]\\s*(?:신용|체크|일시불|할부|승인|취소|결제))"+
        "|(?<![0-9])(?=[0-9]{4}\\s*(?:승인|일시불|할부))"+
        ")([0-9]{4})(?![0-9*＊xX●•×∙]|\\s*(?:[,./:-]\\s*[0-9*]|\\*{2}|원|년|월|시|개월|포인트|건|번지))");
    private static final Pattern NON_CARD=Pattern.compile("(?:승인\\s*(?:번호|코드)|주문\\s*번호|고객\\s*번호|거래\\s*번호|가맹점\\s*번호|전화|휴대폰|계좌(?:\\s*번호)?|통장|연락처|잔액|인증|추적번호|(?<![0-9:])0[0-9]{1,2}-)\\s*[:：#\\[(]?\\s*$");
    static String tail(String message){
        String safe=NoticeParser.MONEY.matcher(message).replaceAll(" ₩ ").replaceAll(MASK,"*");
        Matcher longNumber=LONG_NUMBER.matcher(safe);
        StringBuffer clean=new StringBuffer();
        while(longNumber.find()){
            String last=longNumber.group(1);
            longNumber.appendReplacement(clean,last.contains("*")?"[가림]":"****"+last);
        }
        safe=longNumber.appendTail(clean).toString();
        Matcher m=TAIL.matcher(safe);
        String found="";
        while(m.find()){
            String before=safe.substring(Math.max(0,m.start()-20),m.start());
            if(NON_CARD.matcher(before).find())continue;
            String n=m.group(1);
            if(!found.isEmpty()&&!n.equals(found))return "";
            found=n;
        }
        return found;
    }
    static String issuer(String prefix,String source){
        Matcher m=ISSUER.matcher(prefix.substring(0,Math.min(prefix.length(),80)));
        if(m.find()){
            String name=m.group(1)+"카드";
            if(!m.find())return name;
        }
        Matcher shortName=SHORT.matcher(prefix.substring(0,Math.min(prefix.length(),80)));
        if(shortName.find()){
            String key=shortName.group(1);
            if(key.equalsIgnoreCase("KB"))key="KB국민";
            if(key.equalsIgnoreCase("NH"))key="NH농협";
            return key+"카드";
        }
        return ISSUER.matcher(source).matches()?source:"";
    }
    static void attach(Entry e,String raw,String prefix,boolean card){
        if(e.kind!=SPEND&&e.kind!=REFUND)return;
        if(!card&&raw.matches("(?s).*(?:계좌|통장|출금|이체|입금).*"))return;
        e.cardTail=tail(raw);
        if(!card&&e.cardTail.isEmpty()&&!raw.contains("카드"))return;
        e.issuerHint=issuer(prefix,e.source);
        // Keep the original app package on Entry even when a wallet names the issuer.
        if(!e.issuerHint.isEmpty()&&ISSUER.matcher(e.issuerHint).matches())e.source=e.issuerHint;
    }
}
