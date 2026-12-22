package kr.smsm.budgetmateplus;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.stream.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Fresh, manually labelled examples, separated from code-regression data.
 * Empty target set means no matching transactions. */
public final class Check {
    static LocalDate today=LocalDate.of(2026,12,9);
    static List<Entry> all=new ArrayList<>();
    static void line(String...fields){System.out.println(String.join("\t",fields));}
    static String search(String raw,Semantic engine){
        LocalAI.Query q=LocalAI.query(raw,today,25,cycle(today,25));
        return q.filter(all,engine).stream().map(e->(int)e.id).sorted().map(String::valueOf).collect(Collectors.joining(","));
    }
    static long sum(String s){
        if(s.isEmpty())return 0;
        return Arrays.stream(s.split(",")).mapToLong(id->all.get(Integer.parseInt(id)-1).amount).sum();
    }
    public static void main(String[] args)throws Exception {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
        Path root=Path.of("build/ml/assets");
        Semantic engine=new Semantic(Pack.map(root.resolve("e5.onnx")),Pack.map(root.resolve("pieces.bin")),Files.newInputStream(root.resolve("examples.vec")));
        for(String[] r:Evaluation.data("check-ledger")){
            Entry e=new Entry();e.id=Integer.parseInt(r[0]);e.name=r[3];e.memo=r[4];e.category=r[5];e.amount=Long.parseLong(r[6]);
            e.at=LocalDateTime.parse("2026-"+r[1]+"T"+r[2]).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            e.kind=e.category.equals("수입")?INCOME:SPEND;e.source=e.kind==INCOME?"우리은행":"현대카드";all.add(e);
        }
        for(String[] r:Evaluation.data("check-queries")){
            String rules=search(r[0],null),neural=search(r[0],engine);
            line("검색",r[0],r[1],rules,neural,won(sum(r[1])),won(sum(neural)));
        }
        for(String[] r:Evaluation.data("check-memos")){
            String rules=LocalAI.suggest("네이버페이",r[1],Map.of(),null).cat;
            LocalAI.Guess neural=LocalAI.suggest("네이버페이",r[1],Map.of(),engine);
            line("분류",r[1],r[0],rules,neural.cat,neural.reason);
        }
    }
}
