package com.voipbird.omnicrm.util;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
public final class Hashing {
    private static final SecureRandom RANDOM=new SecureRandom();
    private Hashing(){}
    public static String randomToken(){byte[] b=new byte[32]; RANDOM.nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
    public static String sha256(String value){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public static boolean constantTimeHashEquals(String a,String b){return a!=null&&b!=null&&MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII),b.getBytes(StandardCharsets.US_ASCII));}
}
