package br.daplauncher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Reads timestamped ID3 SYLT lyrics from a local MP3 stream. */
final class EmbeddedLyrics {
    private static final int MAX_TAG_BYTES=4*1024*1024;
    private static final class Entry {
        final long timeMs;
        final String text;
        Entry(long timeMs,String text) { this.timeMs=timeMs; this.text=text; }
    }

    static List<LrcLyrics.Line> read(InputStream input) throws IOException {
        byte[] header=readExact(input,10);
        if(header==null || header[0]!='I' || header[1]!='D' || header[2]!='3') return Collections.emptyList();
        int version=header[3]&255;
        if(version<2 || version>4) return Collections.emptyList();
        int size=syncSafe(header,6);
        if(size<0 || size>MAX_TAG_BYTES) return Collections.emptyList();
        byte[] tag=readExact(input,size);
        if(tag==null) return Collections.emptyList();
        int position=0;
        int flags=header[5]&255;
        if((flags&0x80)!=0) return Collections.emptyList();
        if((flags&0x40)!=0 && version>=3 && tag.length>=4) {
            int ext=version==4?syncSafe(tag,0):big32(tag,0);
            if(ext>0 && ext<=tag.length) position=version==4?ext:Math.min(tag.length,4+ext);
        }
        int frameHeader=version==2?6:10;
        ArrayList<Entry> entries=new ArrayList<>();
        while(position+frameHeader<=tag.length) {
            int idLength=version==2?3:4;
            String id=new String(tag,position,idLength,StandardCharsets.ISO_8859_1);
            if(id.trim().isEmpty() || id.charAt(0)==0) break;
            int frameSize=version==2?big24(tag,position+3):version==4?syncSafe(tag,position+4):big32(tag,position+4);
            if(frameSize<=0 || frameSize>tag.length-position-frameHeader) break;
            boolean unsupportedFlags=version>=3 && (tag[position+8]!=0 || tag[position+9]!=0);
            int payload=position+frameHeader;
            if(!unsupportedFlags && ("SYLT".equals(id) || (version==2 && "SLT".equals(id))))
                parseSynchronized(tag,payload,frameSize,entries);
            else if(!unsupportedFlags && ("USLT".equals(id) || (version==2 && "ULT".equals(id))))
                parseLrcText(tag,payload,frameSize,entries);
            position=payload+frameSize;
        }
        return group(entries);
    }

    private static void parseSynchronized(byte[] data,int start,int length,List<Entry> output) {
        if(length<7) return;
        int encoding=data[start]&255, timestampFormat=data[start+4]&255;
        if(timestampFormat!=1 && timestampFormat!=2) return;
        Charset charset=charset(encoding);
        int cursor=skipTerminated(data,start+6,start+length,encoding);
        while(cursor<start+length) {
            int textEnd=findTerminator(data,cursor,start+length,encoding);
            if(textEnd<0) break;
            String text=new String(data,cursor,textEnd-cursor,charset);
            int stampAt=afterTerminator(data,textEnd,encoding);
            if(stampAt+4>start+length) break;
            long raw=big32(data,stampAt)&0xffffffffL;
            long time=timestampFormat==1?raw*1000/75:raw;
            text=text.replace('\u0000',' ').trim();
            if(!text.isEmpty()) output.add(new Entry(time,text));
            cursor=stampAt+4;
        }
    }

    private static void parseLrcText(byte[] data,int start,int length,List<Entry> output) {
        if(length<5) return;
        int encoding=data[start]&255;
        int descriptorEnd=findTerminator(data,start+4,start+length,encoding);
        if(descriptorEnd<0) return;
        int lyricsStart=afterTerminator(data,descriptorEnd,encoding);
        if(lyricsStart>=start+length) return;
        String text=new String(data,lyricsStart,start+length-lyricsStart,charset(encoding));
        List<LrcLyrics.Line> parsed=LrcLyrics.parse(text);
        for(LrcLyrics.Line line:parsed) output.add(new Entry(line.timeMs,line.text));
    }

