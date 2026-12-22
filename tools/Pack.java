package kr.smsm.budgetmateplus;

import java.nio.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;
import java.io.*;

public class Pack {
    static ByteBuffer map(Path path) throws IOException {
        try(FileChannel f=FileChannel.open(path,StandardOpenOption.READ)){
            return f.map(FileChannel.MapMode.READ_ONLY,0,f.size());
        }
    }
    public static void main(String[] args)throws Exception{
        Path base=Paths.get("build/ml/assets");
        try(E5 model=new E5(map(base.resolve("e5.onnx")),map(base.resolve("pieces.bin")))){
            for(String sample:args)System.out.println(sample+" "+Arrays.toString(model.tokenizer.encode("query: "+sample)));
            if(args.length>0){System.out.println(E5.dot(model.encode(args[0]),model.encode(args[1])));return;}
            Map<String,String> examples=new LinkedHashMap<>();
            for(String row:Files.readAllLines(Paths.get("model/ko.txt"))){
                if(row.isBlank()||row.startsWith("#"))continue;
                String[] cells=row.split("[|]");
                for(int j=1;j<cells.length;j++){
                    String text=cells[j].trim();
                    if(text.isEmpty()||examples.put(text,cells[0])!=null)throw new IOException("Duplicate "+text);
                }
            }
            try(DataOutputStream file=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(base.resolve("examples.vec"))))){
                file.writeInt(0x424D5631);file.writeInt(examples.size());
                for(Map.Entry<String,String> e:examples.entrySet()){
                    file.writeUTF(e.getValue());file.writeUTF(e.getKey());
                    for(float v:model.encode(e.getKey()))file.writeFloat(v);
                }
            }
            System.out.println("Embedded "+examples.size()+" examples");
        }
    }
}
