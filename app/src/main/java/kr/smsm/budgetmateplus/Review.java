package kr.smsm.budgetmateplus;

import android.content.ContentValues;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Work with the original approval once, never with each projected installment. */
final class Review {
    static final int ISSUER=0,CATEGORY=1,BOTH=2,ALL=3;
    static final int SET_CATEGORY=0,SET_ISSUER=1,APPLY_RULES=2;
    static final class Item {
        final Entry row;
        final boolean needsIssuer,needsCategory;
        final String channel,suggested;
        Item(Entry e,Map<String,CardLinks.Rule> rules,Map<String,Billing.Card> cards){
            row=e;
            needsCategory=e.category==null||e.category.isEmpty()||UN.equals(e.category);
            String origin=CardLinks.origin(e);
            channel=origin.equals(CardLinks.SMS)?"문자":origin.equals(CardLinks.FILE)?"거래 파일":
                origin.equals(CardLinks.LOCAL)?"직접 입력":"앱 알림";
            CardLinks.Rule rule=CardLinks.resolve(e,rules);
            needsIssuer=missing(e,rule,cards);
            suggested=needsIssuer&&rule!=null?rule.name:"";
        }
        boolean matches(int filter){
            switch(filter){
                case ISSUER:return needsIssuer;
                case CATEGORY:return needsCategory;
                case BOTH:return needsIssuer&&needsCategory;
                default:return true;
            }
        }
    }
    private static boolean missing(Entry e,CardLinks.Rule rule,Map<String,Billing.Card> cards){
        if(e.cardState==CARD_SET||e.issuerPinned)return false;
        String key=Billing.key(e.source);
        if(cards.containsKey(key)||rule!=null&&Billing.key(rule.name).equals(key))return false;
        if(!e.issuerHint.isEmpty()&&Billing.key(e.issuerHint).equals(key))return false;
        if(!CardHint.issuer(e.source,e.source).isEmpty())return false;
        // Old versions did not retain a payment type when there was no suffix.
        // Do not require a category or a particular merchant to find a card.
        return e.cardState==CARD_PENDING||!e.cardTail.isEmpty()||!e.issuerHint.isEmpty()||
            e.months>1||e.months==0||Billing.active(e)||e.source.matches("카드|신용카드|체크카드|카드 내역|카드 결제|간편결제")||
            e.name.equals("카드 결제")||e.name.equals("카드 승인");
    }
    static List<Item> load(Book book,Span period){
        String where="kind IN (0,3,4) AND peer<=0";
        String[] args=null;
        if(period!=null){
            where+=" AND stamp>=? AND stamp<?";args=new String[]{""+epoch(period.from),""+epoch(period.to)};
        }
        Map<String,CardLinks.Rule> rules=CardLinks.rules(book);
        Map<String,Billing.Card> cards=book.cards();
        List<Item> out=new ArrayList<>();
        for(Entry e:book.read(where,args))out.add(new Item(e,rules,cards));
        return out;
    }
    static final class Changed extends RuntimeException {}
    private static boolean unchanged(Entry old,Entry now){
        return old.at==now.at&&old.kind==now.kind&&old.amount==now.amount&&old.peer==now.peer&&
            old.signature.equals(now.signature)&&old.name.equals(now.name)&&old.category.equals(now.category)&&
            old.source.equals(now.source)&&old.pkg.equals(now.pkg)&&old.cardTail.equals(now.cardTail)&&
            old.issuerHint.equals(now.issuerHint)&&old.issuerPinned==now.issuerPinned&&old.cardState==now.cardState;
    }
    // Re-read the selected IDs inside one transaction. An unrelated incoming
    // notification cannot join the selection while a confirmation is open.
    static int apply(Book book,List<Item> selected,int action,String value){
        if(selected.isEmpty())return 0;
        if(action==SET_CATEGORY&&!Arrays.asList(CATS).contains(value)||
           action==SET_ISSUER&&!CardLinks.validName(value)||action<SET_CATEGORY||action>APPLY_RULES)
            throw new IllegalArgumentException();
        Map<Long,Item> originals=new LinkedHashMap<>();
        for(Item i:selected)originals.put(i.row.id,i);
        List<Long> ids=new ArrayList<>(originals.keySet());
        SQLiteDatabase db=book.getWritableDatabase();db.beginTransaction();
        try{
            Map<String,Billing.Card> cards=book.cards();
            Map<String,CardLinks.Rule> rules=CardLinks.rules(book);
            int n=0;
            for(int offset=0;offset<ids.size();offset+=300){
                List<Long> part=ids.subList(offset,Math.min(ids.size(),offset+300));
                String[] args=new String[part.size()];
                for(int i=0;i<part.size();i++)args[i]=""+part.get(i);
                String marks=String.join(",",Collections.nCopies(args.length,"?"));
                for(Entry row:book.read("id IN ("+marks+") AND kind IN (0,3,4) AND peer<=0",args)){
                    Item before=originals.get(row.id);
                    if(before==null||!unchanged(before.row,row))throw new Changed();
                    if(action==SET_CATEGORY){
                        ContentValues v=new ContentValues();
                        v.put("category",value);v.put("confirmed",1);v.put("auto_category",0);
                        if(db.update("tx",v,"id=?",new String[]{""+row.id})!=1)throw new Changed();
                    }else{
                        String name=value;
                        if(action==APPLY_RULES){
                            name=new Item(row,rules,cards).suggested;
                            if(name.isEmpty()||!before.suggested.equals(name))throw new Changed();
                        }
                        row.issuerPinned=action==SET_ISSUER;
                        CardLinks.assign(row,name,cards);
                        CardLinks.update(db,row);
                    }
                    n++;
                }
            }
            if(n!=ids.size())throw new Changed();
            db.setTransactionSuccessful();return n;
        }finally{db.endTransaction();}
    }
}
