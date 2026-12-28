package com.picalibrary.android;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

final class ReaderPolicy {
    static int tapDelta(int layout,int mode,float x,float y){
        if(layout==2)return 0;
        if(layout==1)return y<.30f?-1:y>.70f?1:0;
        int edge=x<.28f?-1:x>.72f?1:0;
        return mode==1?-edge:edge;
    }
    static int volumeDelta(int mapping,boolean down,int repeats){
        if(mapping==2||repeats!=0)return 0;
        return down!=(mapping==1)?1:-1;
    }
    static int scrollPage(int first,int last,int center,int current,int count,
                          boolean moving,boolean canUp,boolean canDown){
        if(first<0||last<first||last>=count)return current;
        // Layout-only passes (image resizing, jump, restore) must not override a visible target.
        if(!moving&&current>=first&&current<=last)return current;
        if(!canDown&&canUp&&last==count-1)return last;
        if(!canUp&&first==0)return first;
        return center>=first&&center<=last?center:first;
    }
    static int pageIndex(String text,int count){
        if(text==null||count<=0)return -1;
        String value=text.trim();
        if(value.isEmpty())return -1;
        long page=0;
        for(int i=0;i<value.length();i++){
            int digit=Character.digit(value.charAt(i),10);
            if(digit<0)return -1;
            page=page*10+digit;
            if(page>count)return -1;
        }
        return (int)page-1;
    }
    static int clampPage(int page, int count) { return Math.max(0, Math.min(page, Math.max(0, count - 1))); }
    static String hash(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder text = new StringBuilder();
            for (byte value : digest) text.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return text.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    static int sampleSize(int width, int height, int targetWidth) {
        int sample = 1;
        while (width / (sample * 2) >= Math.max(1, targetWidth) ||
               (long)(width / sample) * (height / sample) > 8_000_000L ||
               Math.max(width, height) / sample > 8192) sample *= 2;
        return sample;
    }
    static boolean isLocalPageUri(String value) {
        if (value == null) return false;
        return value.regionMatches(true, 0, "content://", 0, 10) ||
               value.regionMatches(true, 0, "file://", 0, 7);
    }
    static boolean acknowledge(long sentRevision, long currentRevision) { return sentRevision == currentRevision; }
}
