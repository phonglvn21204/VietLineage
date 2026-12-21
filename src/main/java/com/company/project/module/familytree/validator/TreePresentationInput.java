package com.company.project.module.familytree.validator;

import com.company.project.module.familytree.exception.GenealogyException;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

@Component
public class TreePresentationInput {
    public String view(String value) {
        if (value == null || value.length() > 512 || !value.matches("[A-Za-z0-9:_,.\\-]+")
                || (!value.equals("appearance") && (!value.startsWith("layout:") || value.length() == 7))) {
            invalid();
        }
        return value;
    }

    public void validate(String view, JsonNode value) {
        if (value == null || !value.isObject()) {
            invalid();
        }
        if (view.equals("appearance")) {
            appearance(value);
        } else {
            if (value.size() > 10000) {
                invalid();
            }
            value.fields().forEachRemaining(entry -> {
                if (!entry.getKey().matches("p:[1-9][0-9]{0,15}|r:[1-9][0-9]{0,15}:[1-9][0-9]{0,15}")) {
                    invalid();
                }
                fields(entry.getValue(), Set.of("x", "y"));
                number(entry.getValue().get("x"), -2000000, 2000000);
                number(entry.getValue().get("y"), -2000000, 2000000);
            });
        }
    }

    private void appearance(JsonNode value) {
        fields(value, Set.of("backgroundColor", "pattern", "font", "fontSize", "imageOpacity", "imageUrl", "decorations"));
        if (!text(value.get("backgroundColor")).matches("#[0-9a-fA-F]{6}")
                || !Set.of("dots", "plain").contains(text(value.get("pattern")))
                || !Set.of("be-vietnam", "noto-serif").contains(text(value.get("font")))
                || value.get("fontSize") == null || !value.get("fontSize").isIntegralNumber()
                || !value.get("fontSize").canConvertToInt() || !Set.of(14, 16, 18).contains(value.get("fontSize").asInt())) {
            invalid();
        }
        number(value.get("imageOpacity"), 0.05, 0.5);
        if (value.has("imageUrl")) {
            image(text(value.get("imageUrl")));
        }
        JsonNode decorations = value.get("decorations");
        if (decorations == null || !decorations.isArray() || decorations.size() > 6) {
            invalid();
        }
        Set<String> ids = new HashSet<>();
        for (JsonNode item : decorations) {
            fields(item, Set.of("id", "art", "x", "y", "size"));
            String id = text(item.get("id"));
            if (!id.matches("[A-Za-z0-9_-]{1,80}") || !ids.add(id)
                    || !Set.of("dragon", "phoenix", "emerald", "pearl").contains(text(item.get("art")))) {
                invalid();
            }
            number(item.get("x"), 0, 100);
            number(item.get("y"), 0, 100);
            number(item.get("size"), 5, 60);
        }
    }

    private void image(String value) {
        if (value.length() > 11200000 || !value.matches("data:image/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+")) {
            invalid();
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(value.substring(value.indexOf(',') + 1));
        } catch (IllegalArgumentException exception) {
            invalid();
            return;
        }
        if (bytes.length < 16 || bytes.length > 8 * 1024 * 1024) {
            invalid();
        }
        boolean png = value.startsWith("data:image/png;") && bytes[0] == (byte) 137
                && bytes[1] == 80 && bytes[2] == 78 && bytes[3] == 71
                && bytes[4] == 13 && bytes[5] == 10 && bytes[6] == 26 && bytes[7] == 10;
        boolean jpeg = value.startsWith("data:image/jpeg;") && bytes[0] == (byte) 255
                && bytes[1] == (byte) 216 && bytes[2] == (byte) 255;
        boolean webp = value.startsWith("data:image/webp;") && bytes[0] == 82 && bytes[1] == 73
                && bytes[2] == 70 && bytes[3] == 70 && bytes[8] == 87 && bytes[9] == 69
                && bytes[10] == 66 && bytes[11] == 80;
        if (!png && !jpeg && !webp) {
            invalid();
        }
    }

    private String text(JsonNode node) {
        return node != null && node.isTextual() ? node.textValue() : "";
    }

    private void fields(JsonNode value, Set<String> allowed) {
        if (value == null || !value.isObject()) {
            invalid();
        }
        value.fieldNames().forEachRemaining(field -> {
            if (!allowed.contains(field)) {
                invalid();
            }
        });
    }

    private void number(JsonNode node, double min, double max) {
        if (node == null || !node.isNumber() || !Double.isFinite(node.doubleValue())
                || node.doubleValue() < min || node.doubleValue() > max) {
            invalid();
        }
    }

    private void invalid() {
        throw new GenealogyException("INVALID_PRESENTATION", "Invalid tree presentation", HttpStatus.BAD_REQUEST);
    }
}
