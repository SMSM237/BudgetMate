package kr.smsm.budgetmateplus;

import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.Telephony;
import java.io.*;
import java.time.*;
import java.util.*;
import java.util.regex.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Read only on request. Do not query sender numbers, sent messages, attachments or contacts. */
final class SmsInbox {
    static final String PERMISSION=android.Manifest.permission.READ_SMS;
    static final int REQUEST=210;
    static final String SOURCE="받은 문자",PASTE="붙여넣은 문자";
    static final Pattern BANK=Pattern.compile("(?i)(?:^|\\[|\\s)(KB국민|국민|KB|신한|삼성|현대|롯데|하나|우리|NH농협|농협|NH|BC|비씨|기업|IBK|카카오|토스|새마을금고|신협|부산|대구|수협|우체국)(?=[\\s\\d(\\[\\]*-]|승인|체크|입금|출금|카드|은행)");
    static final Pattern DATE=Pattern.compile("(?<![\\d*])(?:(20\\d\\d)\\s*[년./-]\\s*)?(\\d{1,2})\\s*[월./-]\\s*(\\d{1,2})일?(?![\\d*/-])");
    static final Pattern CLOCK=Pattern.compile("(?<!\\d)(오전|오후)?\\s*(\\d{1,2})[:시]\\s*(\\d{2})(?::(\\d{2}))?(?!\\d)");
    static final Pattern PRIVATE=Pattern.compile("(?i)인증|비밀|보안|본인확인|비번|확인코드|핀번호|PIN번호|임시번호|승인코드|일회용|OTP|일회성|code\\b|verification|https?://|www\\.|로그인|수신거부|신청안내|광고|신청하세요|대출가능|결제예정|승인번호발급|사칭|스미싱|취소접수|할부전환안내");
    static boolean allowed(Context c){return c.checkSelfPermission(PERMISSION)==PackageManager.PERMISSION_GRANTED;}
    static void check()throws InterruptedIOException{
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    static History read(Context ctx,Span span,long now)throws Exception{
        if(!allowed(ctx))throw new SecurityException();
        return collect(ctx.getContentResolver(),span,now);
    }
    static History collect(ContentResolver cr,Span span,long now)throws Exception{
        long low=epoch(span.from),high=Math.min(epoch(span.to),now+1);
        History h=new History(span,SOURCE);
        if(low>=high)return h;
        String dateWhere="date>=? AND date<?";
        // Use a provider-side date and candidate filter. Date is in milliseconds for SMS.
        String clause=dateWhere+" AND (body LIKE ? OR body LIKE ? OR body LIKE ? OR body LIKE ? OR body LIKE ?)";
        try(Cursor c=cr.query(Telephony.Sms.Inbox.CONTENT_URI,new String[]{"_id","date","body"},clause,
                new String[]{""+low,""+high,"%원%","%₩%","%￦%","%입금%","%출금%"},"date DESC")){
            if(c==null)throw new SheetReader.Problem("문자함을 열지 못했어요. 거래 문자를 직접 붙여넣어 주세요.");
            while(c.moveToNext()){
                check();long at=c.getLong(1);
                if(at<low||at>=high)continue;
                add(h,c.getString(2),at,"sms",c.getLong(0));
            }
        }
        // MMS inbox dates are in seconds. Only request inline text for matching inbox IDs.
        try{
            Map<Long,Long> stamps=new LinkedHashMap<>();
            try(Cursor c=cr.query(Telephony.Mms.Inbox.CONTENT_URI,new String[]{"_id","date"},dateWhere,
                    new String[]{""+(low/1000),""+((high+999)/1000)},"date DESC")){
                if(c==null){h.notice="장문 문자는 확인할 수 없어 SMS만 표시했어요.";return h;}
                while(c.moveToNext()){
                    check();long at=c.getLong(1)*1000;
                    if(at>=low&&at<high)stamps.put(c.getLong(0),at);
                    if(stamps.size()==80){readParts(cr,h,stamps);stamps.clear();}
                }
            }
            if(!stamps.isEmpty())readParts(cr,h,stamps);
        }catch(SecurityException denied){throw denied;}
        catch(RuntimeException unavailable){
            h.notice="일부 장문 문자를 확인하지 못했어요. 빠진 거래는 붙여넣을 수 있어요.";
        }
        return h;
    }
    static void readParts(ContentResolver cr,History h,Map<Long,Long> stamps)throws Exception{
        List<String> args=new ArrayList<>();args.add("text/plain");
        for(long id:stamps.keySet())args.add(""+id);
        String where="ct=? AND mid IN ("+String.join(",",Collections.nCopies(stamps.size(),"?"))+")";
        Map<Long,String> texts=new HashMap<>();
        try(Cursor c=cr.query(Telephony.Mms.Part.CONTENT_URI,new String[]{"mid","text"},where,args.toArray(new String[0]),null)){
            if(c==null)throw new IllegalStateException();
            while(c.moveToNext()){
                check();long id=c.getLong(0);
                if(!stamps.containsKey(id)||c.isNull(1))continue;
                String v=c.getString(1);
                if(v.trim().isEmpty())continue;
                // Multipart bodies with several text blocks are ambiguous. Never parse fragments in isolation.
                if(texts.containsKey(id)||v.length()>2500)texts.put(id,"");
                else texts.put(id,v);
            }
        }
        for(Map.Entry<Long,String> item:texts.entrySet())add(h,item.getValue(),stamps.get(item.getKey()),"mms",item.getKey());
    }
    static Entry parse(String text,long at,boolean pasted){
        if(text==null||text.isEmpty()||text.length()>2500)return null;
        String body=text.replace('\u00a0',' ').replace('\r','\n').trim();
        String compact=body.replaceAll("\\s+","");
        if(PRIVATE.matcher(compact).find()||!NoticeParser.SIGNAL.matcher(compact).find())return null;
        Matcher brand=NoticeParser.BRAND.matcher(body),shortName=BANK.matcher(body);
        String issuer="";
        if(brand.find()&&brand.start()<=50)issuer=brand.group().replaceAll("\\s+","");
        else if(shortName.find()&&shortName.start()<=45){
            issuer=shortName.group(1);
            if(issuer.equalsIgnoreCase("KB"))issuer="KB국민";
            if(issuer.equalsIgnoreCase("NH"))issuer="NH농협";
            issuer+=compact.matches(".*(체크|승인|일시불|할부|카드이용).*")?"카드":"은행";
        }
        boolean formatted=body.matches("(?is).*\\[\\s*web발신\\s*\\].*")||
            compact.matches(".*(카드승인|체크승인|일시불|할부|은행입금|은행출금|잔액|잔고|누적|가맹점).*");
        if(!formatted&&compact.matches(".*(?:승인|결제완료|이용취소).*")&&CardHint.hasHolder(body))formatted=true;
        if(!pasted&&issuer.isEmpty()&&!formatted)return null;
        if(!pasted&&!formatted&&!compact.matches(".*(승인|이용취소|결제완료|출금|입금|이체완료|환불).*"))return null;
        if(!NoticeParser.MONEY.matcher(body).find()&&!issuer.isEmpty())
            body=body.replaceFirst("(입금|출금)\\s*[:：]?\\s*([0-9]{1,3}(?:,[0-9]{3})+)(?=\\s|$)","$1 $2원");
        NoticeParser.Parsed parsed=NoticeParser.parse("",body,issuer.isEmpty()?"문자":issuer,at);
        if(parsed==null)return null;
        Entry e=parsed.entry;
        if(e.name.matches(".*(?:\\d[\\s-]*){7,}.*"))e.name=e.kind==INCOME?"입금":parsed.rail==NoticeParser.CARD?"카드 결제":"출금";
        return e;
    }
    static void add(History data,String body,long at,String mode,long key)throws Exception{
        Entry e=parse(body,at,false);
        if(e==null)return;
        e.pkg="local."+mode;
        e.signature=mode+":"+MoneyListener.identity(mode,""+key,""+at,""+e.amount);
        data.add(e);
    }
    static long pastedAt(String block,Span range,LocalDate fallback){
        LocalDate d=fallback;
        Matcher m=DATE.matcher(block);
        if(m.find()){
            int month=Integer.parseInt(m.group(2)),day=Integer.parseInt(m.group(3));
            int year=m.group(1)==null?range.from.getYear():Integer.parseInt(m.group(1));
            if(m.group(1)==null&&range.to.minusDays(1).getYear()>year&&month<range.from.getMonthValue())year++;
            d=LocalDate.of(year,month,day);
        }
        Matcher clock=CLOCK.matcher(block);
        LocalTime time=LocalTime.MIDNIGHT;
        if(clock.find()){
            int hour=Integer.parseInt(clock.group(2));
            if(clock.group(1)!=null){
                if(hour==0||hour>12)throw new DateTimeException("clock");
                hour=hour%12+("오후".equals(clock.group(1))?12:0);
            }
            time=LocalTime.of(hour,Integer.parseInt(clock.group(3)),clock.group(4)==null?0:Integer.parseInt(clock.group(4)));
        }
        return d.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
    static History paste(String input,Span range,LocalDate fallback)throws Exception{
        History h=new History(range,PASTE);
        String clean=input.replace("\r\n","\n").replace('\r','\n').trim();
        if(clean.length()>60000)throw new SheetReader.Problem("문자가 너무 많아요. 여러 번에 나누어 붙여넣어 주세요.");
        Map<String,Integer> occurrences=new HashMap<>();
        for(String block:clean.split("(?i)\\n[ \\t]*\\n+|\\n(?=\\s*\\[web발신\\])")){
            check();
            if(block.trim().isEmpty())continue;
            try{
                Entry e=parse(block,pastedAt(block,range,fallback),true);
                if(e==null){h.invalid++;continue;}
                e.pkg="local.paste";e.signature="paste:"+History.fileKey(e,occurrences);h.add(e);
            }catch(DateTimeException bad){h.invalid++;}
        }
        return h;
    }
}
