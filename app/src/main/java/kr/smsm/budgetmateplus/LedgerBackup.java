package kr.smsm.budgetmateplus;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import static kr.smsm.budgetmateplus.Ledger.*;

/** Portable, authenticated data, independent of APK signature, package and device.
 * No SQL, serialized objects or filenames are accepted from another device. */
final class LedgerBackup {
    private static final int LEGACY=0x424D4201, CARDS=0x424D4202, CARD_STATE=0x424D4203, MAGIC=0x424D4204, LIMIT=24*1024*1024, ROWS=120000;
    private static final int SALT=16, IV=12, HEADER=4+SALT+IV;
    private static final String[] TABLES={"card_schedule","budget","budget_increase","labels","tx","tx_card","issuer_rule"};
    private static final String[][] FIELDS={
        {"normalized","name","pay_day","close_day"},
        {"period","amount"},{"day","amount"},{"token","category"},
        ("id stamp amount kind title source category memo pkg signature confirmed months first_part annual_bp peer auto_category advances "+
         "pay_day close_day first_bill discount_type discount_value discount_cap budget_income").split(" "),
        {"tx_id","tail","issuer","pinned","auto_bill","card_state"},{"scope","name","issuer"}
    };
    private static final String[] TYPES={"ssii","si","ii","ss","iiiissssssiiiiiisiiiiiii","issiii","sss"};
    private static final String[] FLAGS={"car","motion","carMotion","dedup","hideWidget","widgetCar","widgetMotion"};
    private static final boolean[] DEFAULTS={false,true,true,true,true,false,true};
    private static final int TX=4, DETAIL=5, RULE=6;
    static final class Changed extends IOException {}
    static final class TooLarge extends IOException {}
    static final class Pending extends IOException {}
    static final class Preview {
        final byte[] payload,previous;
        final int[] counts=new int[TABLES.length];
        final List<String> cards=new ArrayList<>();
        final Options options;
        final int existing;
        final boolean legacy,hasCardState,hasPayday;
        Preview(byte[] payload,byte[] previous,int existing,int magic)throws IOException{
            legacy=magic==LEGACY;hasPayday=magic==MAGIC;hasCardState=hasPayday||magic==CARD_STATE;
            this.payload=payload;this.previous=previous;this.existing=existing;
            try(DataInputStream in=reader(payload)){
                options=new Options(in,hasPayday);
                readTables(in,this,null,false);
            }
        }
        void erase(){Arrays.fill(payload,(byte)0);}
    }
    static final class Options {
        final int start;
        final int salaryDay;
        final boolean alwaysDefer,fromPayday;
        final String mainCard;
        final boolean[] flags=new boolean[FLAGS.length];
        final Set<String> apps=new TreeSet<>();
        Options(SharedPreferences prefs){
            start=prefs.getInt("start",1);
            salaryDay=prefs.getInt(Book.PAYDAY,0);
            mainCard=prefs.getString(Book.MAIN_CARD,"");
            alwaysDefer=prefs.getBoolean(Book.DEFER_ALL,false);fromPayday=prefs.getBoolean(Book.FROM_PAYDAY,true);
            for(int j=0;j<FLAGS.length;j++)flags[j]=prefs.getBoolean(FLAGS[j],DEFAULTS[j]);
            apps.addAll(prefs.getStringSet("apps",Collections.emptySet()));
        }
        Options(DataInputStream in,boolean hasPayday)throws IOException{
            start=in.readInt();require(start>=1&&start<=31);
            for(int j=0;j<FLAGS.length;j++){int b=in.readUnsignedByte();require(b<=1);flags[j]=b==1;}
            int n=in.readInt();require(n>=0&&n<=4096);
            for(int j=0;j<n;j++){
                String pkg=string(in);
                require(pkg.length()<=255&&pkg.matches("[a-zA-Z0-9_.]+")&&apps.add(pkg));
            }
            salaryDay=hasPayday?in.readUnsignedByte():0;
            mainCard=hasPayday?string(in):"";
            int opts=hasPayday?in.readUnsignedByte():2;
            require(opts<=3&&salaryDay<=31&&mainCard.length()<=44&&(salaryDay==0||!Billing.key(mainCard).isEmpty()));
            alwaysDefer=(opts&1)!=0;fromPayday=(opts&2)!=0;
        }
        // A pending restore from an older app contains only the original options.
        static Options pending(byte[] bytes)throws IOException{
            DataInputStream in=reader(bytes);
            Options legacy=new Options(in,false);
            if(in.available()==0)return legacy;
            in=reader(bytes);
            Options current=new Options(in,true);require(in.available()==0);
            return current;
        }
        void write(DataOutputStream out)throws IOException{
            out.writeInt(start);
            for(boolean b:flags)out.writeBoolean(b);
            out.writeInt(apps.size());
            for(String s:apps)string(out,s);
            out.writeByte(salaryDay);string(out,mainCard);
            out.writeByte((alwaysDefer?1:0)|(fromPayday?2:0));
        }
        boolean apply(SharedPreferences prefs){
            SharedPreferences.Editor edit=prefs.edit().putInt("start",start).putInt(Book.PAYDAY,salaryDay)
                .putString(Book.MAIN_CARD,mainCard).putBoolean(Book.DEFER_ALL,alwaysDefer)
                .putBoolean(Book.FROM_PAYDAY,fromPayday).putStringSet("apps",new HashSet<>(apps));
            for(int j=0;j<FLAGS.length;j++)edit.putBoolean(FLAGS[j],flags[j]);
            return edit.commit();
        }
    }
    private static void require(boolean pass)throws IOException{
        if(!pass)throw new IOException("Invalid BudgetMate data");
    }
    private static void string(DataOutputStream out,String v)throws IOException{
        byte[] b=v.getBytes(StandardCharsets.UTF_8);
        if(b.length>65536)throw new TooLarge();
        out.writeInt(b.length);out.write(b);
    }
    private static String string(DataInputStream in)throws IOException{
        int n=in.readInt();require(n>=0&&n<=65536&&n<=in.available());
        byte[] b=new byte[n];in.readFully(b);
        return new String(b,StandardCharsets.UTF_8);
    }
    private static DataInputStream reader(byte[] data){return new DataInputStream(new ByteArrayInputStream(data));}
    private static void dump(SQLiteDatabase db,SharedPreferences prefs,DataOutputStream out)throws IOException{
        new Options(prefs).write(out);
        for(int t=0;t<TABLES.length;t++){
            try(Cursor c=db.query(TABLES[t],FIELDS[t],null,null,null,null,FIELDS[t][0])){
                int n=c.getCount();if(n>ROWS)throw new TooLarge();out.writeInt(n);
                while(c.moveToNext()){
                    for(int j=0;j<FIELDS[t].length;j++){
                        if(TYPES[t].charAt(j)=='s')string(out,c.isNull(j)?"":c.getString(j));
                        else out.writeLong(c.getLong(j));
                    }
                    if(out.size()>LIMIT)throw new TooLarge();
                }
            }
        }
    }
    private static byte[] fingerprint(SQLiteDatabase db,SharedPreferences prefs)throws IOException,GeneralSecurityException{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        OutputStream sink=new OutputStream(){
            public void write(int b){digest.update((byte)b);}
            public void write(byte[] b,int off,int n){digest.update(b,off,n);}
        };
        dump(db,prefs,new DataOutputStream(sink));
        return digest.digest();
    }
    private static byte[] snapshot(Book book)throws IOException{
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        SQLiteDatabase db=book.getWritableDatabase();
        db.beginTransactionNonExclusive();
        try{dump(db,book.prefs,new DataOutputStream(buffer));db.setTransactionSuccessful();}
        finally{db.endTransaction();}
        return buffer.toByteArray();
    }
    private static void validate(int t,ContentValues row,Preview preview)throws IOException{
        switch(t){
            case 0:
                Billing.Card c=new Billing.Card(row.getAsString("name"),integer(row,"pay_day"),integer(row,"close_day"));
                require(Billing.key(c.name).equals(row.getAsString("normalized")));
                if(preview!=null&&preview.cards.size()<6)preview.cards.add(c.name+"  ·  "+c.subtitle());
                break;
            case 1:
                YearMonth m=YearMonth.parse(row.getAsString("period"));
                require(m.getYear()>=1&&m.getYear()<=9999&&m.toString().equals(row.getAsString("period")));
                amount(row);break;
            case 2:
                LocalDate d=LocalDate.ofEpochDay(row.getAsLong("day"));
                require(d.getYear()>=1&&d.getYear()<=9999);amount(row);break;
            case 3:
                require(!row.getAsString("token").isEmpty()&&!row.getAsString("category").isEmpty());break;
            case DETAIL:
                require(row.getAsLong("tx_id")>0);
                int state=integer(row,"card_state");require(state>=CARD_UNKNOWN&&state<=CARD_SET);
                String last=row.getAsString("tail"),issuer=row.getAsString("issuer");
                require((last.isEmpty()||CardLinks.validTail(last))&&(issuer.isEmpty()||CardLinks.validName(issuer)));
                for(String flag:new String[]{"pinned","auto_bill"}){
                    int b=integer(row,flag);require(b==0||b==1);
                }
                break;
            case RULE:
                new CardLinks.Rule(row.getAsString("scope"),row.getAsString("name"),row.getAsString("issuer"));
                break;
            case TX:
                long id=row.getAsLong("id"),peer=row.getAsLong("peer");
                require(id>0&&id<Long.MAX_VALUE&&peer!=Long.MIN_VALUE&&Math.abs(peer)!=id);
                Entry e=new Entry();e.at=row.getAsLong("stamp");e.kind=integer(row,"kind");
                e.amount=amount(row);e.name=row.getAsString("title");
                require(e.date().getYear()>=1&&e.date().getYear()<=9999&&!e.name.trim().isEmpty()&&e.kind>=0&&e.kind<KIND.length);
                e.months=integer(row,"months");e.first=integer(row,"first_part");e.rate=integer(row,"annual_bp");
                require(e.months>=0&&e.months<=Installments.MAX_TERM&&e.months<=e.amount&&e.first>=1&&
                    e.first<=Math.max(1,e.months)&&e.rate>=0&&e.rate<=10000);
                for(String flag:new String[]{"confirmed","auto_category","budget_income"}){
                    int b=integer(row,flag);require(b==0||b==1);
                }
                e.payDay=integer(row,"pay_day");e.closeDay=integer(row,"close_day");e.firstBill=row.getAsLong("first_bill");
                e.discountType=integer(row,"discount_type");e.discountValue=row.getAsLong("discount_value");
                e.discountCap=row.getAsLong("discount_cap");Billing.validate(e);
                e.advances=Repayments.decode(row.getAsString("advances"));
                if(!e.advances.isEmpty()){
                    require(e.kind==SPEND&&e.months>1);
                    Repayments.schedule(e,preview.options.start);
                }
                break;
        }
    }
    private static int integer(ContentValues v,String field){return Math.toIntExact(v.getAsLong(field));}
    private static long amount(ContentValues v)throws IOException{
        long a=v.getAsLong("amount");require(a>0&&a<=MAX);return a;
    }
    private static void readTables(DataInputStream in,Preview preview,SQLiteDatabase db,boolean prefsOnly)throws IOException{
        for(int t=0;t<TABLES.length;t++){
            int n=preview.legacy&&t>TX?0:in.readInt();require(n>=0&&n<=ROWS);
            if(db==null)preview.counts[t]=n;
            boolean write=db!=null&&!(prefsOnly&&(t==TX||t==DETAIL));
            if(write)db.delete(TABLES[t],null,null);
            for(int i=0;i<n;i++){
                ContentValues v=new ContentValues();
                for(int j=0;j<FIELDS[t].length;j++){
                    if(t==DETAIL&&!preview.hasCardState&&FIELDS[t][j].equals("card_state"))v.put("card_state",CARD_UNKNOWN);
                    else if(TYPES[t].charAt(j)=='s')v.put(FIELDS[t][j],string(in));
                    else v.put(FIELDS[t][j],in.readLong());
                }
                if(db==null)validate(t,v,preview);
                if(write)db.insertOrThrow(TABLES[t],null,v);
            }
        }
        require(in.read()==-1);
        if(db!=null&&!prefsOnly)try(Cursor missing=db.rawQuery(
            "SELECT tx_id FROM tx_card LEFT JOIN tx ON tx.id=tx_id WHERE tx.id IS NULL LIMIT 1",null)){
            require(!missing.moveToFirst());
        }
        if(db!=null&&!prefsOnly)try(Cursor cursor=db.rawQuery(
            "SELECT a.id FROM tx a LEFT JOIN tx b ON b.id=abs(a.peer) WHERE a.peer<>0 AND "+
            "(b.id IS NULL OR b.peer<>CASE WHEN a.peer>0 THEN a.id ELSE -a.id END) LIMIT 1",null)){
            require(!cursor.moveToFirst());
        }
    }
    private static byte[] crypt(int mode,byte[] data,byte[] header,char[] password)throws GeneralSecurityException{
        PBEKeySpec spec=new PBEKeySpec(password,Arrays.copyOfRange(header,4,4+SALT),600000,256);
        byte[] key=null;
        try{
            key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,header,4+SALT,IV));
            cipher.updateAAD(header);return cipher.doFinal(data);
        }finally{spec.clearPassword();if(key!=null)Arrays.fill(key,(byte)0);}
    }
    static void export(Book book,OutputStream target,char[] password)throws IOException,GeneralSecurityException{
        if(password.length<8)throw new IllegalArgumentException();
        byte[] header=new byte[HEADER];new SecureRandom().nextBytes(header);
        java.nio.ByteBuffer.wrap(header).putInt(MAGIC);
        byte[] data=snapshot(book);
        try{
            byte[] encrypted=crypt(Cipher.ENCRYPT_MODE,data,header,password);
            target.write(header);target.write(encrypted);target.flush();
        }finally{Arrays.fill(data,(byte)0);}
    }
    static Preview preview(Book book,InputStream input,char[] password)throws IOException,GeneralSecurityException{
        byte[] header=new byte[HEADER];new DataInputStream(input).readFully(header);
        int magic=java.nio.ByteBuffer.wrap(header).getInt();require(magic==MAGIC||magic==CARD_STATE||magic==CARDS||magic==LEGACY);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[16384];
        for(int n;(n=input.read(b))!=-1;){
            if(bytes.size()+n>LIMIT+16)throw new TooLarge();
            bytes.write(b,0,n);
        }
        require(bytes.size()>=16);
        byte[] data=crypt(Cipher.DECRYPT_MODE,bytes.toByteArray(),header,password);
        SQLiteDatabase db=book.getWritableDatabase();byte[] previous;int existing;
        db.beginTransactionNonExclusive();
        try{
            previous=fingerprint(db,book.prefs);
            existing=(int)android.database.DatabaseUtils.queryNumEntries(db,"tx");
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        return new Preview(data,previous,existing,magic);
    }
    // Publish the options with the ledger. If Android kills the process before
    // SharedPreferences commits, Book.onOpen finishes the same write next time.
    static void finishPending(SQLiteDatabase db,SharedPreferences prefs){
        if(android.database.DatabaseUtils.longForQuery(db,"SELECT count(*) FROM sqlite_master WHERE type='table' AND name='restore_pending'",null)==0)return;
        try(Cursor c=db.rawQuery("SELECT options FROM restore_pending",null)){
            if(!c.moveToFirst())return;
            try{if(!Options.pending(c.getBlob(0)).apply(prefs))return;}
            catch(IOException ex){throw new SQLiteException("Invalid pending settings");}
        }
        db.delete("restore_pending",null,null);
    }
    static void apply(Book book,Preview plan,boolean prefsOnly)throws IOException,GeneralSecurityException{
        synchronized(book){
            SQLiteDatabase db=book.getWritableDatabase();
            db.beginTransaction();
            try(DataInputStream in=reader(plan.payload)){
                if(!MessageDigest.isEqual(fingerprint(db,book.prefs),plan.previous))throw new Changed();
                Options options=new Options(in,plan.hasPayday);
                readTables(in,plan,db,prefsOnly);
                if(!prefsOnly){
                    CardLinks.backfill(db);
                    if(!plan.hasCardState)CardLinks.repairLegacyPins(db);
                }
                ByteArrayOutputStream b=new ByteArrayOutputStream();options.write(new DataOutputStream(b));
                db.execSQL("CREATE TABLE IF NOT EXISTS restore_pending(id INTEGER PRIMARY KEY,options BLOB NOT NULL)");
                db.execSQL("INSERT OR REPLACE INTO restore_pending(id,options) VALUES(1,?)",new Object[]{b.toByteArray()});
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            try{
                finishPending(db,book.prefs);
                if(android.database.DatabaseUtils.queryNumEntries(db,"restore_pending")>0)throw new Pending();
            }catch(SQLiteException ex){throw new Pending();}
        }
    }
}
