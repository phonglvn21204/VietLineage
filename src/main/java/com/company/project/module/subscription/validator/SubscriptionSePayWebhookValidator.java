package com.company.project.module.subscription.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.integration.sepay.SePayIncomingTransaction;
import com.company.project.module.subscription.support.SubscriptionSePayGateway;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Ordinary SePay Webhooks contract; independent of the donation Bank Hub IPN. */
@Component
@RequiredArgsConstructor
public class SubscriptionSePayWebhookValidator {
    private static final Set<String> FIELDS = Set.of("id", "gateway", "transactionDate", "accountNumber",
            "subAccount", "code", "content", "transferType", "description", "transferAmount", "accumulated",
            "referenceCode");
    private static final DateTimeFormatter BANK_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private final ObjectMapper json;

    public SePayIncomingTransaction parse(String raw) {
        if (raw == null || raw.length() > 16384) {
            throw invalid();
        }
        try {
            JsonNode body = json.readerFor(JsonNode.class).with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(raw);
            if (body == null || !body.isObject()) {
                throw invalid();
            }
            body.fieldNames().forEachRemaining(key -> {
                if (!FIELDS.contains(key)) {
                    throw invalid();
                }
            });
            JsonNode id = body.get("id");
            if (id == null || !id.isIntegralNumber() || !id.canConvertToLong() || id.longValue() <= 0) {
                throw invalid();
            }
            String bank = text(body, "gateway", 64, true);
            String account = text(body, "accountNumber", 64, true);
            String va = text(body, "subAccount", 128, false);
            String code = text(body, "code", 128, false);
            String content = text(body, "content", 2000, false);
            if (!body.hasNonNull("content")) {
                throw invalid();
            }
            content = Objects.toString(content, "");
            String reference = text(body, "referenceCode", 128, false);
            String direction = text(body, "transferType", 3, true);
            if (!Set.of("in", "out").contains(direction)) {
                throw invalid();
            }
            BigDecimal amount = amount(body.get("transferAmount"));
            LocalDateTime date = LocalDateTime.parse(text(body, "transactionDate", 19, true), BANK_DATE);
            if (date.getYear() < 1) {
                throw invalid();
            }
            // Hash financial evidence in stable order so JSON formatting cannot break replay detection.
            String evidence = json.writeValueAsString(List.of(id.longValue(), bank, account,
                    Objects.toString(va, ""), Objects.toString(code, ""), content, direction,
                    amount.toPlainString(), date.toString(), Objects.toString(reference, "")));
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(evidence.getBytes(StandardCharsets.UTF_8)));
            return new SePayIncomingTransaction(SubscriptionSePayGateway.WEBHOOK_NAMESPACE, id.asText(), bank,
                    account, va, code, content, "in".equals(direction) ? "credit" : "debit", amount, reference, date, digest);
        } catch (IOException | DateTimeException ex) {
            throw invalid();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private String text(JsonNode body, String field, int max, boolean required) {
        JsonNode node = body.get(field);
        if (node == null || node.isNull()) {
            if (required) {
                throw invalid();
            }
            return null;
        }
        if (!node.isTextual() || node.textValue().length() > max
                || node.textValue().codePoints().anyMatch(Character::isISOControl)
                || required && node.textValue().isBlank()) {
            throw invalid();
        }
        return node.textValue().isEmpty() ? null : node.textValue();
    }

    private BigDecimal amount(JsonNode node) {
        if (node == null || !node.isIntegralNumber() || node.decimalValue().signum() <= 0
                || node.decimalValue().compareTo(new BigDecimal("999999999999")) > 0) {
            throw invalid();
        }
        return node.decimalValue().setScale(0);
    }

    private BadRequestException invalid() {
        return new BadRequestException("Invalid SePay webhook");
    }
}
