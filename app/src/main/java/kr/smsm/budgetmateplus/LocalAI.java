package kr.smsm.budgetmateplus;

import java.util.*;
import java.util.regex.*;
import java.time.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Immediate lexical hints, explicit local corrections and the E5 semantic classifier. */
final class LocalAI {
    static final String[] CORPUS={
        "식비|밥 점심 저녁 아침 식당 외식 도시락 분식 국밥 해장국 한식 냉면 샐러드 덮밥 고기 김밥 도시락 라면 우동 국수 맥도날드 버거킹 롯데리아 햄버거 치킨 피자 삼겹살 초밥 스시 배달의민족 배민 요기요 쿠팡이츠 샌드위치 밥값 구내식당 떡볶이 순대 파스타 중국집 샤브샤브 포장마차 반찬 장보기 식재료 생수 빵집 베이커리 파리바게뜨 뚜레쥬르 술집 회식",
        "쇼핑|쇼핑 옷 의류 신발 운동화 바지 티셔츠 원피스 패션 신세계백화점 롯데백화점 현대백화점 무신사 올리브영 화장품 립스틱 안경 가방 액세서리 시계 유니클로 전자제품 노트북 키보드 마우스 에어팟 다이소몰 인터넷쇼핑",
        "교통|교통비 지하철 전철 버스 기차 택시 카카오택시 카카오모빌리티 카카오T 카카오티 티머니 교통카드 철도 코레일 KTX SRT 주차장 주차료 주차비 주유소 주유비 주유 충전소 전기차충전 하이패스 통행료 톨게이트 쏘카 자동차 정비 세차 보험료자동차 대리운전 모빌리티",
        "생활|생활비 생활용품 식기 세제 수건 휴지 위생용품 편의점 CU GS25 세븐일레븐 이마트 홈플러스 코스트코 롯데마트 다이소 마트 슈퍼마켓 세탁소 빨래 미용실 헤어샵 이발 공구 택배 우체국 가구 철물점 가전 정수기",
        "카페|카페 커피 아메리카노 카페라떼 라테 라떼 스타벅스 스벅 이디야 투썸플레이스 컴포즈커피 메가커피 메가MGC커피 빽다방 폴바셋 공차 모퉁이커피 디저트 음료 베스킨라빈스 배스킨라빈스 아이스크림 콜드브루 에스프레소 coffee cafe starbucks",
        "주거·통신|주거비 월세 관리비 도시가스 전기요금 수도요금 아파트관리비 통신비 핸드폰요금 휴대폰요금 인터넷요금 전화요금 SK텔레콤 SKT LG유플러스 KT통신 가스비 공과금 난방비 렌탈비",
        "건강|병원 의원 약국 진료비 의료비 치과 피부과 내과 안과 건강검진 헬스장 피트니스 요가 필라테스 정형외과 이비인후과 한의원 운동비 처방약 수영장",
        "문화·여가|문화 여가 책방 책 서점 교보문고 알라딘 영화 영화관 CGV 메가박스 롯데시네마 구독 넷플릭스 유튜브프리미엄 스포티파이 티빙 콘서트 공연 전시 게임 취미 노래방 스포츠 관람 음원 멜론 디즈니플러스",
        "반려동물|반려동물 고양이모래 고양이사료 강아지사료 강아지간식 동물병원 고양이 강아지 애견용품 펫샵 반려견 반려묘 캣타워 펫프렌즈 집사 사료 고양이장난감",
        "교육|교육비 어린이집 학원 수강료 등록금 교재 인강 강의 유치원 학습지 교육 도서관 과외 자격증 온라인강좌",
        "여행|여행 숙박 숙소 호텔 펜션 항공권 비행기 대한항공 아시아나항공 제주항공 리조트 에어비앤비 야놀자 여기어때 렌터카 아고다",
        "경조사|축의금 조의금 부조금 결혼식 장례식 경조사 선물 생일선물 기부 후원 용돈 부모님용돈 명절선물"
    };
    static final Pattern GENERIC=Pattern.compile("^(네이버페이|n페이|naverpay|네이버파이낸셜|쿠팡|카카오페이|토스페이|페이코|삼성페이|삼성월렛|스마트스토어|온라인결제|구글플레이|애플|신용카드|체크카드|신한카드|현대카드|삼성카드|롯데카드|kb국민카드|일반결제|입금|출금|카드결제|카드승인|결제|이체|승인|미확인|결제처미확인|현금|이용내역|주식회사)?[0-9]*$");
    static final Pattern IGNORE=Pattern.compile("주식회사|㈜|\\(주\\)|유한회사|본점|서울특별시|국내일시불|샀어요|구매했어요|결제했어");
    static String norm(String s){
        return s.toLowerCase(Locale.ROOT).replaceAll("[^가-힣a-z0-9]","");
    }
    static String clean(String s){return norm(IGNORE.matcher(s).replaceAll(""));}
    static boolean generic(String key){return GENERIC.matcher(clean(key)).matches();}
    static class Example {
        String term,cat;
        Set<String> features;
        double length;
        Example(String s,String c){term=norm(s);cat=c;features=grams(term);}
    }
    static Set<String> grams(String s){
        Set<String> f=new HashSet<>();
        for(int i=0;i<s.length();i++)for(int j=1;j<=3&&i+j<=s.length();j++)f.add(s.substring(i,i+j));
        return f;
    }
    static final Map<String,Double> weights=new HashMap<>();
    static final List<Example> samples=new ArrayList<>();
    static {
        Map<String,Integer> frequency=new HashMap<>();
        for(String line:CORPUS){
            String[] ss=line.split("\\|");
            for(String word:ss[1].split(" ")){
                Example e=new Example(word,ss[0]);samples.add(e);
                for(String s:e.features)frequency.put(s,frequency.getOrDefault(s,0)+1);
            }
        }
        for(String s:frequency.keySet())weights.put(s,(s.length()==1?.11:s.length()==2?1.:1.55)*Math.log(1d+samples.size()/(1d+frequency.get(s))));
        for(Example e:samples)e.length=length(e.features);
    }
    static double length(Set<String> g){
        double sum=0;for(String s:g)sum+=weights.getOrDefault(s,s.length()==1?.4:3.);
        return Math.sqrt(Math.max(sum,.001));
    }
    static class Guess {
        String cat,reason; double confidence;
        Guess(String c,String why,double score){cat=c;reason=why;confidence=score;}
        boolean known(){return !cat.equals(UN);}
    }
    static Guess unknown(){return new Guess(UN,"사용처나 구매한 물건을 조금 더 적어 주세요.",0);}
    static Guess classify(String text){
        String t=clean(text).replace("엘지","lg").replace("에스케이","sk").replace("케이티","kt");
        if(t.isEmpty()||generic(t))return unknown();
        if(t.length()>100)t=t.substring(0,100);
        Set<String> f=grams(t);
        double length=length(f),best=0,second=0;
        String cat=UN,why="";
        for(Example e:samples){
            double inner=0;
            for(String atom:e.features)if(f.contains(atom))inner+=weights.get(atom);
            double score=inner/(length*e.length);
            if(t.equals(e.term))score=1.1;
            else if(e.term.length()>=2&&t.contains(e.term)&&!(e.term.equals("cu")&&t.matches(".*[a-z]cu[a-z].*"))){
                score=Math.max(score,.73+Math.min(7,e.term.length())*.036);
            }
            if(score>best){
                if(!cat.equals(e.cat))second=best;
                best=score;cat=e.cat;why=e.term;
            }else if(!cat.equals(e.cat))second=Math.max(second,score);
        }
        if(best<.55 || (best<.95&&best-second<.02))return unknown();
        return new Guess(cat,"‘"+why+"’에 가까운 표현을 찾았어요.",Math.min(1,best));
    }
    // General checkout services have no single durable category.
    static boolean broad(String key){
        return generic(key)||clean(key).matches("(네이버페이|카카오페이|엔페이|쿠팡(?!이츠)|네이버파이낸셜|삼성페이|토스페이|토스페이먼츠|페이코|스마트스토어|11번가|지마켓|g마켓|옥션|인터파크|ssg닷컴|kg이니시스|나이스페이|다날|이니시스).*");
    }
    static Guess suggest(String name,String memo,Map<String,String> labels){
        return suggest(name,memo,labels,null);
    }
    static Guess suggest(String name,String memo,Map<String,String> labels,Semantic engine){
        String key=clean(name),note=clean(memo);
        if(!note.isEmpty()){
            if(labels.containsKey("n/"+note))return new Guess(labels.get("n/"+note),"저장한 구매 내용과 일치해요.",1);
            Guess hint=classify(memo);
            if(engine!=null&&note.length()>=2){
                Semantic.Match model=engine.purchase(memo);
                if(model.usable(false)&&(!hint.known()||hint.cat.equals(model.category)
                        ||model.margin>.038f&&hint.confidence<.90)){
                    return new Guess(model.category,"E5가 메모에서 ‘"+model.example+"’에 가까운 뜻을 찾았어요.",model.score);
                }
                if(!hint.known()){
                    Guess saved=engine.recall(memo,labels);
                    if(saved!=null)return saved;
                }
            }
            if(hint.known())return hint;
        }
        if(broad(key))return unknown();
        if(key.length()>1&&labels.containsKey("m/"+key))return new Guess(labels.get("m/"+key),"같은 사용처에 저장한 분류예요.",1);
        Guess direct=classify(name);
        if(direct.known()||engine==null||key.length()<3)return direct;
        Semantic.Match model=engine.match(name);
        // A final-consonant typo can be recovered when a unique similar dictionary
        // expression and the independent embedding class agree.
        if(key.length()>=3&&model.usable(false)&&model.margin>.018f){
            for(Example e:samples)if(e.cat.equals(model.category)&&e.term.length()==key.length()
                    &&e.term.regionMatches(0,key,0,key.length()-1)){
                int x=e.term.charAt(key.length()-1)-0xac00,y=key.charAt(key.length()-1)-0xac00;
                if(x>=0&&y>=0&&x/28==y/28)
                    return new Guess(e.cat,"E5가 비슷한 단어 ‘"+e.term+"’의 분류를 확인했어요.",model.score);
            }
        }
        if(model.usable(true))return new Guess(model.category,"E5가 사용처를 ‘"+model.example+"’와 연결했어요.",model.score);
        return unknown();
    }

    static final class Query extends Search {}
    static Query query(String raw,LocalDate today,int start,Span current){
        return query(raw,today,start,current,false);
    }
    static Query query(String raw,LocalDate today,int start,Span current,boolean byPayday){
        Query q=new Query();q.namedBudgetMonths=byPayday;
        q.parse(raw,today,start,current);return q;
    }
}
