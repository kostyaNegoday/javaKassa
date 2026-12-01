package dev.kassa;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Reconciliation {
    private Reconciliation(){}

    public record Payment(String providerRef, UUID orderId, long amountKopecks) {}
    public enum Kind { DUPLICATE, ONLYPROVIDER, ONLYCALL, ORDERMISMATCH, AMOUNTMISMATCH}
    public record Issue(Kind kind, String providerRef, Payment local, Payment provider){}

    public static List<Payment> read(Reader source) throws IOException{
        var reader = new BufferedReader((source));
        if(!"provider_ref,order_id,amount_kopecks".equals(reader.readLine())) throw new IllegalArgumentException("Expected CSV header: provider_ref,order_id,amount_kopecks");

        var rows = new ArrayList<Payment>();
        int num = 1;
        for (String line; (line = reader.readLine()) != null;){
            num++;
            if (line.isBlank()) continue;
            String[] cells = line.split(",", -1);
            try {
                if(cells.length != 3 ||!cells[0].matches(("[A-Za-z0-9_-]{1,80}"))){
                    throw new IllegalArgumentException();
                }
                UUID id = UUID.fromString((cells[1]));
                long amount = Long.parseLong((cells[2]));
                if(!id.toString().equalsIgnoreCase(cells[1]) || amount <= 0){
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException e){
                throw new IllegalArgumentException("Invalid CSV row " + num, e);
            }
        }
        return rows;
    }

    public static List<Issue> compare(List<Payment> local, List<Payment> provider) {
        Map<String, Payment> localByRef = new LinkedHashMap<>();
        for (Payment payment : local){
            localByRef.put(payment.providerRef(), payment);
        }

        var issues = new ArrayList<Issue>();
        var seen = new java.util.HashSet<String>();
        for (Payment row : provider){
            String ref = row.providerRef();
            if (!seen.add(ref)){
                issues.add(new Issue(Kind.DUPLICATE, ref, null, row));
                continue;
            }
            Payment expected = localByRef.remove(ref);
            if(expected==null){
                issues.add(new Issue(Kind.ONLYPROVIDER, ref, null, row));
            } else{
                if (!expected.orderId().equals(row.orderId())){
                    issues.add(new Issue(Kind.ORDERMISMATCH, ref, expected, row));
                }
                if (expected.amountKopecks() != row.amountKopecks()) {
                    issues.add(new Issue(Kind.AMOUNTMISMATCH, ref, expected, row));
                }
            }
        }
        for (Payment payment : localByRef.values()) {
            issues.add(new Issue(Kind.ONLYCALL, payment.providerRef(), payment, null));
        }
        return issues;
    }

}
