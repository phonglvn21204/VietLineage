package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationJsonInput;
import com.company.project.module.donation.support.DonationValidation;
import com.company.project.module.donation.validator.RefundDestinationValidator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeSet;

public final class DonationFinancialRequest {
    private final JsonNode body;

    private DonationFinancialRequest(JsonNode body) {
        this.body = body.deepCopy();
    }

    public static Set<String> fields(DonationFinancialAction action) {
        return switch (action) {
            case CREATE_DONATION -> Set.of("amount", "currency", "message", "expectedCampaignVersion", "expectedFundAccountVersion");
            case REVIEW -> Set.of("expectedVersion", "decision", "amount", "proofId", "bankReference", "bankOccurredAt", "mismatchConsentId", "reason");
            case REQUEST_REFUND -> Set.of("expectedVersion", "amount", "reason", "destinationBankCode",
                    "destinationAccountNumber", "destinationHolderName");
            case APPROVE_REFUND -> Set.of("expectedVersion", "expectedRequestVersion", "decision", "amount", "reason");
            case WITHDRAW_REFUND -> Set.of("expectedVersion", "expectedRequestVersion", "reason");
            case RELEASE_REFUND -> Set.of("expectedVersion", "expectedRequestVersion", "noOutstandingTransfer", "reason");
            case RECORD_REFUND -> Set.of("expectedVersion", "expectedRequestVersion", "amount", "proofId", "bankReference", "bankOccurredAt", "reason");
            case OPEN_ISSUE -> Set.of("expectedVersion", "reason");
            case REVIEW_ISSUE -> Set.of("expectedVersion", "state", "reason");
            case AMOUNT_CONSENT -> Set.of("expectedVersion", "amount", "bankReference", "bankOccurredAt", "reason");
            case ADJUST -> Set.of("expectedVersion", "correctedAmount", "proofId", "mismatchConsentId", "reason");
            case DISPOSITION -> Set.of("expectedVersion", "choice", "amount", "targetCampaignId", "expectedCampaignVersion", "expectedTargetCampaignVersion", "reason");
        };
    }

    public static DonationFinancialRequest fromJson(JsonNode body, DonationFinancialAction action) {
        DonationFinancialRequest r = new DonationFinancialRequest(body);
        if (action == DonationFinancialAction.CREATE_DONATION) {
            CreateDonationRequest.fromJson(body);
            return r;
        }
        r.version("expectedVersion");
        r.text("reason", 2000, true);
        switch (action) {
            case REVIEW -> {
                String decision = r.text("decision", 32, true);
                if ("CONFIRM_RECEIPT".equals(decision)) {
                    r.bankFields();
                } else if (!"REJECT_CLAIM".equals(decision) || body.has("amount") || body.has("proofId")
                        || body.has("bankReference") || body.has("bankOccurredAt") || body.has("mismatchConsentId")) {
                    throw DonationException.invalidRequest();
                }
            }
            case REQUEST_REFUND -> {
                r.amount("amount", false);
                RefundDestinationValidator.validate(body);
            }
            case APPROVE_REFUND -> {
                r.version("expectedRequestVersion");
                String decision = r.text("decision", 16, true);
                if ("APPROVE".equals(decision)) {
                    r.amount("amount", false);
                } else if (!"REJECT".equals(decision) || body.has("amount")) {
                    throw DonationException.invalidRequest();
                }
            }
            case WITHDRAW_REFUND -> r.version("expectedRequestVersion");
            case RELEASE_REFUND -> {
                r.version("expectedRequestVersion");
                if (!body.path("noOutstandingTransfer").isBoolean() || !body.path("noOutstandingTransfer").booleanValue()) {
                    throw DonationException.invalidRequest();
                }
            }
            case RECORD_REFUND -> {
                r.version("expectedRequestVersion");
                r.bankFields();
            }
            case AMOUNT_CONSENT -> {
                r.amount("amount", true);
                r.reference();
                r.bankTime();
            }
            case ADJUST -> {
                r.amount("correctedAmount", true);
                r.requiredId("proofId");
                r.requiredId("mismatchConsentId");
            }
            case REVIEW_ISSUE -> {
                if (!Set.of("UNDER_REVIEW", "RESOLVED").contains(r.text("state", 32, true))) {
                    throw DonationException.invalidRequest();
                }
            }
            case DISPOSITION -> {
                String choice = r.text("choice", 32, true);
                if ("CHANGE_PURPOSE".equals(choice)) {
                    r.amount("amount", false);
                    r.requiredId("targetCampaignId");
                    r.version("expectedCampaignVersion");
                    r.version("expectedTargetCampaignVersion");
                } else if (!"REFUND".equals(choice) || body.has("amount") || body.has("targetCampaignId")
                        || body.has("expectedCampaignVersion") || body.has("expectedTargetCampaignVersion")) {
                    throw DonationException.invalidRequest();
                }
            }
            default -> {
                // OPEN_ISSUE has only the common version/reason fields.
            }
        }
        if (body.has("mismatchConsentId")) {
            r.requiredId("mismatchConsentId");
        }
        return r;
    }

    public CreateDonationRequest create() {
        return CreateDonationRequest.fromJson(body);
    }

    public long version(String key) {
        return DonationJsonInput.version(body, key);
    }

    public String text(String key, int max, boolean required) {
        return DonationJsonInput.text(body, key, max, required);
    }

    public Long id(String key) {
        return DonationJsonInput.id(body, key);
    }

    public Long requiredId(String key) {
        Long id = id(key);
        if (id == null) {
            throw DonationException.invalidRequest();
        }
        return id;
    }

    public BigDecimal amount(String key, boolean zero) {
        JsonNode value = body.get(key);
        if (value == null || !value.isIntegralNumber()) {
            throw DonationException.invalidRequest();
        }
        return zero ? DonationValidation.recordedAmount(value.decimalValue()) : DonationValidation.amount(value.decimalValue());
    }

    public String reference() {
        String raw = text("bankReference", 128, true);
        if (!raw.equals(body.path("bankReference").textValue())) {
            throw DonationException.invalidRequest();
        }
        return raw;
    }

    public LocalDateTime bankTime() {
        LocalDateTime time = DonationJsonInput.date(body, "bankOccurredAt");
        if (time == null) {
            throw DonationException.invalidRequest();
        }
        return time;
    }

    public String digest(String scope) {
        ObjectNode canonical = ((ObjectNode) body).objectNode();
        TreeSet<String> keys = new TreeSet<>();
        body.fieldNames().forEachRemaining(keys::add);
        for (String key : keys) {
            JsonNode value = body.get(key);
            if (Set.of("reason", "message").contains(key) && value.isTextual()) {
                canonical.put(key, value.textValue().strip());
            } else {
                canonical.set(key, value);
            }
        }
        return hash(scope + "\n" + canonical);
    }

    public static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable");
        }
    }

    private void bankFields() {
        amount("amount", false);
        requiredId("proofId");
        reference();
        bankTime();
    }
}
