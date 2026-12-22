package kr.smsm.budgetmateplus;

import ai.onnxruntime.*;
import java.nio.*;
import java.text.Normalizer;
import java.util.*;

/** Same inference path for preparing Korean examples, Android, and desktop tests. */
final class E5 implements AutoCloseable {
    static final int WIDTH=384;
    final Unigram tokenizer;
    private final OrtSession session;
    private final OrtSession.SessionOptions options;
    private final OrtEnvironment env;
    private final Map<String,float[]> recent=new LinkedHashMap<String,float[]>(128,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<String,float[]> item){return size()>512;}
    };
    E5(ByteBuffer model,ByteBuffer pieces) throws OrtException {
        tokenizer=new Unigram(pieces);
        env=OrtEnvironment.getEnvironment();
        options=new OrtSession.SessionOptions();
        options.setIntraOpNumThreads(2); options.setInterOpNumThreads(1);
        options.setCPUArenaAllocator(false);
        options.addConfigEntry("session.intra_op.allow_spinning","0");
        options.addConfigEntry("session.inter_op.allow_spinning","0");
        try{session=env.createSession(model,options);}
        catch(OrtException|RuntimeException ex){options.close();throw ex;}
    }
    @Override public synchronized void close() throws OrtException {
        recent.clear();try{session.close();}finally{options.close();}
    }
    static float dot(float[] a,float[] b){
        double s=0;for(int i=0;i<WIDTH;i++)s+=a[i]*b[i];return (float)s;
    }
    static void normalize(float[] v){
        double d=Math.sqrt(Math.max(dot(v,v),1.e-12));for(int i=0;i<v.length;i++)v[i]/=d;
    }
    synchronized float[] encode(String input) throws OrtException {
        String text=input.trim();if(text.length()>256)text=text.substring(0,256);
        float[] cached=recent.get(text);if(cached!=null)return cached;
        long[] ids=tokenizer.encode("query: "+text);
        long[] shape={1,ids.length};long[] mask=new long[ids.length];Arrays.fill(mask,1L);
        try(OnnxTensor x=OnnxTensor.createTensor(env,LongBuffer.wrap(ids),shape);
            OnnxTensor m=OnnxTensor.createTensor(env,LongBuffer.wrap(mask),shape);
            OnnxTensor t=OnnxTensor.createTensor(env,LongBuffer.wrap(new long[ids.length]),shape)){
            Map<String,OnnxTensor> feed=new HashMap<>();feed.put("input_ids",x);
            feed.put("attention_mask",m);feed.put("token_type_ids",t);
            try(OrtSession.Result out=session.run(feed)){
                float[][] tokens=((float[][][])out.get(0).getValue())[0];
                float[] vec=new float[WIDTH];
                for(float[] row:tokens)for(int j=0;j<WIDTH;j++)vec[j]+=row[j];
                normalize(vec);recent.put(text,vec);return vec;
            }
        }
    }
    /** XLM-R unigram Viterbi, NFKC for Korean ledger text. IDs stay as in tokenizer.json. */
    static final class Unigram {
        final ByteBuffer dict;final int n,maxLen;
        Unigram(ByteBuffer data){
            dict=data.asReadOnlyBuffer().order(ByteOrder.BIG_ENDIAN);
            if(dict.getInt(0)!=0x45355431)throw new IllegalArgumentException("E5 vocabulary");
            n=dict.getInt(4);maxLen=dict.getInt(8);
        }
        // Locate a piece in the memory mapped vocabulary without building a Java object for each word.
        int find(String text,int start,int end){
            int l=0,h=n-1;
            while(l<=h){
                int k=(l+h)>>>1,a=12+16*k,offset=dict.getInt(a),length=dict.getInt(a+4);
                int delta=end-start-length,common=Math.min(end-start,length);
                for(int i=0;i<common;i++){
                    int x=text.charAt(start+i)-dict.getChar(offset+2*i);
                    if(x!=0){delta=x;break;}
                }
                if(delta<0)h=k-1;else if(delta>0)l=k+1;else return a;
            }
            return -1;
        }
        long[] encode(String text){
            String source=Normalizer.normalize(text,Normalizer.Form.NFKC).trim().replaceAll("[\\p{Z}\\s]+"," ");
            long[] output=new long[96];int pos=1;output[0]=0;
            for(String word:source.split(" ")){
                if(word.isEmpty())continue;
                String w="\u2581"+word;int len=w.length();
                float[] score=new float[len+1];Arrays.fill(score,Float.NEGATIVE_INFINITY);score[0]=0;
                int[] back=new int[len+1],id=new int[len+1];
                for(int i=0;i<len;i++){
                    if(score[i]==Float.NEGATIVE_INFINITY)continue;
                    int next=i+Character.charCount(w.codePointAt(i));
                    for(int j=next;j<=len&&j-i<=maxLen;j++){
                        int address=find(w,i,j);
                        if(address<0&&j!=next)continue;
                        float s=score[i]+(address<0?-30.365f:dict.getFloat(address+12));
                        if(s>score[j]){
                            score[j]=s;back[j]=i;id[j]=address<0?3:dict.getInt(address+8);
                        }
                    }
                }
                int[] reverse=new int[len];int count=0;
                for(int i=len;i>0;i=back[i])reverse[count++]=id[i];
                for(int i=count-1;i>=0&&pos<95;i--){
                    if(reverse[i]!=3||output[pos-1]!=3)output[pos++]=reverse[i];
                }
                if(pos>=95)break;
            }
            output[pos++]=2;return Arrays.copyOf(output,pos);
        }
    }
}
