package com.recoverit.app;
import java.io.*;
import java.util.*;
public class RecoveryRulesTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
 check(RecoveryRules.kind(null,"PHOTO.JPG").equals("Images"));check(RecoveryRules.kind("video/mp4","a").equals("Videos"));check(RecoveryRules.kind(null,"a.flac").equals("Audio"));check(RecoveryRules.kind(null,"a.pdf").equals("Other files"));
 check(RecoveryRules.safeName("../a\\b.png").equals(".._a_b.png"));check(RecoveryRules.safeName("..").equals("recovered-file"));check(RecoveryRules.safeName("a".repeat(200)+".jpg").length()==180);check(RecoveryRules.safeName("a".repeat(200)+".jpg").endsWith(".jpg"));
 for(int n:new int[]{0,1,65535,65536,65537,2000000}){byte[] b=new byte[n];new Random(42).nextBytes(b);ByteArrayOutputStream out=new ByteArrayOutputStream();check(RecoveryRules.copy(new ByteArrayInputStream(b),out)==n);check(Arrays.equals(b,out.toByteArray()));}
 try{RecoveryRules.copy(new ByteArrayInputStream(new byte[3]),new OutputStream(){public void write(int b)throws IOException{throw new IOException("full");}});throw new AssertionError("expected IOException");}catch(IOException expected){}
 System.out.println("All recovery helper tests passed.");
 }
}
