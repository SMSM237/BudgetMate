package kr.smsm.budgetmateplus;
import java.time.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import static kr.smsm.budgetmateplus.Ledger.*;
public class Evaluation {
 static Semantic engine;
 static final LocalDate today=LocalDate.of(2026,12,20);
 static final Map<Integer,Entry> rows=new TreeMap<>();
 static List<String[]> data(String s) throws Exception{
   return Files.readAllLines(Path.of("tests/cases/"+s+".txt")).stream().map(l->l.split("[|]",-1)).collect(Collectors.toList());
 }
 static void print(Object... cells){
   System.out.println(Arrays.stream(cells).map(Object::toString).collect(Collectors.joining("\t")));
 }
 static void test(String group,String name,String note,String expected,Map<String,String> memory) {
   var guess=LocalAI.suggest(name,note,memory,engine);
   String value=LocalAI.clean(note.isEmpty()?name:note);
   String direct=LocalAI.samples.stream().map(e->e.term).filter(t->t.length()>=2&&value.contains(t))
      .distinct().collect(Collectors.joining(", "));
   print("C",group,name,note,expected,guess.cat,direct,guess.reason,guess.cat.equals(expected));
 }
 static String ids(Set<Integer> r) {
   return r.stream().map(Object::toString).collect(Collectors.joining(", "));
 }
 public static void main(String[] args)throws Exception {
   Path root=Path.of("build/ml/assets");
   if(!Arrays.asList(args).contains("rules"))engine=new Semantic(Pack.map(root.resolve("e5.onnx")),Pack.map(root.resolve("pieces.bin")),Files.newInputStream(root.resolve("examples.vec")));
   TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
   print("A",LocalAI.CORPUS.length,LocalAI.samples.size(),LocalAI.samples.stream().map(e->e.term).distinct().count());
   for(String[] r:data("classify")){
     test("사용처",r[1],"",r[0],Map.of());
     test("직접 메모","네이버페이",r[2],r[0],Map.of());
     test("철자 변형",r[3],"",r[0],Map.of());
     test("간접 메모","네이버페이",r[4],r[0],Map.of());
   }
   if(!Arrays.asList(args).contains("old"))for(String[] row:data("novel"))test("새 메모","네이버페이",row[1],row[0],Map.of());
   for(String key:List.of("네이버페이","쿠팡","토스페이","카카오페이","페이코","제이원플러스"))test("보류",key,"",UN,Map.of());
   Map<String,String> labels=Map.of("n/"+LocalAI.clean("냥이 화장실에 깔 벤토나이트"),"반려동물");
   for(String note:List.of("냥이 화장실에 깔 벤토나이트","냥이 화장실에 깔 벤토나이트 2개","냥이 배변용 벤토나이트"))test("저장 메모","네이버페이",note,"반려동물",labels);
   for(String[] r:data("ledger")){
      Entry e=new Entry(); e.id=Integer.parseInt(r[0]);
      e.at=LocalDateTime.parse("2026-"+r[1]+"T"+r[2]).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
      e.name=r[3];e.memo=r[4];e.category=r[5];e.amount=Long.parseLong(r[6]);
      e.kind=e.category.equals("수입")?INCOME:SPEND;e.source=e.kind==INCOME?"신한은행":"신한카드";
      rows.put((int)e.id,e);
   }
   List<String[]> tests=data("queries");
   if(!Arrays.asList(args).contains("old"))tests.addAll(data("novelqueries"));
   for(String[] r:tests){
     LocalAI.Query q=LocalAI.query(r[1],today,1,cycle(today,1));
     List<Entry> hits=q.filter(q.span.select(new ArrayList<>(rows.values())),engine);
     Summary s=new Summary(hits);
     long sum=0;for(Entry t:hits)sum+=t.amount;
     if(!q.pending&&(q.kind==SPEND||q.kind==-1&&s.count>0))sum=s.spent;
     if(q.kind==-1&&s.count==0&&s.income>0&&!q.pending)sum=s.income;
     if(q.kind==-1&&s.count>0&&s.income>0)sum=-1;
     Set<Integer> actual=hits.stream().map(e->(int)e.id).collect(Collectors.toCollection(TreeSet::new));
     Set<Integer> want=Arrays.stream(r[2].split(",")).map(Integer::valueOf).collect(Collectors.toCollection(TreeSet::new));
     long expected=want.stream().mapToLong(i->rows.get(i).amount).sum();
     print("Q",r[0],r[1],ids(want),ids(actual),won(expected),won(sum),q.summary(),actual.equals(want)&&sum==expected);
   }
 }
}
