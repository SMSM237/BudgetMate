package kr.smsm.budgetmateplus;

import java.time.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.regex.*;
import static kr.smsm.budgetmateplus.Ledger.*;
import static kr.smsm.budgetmateplus.LocalAI.norm;

/** Normalize explicit constraints before using E5 for the remaining free text.
 * Only ledger rows determine the result set and amounts. */
class Search {
    Span span;
    boolean budgetPeriod,namedBudgetMonths;
    String range="",term="",cat="",order="";
    boolean installmentsOnly,excludeInstallments,earlyOnly;
    int termMonths;
    int kind=SPEND,fromMinute=0,toMinute=1440,limit=0;
    boolean pending,all,semantic,weekend,weekday,salaryOnly;
    long min=0,max=MAX;
    final List<String> conditions=new ArrayList<>();
    final List<Clause> positive=new ArrayList<>(),negative=new ArrayList<>();
    final List<String> sources=new ArrayList<>();
    String original;
    private static final String DATE="(?:(20[0-9]{2})년)?([0-9]{1,2})월(?:([0-9]{1,2})일(?!만))?";
    private static final Pattern SPAN=Pattern.compile(DATE+"(?:부터|에서)(?:(20[0-9]{2})년)?(?:([0-9]{1,2})월)?([0-9]{1,2})일(?:까지|사이)?");
    private static final Pattern DATED=Pattern.compile(DATE);
    private static final Pattern LAST=Pattern.compile("(?:최근|지난|직전)([0-9]{1,3})(일|주일|주|개월|달)(?:동안|간)?");
    private static final Pattern HOUR=Pattern.compile("(오전|오후|아침|점심|저녁|밤|새벽)?([0-9]{1,2})시(?:([0-9]{1,2})분)?(이후|이전|부터|까지|넘어서|후|전|대)?");
    private static final Pattern AMOUNT=Pattern.compile("([0-9일이삼사오육칠팔구십백천만억]+)원(이상|초과|이하|미만|이내|넘는|넘게|넘은|넘어|보다큰|보다많은|보다적은|보다작은|부터|에서|까지|사이)?");
    private static final Pattern LIMIT=Pattern.compile("(한|두|세|네|다섯|[0-9]{1,3})(?:건|개)(?:만)?");
    private static final Pattern AMTUNIT=Pattern.compile("[0-9]+|[일이삼사오육칠팔구십백천만억]");
    private static final String UNITS="영일이삼사오육칠팔구";
    private static final String REL="오늘|어제|그제|이번주|지난주|이번달|지난달|지지난달|지지난주|올해|작년|이번해";
    private static int num(String s,int d){return s==null?d:Integer.parseInt(s);}
    private static String trim(String s){
        return s.replaceAll("^(?:동안|하루동안|중에서|중에|내에서|에서|에는|에만)+","")
           .replaceAll("(?:중에서|중에|에서|으로|으로는|비로|에서만|한것들|것들|쓴|돈|까지|내역|에|을|를|은|는|로|만|중|좀|해줘|줘|일까|전부|모두|합쳐서|합쳐|했던|낸|산것|산)+$","");
    }
    private String dates(String s,LocalDate today,int start,Span current){
        span=current;
        s=s.replace("저번달","지난달").replace("저번주","지난주").replace("이달","이번달").replace("금주","이번주")
          .replace("이번개월","이번달").replace("금월","이번달").replace("금년","올해").replace("엊그제","그제")
          .replace("그저께","그제").replace("일주일","7일").replace("한달","30일").replace("보름","15일");
        int year=today.getYear();Matcher m;
        YearMonth ym=YearMonth.from(cycle(today,start).from);
        if((m=SPAN.matcher(s)).find()&&m.group(3)!=null){
            LocalDate a=LocalDate.of(num(m.group(1),year),num(m.group(2),1),num(m.group(3),1));
            int bMonth=num(m.group(5),a.getMonthValue());
            LocalDate b=LocalDate.of(num(m.group(4),a.getYear()+(bMonth<a.getMonthValue()?1:0)),bMonth,num(m.group(6),1));
            if(a.isAfter(b))throw new DateTimeException("order");
            span=new Span(a,b.plusDays(1));s=m.replaceFirst("");
        }else if((m=DATED.matcher(s)).find()){
            YearMonth specific=YearMonth.of(num(m.group(1),year),num(m.group(2),1));
            s=m.replaceFirst("");
            boolean untilToday=s.contains("부터")&&(s.contains("오늘까지")||s.contains("지금까지"));
            budgetPeriod=namedBudgetMonths&&m.group(3)==null&&!untilToday;
            span=m.group(3)==null?month(specific,budgetPeriod?start:1):day(specific.atDay(num(m.group(3),1)));
            if(untilToday){
                span=new Span(span.from,today.plusDays(1));s=s.replaceAll("부터|오늘까지|지금까지","");
            }
        }else if((m=LAST.matcher(s)).find()){
            int n=Integer.parseInt(m.group(1));
            if(n<1)throw new DateTimeException("days");
            String unit=m.group(2);LocalDate end=today.plusDays(1);
            LocalDate begin=unit.equals("일")?end.minusDays(n):unit.startsWith("주")?end.minusWeeks(n):end.minusMonths(n);
            span=new Span(begin,end);s=m.replaceFirst("");
        }else if((m=Pattern.compile("(어제|그제|지난주|지난달)(?:부터|랑|와|하고|과)(?:오늘|지금|이번주|이번달)(?:까지)?").matcher(s)).find()){
            String a=m.group(1);LocalDate b=a.equals("어제")?today.minusDays(1):a.equals("그제")?today.minusDays(2):
                a.equals("지난주")?week(today.minusWeeks(1)).from:month(ym.minusMonths(1),start).from;
            span=new Span(b,today.plusDays(1));s=m.replaceFirst("");
        }else if((m=Pattern.compile(REL).matcher(s)).find()){
            String part=m.group();switch(part){
                case "어제":span=day(today.minusDays(1));break;
                case "그제":span=day(today.minusDays(2));break;
                case "오늘":span=day(today);break;
                case "지난주":span=week(today.minusWeeks(1));break;
                case "지지난주":span=week(today.minusWeeks(2));break;
                case "이번주":span=week(today);break;
                case "지지난달":budgetPeriod=true;span=month(ym.minusMonths(2),start);break;
                case "지난달":budgetPeriod=true;span=month(ym.minusMonths(1),start);break;
                case "이번달":budgetPeriod=true;span=cycle(today,start);break;
                default:LocalDate first=today.withDayOfYear(1).minusYears(part.equals("작년")?1:0);
                         span=new Span(first,first.plusYears(1));break;
            }
            s=m.replaceFirst("");
        }else if(s.matches(".*(전체|모든|지금까지|지금껏|그동안|언제|마지막|역대).*")){
            span=new Span(LocalDate.of(1900,1,1),today.plusDays(1));all=true;
        }
        // Whole budget months can include due dates outside the cash window.
        // Specific dates, weeks and arbitrary ranges still search by use.
        budgetPeriod=budgetPeriod||span==current;
        if(!span.from.isBefore(span.to))throw new DateTimeException("empty");
        weekend=s.contains("주말");weekday=s.contains("평일");
        if(weekend||weekday)conditions.add(weekend?"주말":"평일");
        range=all?"전체 기간":span.from.getYear()==span.to.minusDays(1).getYear()?
            (span.from.getYear()!=year?span.from.getYear()+"년 ":"")+span.title():span.from+" ~ "+span.to.minusDays(1);
        if(s.contains("언제")&&!s.contains("최근")&&!s.contains("마지막"))s=s.replace("언제","마지막");
        return s.replaceAll("주말|평일|전체기간|지금까지|지금껏|그동안|전체|모든|역대|언제|하루동안|동안","")
                .replaceFirst("^(?:에|의|중에)(?!어비앤비)","");
    }
    private String times(String s){
        Matcher h=HOUR.matcher(s);
        StringBuffer clean=new StringBuffer();
        while(h.find()){
            String part=h.group(1),op=h.group(4);int hour=num(h.group(2),0),minute=num(h.group(3),0);
            if(part!=null){
                if(hour<12&&part.matches("오후|저녁|밤|점심"))hour+=12;
                if(hour==12&&part.matches("오전|새벽"))hour=0;
            }
            if(hour>23||minute>59)throw new DateTimeException("hour");
            int v=hour*60+minute;
            if(op==null||op.equals("대")){fromMinute=v;toMinute=v+(h.group(3)==null?60:1);}
            else if(op.matches("이전|전|까지"))toMinute=v+(op.equals("까지")?1:0);
            else fromMinute=v+(op.equals("후")?1:0);
            h.appendReplacement(clean,"");
        }
        h.appendTail(clean);s=clean.toString();
        if(s.contains("오전")){toMinute=720;s=s.replace("오전","");}
        else if(s.contains("오후")){fromMinute=720;s=s.replace("오후","");}
        else if(s.contains("새벽")){toMinute=360;s=s.replace("새벽","");}
        else if(s.contains("저녁에")){fromMinute=18*60;s=s.replace("저녁에","");}
        if(fromMinute!=0||toMinute!=1440)conditions.add(clock(fromMinute)+" ~ "+clock(toMinute));
        return s;
    }
    static String clock(int n){return String.format(Locale.ROOT,"%02d:%02d",n/60,n%60);}
    private static long koreanAmount(String s){
        long acc=0,base=0,last=0;Matcher m=AMTUNIT.matcher(s);
        while(m.find()){
            String t=m.group();int digit=UNITS.indexOf(t);
            if(digit>=0)last=digit;
            else if(Character.isDigit(t.charAt(0))){
                if(t.length()>12)throw new IllegalArgumentException();
                last=Long.parseLong(t);
            }else if(t.equals("만")||t.equals("억")){
                long mult=t.equals("만")?10000:100000000;
                if(base+last>MAX/mult)throw new IllegalArgumentException();
                acc+=Math.max(1,base+last)*mult;base=last=0;
            }else{
                long mult=t.equals("천")?1000:t.equals("백")?100:10;
                base+=Math.max(1,last)*mult;last=0;
            }
        }
        if(acc+base+last>MAX)throw new IllegalArgumentException();
        return acc+base+last;
    }
    private String amounts(String s){
        Matcher m=AMOUNT.matcher(s);StringBuffer next=new StringBuffer();
        boolean between=false;
        while(m.find()){
            String n=m.group(1),op=m.group(2);
            // Avoid treating ordinary names ending in 원 as small Korean numerals.
            if(n.matches("[일이삼사오육칠팔구]+")&&op==null)continue;
            long v=koreanAmount(n);
            if(op==null&&between)op="까지";
            if(op==null){min=Math.max(min,v);max=Math.min(max,v);}
            else if(op.matches("이하|이내|까지|사이|미만|보다작은|보다적은")){
                max=Math.min(max,v-(op.matches("미만|보다작은|보다적은")?1:0));between=false;
            }else{
                between=op.matches("에서|부터");
                min=Math.max(min,v+(between||op.equals("이상")?0:1));
            }
            m.appendReplacement(next,"");
        }
        m.appendTail(next);
        if(min>max)throw new IllegalArgumentException("amount");
        if(min==max)conditions.add(won(min));
        else{if(min>0)conditions.add(won(min)+" 이상");if(max<MAX)conditions.add(won(max)+" 이하");}
        return next.toString();
    }
    private String ranking(String s){
        String largest="(?:가장|제일|최고로)(?:많이쓴|많이결제한|비싼|비쌌던|큰금액의|큰|높은|많은|고액인)|최고액|최대지출|고액순|비싼순";
        String smallest="(?:가장|제일)(?:적게쓴|싼|저렴한|작은|낮은|적은)|최저액|최소지출|저렴한순";
        Matcher count=LIMIT.matcher(s);
        boolean number=count.find();
        if(s.matches(".*("+largest+").*"))order="높은 금액";
        else if(s.matches(".*("+smallest+").*"))order="낮은 금액";
        else if(s.matches(".*(최초|처음|첫번째|맨처음|오래된).*"))order="오래된 거래";
        else if(s.matches(".*(마지막|최신|최근|언제).*")||number)order="최근 거래";
        s=s.replaceAll(largest+"|"+smallest+"|가장최근|제일최근|마지막으로|마지막|최근의|최근|최신순|최신|최초|처음|첫번째|맨처음|오래된","");
        if(!order.isEmpty()){
            limit=1;
            if(number){
                String value=count.group(1);
                int index=Arrays.asList("","한","두","세","네","다섯").indexOf(value);
                limit=index<0?Math.max(1,Integer.parseInt(value)):index;s=LIMIT.matcher(s).replaceFirst("");
            }
            conditions.add(order+" "+limit+"건");
        }
        return s;
    }
    private String spaced(String dense){
        StringBuilder raw=new StringBuilder();
        ArrayList<Integer> starts=new ArrayList<>();
        for(int i=0;i<original.length();i++){
            char c=original.charAt(i);
            if(c>='가'&&c<='힣'||c>='a'&&c<='z'||c>='0'&&c<='9'){
                raw.append(c);starts.add(i);
            }
        }
        int p=raw.indexOf(dense);
        if(p<0||dense.isEmpty())return dense;
        return original.substring(starts.get(p),starts.get(p+dense.length()-1)+1).trim();
    }
    private static String asCategory(String text){
        switch(text){
            case "커피값":case "카페비":case "커피":case "커피비":return "카페";
            case "교통비":case "이동비":return "교통";
            case "마트비":case "생활비":return "생활";
            case "밥값":case "밥":case "외식비":case "식사":case "식대":case "먹는거":return "식비";
            case "의료비":case "건강비":return "건강";
            case "교육비":return "교육";
            case "여행비":return "여행";
            case "경조사비":return "경조사";
            case "문화":case "문화비":case "여가":return "문화·여가";
            case "주거":case "주거비":return "주거·통신";
            case "펫":case "반려동물비":return "반려동물";
        }
        for(String c:CATS)if(norm(c).equals(text))return c;
        return "";
    }
    static final class Clause {
        final String token,category,text;
        static final String[][] SAME={
            {"기름","기름값","기름넣","주유","주유소","경유","휘발유","디젤"},
            {"기차","열차","철도","ktx","srt","코레일"},
            {"지하철","전철","도시철도"},
            {"버스","시내버스","고속버스","공항버스"},
            {"강아지","댕댕이","반려견","애견","멍멍이"},
            {"냥이","고양이","반려묘","애묘"},
            {"항공권","비행기표","항공편"},
            {"차량정비","자동차정비","자동차수리","카센터"},
            {"렌트카","렌터카","차량대여"},
            {"통신비","통신요금","핸드폰요금","휴대전화요금","휴대폰요금"},
            {"관리비","아파트관리","공동관리"},
            {"전기료","전기요금","전기세","한국전력"},
            {"주차","주차료","주차비","주차장"},
            {"영화","시네마","cgv","메가박스","영화관"},
            {"숙박","숙소","호텔","펜션","민박","리조트","에어비앤비"},
            {"운동화","러닝화","스니커즈"},
            {"생일","생신","생축"}
        };
        final String[] relatedTerms;
        static String[] alternatives(String token){
            if(!token.matches("기름|기름값|기름넣|주유|기차|열차|철도|전철|지하철|버스|강아지|댕댕이|반려견|애견|멍멍이|냥이|고양이|반려묘|애묘|항공권|비행기표|항공편|차량정비|자동차정비|자동차수리|카센터|렌트카|렌터카|차량대여|통신비|통신요금|관리비|전기료|전기요금|전기세|주차|주차료|주차비|영화|영화관|숙박|숙소|운동화|생일|생신"))return null;
            for(String[] group:SAME)if(Arrays.asList(group).contains(token))return group;
            return null;
        }
        boolean related(Entry e){
            if(relatedTerms==null)return false;
            String item=norm(e.name)+"/"+norm(e.memo);
            for(String x:relatedTerms)if(item.contains(x))return true;
            return false;
        }
        Clause(String t,String label,String surface){
            token=t;category=label;text=surface;relatedTerms=label.isEmpty()?alternatives(t):null;
        }
        boolean exact(Entry e){
            if(!category.isEmpty())return e.category.equals(category);
            if(token.equals("배민")||token.equals("배달의민족"))
                return (norm(e.name)+norm(e.memo)).matches(".*(배민|배달의민족).*");
            return norm(e.name).contains(token)||norm(e.memo).contains(token)||norm(e.source).contains(token)||norm(e.label()).equals(token);
        }
    }
    private void addTerm(String s,boolean exclude){
        s=s.replaceFirst("(?:에게|한테|에서본|보고온|사먹은것|한것|낸것|해준것|결제한것|본돈|본거|본값|본것|쓴돈|넣은돈|쓴비용|산물건|물건값)$","");
        String t=trim(s).replaceFirst("(?:타고다닌|타고다닌비용|이용한|계산한|낸것|낸돈|구입한|산비용|을산|산거|한곳|값)$","");
        t=t.replaceFirst("(?:에게|한테|본|한것|받은것|한거|본것)$","");
        if(t.isEmpty())return;
        if(t.equals("스벅"))t="스타벅스";
        else if(t.equals("맥날"))t="맥도날드";
        else if(t.equals("아아"))t="아메리카노";
        String label=asCategory(t);
        if(t.equals("택시비"))t="택시";if(t.equals("주유비")||t.equals("기름넣"))t="주유";
        Clause item=new Clause(t,label,spaced(t));
        if(exclude)negative.add(item);else positive.add(item);
        conditions.add((label.isEmpty()?item.text:label)+(exclude?" 제외":""));
    }
    void parse(String raw,LocalDate today,int start,Span current){
        if(raw.trim().length()>240)throw new IllegalArgumentException("length");
        original=raw.trim().toLowerCase(Locale.ROOT);
        String s=norm(original.replaceAll("[~∼～–]","부터").replaceAll("(?<=일)\\s*-\\s*(?=[0-9])","부터"));
        if(s.isEmpty())throw new IllegalArgumentException("empty");
        boolean wage=s.contains("급여")||s.contains("월급");
        if(s.matches(".*(중도상환|조기상환|할부선결제).*")){
            earlyOnly=true;conditions.add("중도상환");
            s=s.replaceAll("(중도상환|조기상환|할부선결제)(?:한|금|만|액)?","");
        }
        if(s.contains("할부")){
            Matcher term=Pattern.compile("(\\d{1,2})개월(?:무이자)?할부|할부(\\d{1,2})개월").matcher(s);
            if(term.find()){
                termMonths=Integer.parseInt(term.group(1)!=null?term.group(1):term.group(2));
                s=term.replaceFirst("할부");
            }
            excludeInstallments=s.matches(".*할부(?:금|거래|내역)?(?:제외|빼고|말고).*");
            installmentsOnly=!excludeInstallments;
            conditions.add((termMonths>0?termMonths+"개월 ":"")+"할부"+(excludeInstallments?" 제외":""));
            s=s.replaceAll("(?:무이자)?할부(?:로결제한|로산|결제|금|거래|내역|로)?(?:제외하고|제외|빼고|말고|만)?","");
        }
        s=dates(s,today,start,current);s=times(s);s=amounts(s);s=ranking(s);
        pending=s.matches(".*(미분류|분류대기|분류하지않은|분류안된|확인필요).*");
        if(s.matches(".*(환불|취소).*"))kind=REFUND;
        else if(s.matches(".*(저축(?!은행)|적금|모은돈).*")){
            kind=SAVING;s=s.replaceAll("(저축(?!은행)|적금|모은돈)(?:한돈|한|액|금|으로|에|은|이)?","");
        }
        else if(s.matches(".*(입금|수입|급여|월급|들어온|받은돈).*"))kind=INCOME;
        else if(s.matches(".*(이체|집계제외|지출제외).*")&&!s.contains("이체제외"))kind=MOVE;
        else if(s.contains("중복"))kind=HOLD;
        else if(!s.matches(".*(사용|썼|지출|소비|쓴|구매|결제|출금|나간|낸돈|든돈|들었|비용|산것|쓴것).*"))kind=-1;
        if((!order.isEmpty()||min>0||max<MAX)&&kind==-1&&!s.contains("거래"))kind=SPEND;
        if(s.contains("이체제외")){kind=SPEND;s=s.replace("이체제외","");}
        s=s.replaceAll("미분류|분류대기|아직|분류하지않은|분류안된|확인필요|입금된|입금|수입|받은돈|들어온돈|들어온|지출제외|집계제외|이체|환불된|환불|취소된|취소|중복의심|중복|받은월급|받은급여|급여|월급|하루동안|하루|지출한곳|지출한|지출액|지출|나간돈|나간금액|구입한|결제한것들|결제한것|결제한거|결제한|결제된|결제|쓴돈|쓴것들|썼어요|썼는지|썼을까|썼어|썼지|썼나|사용한|사용액|사용|구매한|구매|소비한|소비|출금|거래내역|가계부|거래|내역|총액|합계|합산|합쳐서|비용|금액|얼마나|얼마야|얼마지|얼마|보여주세요|보여줘|찾아주세요|찾아줘|찾아봐|모두|알려줘|정리해줘|카테고리|내가|해주세요|했어|인가요|있어|어디서|몇건|한건|한것|쓴거|쓴것|냈어|했지|들었어|산것|낸돈","");
        s=s.replaceAll("로다$|을다$|를다$|으로다$|^다$|것만$|것들$|것중$|쓴곳$|인데$|이지$","").replaceFirst("^(?:총|에서|중에|중|만큼|받은|건|것|이)$","");
        s=s.replaceAll("(?:에서|으로|중에|의|를|을|에|중|쓴|은|는|전부|거|만)+$","");
        if(s.equals("곳")||s.equals("기간")||s.equals("이")||s.equals("것들"))s="";
        Matcher by=Pattern.compile("(신한카드|삼성카드|현대카드|우리카드|롯데카드|kb국민카드|국민카드|하나카드|신한은행|국민은행|카카오뱅크|토스뱅크)(?:로|에서)?").matcher(s);
        if(by.find()){sources.add(by.group(1));conditions.add(by.group(1));s=by.replaceFirst("");}
        // Empty residue is intentional for time/amount-only queries.
        String[] clauses=s.split("(?:빼고|빼면|제외하고|제외한|제외|말고|빼서)",-1);
        for(int i=0;i<clauses.length;i++){
            for(String part:clauses[i].split("(?:또는|혹은|그리고|이랑|랑(?=식비|교통|카페|생활|쇼핑|건강|교육|여행|커피|밥값)|하고(?=식비|교통|카페|생활|쇼핑|건강|교육|여행|커피|밥값)|및|와(?=식비|교통|카페|생활|쇼핑|건강|교육|여행|커피)|과(?=식비|교통|카페|생활|쇼핑|건강|교육|여행|커피))")){
                addTerm(part,i<clauses.length-1);
            }
        }
        if(!positive.isEmpty()){
            Clause main=positive.get(0);cat=main.category;term=cat.isEmpty()?main.token:"";
            if(!cat.isEmpty()&&kind==-1)kind=SPEND;
        }
        if(wage&&kind==INCOME){
            salaryOnly=true;
            conditions.add("급여");
        }
        if(pending)conditions.add(0,"확인 대기");
        else if(kind>=0)conditions.add(0,KIND[kind]);
    }
    boolean kindMatches(Entry e){
        if(pending)return e.pending();
        if(kind==-1)return true;
        return (kind==SPEND&&e.kind==REFUND)||e.kind==kind;
    }
    boolean eligible(Entry e){
        if(!span.has(e.accountingDate())||!kindMatches(e)||e.amount<min||e.amount>max)return false;
        if(earlyOnly&&e.part!=Repayments.EARLY)return false;
        boolean split=(e.kind==SPEND&&e.months>1||e.kind==REFUND&&e.part==-1)&&(termMonths==0||termMonths==e.months);
        if(installmentsOnly&&!split||excludeInstallments&&split)return false;
        if(salaryOnly&&!e.salary()&&!norm(e.name+e.memo).matches(".*(월급|급여|봉급|월보수|인건비|월봉|급료|salary|payroll).*"))return false;
        if(weekend&&e.date().getDayOfWeek().getValue()<6||weekday&&e.date().getDayOfWeek().getValue()>=6)return false;
        int minute=e.time().toSecondOfDay()/60;
        if(fromMinute>toMinute?minute<fromMinute&&minute>=toMinute:minute<fromMinute||minute>=toMinute)return false;
        for(String s:sources)if(!norm(e.source).contains(s)&&!norm(e.name).contains(s))return false;
        return true;
    }
    List<Entry> filter(List<Entry> input){return filter(input,null);}
    List<Entry> filter(List<Entry> input,Semantic model){
        List<Entry> pool=new ArrayList<>();
        for(Entry e:input)if(eligible(e))pool.add(e);
        Set<Entry> accepted=new LinkedHashSet<>();
        if(positive.isEmpty())accepted.addAll(pool);
        for(Clause c:positive)accepted.addAll(resolve(pool,c,model,false));
        for(Clause c:negative)accepted.removeAll(resolve(pool,c,model,true));
        List<Entry> result=new ArrayList<>(accepted);
        Comparator<Entry> time=Comparator.comparingLong((Entry e)->e.at).thenComparingLong(e->e.id);
        Comparator<Entry> cmp=time.reversed();
        if(order.equals("높은 금액"))cmp=Comparator.comparingLong((Entry e)->e.amount).reversed().thenComparing(cmp);
        if(order.equals("낮은 금액"))cmp=Comparator.comparingLong((Entry e)->e.amount).thenComparing(cmp);
        if(order.equals("오래된 거래"))cmp=time;
        result.sort(cmp);
        if(limit>0&&result.size()>limit)return new ArrayList<>(result.subList(0,limit));
        return result;
    }
    List<Entry> resolve(List<Entry> pool,Clause c,Semantic model,boolean exclude){
        List<Entry> matched=new ArrayList<>();
        for(Entry e:pool)if(c.exact(e)||c.related(e))matched.add(e);
        if(!c.category.isEmpty()||model==null||pool.isEmpty()||LocalAI.broad(c.token))return matched;
        if(!matched.isEmpty())return matched;
        semantic=true;
        Semantic.Match guess=model.match(c.text);
        String label=guess.usable(false)?guess.category:"";
        // A broad request asks for the category. A specific product or merchant needs
        // matching evidence from an actual transaction, even if its label looks plausible.
        boolean general=c.token.matches(".*(이동|마신|식사|밥사먹|먹은|밥먹|외식|먹는데|대중교통비|커피마시|입을옷|문화생활|병원비|외식비|옷구매|키우는데|진료비).*");
        if(general&&!label.isEmpty()){
            for(Entry e:pool)if(e.category.equals(label))matched.add(e);
            conditions.remove(c.text+(exclude?" 제외":""));
            conditions.add("‘"+c.text+"’ → "+label+(exclude?" 제외":""));return matched;
        }
        if(c.token.matches("[0-9]+")||(c.token.length()==1&&label.isEmpty()))return matched;
        float[] query=model.vector(c.text);
        float[] expansion=label.isEmpty()?null:model.vector(guess.example);
        Map<Entry,Float> scores=new LinkedHashMap<>();
        float best=0;
        for(Entry e:pool){
            if(Thread.currentThread().isInterrupted())throw new CancellationException();
            String name=e.name.trim(),note=e.memo.trim();
            if(LocalAI.broad(name)&&note.isEmpty())continue;
            String item=note.isEmpty()?name:note;
            float score=affinity(query,expansion,model.vector(item));
            if(!note.isEmpty()&&!LocalAI.broad(name))score=Math.max(score,affinity(query,expansion,model.vector(name)));
            if(label.equals(e.category))score+=.010f;
            if(!label.isEmpty()&&!label.equals(e.category)&&!e.pending())score-=.015f;
            scores.put(e,score);best=Math.max(best,score);
        }
        float threshold=Math.max(c.token.length()<4?.878f:.866f,best-.024f);
        for(Map.Entry<Entry,Float> x:scores.entrySet())if(x.getValue()>=threshold)matched.add(x.getKey());
        if(!matched.isEmpty())conditions.add("의미가 가까운 거래"+(exclude?" 제외":""));
        return matched;
    }
    private static float affinity(float[] query,float[] expansion,float[] transaction){
        float direct=E5.dot(query,transaction);
        return expansion==null?direct:.74f*direct+.26f*E5.dot(expansion,transaction);
    }
    String summary(){return String.join("  ·  ",conditions);}
}
