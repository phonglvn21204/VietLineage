package com.company.project.module.donation.validator;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.module.donation.model.SePayIncomingTransaction;
import com.company.project.module.donation.support.DonationJsonInput;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SePayIpnValidator {
    private static final Set<String> FIELDS = Set.of("gateway", "transaction_date", "account_number",
            "bank_account_xid", "va", "payment_code", "content", "transfer_type", "amount",
            "reference_code", "accumulated", "transaction_id", "id", "bank_account_id");
    private static final DateTimeFormatter BANK_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private final DonationJsonInput input;
    private final ObjectMapper json;

    public SePayIncomingTransaction parse(String raw) {
        JsonNode body = input.read(raw, FIELDS);
        // Sandbox adds legacy metadata. Neither field replaces the authoritative XID/transaction_id.
        DonationJsonInput.id(body, "id");
        text(body, "bank_account_id", 128, false);
        return normalize(text(body, "bank_account_xid", 128, true), text(body, "transaction_id", 128, true),
                text(body, "gateway", 64, true), text(body, "account_number", 64, true),
                text(body, "va", 128, false), text(body, "payment_code", 128, false),
                content(body), text(body, "transfer_type", 8, true), amount(body.get("amount")),
                text(body, "reference_code", 128, false), date(body.get("transaction_date")));
    }

    public SePayIncomingTransaction normalize(String account, String transaction, String gateway,
            String number, String va, String code, String content, String direction, BigDecimal amount,
            String reference, LocalDateTime date) {
        requireText(account, 128, true);
        requireText(transaction, 128, true);
        requireText(gateway, 64, true);
        requireText(number, 64, true);
        requireText(va, 128, false);
        requireText(code, 128, false);
        requireText(reference, 128, false);
        if (content == null || content.length() > 2000 || content.codePoints().anyMatch(Character::isISOControl)
                || !Set.of("credit", "debit").contains(direction) || date == null || date.getYear() < 1
                || date.getYear() > 9999 || date.getNano() != 0 || amount == null || amount.signum() < 0
                || amount.compareTo(new BigDecimal("999999999999")) > 0 || amount.stripTrailingZeros().scale() > 0) {
            throw DonationException.invalidRequest();
        }
        BigDecimal whole = amount.setScale(0);
        try {
            // Length-delimited JSON fields avoid concatenation collisions; neither digest nor errors expose content.
            String serialized = json.writeValueAsString(List.of(account, transaction, number,
                    va == null ? "" : va, content, direction, whole.toPlainString(), date.toString()));
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(serialized.getBytes(StandardCharsets.UTF_8)));
            return new SePayIncomingTransaction(account, transaction, gateway, number, va, code, content,
                    direction, whole, reference, date, digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable");
        } catch (IOException ex) {
            throw DonationException.invalidRequest();
        }
    }

    private String text(JsonNode body, String key, int max, boolean required) {
        JsonNode node = body.get(key);
        if (node == null || node.isNull()) {
            if (required) {
                throw DonationException.invalidRequest();
            }
            return null;
        }
        if (!node.isTextual()) {
            throw DonationException.invalidRequest();
        }
        String value = node.textValue();
        if (!required && value.isEmpty()) {
            return null;
        }
        requireText(value, max, required);
        return value;
    }

    private void requireText(String value, int max, boolean required) {
        if (value == null) {
            if (required) {
                throw DonationException.invalidRequest();
            }
        } else if (value.isBlank() || !value.equals(value.strip()) || value.length() > max
                || value.codePoints().anyMatch(Character::isISOControl)) {
            throw DonationException.invalidRequest();
        }
    }

    private String content(JsonNode body) {
        JsonNode value = body.get("content");
        if (value == null || !value.isTextual()) {
            throw DonationException.invalidRequest();
        }
        return value.textValue();
    }

    private BigDecimal amount(JsonNode node) {
        if (node == null || !node.isNumber()) {
            throw DonationException.invalidRequest();
        }
        return node.decimalValue();
    }

    private LocalDateTime date(JsonNode node) {
        try {
            if (node != null && node.isIntegralNumber() && node.canConvertToLong()) {
                return LocalDateTime.ofInstant(Instant.ofEpochSecond(node.longValue()), DonationWindow.BUSINESS_ZONE);
            }
            if (node == null || !node.isTextual() || node.textValue().length() > 40) {
                throw DonationException.invalidRequest();
            }
            String value = node.textValue();
            if (value.matches("[0-9]{10}")) {
                return LocalDateTime.ofInstant(Instant.ofEpochSecond(Long.parseLong(value)), DonationWindow.BUSINESS_ZONE);
            }
            if (value.contains("T")) {
                try {
                    return OffsetDateTime.parse(value).atZoneSameInstant(DonationWindow.BUSINESS_ZONE).toLocalDateTime();
                } catch (DateTimeParseException ex) {
                    return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                }
            }
            return LocalDateTime.parse(value, BANK_DATE);
        } catch (DateTimeException | NumberFormatException ex) {
            throw DonationException.invalidRequest();
        }
    }
}
