package kr.smsm.budgetmateplus;

import java.time.*;
import java.util.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import static kr.smsm.budgetmateplus.Ledger.*;

/** A preview has no side effects. An unselected row never enters the ledger. */
final class History {
    final Span range;
    final String origin;
    final List<Entry> items=new ArrayList<>();
    int invalid,outside;
    boolean backup;
    String notice="";
    History(Span range,String origin){this.range=range;this.origin=origin;}
    void add(Entry e){
        if(!range.has(e.date()))outside++;
        else items.add(e);
    }
    static final class Row {
        final Entry entry;
        final boolean duplicate;
        final String key;
        boolean selected;String base;
        Row(Entry e,boolean dupe){entry=e;base=e.category;key=ImportCategories.key(e);duplicate=dupe;selected=!dupe&&e.kind!=HOLD;}
    }
    static String fileKey(Entry e,Map<String,Integer> occurrences){
        String canonical=e.at+"|"+e.kind+"|"+e.amount+"|"+LocalAI.norm(e.name)+"|"+LocalAI.norm(e.source);
        int i=occurrences.getOrDefault(canonical,0)+1;
        occurrences.put(canonical,i);
        try{
            byte[] hash=MessageDigest.getInstance("SHA-256").digest((canonical+"|"+i).getBytes(StandardCharsets.UTF_8));
            return "file:"+Base64.getEncoder().encodeToString(hash);
        }catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    static final class Index {
        final Map<String,List<Entry>> amounts=new HashMap<>();
        final Set<String> exact=new HashSet<>();
        Index(List<Entry> entries){for(Entry e:entries)add(e);}
        private String key(Entry e){return e.date()+"|"+e.amount;}
        private String signature(Entry e){return e.signature.startsWith("file:")?e.signature:e.signature+"|"+e.at;}
        void add(Entry e){
            if(!e.signature.isEmpty())exact.add(signature(e));
            amounts.computeIfAbsent(key(e),k->new ArrayList<>()).add(e);
        }
        boolean already(Entry e){return !e.signature.isEmpty()&&exact.contains(signature(e));}
        boolean possible(Entry e){
            for(Entry prev:amounts.getOrDefault(key(e),Collections.emptyList())){
                if(Objects.equals(prev.pkg,e.pkg)&&e.differentCard(prev))continue;
                // A bank deposit or withdrawal can have been marked as savings since the last import.
                boolean savings=prev.kind==SAVING||e.kind==SAVING;
                if(!savings&&prev.kind!=e.kind&&prev.kind!=HOLD&&e.kind!=HOLD)continue;
                if(Math.abs(prev.at-e.at)<=120000||prev.time().equals(LocalTime.MIDNIGHT)
                      ||e.time().equals(LocalTime.MIDNIGHT)||LocalAI.clean(prev.name).equals(LocalAI.clean(e.name)))return true;
            }
            return false;
        }
    }
    static final class Plan {
        final History data;
        final List<Row> rows=new ArrayList<>();
        final Set<Long> reviewedIds=new HashSet<>();
        final Map<Long,Entry> cardDetails=new LinkedHashMap<>();
        int known,possible;
        Plan(History data,List<Entry> existing){
            this.data=data;
            Index index=new Index(existing);
            Map<String,Entry> previous=new HashMap<>();
            for(Entry e:existing){
                reviewedIds.add(e.id);
                if(!e.signature.isEmpty()&&e.cardTail.isEmpty()&&CardLinks.eligible(e))
                    previous.put(index.signature(e),e);
            }
            for(Entry e:data.items){
                if(index.already(e)){
                    Entry saved=previous.get(index.signature(e));
                    if(saved!=null&&CardLinks.recoverable(saved,e))cardDetails.put(saved.id,e);
                    known++;continue;
                }
                Row row=new Row(e,index.possible(e));
                if(row.duplicate)possible++;
                rows.add(row);index.add(e);
            }
            rows.sort((a,b)->Long.compare(b.entry.at,a.entry.at));
        }
        int refresh(Map<String,String> saved){
            Map<String,String> rules=new HashMap<>();
            for(Row row:rows)if(row.selected&&row.entry.confirmed)ImportCategories.put(rules,row.key,row.entry.category);
            int n=0;
            for(Row row:rows){
                Entry e=row.entry;
                if(!ImportCategories.target(e))continue;
                String result=row.selected?ImportCategories.match(row.key,rules,saved):"";
                String next=result.isEmpty()?row.base:result;
                if(!e.category.equals(next)){e.category=next;e.autoCategory=true;n++;}
            }
            return n;
        }
        List<Entry> chosen(){
            List<Entry> wanted=new ArrayList<>();
            for(Row r:rows)if(r.selected)wanted.add(r.entry);
            return wanted;
        }
    }
}
