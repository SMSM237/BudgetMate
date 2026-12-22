package kr.smsm.budgetmateplus;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** Read only values, never formulas, external relationships, macros or styles. */
final class SheetReader {
    static final int MB=1024*1024;
    static final class Problem extends IOException {
        Problem(String message){super(message);}
    }
    static Problem tooBig(){return new Problem("파일이 너무 커요. 한 달씩 나눠 4MB 이하로 저장해 주세요.");}
    static Problem broken(){return new Problem("파일 형식을 읽지 못했어요. 암호 없는 XLSX 또는 CSV로 다시 저장해 주세요.");}
    final List<List<String>> rows=new ArrayList<>();
    int cells;
    boolean excel,macDates;
    static SheetReader read(InputStream in)throws IOException{
        if(in==null)throw broken();
        byte[] bytes=limited(in,4*MB);
        SheetReader sheet=new SheetReader();
        if(bytes.length<3||bytes[0]==(byte)0xd0&&bytes[1]==(byte)0xcf)throw broken();
        if(bytes[0]=='P'&&bytes[1]=='K'){
            sheet.excel=true;
            try{sheet.xlsx(bytes);}catch(Problem e){throw e;}catch(Exception e){throw broken();}
        }else sheet.csv(decode(bytes));
        return sheet;
    }
    private static byte[] limited(InputStream stream,int max)throws IOException{
        ByteArrayOutputStream result=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192];
        for(int n;(n=stream.read(buffer))!=-1;){
            if(n==0)throw broken();
            if(n>max-result.size())throw tooBig();
            result.write(buffer,0,n);
        }
        return result.toByteArray();
    }
    private static String decode(byte[] bytes)throws IOException{
        if(bytes[0]==(byte)0xfe&&bytes[1]==(byte)0xff||bytes[0]==(byte)0xff&&bytes[1]==(byte)0xfe)
            return new String(bytes,StandardCharsets.UTF_16);
        for(String enc:new String[]{"UTF-8","MS949","EUC-KR"}){
            try{
                String text=Charset.forName(enc).newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
                if(text.indexOf('\0')>=0)throw broken();
                return text.startsWith("\ufeff")?text.substring(1):text;
            }catch(IllegalArgumentException|CharacterCodingException ignored){}
        }
        throw new Problem("한글 인코딩을 읽지 못했어요. UTF-8 CSV로 다시 저장해 주세요.");
    }
    void add(List<String> row)throws Problem{
        cells+=row.size();
        if(row.size()>128||rows.size()>=5000||cells>100000)throw tooBig();
        if(!row.isEmpty())rows.add(row);
    }
    private void csv(String text)throws Problem{
        String sample=text.substring(0,Math.min(10000,text.length()));
        char sep=sample.indexOf('\t')>=0?'\t':sample.contains(";")&&sample.chars().filter(x->x==';').count()>
            sample.chars().filter(x->x==',').count()?';':',';
        boolean quoted=false;
        List<String> row=new ArrayList<>();StringBuilder value=new StringBuilder();
        for(int i=0;i<=text.length();i++){
            char ch=i==text.length()?'\n':text.charAt(i);
            if(quoted){
                if(ch=='"'){
                    if(i+1<text.length()&&text.charAt(i+1)=='"'){value.append('"');i++;}
                    else quoted=false;
                }else value.append(ch);
            }else if(ch=='"'&&value.length()==0)quoted=true;
            else if(ch==sep||ch=='\r'||ch=='\n'){
                if(row.size()>=128)throw tooBig();
                row.add(value.toString().trim());value.setLength(0);
                if(ch!=sep){
                    if(row.size()>1||!row.get(0).isEmpty())add(row);
                    row=new ArrayList<>();
                    if(ch=='\r'&&i+1<text.length()&&text.charAt(i+1)=='\n')i++;
                }
            }else value.append(ch);
            if(value.length()>4096)throw tooBig();
        }
        if(quoted)throw broken();
    }
    private void xlsx(byte[] bytes)throws Exception{
        byte[] shared=null,first=null,workbook=null;
        int budget=12*MB,parts=0;
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(bytes))){
            for(ZipEntry e;(e=zip.getNextEntry())!=null;){
                if(++parts>192||e.getSize()>budget)throw tooBig();
                String path=e.getName();
                boolean useful=path.equals("xl/worksheets/sheet1.xml")||path.equals("xl/sharedStrings.xml")||path.equals("xl/workbook.xml");
                if(useful){
                    byte[] data=limited(zip,budget);budget-=data.length;
                    if(path.equals("xl/worksheets/sheet1.xml"))first=data;
                    else if(path.equals("xl/sharedStrings.xml"))shared=data;
                    else workbook=data;
                }else{
                    byte[] discard=new byte[8192];
                    for(int n;(n=zip.read(discard))!=-1;){
                        if(n==0)throw broken();
                        budget-=n;if(budget<0)throw tooBig();
                    }
                }
                zip.closeEntry();
            }
        }
        if(first==null)throw broken();
        List<String> strings=new ArrayList<>();
        if(workbook!=null)parse(workbook,new SafeHandler(){
            @Override public void open(String name,Attributes attrs){
                if("workbookPr".equals(name)){
                    String v=attrs.getValue("date1904");macDates="1".equals(v)||"true".equals(v);
                }
            }
        });
        if(shared!=null)parse(shared,new SafeHandler(){
            StringBuilder value=new StringBuilder();boolean text;
            @Override public void open(String name,Attributes attrs){
                if("si".equals(name))value.setLength(0);
                text="t".equals(name);
            }
            @Override public void characters(char[] chars,int off,int len)throws SAXException{
                if(text)value.append(chars,off,len);
                if(value.length()>4096)throw new SAXException();
            }
            @Override public void close(String name)throws SAXException{
                text=false;
                if("si".equals(name)){
                    if(strings.size()>=100000)throw new SAXException();
                    strings.add(value.toString());
                }
            }
        });
        parse(first,new SafeHandler(){
            List<String> row;
            String type;
            int col;
            boolean inValue,formula;
            StringBuilder value=new StringBuilder();
            @Override public void open(String name,Attributes attrs)throws SAXException{
                if("row".equals(name))row=new ArrayList<>();
                if(row==null)return;
                if("c".equals(name)){
                    type=attrs.getValue("t");value.setLength(0);formula=false;
                    String ref=attrs.getValue("r");col=0;
                    if(ref!=null)for(int i=0;i<ref.length();i++){
                        char k=ref.charAt(i);if(k<'A'||k>'Z')break;
                        col=col*26+k-'A'+1;if(col>128)throw new SAXException();
                    }
                    col=col>0?col-1:row.size();
                    if(col>=128||col<row.size())throw new SAXException();
                }
                if("f".equals(name))formula=true;
                inValue="v".equals(name)||"t".equals(name);
            }
            @Override public void characters(char[] chars,int off,int len)throws SAXException{
                if(inValue)value.append(chars,off,len);
                if(value.length()>4096)throw new SAXException();
            }
            @Override public void close(String name)throws SAXException{
                inValue=false;
                if(row==null)return;
                if("c".equals(name)){
                    while(row.size()<col)row.add("");
                    String val=formula||"e".equals(type)?"":value.toString().trim();
                    if("s".equals(type)&&!val.isEmpty())val=strings.get(Integer.parseInt(val)).trim();
                    row.add(val);
                }
                if("row".equals(name)){
                    try{add(row);}catch(Problem e){throw new SAXException(e);}
                    row=null;
                }
            }
        });
    }
    static abstract class SafeHandler extends DefaultHandler {
        int depth;
        @Override public InputSource resolveEntity(String pub,String system)throws SAXException{throw new SAXException();}
        @Override public final void startElement(String uri,String local,String q,Attributes attributes)throws SAXException{
            if(++depth>64)throw new SAXException();
            open(local,attributes);
        }
        @Override public final void endElement(String uri,String local,String q)throws SAXException{
            depth--;close(local);
        }
        abstract void open(String name,Attributes a)throws SAXException;
        void close(String name)throws SAXException{}
    }
    private static void parse(byte[] data,SafeHandler handler)throws Exception{
        String xml=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
        if(xml.indexOf('\0')>=0||xml.contains("<!DOCTYPE")||xml.contains("<!ENTITY"))throw broken();
        if(xml.startsWith("\ufeff"))xml=xml.substring(1);
        SAXParserFactory f=SAXParserFactory.newInstance();
        f.setNamespaceAware(true);f.setValidating(false);
        f.newSAXParser().parse(new InputSource(new StringReader(xml)),handler);
    }
}
