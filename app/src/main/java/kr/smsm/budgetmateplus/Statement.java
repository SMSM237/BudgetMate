package kr.smsm.budgetmateplus;

import java.util.*;
import java.util.regex.*;
import java.time.*;
import java.io.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Map Korean bank, card and BudgetMate columns by header. Never infer a value from the balance. */
final class Statement {
    static final Pattern DATE=Pattern.compile("^(\\d{4})[./년 -]?(\\d{1,2})[./월 -]?(\\d{1,2})[일.]?(?:[T ]*(.*))?$");
    static final Pattern TIME=Pattern.compile("^(오전|오후|AM|PM)?\\s*(\\d{1,2}):?(\\d{2})(?::?(\\d{2}))?(?:\\.\\d+)?$");
    static final Pattern AMOUNT=Pattern.compile("[+-]?(?:\\d{1,12}|\\d{1,3}(?:,\\d{3}){1,3})(?:\\.0+)?");
    final SheetReader sheet;
    int date,time,kind,value,credit,debit,name,alt,category,source,memo,currency,status,months,method,rate,first,advances;
    boolean card,own;
    int payDay,closeDay,firstBill,cashOff,rateOff,cap,budgetFlag;
    Statement(SheetReader sheet){this.sheet=sheet;}
    static int find(List<String> heads,String... names){
        for(String k:names){int i=heads.indexOf(k);if(i>=0)return i;}
        return -1;
    }
    static String get(List<String> row,int i){return i<0||i>=row.size()?"":row.get(i).trim();}
    static String text(String value,int max){
        String clean=value.replaceAll("[\\p{Cntrl}\\u202a-\\u202e\\u2066-\\u2069]+"," ").trim();
        if(clean.length()>max)clean=clean.substring(0,max);
        return clean;
    }
    boolean header(List<String> row){
        List<String> h=new ArrayList<>();
        for(String v:row)h.add(LocalAI.norm(v.replaceAll("\\s*[(（]\\s*(원|KRW)\\s*[)）]","")));
        date=find(h,"거래일시","거래일자","거래일","이용일시","이용일자","이용일","사용일시","사용일자","사용일",
            "승인일시","승인일자","승인일","일시","일자","날짜","date","결제일시","결제일자","결제일");
        if(date<0)return false;
        time=find(h,"거래시간","거래시각","거래시분초","승인시간","승인시각","이용시간","사용시간","결제시간","시간","시각","time");
        kind=find(h,"입출금구분","입출구분","입출금","거래구분","거래유형","종류","구분","승인구분","이용구분","type");
        rate=find(h,"연이율","연간할부수수료율","연할부수수료율","연수수료율");
        advances=find(h,"중도상환기록");budgetFlag=find(h,"예산반영");
        payDay=find(h,"카드결제일","결제일자매월","카드청구일","카드대금청구일","카드대금납부일","청구일","납부일");closeDay=find(h,"이용마감일");firstBill=find(h,"첫결제일");
        cashOff=find(h,"청구할인액","정액할인");rateOff=find(h,"청구할인율","정률할인");cap=find(h,"할인한도");
        first=find(h,"시작회차","기록시작회차");
        months=find(h,"할부개월","할부개월수","할부기간","할부개월개월","할부기간개월","할부기간월","할부월수","할부개수","할부","개월수","installments");
        method=find(h,"결제방법","결제구분","이용구분","거래구분","일시불할부","할부구분","매출구분");
        status=find(h,"취소여부","승인상태","거래상태","상태","취소구분","처리결과");
        value=find(h,"승인금액","이용금액","사용금액","국내이용금액","거래금액","결제금액","원화금액","원화승인금액","출입금액","입출금액","금액","금액원","amount");
        credit=find(h,"입금금액","입금액","입금","맡기신금액","맡기신돈","들어온금액","받은금액","받으신금액","deposit","credit");
        debit=find(h,"출금금액","출금액","출금","찾으신금액","찾으신돈","나간금액","보낸금액","보내신금액","withdrawal","debit");
        name=find(h,"가맹점명","이용가맹점","가맹점","사용처","이용처","이용점명","거래처","거래처명","사용처명","상호명","거래내용","통장표시내용","거래메모","통장인자내용","거래처내용","받는분보내는분","보내는분받는분",
            "받는분보낸분","보낸분받는분","보내신분받으신분","받으신분보내신분","거래상대방","거래적요","내용","적요","기재내용","merchant","description");
        alt=find(h,"적요","기재내용","내용","거래내용","상대방","거래상대방","메모");
        category=find(h,"카테고리","업종명","업종","category");
        source=find(h,"결제수단","금융기관","카드사","은행명","카드명","카드종류","이용카드","결제카드","source");
        memo=find(h,"메모","비고","memo");
        currency=find(h,"통화","통화코드","거래통화","승인통화","이용통화","currency");
        boolean cardValue=get(h,value).matches("(승인|이용|사용|국내이용|결제|원화승인)금액");
        card=cardValue||get(h,name).contains("가맹점")||get(h,date).startsWith("승인");
        own=get(h,kind).equals("종류")&&get(h,name).equals("사용처")&&get(h,source).equals("결제수단")&&get(h,category).equals("카테고리");
        // A lone 결제일 is sometimes the only purchase date. Never reuse it as the statement date.
        if(card&&!own&&payDay<0){
            int due=find(h,"결제일","결제일자");
            if(due!=date)payDay=due;
        }
        return (value>=0||credit>=0||debit>=0)&&(name>=0||alt>=0);
    }
    static History read(InputStream in,Span range)throws IOException{
        SheetReader sheet=SheetReader.read(in);
        Statement s=new Statement(sheet);
        int start=0;
        while(start<sheet.rows.size()&&start<60&&!s.header(sheet.rows.get(start)))start++;
        if(start>=sheet.rows.size()||start>=60)throw new SheetReader.Problem("날짜·금액·사용처 열을 찾지 못했어요. 첫 시트의 제목 행과 파일 형식을 확인해 주세요.");
        int columns=sheet.rows.get(start).size();
        History data=new History(range,sheet.excel?"엑셀 거래 내역":"CSV 거래 내역");data.backup=s.own;
        Map<String,Integer> occurrences=new HashMap<>();
        for(int i=start+1;i<sheet.rows.size();i++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            List<String> row=sheet.rows.get(i);
            if(get(row,s.date).isEmpty()&&get(row,s.value).isEmpty()&&get(row,s.credit).isEmpty()&&get(row,s.debit).isEmpty())continue;
            // An unquoted thousands separator shifts CSV fields. Do not guess.
            if(!sheet.excel&&row.size()>columns){data.invalid++;continue;}
            try{
                Entry e=s.entry(row);
                if(e==null){data.invalid++;continue;}
                e.signature=History.fileKey(e,occurrences);CardHint.fromFields(e);data.add(e);
            }catch(DateTimeException|IllegalArgumentException wrongFormat){data.invalid++;}
        }
        return data;
    }
    private static long amount(String value){
        String raw=value.replaceAll("[\\s₩￦원]","").replace('−','-');
        if(raw.equals("-")||raw.isEmpty())return 0;
        if(raw.startsWith("(")&&raw.endsWith(")"))raw="-"+raw.substring(1,raw.length()-1);
        if(!AMOUNT.matcher(raw).matches())throw new IllegalArgumentException();
        return Long.parseLong(raw.replace(",","").split("\\.")[0]);
    }
    private long stamp(String date,String clock){
        LocalDate d;
        LocalTime t=LocalTime.MIDNIGHT;
        String raw=date.replaceFirst("^'","").replaceAll("\\s*([년월일./-])\\s*(?=\\d{1,2}[월일./-])","$1").trim();
        if(sheet.excel&&raw.matches("\\d{5}(?:\\.\\d+)?")){
            double serial=Double.parseDouble(raw);
            d=(sheet.macDates?LocalDate.of(1904,1,1):LocalDate.of(1899,12,30)).plusDays((long)serial);
            t=LocalTime.ofSecondOfDay(Math.min(86399,Math.round((serial%1)*86400)));
        }else{
            raw=raw.replaceAll("[년월]\\s*","-").replaceAll("\\s+일","일").replaceAll("\\s+"," ");
            Matcher m=DATE.matcher(raw);
            if(!m.matches())throw new IllegalArgumentException();
            d=LocalDate.of(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3)));
            String embedded=m.group(4);
            if(embedded!=null&&!embedded.isEmpty())clock=embedded;
        }
        if(!clock.isEmpty()){
            if(sheet.excel&&clock.matches("0(?:\\.\\d+)?"))
                t=LocalTime.ofSecondOfDay(Math.min(86399,Math.round(Double.parseDouble(clock)*86400)));
            else{
                Matcher m=TIME.matcher(clock.trim());
                if(!m.matches())throw new IllegalArgumentException();
                int h=Integer.parseInt(m.group(2)),minute=Integer.parseInt(m.group(3));
                if(m.group(1)!=null){
                    if(h>12||h==0)throw new IllegalArgumentException();
                    h=h%12+("오후".equals(m.group(1))||"PM".equals(m.group(1))?12:0);
                }
                t=LocalTime.of(h,minute,m.group(4)==null?0:Integer.parseInt(m.group(4)));
            }
        }
        return d.atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
    static String unescape(String v){return v.matches("^'[=+@-].*")?v.substring(1):v;}
    private Entry entry(List<String> r){
        String unit=get(r,currency);
        if(!unit.isEmpty()&&!unit.matches("(?i)원|krw|₩|￦|원화|대한민국원|410"))return null;
        Entry e=new Entry();
        e.at=stamp(get(r,date),get(r,time));
        String shop=get(r,name);if(shop.isEmpty())shop=get(r,alt);
        e.name=text(shop,74);
        if(e.name.isEmpty()||e.name.matches("(소계|총계|합계|누계|잔액|이월잔액|거래후잔액|잔고)"))return null;
        String label=LocalAI.norm(get(r,kind)),state=LocalAI.norm(get(r,status));
        if((label+state).matches(".*(거절|예약|예정|실패|대기|보류|미승인|해외).*"))return null;
        if(label.matches("입금취소|수입취소")||state.contains("취소거절"))return null;
        boolean refund=label.matches("(부분|승인|매입|결제|이용|출금|카드)?(취소|환불)(완료)?")||
            state.matches("(부분|승인|매입|결제|이용)?(취소|환불)(완료)?|y|yes");
        if(credit>=0||debit>=0){
            long incoming=amount(get(r,credit)),outgoing=amount(get(r,debit));
            if((incoming==0)==(outgoing==0)||incoming<0)return null;
            e.kind=refund?REFUND:incoming!=0?INCOME:SPEND;
            e.amount=Math.abs(incoming!=0?incoming:outgoing);
        }else{
            String v=get(r,value);long signed=amount(v);e.amount=Math.abs(signed);
            if(own){
                e.kind=Arrays.asList(KIND).indexOf(get(r,kind));if(e.kind<0)return null;
            }else if(refund)e.kind=REFUND;
            else if(label.matches("저축|적금|적금납입|저축이체"))e.kind=SAVING;
            else if(label.matches("입금.*|수입|급여|월급|입|받기|credit|income|deposit"))e.kind=INCOME;
            else if(label.matches("이체제외|본인계좌이체|계좌간대체"))e.kind=MOVE;
            else if(label.matches("출금.*|지출|출|지급|보내기|송금|인출|withdrawal|expense|debit"))e.kind=SPEND;
            else if(card||label.contains("할부")||label.matches("승인|일시불|카드승인|할부|결제|체크승인"))e.kind=signed<0?REFUND:SPEND;
            else if(signed<0)e.kind=SPEND;
            else if(v.startsWith("+"))e.kind=INCOME;
            else return null; // unsigned generic transaction without a direction
        }
        if(e.amount<1||e.amount>MAX)return null;
        if(!own&&NoticeParser.INTERNAL.matcher(LocalAI.norm(e.name)+label).find())e.kind=MOVE;
        e.source=text(get(r,source),44);if(e.source.isEmpty()&&!own)e.source=card?"카드 내역":"거래 파일";
        e.memo=text(get(r,memo),250);
        if(card&&!own&&(e.kind==SPEND||e.kind==REFUND))e.cardState=CardHint.issuer(e.source,e.source).isEmpty()?CARD_PENDING:CARD_SET;
        if(!own&&e.kind==SPEND&&NoticeParser.installmentSettlement(e.name+" "+label+" "+get(r,method),e.source)){
            e.kind=MOVE;
            if(e.memo.isEmpty())e.memo=e.name;
            e.name=NoticeParser.PAYOFF;
        }
        if(own){
            e.name=unescape(e.name);e.source=unescape(e.source);e.memo=unescape(e.memo);
        }
        if(e.kind==SPEND){
            String term=get(r,months),how=get(r,method)+" "+get(r,kind);
            e.months=term.isEmpty()||term.equals("-")?Installments.parse(how,false):Installments.parse(term,true);
            if(term.equals("Y")||term.equals("예"))e.months=0;
            if(e.months>e.amount)e.months=0;
            if(e.months>1){
                e.rate=Installments.readRate(get(r,rate));
                if(!get(r,first).isEmpty())e.first=Integer.parseInt(get(r,first));
                if(e.first<1||e.first>e.months)return null;
            }
        }
        if(e.kind==SPEND){
            e.keepBilling=own;
            String pay=get(r,payDay),close=get(r,closeDay),initial=get(r,firstBill);
            if(pay.matches("[0-9]{1,2}일?")){
                e.payDay=Integer.parseInt(pay.replace("일",""));e.closeDay=close.isEmpty()?31:Integer.parseInt(close.replace("일",""));
                if(e.payDay==0||e.closeDay==0)return null;
            }else if(!pay.isEmpty()&&!pay.equals("-")&&initial.isEmpty())initial=pay;
            if(!initial.isEmpty())e.firstBill=dateOf(stamp(initial,"")).toEpochDay();
            long fixed=amount(get(r,cashOff));int percent=Installments.readRate(get(r,rateOff));
            if(fixed<0||fixed>0&&percent>0)return null;
            if(fixed>0){e.discountType=Billing.FIXED;e.discountValue=fixed;}
            if(percent>0){e.discountType=Billing.RATE;e.discountValue=percent;e.discountCap=amount(get(r,cap));}
            Billing.validate(e);
        }
        if(own&&!get(r,advances).isEmpty()){
            e.advances=Repayments.decode(get(r,advances));Repayments.schedule(e,1);
        }
        if(e.kind==INCOME){
            e.category=(get(r,category).matches("월급|급여")||label.matches("월급|급여"))?SALARY:"수입";
            // Ordinary bank statements and previous backups default to income only.
            e.addToBudget=e.canAdd()&&own&&"1".equals(get(r,budgetFlag));
        }
        else if(e.kind==SAVING)e.category="저축";
        else if(e.kind==MOVE)e.category="이체";
        else{
            String cat=get(r,category).replace('/','·').replace('ㆍ','·').replace('／','·');
            if(Arrays.asList(CATS).contains(cat))e.category=cat;
        }
        return e;
    }
}
