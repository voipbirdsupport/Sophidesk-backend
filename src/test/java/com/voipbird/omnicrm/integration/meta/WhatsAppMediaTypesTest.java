package com.voipbird.omnicrm.integration.meta;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import com.voipbird.omnicrm.exception.ApiException;
class WhatsAppMediaTypesTest {
 @Test void rejectHtmlDisguisedAsImage(){assertThrows(ApiException.class,()->WhatsAppMediaTypes.mime("x.png","<html>test".getBytes()));}
 @Test void pdfSignatureAccepted(){assertEquals("application/pdf",WhatsAppMediaTypes.mime("x.pdf","%PDF-1.7".getBytes()));}
 @Test void rejectUnsupportedExtension(){assertThrows(ApiException.class,()->WhatsAppMediaTypes.mime("script.exe",new byte[]{1,2,3}));}
 @Test void filenameCannotInjectMultipartHeaders(){assertFalse(WhatsAppMediaTypes.filename("x\r\nContent-Type: x").contains("\n"));}
}
