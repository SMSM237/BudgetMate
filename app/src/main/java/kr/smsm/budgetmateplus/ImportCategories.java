package kr.smsm.budgetmateplus;

import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Same-place corrections are scoped to the chosen file rows or a single budget period.
 * An automatic label can never train the next pass. */
final class ImportCategories {
    static boolean file(Entry e){
        return e.kind==SPEND&&e.peer<=0&&e.signature!=null&&e.signature.startsWith("file:");
    }
    static boolean target(Entry e){
        return file(e)&&!e.confirmed&&(UN.equals(e.category)||e.autoCategory);
    }
    static String key(Entry e){
        if(!file(e))return "";
        String shop=LocalAI.clean(e.name),memo=LocalAI.clean(e.memo);
        if(shop.length()<2||shop.matches("[0-9]+|승인|기타|결제|계좌이체|거래파일|카드내역|카드|은행|가맹점|사용처미상|알수없음"))return "";
        if(LocalAI.broad(shop)&&(memo.length()<2||memo.matches("[0-9]+|기타|일시불|결제|할부|카드결제|승인|체크카드|신용카드|구매|출금|이용|온라인결제|온라인|페이|건별|국내일시불")))return "";
        if(memo.isEmpty()&&!e.memo.trim().isEmpty())return "";
        return shop+"|"+memo;
    }
    // Conflicting choices (e.g. groceries and clothing at the same store)
    // prevent propagation, regardless of transaction order.
    static void put(Map<String,String> rules,String k,String category){
        if(k.isEmpty()||UN.equals(category))return;
        String former=rules.get(k);
        rules.put(k,former==null||former.equals(category)?category:UN);
    }
    static Map<String,String> rules(List<Entry> rows){
        Map<String,String> rules=new HashMap<>();
        for(Entry e:rows){
            if(!e.confirmed||UN.equals(e.category))continue;
            put(rules,key(e),e.category);
        }
        return rules;
    }
    static String match(String k,Map<String,String> rules,Map<String,String> saved){
        if(k.isEmpty())return "";
        String cat=rules.get(k);
        if(cat==null){
            int i=k.indexOf('|');
            String shop=k.substring(0,i),memo=k.substring(i+1);
            if(!memo.isEmpty())cat=saved.get("n/"+memo);
            else cat=saved.get("m/"+shop);
        }
        return cat==null||UN.equals(cat)?"":cat;
    }
    static Map<Long,String> changes(List<Entry> rows,Map<String,String> saved,Entry only){
        Map<String,String> rules=rules(rows);
        String scope=only==null?null:key(only);
        Map<Long,String> changes=new LinkedHashMap<>();
        for(Entry e:rows){
            if(!target(e))continue;
            String k=key(e);
            if(scope!=null&&!scope.equals(k))continue;
            String cat=match(k,rules,saved);
            if(!cat.isEmpty()&&!e.category.equals(cat))changes.put(e.id,cat);
        }
        return changes;
    }
}
