package kr.smsm.budgetmateplus;

import android.content.*;
import android.content.res.*;
import java.io.*;
import java.nio.*;
import java.nio.channels.*;
import java.util.concurrent.*;

/** Mapping the uncompressed APK avoids a second 118 MB copy on disk or the Java heap. */
final class ModelHost {
    static final ExecutorService worker=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"BudgetMate-E5");t.setDaemon(true);return t;
    });
    static volatile Semantic ready;
    static volatile String failure="";
    static volatile boolean loading;
    static synchronized Semantic get(Context c){
        if(!failure.isEmpty())return null;
        if(ready!=null)return ready;
        loading=true;
        try {
            AssetManager a=c.getApplicationContext().getAssets();
            ByteBuffer model=map(a,"e5.onnx"),dict=map(a,"pieces.bin");
            try(InputStream examples=a.open("examples.vec")){
                ready=new Semantic(model,dict,examples);
            }
        }catch(Exception|LinkageError|OutOfMemoryError e){failed(e);}
        finally{loading=false;}
        return ready;
    }
    private static ByteBuffer map(AssetManager assets,String file) throws IOException{
        try(AssetFileDescriptor fd=assets.openFd(file);FileInputStream in=new FileInputStream(fd.getFileDescriptor())){
            return in.getChannel().map(FileChannel.MapMode.READ_ONLY,fd.getStartOffset(),fd.getLength());
        }
    }
    static void failed(Throwable error){
        failure=error.getClass().getSimpleName();
    }
    static String status(){
        if(!failure.isEmpty())return "기본 검색 사용 중 · "+failure;
        if(ready!=null)return "기기에서 실행 중";
        return loading?"기기에서 준비 중":"설치됨 · 필요할 때 실행";
    }
    static LocalAI.Guess infer(Context ctx,String title,String memo,java.util.Map<String,String> labels){
        try{return LocalAI.suggest(title,memo,labels,get(ctx));}
        catch(RuntimeException|LinkageError|OutOfMemoryError ex){failed(ex);return LocalAI.suggest(title,memo,labels);}
    }
}
