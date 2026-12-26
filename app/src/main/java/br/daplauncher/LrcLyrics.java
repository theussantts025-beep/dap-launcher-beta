package br.daplauncher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LrcLyrics {
    static final class Line {
        final long timeMs;
        final String text;
        Line(long timeMs,String text) { this.timeMs=timeMs; this.text=text; }
    }
    private static final Pattern STAMP=Pattern.compile("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?\\]");

    static List<Line> parse(String source) {
        ArrayList<Line> lines=new ArrayList<>();
        if(source==null) return lines;
        for(String raw:source.split("\\r?\\n")) {
            Matcher matcher=STAMP.matcher(raw);
            ArrayList<Long> times=new ArrayList<>();
            int end=0;
            while(matcher.find()) {
                long minutes=Long.parseLong(matcher.group(1));
                long seconds=Long.parseLong(matcher.group(2));
                String fraction=matcher.group(3);
                long millis=0;
                if(fraction!=null) {
                    if(fraction.length()==1) millis=Long.parseLong(fraction)*100;
                    else if(fraction.length()==2) millis=Long.parseLong(fraction)*10;
                    else millis=Long.parseLong(fraction);
                }
                times.add(minutes*60000+seconds*1000+millis);
                end=matcher.end();
            }
            String text=raw.substring(end).trim();
            if(text.isEmpty()) continue;
            for(Long time:times) lines.add(new Line(time,text));
        }
        Collections.sort(lines,Comparator.comparingLong(line->line.timeMs));
        return lines;
    }

    static int indexAt(List<Line> lines,long positionMs) {
        int low=0,high=lines.size()-1,result=-1;
        while(low<=high) {
            int mid=(low+high)>>>1;
            if(lines.get(mid).timeMs<=positionMs) { result=mid; low=mid+1; }
            else high=mid-1;
        }
        return result;
    }
}
