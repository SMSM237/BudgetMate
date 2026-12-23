package kr.smsm.budgetmateplus;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Source is editable. Matching always uses the original notification channel,
 * card suffix and (when present) the independently detected issuer. */
final class CardLinks {
    static final String SMS="local.sms",FILE="@file",LOCAL="@entry";
    static void create(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS tx_card(tx_id INTEGER PRIMARY KEY,tail TEXT NOT NULL,issuer TEXT NOT NULL,pinned INTEGER NOT NULL,auto_bill INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS by_card_tail ON tx_card(tail)");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS forget_card AFTER DELETE ON tx BEGIN DELETE FROM tx_card WHERE tx_id=OLD.id; END");
        db.execSQL("CREATE TABLE IF NOT EXISTS issuer_rule(scope TEXT PRIMARY KEY,name TEXT NOT NULL,issuer TEXT NOT NULL)");
    }
    static boolean validName(String s){
        return s!=null&&s.length()<=44&&!Billing.key(s).isEmpty()&&!s.matches("(?s).*\\p{Cntrl}.*")&&
            !s.replaceAll("[^0-9]","").matches("[0-9]{7,}")&&!s.matches("[0-9 *-]+|직접 입력|카드 내역|카드|현금|거래 파일|문자");
    }
    static boolean validTail(String tail){return CardHint.valid(tail);}
    static String origin(Entry e){
        if(e.signature!=null&&e.signature.startsWith("file:"))return FILE;
        if(e.pkg==null||e.pkg.isEmpty())return LOCAL;
        return channel(e.pkg);
    }
    static boolean eligible(Entry e){
        if(e.signature==null||e.peer>0||e.kind!=SPEND&&e.kind!=REFUND&&e.kind!=HOLD)return false;
        if(e.signature.startsWith("file:")||e.pkg==null||e.pkg.isEmpty())return validTail(e.cardTail);
        return e.pkg.matches("[a-zA-Z0-9_.]{1,255}");
    }
    static String channel(String pkg){
        return pkg.equals("local.mms")||pkg.equals("local.paste")?SMS:pkg;
    }
    static String scope(Entry e){
        return eligible(e)&&validTail(e.cardTail)?origin(e)+"/"+e.cardTail:"";
    }
    static final class Rule {
        final String scope,name,issuer;
        Rule(String scope,String name,String issuer){
            int slash=scope.indexOf('/');
            if(slash<1||!scope.substring(0,slash).matches("[a-zA-Z0-9_.]{1,255}|@file|@entry")||
               !validTail(scope.substring(slash+1))||!validName(name)||
               !(issuer.isEmpty()||validName(issuer)))throw new IllegalArgumentException("issuer rule");
            this.scope=scope;this.name=name;this.issuer=issuer;
        }
        Rule(Entry e){this(scope(e),e.source.trim(),e.issuerHint);}
        String channel(){return scope.substring(0,scope.indexOf('/'));}
        String tail(){return scope.substring(scope.indexOf('/')+1);}
        boolean matches(Entry e){
            if(e.issuerPinned||!scope.equals(scope(e)))return false;
            return acceptsIssuer(e.issuerHint);
        }
        boolean acceptsIssuer(String hint){
            return hint.isEmpty()||Billing.key(hint).equals(Billing.key(issuer.isEmpty()?name:issuer));
        }
        void put(SQLiteDatabase db){
            ContentValues v=new ContentValues();v.put("scope",scope);v.put("name",name);v.put("issuer",issuer);
            if(db.insertWithOnConflict("issuer_rule",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new IllegalStateException();
        }
    }
    static Map<String,Rule> rules(Book book){
        Map<String,Rule> rules=new LinkedHashMap<>();
        try(Cursor c=book.getReadableDatabase().rawQuery("SELECT scope,name,issuer FROM issuer_rule ORDER BY name,scope",null)){
            while(c.moveToNext()){
                Rule r=new Rule(c.getString(0),c.getString(1),c.getString(2));rules.put(r.scope,r);
            }
        }
        return rules;
    }
    static void remove(Book book,Rule rule){
        book.getWritableDatabase().delete("issuer_rule","scope=? AND name=? AND issuer=?",new String[]{rule.scope,rule.name,rule.issuer});
    }
    static void write(SQLiteDatabase db,Entry e){
        if(!eligible(e)||e.cardTail.isEmpty()&&e.issuerHint.isEmpty()&&!e.issuerPinned&&!e.autoBill){
            if(e.id>0)db.delete("tx_card","tx_id=?",new String[]{""+e.id});
            return;
        }
        if(!e.cardTail.isEmpty()&&!validTail(e.cardTail))throw new IllegalArgumentException("suffix");
        ContentValues v=new ContentValues();
        v.put("tx_id",e.id);v.put("tail",e.cardTail);v.put("issuer",e.issuerHint);
        v.put("pinned",e.issuerPinned?1:0);v.put("auto_bill",e.autoBill?1:0);
        if(db.insertWithOnConflict("tx_card",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new IllegalStateException();
    }
    // Run in the upgrade/restore transaction. Only enrich missing metadata.
    // Read in bounded pages and close the cursor before touching the joined table.
    static void backfill(SQLiteDatabase db){
        long last=0;
        while(true){
            List<Entry> found=new ArrayList<>();
            int seen=0;
            try(Cursor c=db.rawQuery("SELECT id,kind,title,source,pkg,signature,issuer,pinned,auto_bill FROM tx "+
                    "LEFT JOIN tx_card ON id=tx_id WHERE id>? AND peer<=0 AND kind IN (0,3,4) "+
                    "AND (tail IS NULL OR tail='') AND (title GLOB '*[0-9]*' OR source GLOB '*[0-9]*') "+
                    "ORDER BY id LIMIT 256",new String[]{""+last})){
                while(c.moveToNext()){
                    seen++;last=c.getLong(0);
                    Entry e=new Entry();e.id=last;e.kind=c.getInt(1);e.name=c.getString(2);e.source=c.getString(3);
                    e.pkg=c.getString(4);e.signature=c.getString(5);
                    if(!c.isNull(6))e.issuerHint=c.getString(6);
                    e.issuerPinned=c.getInt(7)!=0;e.autoBill=c.getInt(8)!=0;
                    CardHint.fromFields(e);
                    if(!e.cardTail.isEmpty()&&eligible(e))found.add(e);
                }
            }
            for(Entry e:found)write(db,e);
            if(seen<256)return;
        }
    }
    static void assign(Entry e,String name,Map<String,Billing.Card> cards){
        e.source=name;
        // Never recalculate a manual first bill, a user's schedule or a prepayment.
        if(e.kind!=SPEND||e.firstBill!=0||!e.advances.isEmpty()||Billing.assigned(e)&&!e.autoBill)return;
        Billing.Card card=cards.get(Billing.key(name));
        if(card!=null){card.use(e);e.autoBill=true;}
        else if(e.autoBill){e.payDay=e.closeDay=0;e.autoBill=false;}
    }
    static void prepare(Entry e,Map<String,Rule> rules,Map<String,Billing.Card> cards){
        Rule rule=rules.get(scope(e));
        if(rule!=null&&rule.matches(e))assign(e,rule.name,cards);
        boolean unassigned=!Billing.assigned(e);
        Billing.defaults(e,cards);
        if(unassigned&&Billing.assigned(e)&&eligible(e)&&!e.cardTail.isEmpty())e.autoBill=true;
    }
    // Count by issuer for the preview. Do not decode the whole transaction
    // history every time the user types one more letter into the source field.
    static final class Matches {
        final String where;
        final String[] args;
        final Rule rule;
        Matches(Entry seed,Rule rule){
            this.rule=rule;
            String channel=rule.channel();
            String filter;boolean byPackage=false;
            switch(channel){
                case FILE:filter="signature LIKE 'file:%'";break;
                case LOCAL:filter="signature NOT LIKE 'file:%' AND COALESCE(pkg,'')=''";break;
                case SMS:filter="signature NOT LIKE 'file:%' AND pkg IN ('local.sms','local.mms','local.paste')";break;
                default:filter="signature NOT LIKE 'file:%' AND pkg=?";byPackage=true;
            }
            where="id<>? AND tail=? AND pinned=0 AND peer<=0 AND kind IN (0,3,4) AND "+filter;
            args=byPackage?new String[]{""+seed.id,rule.tail(),channel}:new String[]{""+seed.id,rule.tail()};
        }
        int count(Book book){
            int n=0;
            try(Cursor c=book.getReadableDatabase().rawQuery("SELECT issuer,COUNT(*) FROM tx_card JOIN tx ON id=tx_id WHERE "+where+" GROUP BY issuer",args)){
                while(c.moveToNext())if(rule.acceptsIssuer(c.getString(0)))n+=c.getInt(1);
            }
            return n;
        }
        List<Entry> rows(Book book){
            List<Entry> others=book.read(where,args);others.removeIf(e->!rule.matches(e));return others;
        }
    }
    private static void update(SQLiteDatabase db,Entry e){
        ContentValues v=new ContentValues();v.put("source",e.source);v.put("pay_day",e.payDay);v.put("close_day",e.closeDay);
        if(db.update("tx",v,"id=?",new String[]{""+e.id})!=1)throw new IllegalStateException();
        write(db,e);
    }
    // Must be called inside the same transaction that saves the edited purchase.
    static int link(Book book,Entry seed){
        SQLiteDatabase db=book.getWritableDatabase();
        Rule rule=new Rule(seed);rule.put(db);
        Map<String,Billing.Card> cards=book.cards();
        List<Entry> rows=new Matches(seed,rule).rows(book);
        for(Entry row:rows){
            assign(row,rule.name,cards);
            update(db,row);
        }
        return rows.size();
    }
    private static boolean unmarkedMatch(Entry seed,Entry row){
        if(row.id==seed.id||row.issuerPinned||row.peer>0||!row.cardTail.isEmpty()||
           row.kind!=SPEND&&row.kind!=REFUND||!origin(seed).equals(origin(row))||!eligible(row))return false;
        String issuer=seed.issuerHint.isEmpty()?seed.source:seed.issuerHint;
        return row.issuerHint.isEmpty()||Billing.key(row.issuerHint).equals(Billing.key(issuer));
    }
    static List<Entry> unmarked(Book book,Entry seed,Span span){
        if(FILE.equals(origin(seed))||LOCAL.equals(origin(seed)))return Collections.emptyList();
        List<Entry> rows=book.read("stamp>=? AND stamp<? AND kind IN (0,3) AND peer<=0 AND (tail IS NULL OR tail='')",
            new String[]{""+epoch(span.from),""+epoch(span.to)});
        rows.removeIf(e->!unmarkedMatch(seed,e));return rows;
    }
    // Recheck against the live rows inside the same write transaction. Missing
    // identifiers never participate in automatic matching.
    static int includeSelected(Book book,Entry seed,Set<Long> ids,boolean link){
        if(ids.isEmpty()||!eligible(seed)||!validName(seed.source)||!link&&!seed.cardTail.isEmpty())return 0;
        SQLiteDatabase db=book.getWritableDatabase();
        Map<String,Billing.Card> cards=book.cards();int n=0;
        Span span=cycle(seed.date(),book.prefs.getInt("start",1));
        for(Entry row:unmarked(book,seed,span)){
            if(!ids.contains(row.id))continue;
            row.cardTail=seed.cardTail;row.issuerPinned=!link;
            assign(row,seed.source,cards);update(db,row);n++;
        }
        return n;
    }
    static boolean recoverable(Entry saved,Entry item){
        return eligible(saved)&&eligible(item)&&saved.cardTail.isEmpty()&&validTail(item.cardTail)&&
            !saved.signature.isEmpty()&&saved.signature.equals(item.signature)&&saved.at==item.at&&saved.amount==item.amount&&
            saved.pkg.equals(item.pkg)&&(saved.kind==item.kind||saved.kind==HOLD);
    }
    // A scan is read-only. Enrich exact previous imports only after a separate user action.
    static int recover(Book book,Map<Long,Entry> matches){
        SQLiteDatabase db=book.getWritableDatabase();db.beginTransaction();
        try{
            Map<String,Rule> rules=rules(book);Map<String,Billing.Card> cards=book.cards();
            int n=0;
            for(Map.Entry<Long,Entry> pair:matches.entrySet()){
                Entry row=book.find(pair.getKey()),sample=pair.getValue();
                if(row==null||!recoverable(row,sample))continue;
                row.cardTail=sample.cardTail;row.issuerHint=sample.issuerHint;
                if(row.confirmed&&!Billing.key(row.source).equals(Billing.key(sample.source)))row.issuerPinned=true;
                Rule rule=rules.get(scope(row));
                if(rule!=null&&rule.matches(row))assign(row,rule.name,cards);
                update(db,row);n++;
            }
            db.setTransactionSuccessful();return n;
        }finally{db.endTransaction();}
    }
}
