package com.recoverit.app;

import java.util.Locale;
import java.io.*;

final class RecoveryRules {
    static String kind(String mime, String name) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if(m.startsWith("image/") || n.matches(".*\\.(jpg|jpeg|png|gif|webp|heic|heif|bmp|dng|avif)$")) return "Images";
        if(m.startsWith("video/") || n.matches(".*\\.(mp4|mov|mkv|webm|avi|3gp|m4v)$")) return "Videos";
        if(m.startsWith("audio/") || n.matches(".*\\.(mp3|wav|m4a|aac|ogg|opus|flac|amr)$")) return "Audio";
        return "Other files";
    }
    static String safeName(String name) {
        String n = name == null ? "" : name.replaceAll("[\\p{Cntrl}/\\\\]", "_").trim();
        if(n.isEmpty() || n.equals(".") || n.equals("..")) return "recovered-file";
        if(n.length() > 180) { int dot=n.lastIndexOf('.'); String ext=dot>0 && n.length()-dot<=16 ? n.substring(dot) : ""; n=n.substring(0,180-ext.length())+ext; }
        return n;
    }
    static long copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536]; long count=0; int read;
        while((read=in.read(buffer))!=-1) { if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Copy interrupted"); if(read==0) continue; out.write(buffer,0,read); count+=read; }
        out.flush(); return count;
    }
}
