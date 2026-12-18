package com.voipbird.omnicrm.integration.meta;
import java.util.*;
import com.voipbird.omnicrm.exception.ApiException;
public final class WhatsAppMediaTypes {
    private WhatsAppMediaTypes(){}
    public static final int LIMIT=16*1024*1024;
    private static final Map<String,String> TYPES=Map.ofEntries(
        Map.entry("jpg","image/jpeg"),Map.entry("jpeg","image/jpeg"),Map.entry("png","image/png"),Map.entry("pdf","application/pdf"),
        Map.entry("txt","text/plain"),Map.entry("doc","application/msword"),Map.entry("xls","application/vnd.ms-excel"),Map.entry("ppt","application/vnd.ms-powerpoint"),
        Map.entry("docx","application/vnd.openxmlformats-officedocument.wordprocessingml.document"),Map.entry("xlsx","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),Map.entry("pptx","application/vnd.openxmlformats-officedocument.presentationml.presentation"));
    public static String filename(String name){String n=name==null?"attachment":name.replaceAll("[^a-zA-Z0-9._ -]","_").strip();if(n.isBlank()||n.equals(".")||n.equals(".."))n="attachment";return n.length()>180?n.substring(n.length()-180):n;}
    public static boolean supported(String mime){return mime!=null&&TYPES.containsValue(mime);}
    public static String mime(String filename,byte[] b){
        int dot=filename.lastIndexOf('.');String mime=dot<0?null:TYPES.get(filename.substring(dot+1).toLowerCase(Locale.ROOT));
        if(mime==null||!valid(mime,b))throw ApiException.bad("Unsupported file type or invalid file content");
        return mime;
    }
    public static boolean valid(String mime,byte[] b){
        if(!supported(mime)||b==null||b.length==0||b.length>LIMIT)return false;
        if(mime.equals("image/jpeg"))return b.length<=5*1024*1024&&prefix(b,255,216,255);
        if(mime.equals("image/png"))return b.length<=5*1024*1024&&prefix(b,137,80,78,71,13,10,26,10);
        if(mime.equals("application/pdf"))return prefix(b,37,80,68,70,45);
        if(mime.contains("openxmlformats"))return prefix(b,80,75,3,4);
        if(mime.equals("text/plain")){for(byte x:b)if(x==0)return false;return true;}
        return prefix(b,208,207,17,224,161,177,26,225);
    }
    private static boolean prefix(byte[] b,int... signature){if(b.length<signature.length)return false;for(int i=0;i<signature.length;i++)if((b[i]&255)!=signature[i])return false;return true;}
    public static String hash(byte[] b){try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
