package kr.smsm.budgetmateplus;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.*;
import java.time.LocalDate;
import java.time.YearMonth;
import static kr.smsm.budgetmateplus.Ledger.*;

final class Book extends SQLiteOpenHelper {
    static volatile Book single;
    static synchronized Book open(Context c){
        if(single==null){
            Book opened=new Book(c.getApplicationContext());
            opened.getWritableDatabase(); // Replay an interrupted settings restore before the first read.
            single=opened;
        }
        return single;
    }
    final SharedPreferences prefs;
    @Override public void onOpen(SQLiteDatabase db){super.onOpen(db);LedgerBackup.finishPending(db,prefs);}
    Book(Context c){super(c,"budget.db",null,10);prefs=MoneyListener.prefs(c);setWriteAheadLoggingEnabled(true);}
    static void addBilling(SQLiteDatabase db){
        db.execSQL("CREATE TABLE card_schedule(normalized TEXT PRIMARY KEY,name TEXT NOT NULL,pay_day INTEGER NOT NULL,close_day INTEGER NOT NULL)");
        for(String field:new String[]{"pay_day","close_day","first_bill","discount_type","discount_value","discount_cap"})
            db.execSQL("ALTER TABLE tx ADD COLUMN "+field+" INTEGER NOT NULL DEFAULT 0");
    }
    private static void addBudgetIncome(SQLiteDatabase db){
        db.execSQL("ALTER TABLE tx ADD COLUMN budget_income INTEGER NOT NULL DEFAULT 0");
    }
    private static void addIncreases(SQLiteDatabase db){
        db.execSQL("CREATE TABLE budget_increase(day INTEGER PRIMARY KEY,amount INTEGER NOT NULL CHECK(amount>0))");
    }
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE tx(id INTEGER PRIMARY KEY, stamp INTEGER NOT NULL, amount INTEGER NOT NULL, kind INTEGER NOT NULL, title TEXT NOT NULL, source TEXT, category TEXT, memo TEXT, pkg TEXT, signature TEXT, confirmed INTEGER NOT NULL DEFAULT 0, months INTEGER NOT NULL DEFAULT 1, first_part INTEGER NOT NULL DEFAULT 1, annual_bp INTEGER NOT NULL DEFAULT 0, peer INTEGER NOT NULL DEFAULT 0, auto_category INTEGER NOT NULL DEFAULT 0, advances TEXT NOT NULL DEFAULT '')");
        addBilling(db);
        addBudgetIncome(db);
        db.execSQL("CREATE INDEX chronology ON tx(stamp DESC)");
        db.execSQL("CREATE TABLE labels(token TEXT PRIMARY KEY,category TEXT)");
        db.execSQL("CREATE TABLE budget(period TEXT PRIMARY KEY,amount INTEGER)");
        addIncreases(db);
        CardLinks.create(db);
    }
    @Override public void onUpgrade(SQLiteDatabase db,int old,int target){
        if(old==1)db.execSQL("ALTER TABLE tx ADD COLUMN months INTEGER NOT NULL DEFAULT 1");
        if(old<3&&target>=3){
            db.execSQL("ALTER TABLE tx ADD COLUMN first_part INTEGER NOT NULL DEFAULT 1");
            db.execSQL("ALTER TABLE tx ADD COLUMN annual_bp INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE tx ADD COLUMN peer INTEGER NOT NULL DEFAULT 0");
        }
        if(old<4&&target>=4){
            db.execSQL("ALTER TABLE tx ADD COLUMN auto_category INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE tx ADD COLUMN advances TEXT NOT NULL DEFAULT ''");
        }
        if(old<5&&target>=5)addBilling(db);
        if(old<6&&target>=6)addBudgetIncome(db);
        if(old<7&&target>=7)addIncreases(db);
        if(old<8&&target>=8)CardLinks.create(db);
        if(old<10&&target>=10){
            try(Cursor c=db.rawQuery("SELECT * FROM tx_card LIMIT 0",null)){
                if(c.getColumnIndex("card_state")<0)db.execSQL("ALTER TABLE tx_card ADD COLUMN card_state INTEGER NOT NULL DEFAULT 0");
            }
        }
        if(old<9&&target>=9)CardLinks.backfill(db);
        if(old<10&&target>=10)CardLinks.repairLegacyPins(db);
    }
    Map<String,Billing.Card> cards(){
        Map<String,Billing.Card> out=new LinkedHashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT normalized,name,pay_day,close_day FROM card_schedule ORDER BY pay_day,name",null)){
            while(c.moveToNext())out.put(c.getString(0),new Billing.Card(c.getString(1),c.getInt(2),c.getInt(3)));
        }
        return out;
    }
    void removeCard(String name){
        String key=Billing.key(name);
        getWritableDatabase().delete("card_schedule","normalized=?",new String[]{key});
    }
    List<Entry> matching(Billing.Card card,Span span){
        List<Entry> rows=new ArrayList<>();String key=Billing.key(card.name);
        for(Entry t:raw(span))if(t.kind==SPEND&&t.peer<=0&&t.advances.isEmpty()&&t.firstBill==0&&
            Billing.key(t.source).equals(key)&&(t.payDay!=card.day||t.closeDay!=card.close))rows.add(t);
        return rows;
    }
    int saveCard(Billing.Card card,Span apply){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            ContentValues row=new ContentValues();row.put("name",card.name);row.put("normalized",Billing.key(card.name));
            row.put("pay_day",card.day);row.put("close_day",card.close);
            if(db.insertWithOnConflict("card_schedule",null,row,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new SQLiteException();
            int n=0;
            if(apply!=null){
                row.remove("name");row.remove("normalized");
                for(Entry e:matching(card,apply)){
                    n+=db.update("tx",row,"id=?",new String[]{""+e.id});
                    if(e.autoBill){e.autoBill=false;CardLinks.write(db,e);}
                }
            }
            db.setTransactionSuccessful();return n;
        }finally{db.endTransaction();}
    }
    long limit(Span span){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT amount FROM budget WHERE period<=? ORDER BY period DESC LIMIT 1",new String[]{span.monthKey()})){
            return c.moveToFirst()?c.getLong(0):0;
        }
    }
    void setLimit(Span span,long amount){
        ContentValues v=new ContentValues();v.put("period",span.monthKey());v.put("amount",amount);
        if(getWritableDatabase().insertWithOnConflict("budget",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new SQLiteException();
    }
    // Only the recurring limit uses carry-forward. A dated increase belongs
    // to exactly one cycle, including after changing the monthly start day.
    private String[] increaseDays(Span span){
        return new String[]{""+span.from.toEpochDay(),""+span.to.toEpochDay()};
    }
    long increase(Span span){
        try(Cursor c=getReadableDatabase().rawQuery(
                "SELECT COALESCE(SUM(amount),0) FROM budget_increase WHERE day>=? AND day<?",increaseDays(span))){
            c.moveToFirst();return c.getLong(0);
        }
    }
    long allowance(Span span){return limit(span)+increase(span);}
    // Save only edited components. Saving an increase must never create a
    // recurring budget override for this or any later month.
    void saveBudget(Span span,LocalDate today,long base,long once){
        if(base<0||base>MAX||once<0||once>MAX||!span.to.isAfter(span.from))throw new IllegalArgumentException("budget amount");
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            if(base!=limit(span)){
                if(base==0)throw new IllegalArgumentException("base budget");
                setLimit(span,base);
            }
            if(once!=increase(span)){
                db.delete("budget_increase","day>=? AND day<?",increaseDays(span));
                if(once>0){
                    ContentValues row=new ContentValues();
                    row.put("day",(span.has(today)?today:span.from).toEpochDay());row.put("amount",once);
                    db.insertOrThrow("budget_increase",null,row);
                }
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    void moveActiveLimit(Span old,Span next) {
        if(old.monthKey().equals(next.monthKey()))return;
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            long previous=limit(old);
            if(previous>0){
                setLimit(next,previous);
                if(next.from.isBefore(old.from))db.delete("budget","period=?",new String[]{old.monthKey()});
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    Map<String,String> labels(){
        Map<String,String> out=new HashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT token,category FROM labels",null)){
            while(c.moveToNext())out.put(c.getString(0),c.getString(1));
        }
        return out;
    }
    private void remember(String key,String category){
        ContentValues v=new ContentValues();v.put("token",key);v.put("category",category);
        getWritableDatabase().insertWithOnConflict("labels",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    void clearLabels(){getWritableDatabase().delete("labels",null,null);}
    List<Entry> query(long low,long high){
        return read("stamp>=? AND stamp<?",new String[]{""+low,""+high});
    }
    List<Entry> read(String where,String[] args){
        List<Entry> list=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT tx.*,tail,issuer,pinned,auto_bill,card_state FROM tx LEFT JOIN tx_card ON tx_card.tx_id=tx.id WHERE "+where+" ORDER BY stamp DESC,id DESC",args)){
            while(c.moveToNext()){
                Entry t=new Entry();
                t.id=c.getLong(0);t.at=c.getLong(1);t.amount=c.getLong(2);t.kind=c.getInt(3);
                t.name=c.getString(4);t.source=c.isNull(5)?"":c.getString(5);t.category=c.isNull(6)?UN:c.getString(6);
                t.memo=c.isNull(7)?"":c.getString(7);t.pkg=c.isNull(8)?"":c.getString(8);t.signature=c.isNull(9)?"":c.getString(9);t.confirmed=c.getInt(10)==1;t.months=c.getInt(11);t.first=c.getInt(12);t.rate=c.getInt(13);t.peer=c.getLong(14);
                t.autoCategory=c.getInt(15)!=0;t.advances=Repayments.decode(c.getString(16));
                t.payDay=c.getInt(17);t.closeDay=c.getInt(18);t.firstBill=c.getLong(19);t.discountType=c.getInt(20);
                t.discountValue=c.getLong(21);t.discountCap=c.getLong(22);t.keepBilling=true;
                t.addToBudget=c.getInt(23)!=0;
                if(!c.isNull(24)){
                    t.cardTail=c.getString(24);t.issuerHint=c.getString(25);
                    t.issuerPinned=c.getInt(26)!=0;t.autoBill=c.getInt(27)!=0;t.cardState=c.getInt(28);
                }
                list.add(t);
            }
        }
        return list;
    }
    List<Entry> raw(Span s){return query(epoch(s.from),epoch(s.to));}
    List<Entry> window(Span s){return window(s,prefs.getInt("start",1),cardBudget());}
    private List<Entry> window(Span s,int start,CardBudget rule){
        // Bills early next month can include purchases or voids recorded
        // after the end of this budget. Projection filters cash by its own date.
        LocalDate end=s.to;
        if(rule.enabled()){
            LocalDate until=rule.billsFor(cycle(s.to.minusDays(1),start)).to;
            if(until.isAfter(end))end=until;
        }
        long low=epoch(s.from.minusMonths(Installments.MAX_TERM+16));
        return read("stamp>=? AND stamp<? AND (stamp>=? OR months>1 OR kind=3 OR pay_day>0 OR first_bill<>0 OR discount_type<>0 OR "+
            "(kind=0 AND amount IN (SELECT amount FROM tx WHERE kind=0 AND (months>1 OR pay_day>0 OR first_bill<>0 OR discount_type<>0) AND stamp>=? AND stamp<?)))",
            new String[]{""+low,""+epoch(end),""+epoch(s.from),""+low,""+epoch(end)});
    }
    static final String PAYDAY="salaryDay";
    int salaryDay(){return prefs.getInt(PAYDAY,0);}
    boolean byPayday(){return salaryDay()>0;}
    CardBudget cardBudget(){return new CardBudget(salaryDay());}
    static SharedPreferences.Editor paydaySettings(SharedPreferences.Editor edit,int day){
        if(day<0||day>31)throw new IllegalArgumentException();
        return edit.putInt(PAYDAY,day).remove("mainCard").remove("alwaysDeferSub").remove("deferFromPayday");
    }
    void savePayday(int day){paydaySettings(prefs.edit(),day).apply();}
    List<Entry> list(Span s){return list(s,prefs.getInt("start",1),cardBudget());}
    List<Entry> byUse(Span s){return list(s,prefs.getInt("start",1),CardBudget.USE);}
    List<Entry> list(Span s,int start,CardBudget rule){
        return Installments.project(window(s,start,rule),s,start,rule);
    }
    List<Entry> statement(YearMonth month){
        Span span=Ledger.month(month,1);
        int start=prefs.getInt("start",1);
        return Installments.statement(window(span,start,CardBudget.USE),span,start);
    }
    private void clearLink(SQLiteDatabase db,long id){
        String key=Long.toString(id);
        // A linked saving uses the credit side only. Restore its original income
        // category and budget flag when the link is undone or its peer deleted.
        db.execSQL("UPDATE tx SET kind=CASE WHEN peer>0 AND kind=? THEN ? ELSE kind END,peer=0 WHERE id=? OR peer=? OR peer=?",
                new Object[]{SAVING,INCOME,key,key,"-"+key});
    }
    void unlink(long id){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{clearLink(db,id);db.setTransactionSuccessful();}finally{db.endTransaction();}
    }
    boolean setBudgetIncome(Entry income,boolean enabled){
        if(income.id<=0||!income.canAdd())return false;
        ContentValues values=new ContentValues();values.put("budget_income",enabled?1:0);
        return getWritableDatabase().update("tx",values,
            "id=? AND kind=? AND peer<=0 AND amount=? AND stamp=? AND coalesce(category,'')<>?",
            new String[]{""+income.id,""+INCOME,""+income.amount,""+income.at,SALARY})==1;
    }
    void remove(long id){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{clearLink(db,id);db.delete("tx","id=?",new String[]{""+id});db.setTransactionSuccessful();}
        finally{db.endTransaction();}
    }
    List<Transfers.Pair> candidates(Span s){
        return Transfers.find(query(epoch(s.from)-Transfers.GAP,epoch(s.to)+Transfers.GAP),s);
    }
    boolean pair(Transfers.Pair pair,boolean own){return pair(pair,own,false);}
    boolean pair(Transfers.Pair pair,boolean own,boolean saving){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            List<Entry> rows=read("id=? OR id=?",new String[]{""+pair.debit.id,""+pair.credit.id});
            if(rows.size()!=2)return false;
            Entry out=rows.get(0).kind==SPEND?rows.get(0):rows.get(1);
            Entry in=out==rows.get(0)?rows.get(1):rows.get(0);
            if(!Transfers.compatible(out,in)||out.id!=pair.debit.id||in.id!=pair.credit.id||
                out.at!=pair.debit.at||in.at!=pair.credit.at||out.amount!=pair.debit.amount||
                !in.name.equals(pair.credit.name)||!out.name.equals(pair.debit.name)||
                !in.source.equals(pair.credit.source)||!out.source.equals(pair.debit.source))return false;
            int sign=own?1:-1;
            db.execSQL("UPDATE tx SET peer=? WHERE id=?",new Object[]{sign*in.id,out.id});
            db.execSQL("UPDATE tx SET peer=?,kind=? WHERE id=?",new Object[]{sign*out.id,own&&saving?SAVING:INCOME,in.id});
            db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    Entry find(long id){
        List<Entry> entries=read("id=?",new String[]{""+id});
        return entries.isEmpty()?null:entries.get(0);
    }
    boolean refunded(Entry e,LocalDate until){
        int start=prefs.getInt("start",1);
        if(Installments.matchKey(e).isEmpty())return false;
        Span span=new Span(e.date(),until.plusDays(1));
        List<Entry> matching=read("amount=? AND (kind=0 OR kind=3) AND stamp>=? AND stamp<?",
            new String[]{""+e.amount,""+epoch(e.date().minusMonths(Installments.MAX_TERM+16)),""+epoch(span.to)});
        for(Entry r:Installments.project(matching,span,start))if(r.reversalOf==e.id)return true;
        return false;
    }
    boolean replaceAdvances(Entry original,Entry next){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            Entry saved=find(original.id);
            if(saved==null||!Repayments.sameTerms(saved,original))return false;
            if(!next.advances.isEmpty()&&next.advances.size()>=original.advances.size()&&refunded(saved,Repayments.last(next).date))return false;
            Entry test=new Entry(saved);test.advances=next.advances;
            Repayments.schedule(test,prefs.getInt("start",1));
            ContentValues values=new ContentValues();values.put("advances",Repayments.encode(test.advances));
            if(db.update("tx",values,"id=?",new String[]{""+original.id})!=1)return false;
            db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    int saveAndRefresh(Entry t,boolean learn,Span span){
        return saveAndRefresh(t,learn,span,false,Collections.emptySet());
    }
    int saveAndRefresh(Entry t,boolean learn,Span span,boolean linkCard,Set<Long> extra){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            save(t,learn);
            int n=span==null?0:refreshImported(span,t);
            if(linkCard||!extra.isEmpty())n=(linkCard?CardLinks.link(this,t):0)+CardLinks.includeSelected(this,t,extra,linkCard);
            db.setTransactionSuccessful();return n;
        }finally{db.endTransaction();}
    }
    int refreshImported(Span span,Entry only){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            Map<Long,String> changes=ImportCategories.changes(raw(span),
                only==null?labels():Collections.emptyMap(),only);
            int n=0;
            for(Map.Entry<Long,String> change:changes.entrySet()){
                ContentValues v=new ContentValues();v.put("category",change.getValue());v.put("auto_category",1);
                n+=db.update("tx",v,"id=? AND confirmed=0 AND kind=0 AND peer<=0 AND signature LIKE 'file:%' AND (category=? OR auto_category=1)",
                    new String[]{""+change.getKey(),UN});
            }
            db.setTransactionSuccessful();return n;
        }finally{db.endTransaction();}
    }
    void save(Entry t,boolean learn){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            if(t.part!=0||t.months<0||t.months>Installments.MAX_TERM||t.months>t.amount)throw new IllegalArgumentException();
            if(t.kind!=SPEND&&t.kind!=HOLD)t.months=1;
            if(t.months<=1){t.rate=0;t.first=1;}
            if(t.first<1||t.first>Math.max(1,t.months)||t.rate<0||t.rate>10000||t.peer>0)throw new IllegalArgumentException();
            if(t.id>0&&t.peer<0){clearLink(db,t.id);t.peer=0;}
            if(t.amount<=0||t.amount>MAX||t.name.trim().isEmpty())throw new IllegalArgumentException();
            if(CardLinks.LOCAL.equals(CardLinks.origin(t))){
                CardHint.fromFields(t);
                if(t.id==0&&!t.cardTail.isEmpty())CardLinks.prepare(t,CardLinks.rules(this),cards());
            }
            ContentValues v=new ContentValues();
            if(!t.advances.isEmpty())Repayments.schedule(t,prefs.getInt("start",1));
            if(t.kind!=SPEND)Billing.clear(t);
            if(!t.canAdd())t.addToBudget=false;
            v.put("budget_income",t.budgetIncome()?1:0);
            Billing.validate(t);
            v.put("pay_day",t.payDay);v.put("close_day",t.closeDay);v.put("first_bill",t.firstBill);
            v.put("discount_type",t.discountType);v.put("discount_value",t.discountValue);v.put("discount_cap",t.discountCap);
            v.put("advances",Repayments.encode(t.advances));v.put("auto_category",t.autoCategory&&!t.confirmed?1:0);
            v.put("stamp",t.at);v.put("amount",t.amount);v.put("kind",t.kind);
            v.put("title",t.name);v.put("source",t.source);v.put("category",t.category);v.put("memo",t.memo);
            v.put("pkg",t.pkg);v.put("signature",t.signature);v.put("confirmed",t.confirmed?1:0);v.put("months",t.months);v.put("first_part",t.first);v.put("annual_bp",t.rate);
            if(t.id>0){
                if(db.update("tx",v,"id=?",new String[]{""+t.id})!=1)throw new IllegalStateException("transaction removed");
            }else t.id=db.insertOrThrow("tx",null,v);
            CardLinks.write(db,t);
            if(learn&&t.kind==SPEND&&!t.category.equals(UN)){
                String key=LocalAI.clean(t.name),note=LocalAI.clean(t.memo);
                if(key.length()>1&&!LocalAI.broad(key))remember("m/"+key,t.category);
                if(note.length()>1)remember("n/"+note,t.category);
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    boolean accept(Entry t,boolean checkTwice){return accept(t,checkTwice,null);}
    synchronized boolean accept(Entry t,boolean checkTwice,Semantic model){
        if(t.kind==SPEND||t.kind==REFUND){
            Map<String,String> saved=labels();
            try{t.category=LocalAI.suggest(t.name,"",saved,model).cat;}
            catch(RuntimeException|LinkageError|OutOfMemoryError ex){
                ModelHost.failed(ex);t.category=LocalAI.suggest(t.name,"",saved).cat;
            }
        }
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            for(Entry x:query(t.at-120000,t.at+120001)){
                if(x.amount!=t.amount)continue;
                long dt=Math.abs(t.at-x.at);
                if(!x.signature.isEmpty()&&x.signature.equals(t.signature)&&dt<=90000)return false;
                if(x.kind==t.kind&&t.kind!=MOVE&&checkTwice&&dt<=60000){
                    if(Objects.equals(x.pkg,t.pkg)&&t.differentCard(x))continue;
                    boolean same=LocalAI.clean(x.name).equals(LocalAI.clean(t.name));
                    if(!x.pkg.equals(t.pkg)&&(same||t.kind==SPEND&&dt<=12000)||!x.pkg.isEmpty()&&same&&dt<=3500){
                        t.memo="중복 가능성 · "+KIND[t.kind]+" · "+x.source+" "+x.name+"와 금액이 같아요.";
                        t.kind=HOLD;break;
                    }
                }
            }
            if(t.kind==REFUND&&UN.equals(t.category)){
                try(Cursor c=db.rawQuery("SELECT category FROM tx WHERE title=? AND amount=? AND kind=0 AND stamp<=? ORDER BY stamp DESC LIMIT 1",new String[]{t.name,""+t.amount,""+t.at})){
                    if(c.moveToFirst())t.category=c.getString(0);
                }
            }
            CardLinks.prepare(t,t.cardTail.isEmpty()?Collections.emptyMap():CardLinks.rules(this),cards());save(t,false);db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    // Recheck inside the same transaction as the writes. Live notifications
    // may have arrived while a statement was open on the review screen.
    synchronized int importSelected(History.Plan plan,List<Entry> selected){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            List<Entry> old=raw(plan.data.range);
            History.Index all=new History.Index(old),added=new History.Index(Collections.emptyList());
            for(Entry e:old)if(!plan.reviewedIds.contains(e.id))added.add(e);
            Map<String,CardLinks.Rule> rules=CardLinks.rules(this);
            Map<String,Billing.Card> schedules=cards();
            int count=0;
            for(Entry e:selected){
                if(!plan.data.range.has(e.date())||all.already(e)||added.possible(e))continue;
                Entry next=new Entry(e);
                if(!next.cardTail.isEmpty())CardLinks.prepare(next,rules,schedules);
                save(next,false);all.add(e);count++;
            }
            db.setTransactionSuccessful();return count;
        }finally{db.endTransaction();}
    }
}
