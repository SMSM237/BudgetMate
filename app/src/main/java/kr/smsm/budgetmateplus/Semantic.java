package kr.smsm.budgetmateplus;
import java.io.*;
import java.util.*;
import java.nio.*;
import static kr.smsm.budgetmateplus.Ledger.*;

final class Semantic {
    final E5 model;
    final String[] texts;
    final int[] labels;
    final float[][] examples;
    static final class Match {
        String category=UN,example="";
        float nearest,margin,score;
        boolean usable(boolean merchant){
            return !UN.equals(category)&&nearest>=(merchant?.905f:.854f)&&
                (margin>=(merchant?.020f:.009f)||nearest>.958f&&margin>.004f);
        }
    }
    Semantic(ByteBuffer weights,ByteBuffer pieces,InputStream vectors) throws Exception {
        try(DataInputStream data=new DataInputStream(new BufferedInputStream(vectors,65536))){
            if(data.readInt()!=0x424D5631)throw new IOException("bad examples");
            int size=data.readInt();
            examples=new float[size][E5.WIDTH];texts=new String[size];labels=new int[size];
            for(int i=0;i<size;i++){
                labels[i]=catIndex(data.readUTF());texts[i]=data.readUTF();
                for(int j=0;j<E5.WIDTH;j++)examples[i][j]=data.readFloat();
            }
        }
        model=new E5(weights,pieces);
    }
    float[] vector(String text){
        try{return model.encode(text);}catch(Exception e){throw new IllegalStateException("E5 inference",e);}
    }
    Match match(String text){
        float[] q=vector(text);
        float[][] top=new float[CATS.length][4];
        int[] index=new int[CATS.length];
        for(int i=0;i<examples.length;i++){
            float s=E5.dot(q,examples[i]);int n=labels[i];float[] d=top[n];
            if(s>d[0])index[n]=i;
            for(int j=0;j<d.length;j++)if(s>d[j]){
                float tmp=d[j];d[j]=s;s=tmp;
            }
        }
        Match m=new Match();float runner=0;
        for(int i=0;i<CATS.length;i++){
            float[] d=top[i];
            float score=d[0]*.55f+d[1]*.21f+d[2]*.14f+d[3]*.10f;
            if(score>m.score){
                runner=m.score;m.score=score;m.category=CATS[i];m.nearest=d[0];m.example=texts[index[i]];
            }else runner=Math.max(runner,score);
        }
        m.margin=m.score-runner;return m;
    }
    // An optional time or companion phrase can outweigh the purchased object.
    // Compare the shorter clause too, without substituting words from a category.
    Match purchase(String text){
        Match full=match(text);
        String focus=text.trim()
                .replaceFirst("^(?:오늘|어제|그저께|지난주|이번\\s*달|주말에|아침에|저녁에)\\s+","")
                .replaceFirst("^(?:출근|퇴근|등교|하교|운동|수업|회의|이사)(?:\\s*(?:하고|하는\\s*길에|후에?|전에?|하면서))\\s+","")
                .replaceFirst("^(?:우리\\s*)?(?:친구|동료|식구|남편|아내|엄마|아빠|선배|후배|아이|아들|딸)(?:랑|이랑|하고|와|과|의|한테|에게)?\\s+","");
        if(focus.length()<3||focus.equals(text.trim()))return full;
        Match core=match(focus);
        if(core.usable(false)&&(!full.usable(false)||core.category.equals(full.category)&&core.margin>full.margin
              ||core.margin>.016f&&full.margin<.040f))return core;
        return full;
    }
    LocalAI.Guess recall(String text,Map<String,String> memory){
        if(memory.isEmpty()||LocalAI.clean(text).length()<4)return null;
        float[] q=vector(LocalAI.clean(text));
        float best=0,other=0;String category=null;
        int count=0;
        for(Map.Entry<String,String> pair:memory.entrySet()){
            if(!pair.getKey().startsWith("n/")||pair.getKey().length()<6)continue;
            if(++count>40)break;
            float sim=E5.dot(q,vector(pair.getKey().substring(2)));
            if(sim>best){
                if(!pair.getValue().equals(category))other=best;
                category=pair.getValue();best=sim;
            }else if(!pair.getValue().equals(category))other=Math.max(other,sim);
        }
        return best>.951f&&best-other>.016f ? new LocalAI.Guess(category,"E5가 이전에 저장한 메모와 비슷한 내용을 찾았어요.",best):null;
    }
}
