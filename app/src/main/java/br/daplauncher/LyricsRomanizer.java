package br.daplauncher;

import android.os.Build;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Locale;

/** Script-to-Latin conversion for lyrics already available on the device. */
final class LyricsRomanizer {
    private static final HashMap<Integer,String> KANA=new HashMap<>();
    static {
        String[] rows={
                "あいうえお:a i u e o", "かきくけこ:ka ki ku ke ko", "さしすせそ:sa shi su se so",
                "たちつてと:ta chi tsu te to", "なにぬねの:na ni nu ne no", "はひふへほ:ha hi fu he ho",
                "まみむめも:ma mi mu me mo", "やゆよ:ya yu yo", "らりるれろ:ra ri ru re ro",
                "わゐゑを:wa wi we o", "がぎぐげご:ga gi gu ge go", "ざじずぜぞ:za ji zu ze zo",
                "だぢづでど:da ji zu de do", "ばびぶべぼ:ba bi bu be bo", "ぱぴぷぺぽ:pa pi pu pe po"
        };
        for(String row:rows) {
            String[] halves=row.split(":");
            int[] chars=halves[0].codePoints().toArray();
            String[] sounds=halves[1].split(" ");
            for(int i=0;i<chars.length;i++) { KANA.put(chars[i],sounds[i]); KANA.put(chars[i]+0x60,sounds[i]); }
        }
        KANA.put(0x3093,"n"); KANA.put(0x30f3,"n");
        KANA.put(0x3041,"a"); KANA.put(0x3043,"i"); KANA.put(0x3045,"u"); KANA.put(0x3047,"e"); KANA.put(0x3049,"o");
        KANA.put(0x30a1,"a"); KANA.put(0x30a3,"i"); KANA.put(0x30a5,"u"); KANA.put(0x30a7,"e"); KANA.put(0x30a9,"o");
        KANA.put(0x3083,"ya"); KANA.put(0x3085,"yu"); KANA.put(0x3087,"yo");
        KANA.put(0x30e3,"ya"); KANA.put(0x30e5,"yu"); KANA.put(0x30e7,"yo");
        KANA.put(0x3063,""); KANA.put(0x30c3,"");
        KANA.put(0x30f4,"vu");
        KANA.put(0x30fc,"~");
    }

    static String romanize(String input) {
        if(input==null || input.isEmpty()) return input;
        String icu=icuRomanize(input);
        if(icu!=null) return icu;
        StringBuilder out=new StringBuilder(input.length()+8);
        boolean geminate=false;
        int[] points=input.codePoints().toArray();
        for(int i=0;i<points.length;i++) {
            int cp=points[i];
            if(cp>=0xac00 && cp<=0xd7a3) {
                appendHangul(out,cp); continue;
            }
            if(cp==0x3063 || cp==0x30c3) { geminate=true; continue; }
            if(cp==0x30fc) { repeatLastVowel(out); continue; }
            String kana=KANA.get(cp);
            if(kana!=null) {
                if(isSmallY(cp) && out.length()>0 && out.charAt(out.length()-1)=='i') out.setLength(out.length()-1);
                if(geminate && !kana.isEmpty()) {
                    if(kana.startsWith("ch")) out.append('t');
                    else if(isConsonant(kana.charAt(0))) out.append(kana.charAt(0));
                    geminate=false;
                }
                if(cp==0x3093 || cp==0x30f3) {
                    int next=i+1<points.length?points[i+1]:0;
                    String nextKana=KANA.get(next);
                    if(nextKana!=null && !nextKana.isEmpty() && "aiueoy".indexOf(nextKana.charAt(0))>=0) out.append("n'");
                    else out.append(kana);
                } else out.append(kana);
                continue;
            }
            out.appendCodePoint(cp);
        }
        return out.toString();
    }
    private static String icuRomanize(String input) {
        if(Build.VERSION.SDK_INT<29) return null;
        try {
            Class<?> type=Class.forName("android.icu.text.Transliterator");
            Method factory=type.getMethod("getInstance",String.class);
            Object transliterator=factory.invoke(null,"Any-Latin; Latin-ASCII");
            return (String)type.getMethod("transliterate",String.class).invoke(transliterator,input);
        } catch(Exception ignored) { return null; }
    }
    private static boolean isSmallY(int cp) {
        return cp==0x3083 || cp==0x3085 || cp==0x3087 || cp==0x30e3 || cp==0x30e5 || cp==0x30e7;
    }
    private static boolean isConsonant(char c) { return "bcdfghjklmnpqrstvwxyz".indexOf(Character.toLowerCase(c))>=0; }
    private static void repeatLastVowel(StringBuilder out) {
        for(int i=out.length()-1;i>=0;i--) if("aeiou".indexOf(Character.toLowerCase(out.charAt(i)))>=0) {
            out.append(out.charAt(i)); return;
        }
    }
    private static void appendHangul(StringBuilder out,int cp) {
        int index=cp-0xac00;
        int initial=index/(21*28), vowel=(index%588)/28, finalSound=index%28;
        String[] initials={"g","kk","n","d","tt","r","m","b","pp","s","ss","","j","jj","ch","k","t","p","h"};
        String[] vowels={"a","ae","ya","yae","eo","e","yeo","ye","o","wa","wae","oe","yo","u","wo","we","wi","yu","eu","ui","i"};
        String[] finals={"","k","k","ks","n","nj","nh","t","l","lk","lm","lb","ls","lt","lp","lh","m","p","ps","t","t","ng","t","t","k","t","p","t"};
        out.append(initials[initial]).append(vowels[vowel]).append(finals[finalSound]);
    }
    private LyricsRomanizer() { }
}