    private static List<LrcLyrics.Line> group(List<Entry> entries) {
        if(entries.isEmpty()) return Collections.emptyList();
        ArrayList<LrcLyrics.Line> result=new ArrayList<>();
        StringBuilder text=new StringBuilder();
        long start=0,last=0;
        for(Entry entry:entries) {
            if(text.length()>0 && entry.timeMs-last>2800) flush(result,text,start);
            if(text.length()==0) start=entry.timeMs;
            String value=entry.text.replace('\r',' ');
            boolean lineBreak=value.indexOf('\n')>=0;
            if(!value.trim().isEmpty()) text.append(value);
            last=entry.timeMs;
            if(lineBreak) flush(result,text,start);
        }
        flush(result,text,start);
        return result;
    }
    private static void flush(List<LrcLyrics.Line> result,StringBuilder text,long time) {
        String line=text.toString().replaceAll("\\s+"," ").trim();
        if(!line.isEmpty()) result.add(new LrcLyrics.Line(time,line));
        text.setLength(0);
    }
    private static Charset charset(int encoding) {
        switch(encoding) {
            case 1: return StandardCharsets.UTF_16;
            case 2: return StandardCharsets.UTF_16BE;
            case 3: return StandardCharsets.UTF_8;
            default: return StandardCharsets.ISO_8859_1;
        }
    }
    private static int skipTerminated(byte[] data,int from,int limit,int encoding) {
        int end=findTerminator(data,from,limit,encoding);
        return end<0?limit:afterTerminator(data,end,encoding);
    }
    private static int findTerminator(byte[] data,int from,int limit,int encoding) {
        if(encoding==1 || encoding==2) {
            int p=from;
            if(encoding==1 && p+1<limit && ((data[p]&255)==0xfe && (data[p+1]&255)==0xff ||
                    (data[p]&255)==0xff && (data[p+1]&255)==0xfe)) p+=2;
            for(;p+1<limit;p+=2) if(data[p]==0 && data[p+1]==0) return p;
            return -1;
        }
        for(int p=from;p<limit;p++) if(data[p]==0) return p;
        return -1;
    }
    private static int afterTerminator(byte[] data,int terminator,int encoding) {
        return terminator+(encoding==1 || encoding==2?2:1);
    }
    private static int syncSafe(byte[] data,int offset) {
        if(offset+4>data.length) return -1;
        for(int i=0;i<4;i++) if((data[offset+i]&0x80)!=0) return -1;
        return ((data[offset]&0x7f)<<21)|((data[offset+1]&0x7f)<<14)|((data[offset+2]&0x7f)<<7)|(data[offset+3]&0x7f);
    }
    private static int big32(byte[] data,int offset) {
        if(offset+4>data.length) return -1;
        long value=((long)(data[offset]&255)<<24)|((long)(data[offset+1]&255)<<16)|
                ((long)(data[offset+2]&255)<<8)|(data[offset+3]&255L);
        return value>Integer.MAX_VALUE?-1:(int)value;
    }
    private static int big24(byte[] data,int offset) {
        if(offset+3>data.length) return -1;
        return ((data[offset]&255)<<16)|((data[offset+1]&255)<<8)|(data[offset+2]&255);
    }
    private static byte[] readExact(InputStream input,int length) throws IOException {
        if(length<0) return null;
        ByteArrayOutputStream output=new ByteArrayOutputStream(length);
        byte[] buffer=new byte[Math.min(8192,Math.max(1,length))];
        int read,total=0;
        while(total<length && (read=input.read(buffer,0,Math.min(buffer.length,length-total)))!=-1) {
            output.write(buffer,0,read); total+=read;
        }
        return total==length?output.toByteArray():null;
    }
    private EmbeddedLyrics() { }
}
