package com.voipbird.omnicrm.sales;

import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import com.voipbird.omnicrm.exception.ApiException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.awt.Color;
import java.io.*;
import java.math.*;
import java.util.*;

final class SalesPdf {
    private static final Color INK=new Color(26,47,70), BLUE=new Color(13,96,132);
    private final BaseFont face;
    private final Document page=new Document(PageSize.A4,36,36,40,40);

    SalesPdf() throws IOException {
        try(var stream=Objects.requireNonNull(getClass().getResourceAsStream("/net/sf/jasperreports/fonts/dejavu/DejaVuSans.ttf"))){
            face=BaseFont.createFont("DejaVuSans.ttf",BaseFont.IDENTITY_H,true,false,stream.readAllBytes(),null);
        }
    }
    private static String text(JsonNode node,String key){return node.path(key).asText("");}
    private static String join(JsonNode n,String... keys){
        var parts=new StringJoiner(" · ");
        for(String key:keys)if(!text(n,key).isBlank())parts.add(text(n,key));
        return parts.toString();
    }
    private PdfPTable table(float... widths){
        var t=new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setSplitLate(false);
        t.setSpacingBefore(8);
        return t;
    }
    private void cell(PdfPTable table,String value,int size,boolean heading,boolean right){
        var c=new PdfPCell(new Phrase(value,new Font(face,size,Font.NORMAL,heading?Color.WHITE:INK)));
        c.setRunDirection(PdfWriter.RUN_DIRECTION_LTR);
        c.setHorizontalAlignment(right?Element.ALIGN_RIGHT:Element.ALIGN_LEFT);
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(new Color(222,230,236));
        c.setPadding(5);
        c.setLeading(0,1.35f);
        if(heading)c.setBackgroundColor(BLUE);
        table.addCell(c);
    }
    private void line(String value,int size){
        if(value.isBlank())return;
        var t=table(1);
        cell(t,value,size,false,false);
        page.add(t);
    }
    private void row(PdfPTable t,boolean header,String... values){
        for(int i=0;i<values.length;i++)cell(t,values[i],8,header,i>0);
    }
    private static String money(BigDecimal value){return value.setScale(2,RoundingMode.HALF_UP).toPlainString();}

    byte[] render(JsonNode saved,String number,boolean invoice) throws IOException {
        var out=new ByteArrayOutputStream();
        PdfWriter.getInstance(page,out);
        page.open();
        try(page) {
            var c=saved.path("company");
            var b=saved.path("billing");
            var d=JsonMapper.builder().build().treeToValue(saved.path("document"),SalesData.Estimate.class);
            String logo=text(c,"logo");
            if(!logo.isEmpty()){
                var image=Image.getInstance(Base64.getDecoder().decode(logo.substring(22)));
                image.scaleToFit(155,52);
                page.add(image);
            }
            line((invoice?(text(c,"trn").isBlank()?"Invoice":"Tax invoice"):"Estimate")+"   "+number,17);
            line(join(c,"name","address","email","phone")+(text(c,"trn").isBlank()?"":" · TRN "+text(c,"trn")),10);
            line((invoice?"Bill to":"Prepared for")+"   "+join(b,"name","arabic","email")+
                (text(b,"tin").isBlank()?"":" · TIN "+text(b,"tin")),11);
            for(String suffix:new String[]{"","_ar"})
                line(join(b,"bill_attention"+suffix,"bill_street"+suffix,"bill_street2"+suffix,"bill_city"+suffix,
                    "bill_state"+suffix,"bill_zip"+suffix,"bill_country"+suffix),9);
            line("Issued "+d.date()+(invoice?"    Due "+text(saved,"due"):d.expiry()==null?"":"    Valid until "+d.expiry())
                +"    "+join(saved.path("document"),"reference","salesperson","project"),9);
            line(text(saved.path("document"),"subject"),11);
            var t=table(38,10,15,9,12,16);
            row(t,true,"Product / description","Qty","Rate","Disc.","Tax","Amount");
            t.setHeaderRows(1);
            var total=BigDecimal.ZERO;
            var tax=BigDecimal.ZERO;
            var groups=new TreeMap<BigDecimal,BigDecimal[]>();
            for(var l:d.lines()){
                var amount=l.amount(d.inclusive());
                var vat=d.inclusive()?amount.multiply(l.tax()).divide(BigDecimal.valueOf(100).add(l.tax()),2,RoundingMode.HALF_UP)
                    :amount.subtract(l.quantity().multiply(l.rate()).multiply(BigDecimal.ONE.subtract(l.discount().movePointLeft(2))).setScale(2,RoundingMode.HALF_UP));
                var group=groups.computeIfAbsent(l.tax(),k->new BigDecimal[]{BigDecimal.ZERO,BigDecimal.ZERO});
                group[0]=group[0].add(amount.subtract(vat));
                group[1]=group[1].add(vat);
                total=total.add(amount);
                tax=tax.add(vat);
                row(t,false,l.product()+"\n"+Objects.toString(l.description(),""),l.quantity().toPlainString(),money(l.rate()),
                    l.discount()+"%",money(vat)+"\n"+l.tax()+"%",money(amount));
            }
            if(total.compareTo(new BigDecimal(text(saved,"amount")))!=0)throw ApiException.conflict("Check saved totals before sending.");
            page.add(t);
            var summary=table(2,1,1);
            row(summary,true,"Tax "+(d.inclusive()?"inclusive":"exclusive")+" · "+d.currency(),"Taxable","Tax");
            groups.forEach((rate,g)->row(summary,false,rate+"%",money(g[0]),money(g[1])));
            row(summary,false,"Subtotal",money(total.subtract(tax)),money(tax));
            page.add(summary);
            line("Total   "+d.currency()+" "+money(total)+(invoice?"      Balance due   "+d.currency()+" "+text(saved,"balance"):""),12);
            line(text(saved,"mode"),9);
            if(!join(c,"bank","beneficiary","account","iban","swift").isBlank()){
                line("Payment details · "+text(c,"currency"),10);
                for(String key:new String[]{"bank","beneficiary","account","iban","swift"})
                    if(!text(c,key).isBlank())line(key.toUpperCase(Locale.ROOT)+"   "+text(c,key),9);
            }
            for(String key:new String[]{"notes","terms"}){
                var value=text(saved.path("document"),key);
                if(!value.isBlank())line((key.equals("notes")?"Notes":"Terms and conditions")+"\n"+value,9);
            }
        }
        return out.toByteArray();
    }
}
