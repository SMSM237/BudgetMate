package kr.smsm.budgetmateplus;
import java.util.*;
import java.time.*;
import static kr.smsm.budgetmateplus.Ledger.*;
public class Logic {
    static int n=0,errors=0;
    static void ok(boolean condition,String label){
        n++;if(!condition){errors++;System.out.println("FAIL "+label);}
    }
    static void parse(String title,String body,long amount,int kind,String name,String category){
        NoticeParser.Parsed parsed=NoticeParser.parse(title,body,"금융알림",1234);
        String raw=title+" | "+body;
        if(parsed==null){ok(amount==0,"rejected "+raw);return;}
        Entry e=parsed.entry;String msg=e.name+" "+e.amount+" "+e.kind+" "+e.category;
        ok(amount==e.amount&&kind==e.kind&&(name==null||e.name.equals(name))&&(category==null||category.equals(e.category)),raw+" => "+msg);
    }
    public static void main(String[] args){
        for(int d=1;d<=31;d++)for(long j=LocalDate.of(2024,1,1).toEpochDay();j<=LocalDate.of(2031,12,31).toEpochDay();j++){
            LocalDate date=LocalDate.ofEpochDay(j);
            Span p=cycle(date,d);
            ok(p.has(date)&&p.left(date)>=1&&p.left(date)<=31&&p.days()<=31&&p.days()>=28&&cycle(p.to,d).from.equals(p.to)&&cycle(p.from.minusDays(1),d).to.equals(p.from),"cycle");
        }
        LocalDate now=LocalDate.of(2026,12,20);
        ok(cycle(now,25).left(now)==5&&cycle(now,25).to.equals(LocalDate.of(2026,12,25)),"25th");
        ok(pct(960000,1500000).equals("64%")&&pct(10,100).equals("10%")&&pct(107,100).equals("107%"),"amount");
        parse("삼성카드 승인","5,200원 일시불 12/20 17:42\n모퉁이커피\n누적 120,000원",5200,SPEND,"모퉁이커피","카페");
        parse("신한카드 승인","신한카드(1234)승인 김*수님 12,300원 일시불 12/21 12:30 스타벅스 강남점 누적 234,000원",12300,SPEND,"스타벅스 강남점","카페");
        parse("우리은행","123-***-23 입금 80,000원 김하늘 잔액 2,000,000원",80000,INCOME,"김하늘","수입");
        parse("우리은행","출금 375,000원 삼성카드 대금",375000,MOVE,"카드 대금",null);
        parse("KB국민은행","출금 20,000원 내 계좌로 이체 잔액 111,111원",20000,MOVE,null,null);
        parse("KB국민카드","승인 취소 일시불 7,000원 스타벅스",7000,REFUND,"스타벅스","카페");
        parse("네이버페이","스타벅스에서 5,300원을 결제했어요",5300,SPEND,"스타벅스","카페");
        parse("신한카드","승인 21,000원 네이버페이",21000,SPEND,"네이버페이",UN);
        parse("신한은행 출금 45,000원","한강주유소\n잔액 2,000,000원",45000,SPEND,"한강주유소","교통");
        parse("카카오뱅크","입금 1,234원 김하늘\n잔액 52,000원",1234,INCOME,"김하늘",null);
        parse("신한카드","승인 21,000원 일시불 12/01 13:33\n쿠팡\n누적 21,000원",21000,SPEND,"쿠팡",UN);
        parse("토스","커피빈에서 5000원을 결제했어요",5000,SPEND,"커피빈","카페");
        parse("KB국민카드","김*수님 승인\n가맹점: 이마트24\n금액 12,300원",12300,SPEND,"이마트24","생활");
        parse("토스","홍길동님이 5,000원을 보냈어요",5000,INCOME,null,null);
        parse("카카오뱅크","홍길동님에게 12,345원을 보냈어요",12345,SPEND,null,null);
        parse("신한은행","신한12/20 12:39\n110-***-012345\n출금 15,000원\n잔액 230,000원\nGS25",15000,SPEND,"GS25","생활");
        parse("NH농협","체크승인 3,500원\n컴포즈커피\n잔액 12,900원",3500,SPEND,"컴포즈커피","카페");
        for(String s:new String[]{"[광고] 50,000원 결제하면 5% 적립","신한카드 인증번호 951271 30,000원 결제","승인거절 5,000원","카드 결제 예정 12,345원","잔액 3,000,000원","출금 0원 잔액 400원","송금 요청 2,000원","출금 3,000원/입금 1,000원","신용카드 한도 300,000원","출금계좌 잔액: 250,000원","결제 가능 금액 30,000원","우리은행 입출금 알림 잔액 15,000원","10,000원 결제 시 적립","신한카드 20,000원 결제 예정일 안내","USD 23.99 카드 결제 34,000원","네이버페이 결제 취소 요청 1,000원","결제 15,000원 OTP 123456","50,000원 이상 결제 시 포인트","건강검진 12,000원"})parse("",s,0,0,null,null);
        for(String[] pair:new String[][]{{"고양이 모래 샀어요","반려동물"},{"어제 점심 식사","식비"},{"강아지 사료","반려동물"},{"서울역 KTX","교통"},{"스타벅스","카페"},{"네이버페이",UN},{"쿠팡",UN},{"한강주유소","교통"},{"서울아산병원","건강"},{"ABCXYZ",UN}})ok(pair[1].equals(LocalAI.classify(pair[0]).cat),"guess "+pair[0]+" "+LocalAI.classify(pair[0]).cat);
        for(String[] test:new String[][]{{"이번 주 카페에서 얼마 썼어?","","카페","0"},{"지난주에 네이버페이에서 1만원 이상 결제한 내역","네이버페이","","10000"},{"이번 달에 들어온 돈은?","","","0"},{"스타벅스에서 쓴 돈","스타벅스","","0"},{"어제 점심","점심","","0"},{"오늘 쓴 돈은 얼마야?","","","0"},{"지난달 5만원 이상 지출","","","50000"},{"아직 분류하지 않은 결제는?","","","0"}}){
            LocalAI.Query q=LocalAI.query(test[0],now,1,cycle(now,1));ok(test[1].equals(q.term)&&test[2].equals(q.cat)&&q.min==Long.parseLong(test[3]),"query "+test[0]+" => "+q.term+"/"+q.cat);
        }
        System.out.println(n+" checks, "+errors+" errors");if(errors>0)System.exit(1);
    }
}
