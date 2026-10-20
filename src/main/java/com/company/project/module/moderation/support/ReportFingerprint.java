package com.company.project.module.moderation.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.TreeSet;

/** Input must already be strictly validated/normalized; no runtime key or policy is installed here. */
public final class ReportFingerprint {
    public static final int VERSION = 1;
    private static final ObjectMapper JSON = new ObjectMapper();

    private ReportFingerprint() {
    }

    public static String compute(byte[] key, long reporterId, long clanId, ObjectNode semanticInput) {
        if (key == null || key.length < 32 || reporterId <= 0 || clanId <= 0 || semanticInput == null) {
            throw new IllegalArgumentException("Report fingerprint inputs unavailable");
        }
        ObjectNode envelope = JSON.createObjectNode();
        envelope.put("schema", VERSION);
        envelope.put("domain", "VIETLINEAGE_REPORT_CREATE");
        envelope.put("reporter", reporterId);
        envelope.put("clan", clanId);
        envelope.set("input", sorted(semanticInput));
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.clone(), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(JSON.writeValueAsBytes(envelope)));
        } catch (GeneralSecurityException | JsonProcessingException error) {
            throw new IllegalStateException("Report fingerprint unavailable");
        }
    }

    private static JsonNode sorted(JsonNode input) {
        if (input.isObject()) {
            ObjectNode output = JSON.createObjectNode();
            TreeSet<String> names = new TreeSet<>();
            input.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                output.set(name, sorted(input.get(name)));
            }
            return output;
        }
        if (input.isArray()) {
            ArrayNode output = JSON.createArrayNode();
            input.forEach(value -> output.add(sorted(value)));
            return output;
        }
        return input.deepCopy();
    }
}
