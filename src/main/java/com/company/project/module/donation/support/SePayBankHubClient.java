package com.company.project.module.donation.support;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.SePayBankAccount;
import com.company.project.module.donation.model.SePayCompany;
import com.company.project.module.donation.model.SePayLinkToken;
import com.company.project.module.donation.model.SePayTransaction;
import com.company.project.module.donation.model.SePayTransactionPage;
import com.company.project.module.donation.model.SePayVirtualAccount;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

/** Bank Hub API only. Provider bodies and credentials never become exception messages or logs. */
@Component
public class SePayBankHubClient {
    private static final Set<String> LINK_PURPOSES = Set.of("LINK_BANK_ACCOUNT", "UNLINK_BANK_ACCOUNT",
            "REACTIVATE_BANK_ACCOUNT");
    private static final int COMPANY_PAGE_SIZE = 50;
    private static final int MAX_COMPANY_PAGES = 10;
    private final SePayBankHubProperties properties;
    private final RestClient http;
    private final Clock clock;
    private final URI baseUri;
    private AccessToken accessToken;

    @Autowired
    public SePayBankHubClient(SePayBankHubProperties properties) {
        this(properties, builder(properties), Clock.systemUTC());
    }

    // Package-private injection lets tests bind an in-memory HTTP server without widening the origin allowlist.
    SePayBankHubClient(SePayBankHubProperties properties, RestClient.Builder builder, Clock clock) {
        properties.validate();
        this.properties = properties;
        this.baseUri = properties.validatedBaseUri();
        this.http = builder.build();
        this.clock = clock;
    }

    private static RestClient.Builder builder(SePayBankHubProperties properties) {
        properties.validate();
        HttpClient client = HttpClient.newBuilder().connectTimeout(properties.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(properties.getReadTimeout());
        return RestClient.builder().requestFactory(factory);
    }

    public SePayCompany createCompany(String fullName) {
        String name = companyName(fullName);
        JsonNode data = object(request(HttpMethod.POST, uri("company", "create"),
                Map.of("full_name", name, "status", "Active")), "data");
        if (!name.equals(text(data, "full_name"))) {
            throw unavailable();
        }
        return new SePayCompany(text(data, "xid"), text(data, "full_name"));
    }

    /**
     * Recovers a remote creation whose response or local company-ID commit was lost. The provider requires
     * full_name uniqueness; a complete, bounded keyword search is filtered by exact equality locally.
     */
    public SePayCompany findOrCreateCompany(String fullName) {
        String name = companyName(fullName);
        Optional<SePayCompany> existing = findCompany(name);
        if (existing.isPresent()) {
            return existing.get();
        }
        try {
            return createCompany(name);
        } catch (DonationException failedCreation) {
            // A timeout, duplicate-name race, or malformed response does not prove that CREATE failed remotely.
            // One fresh lookup may recover it; never issue a second CREATE in the same operation.
            return findCompany(name).orElseThrow(this::unavailable);
        }
    }

    private Optional<SePayCompany> findCompany(String exactName) {
        SePayCompany match = null;
        for (int page = 1; page <= MAX_COMPANY_PAGES; page++) {
            URI target = UriComponentsBuilder.fromUri(uri("company")).queryParam("q", exactName)
                    .queryParam("page", page).queryParam("per_page", COMPANY_PAGE_SIZE).build().encode().toUri();
            JsonNode result = request(HttpMethod.GET, target, null);
            JsonNode data = result.path("data");
            JsonNode meta = object(result, "meta");
            JsonNode hasMore = meta.path("has_more");
            if (!data.isArray() || data.size() > COMPANY_PAGE_SIZE || !hasMore.isBoolean()
                    || integer(meta, "current_page") != page || integer(meta, "per_page") != COMPANY_PAGE_SIZE
                    || hasMore.booleanValue() && data.isEmpty()) {
                throw unavailable();
            }
            for (JsonNode company : data) {
                String name = text(company, "full_name");
                if (exactName.equals(name)) {
                    if (match != null || !"Active".equals(text(company, "status")) || !flag(company, "active")) {
                        throw unavailable();
                    }
                    match = new SePayCompany(text(company, "xid"), name);
                }
            }
            if (!hasMore.booleanValue()) {
                return Optional.ofNullable(match);
            }
        }
        // An incomplete search cannot establish absence or uniqueness, even if an exact row was seen earlier.
        throw unavailable();
    }

    private String companyName(String fullName) {
        if (fullName == null || fullName.isBlank() || fullName.length() > 255
                || fullName.chars().anyMatch(Character::isISOControl)) {
            throw DonationException.invalidRequest();
        }
        return fullName.trim();
    }

    public SePayLinkToken createLinkToken(String companyXid, String purpose, String bankAccountXid) {
        requireXid(companyXid);
        if (purpose == null || !LINK_PURPOSES.contains(purpose)) {
            throw DonationException.invalidRequest();
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("company_xid", companyXid);
        body.put("purpose", purpose);
        body.put("is_mobile_app", 0);
        body.put("language", "vi");
        if (!"LINK_BANK_ACCOUNT".equals(purpose)) {
            requireXid(bankAccountXid);
            body.put("bank_account_xid", bankAccountXid);
        } else if (bankAccountXid != null) {
            throw DonationException.invalidRequest();
        }
        if (!properties.getCompletionRedirectUri().isBlank()) {
            body.put("completion_redirect_uri", properties.getCompletionRedirectUri());
        }
        JsonNode result = request(HttpMethod.POST, uri("link-token", "create"), body);
        String hostedLink = text(result, "hosted_link_url");
        validateHostedLink(hostedLink);
        return new SePayLinkToken(text(result, "xid"), hostedLink, text(result, "link_token"),
                date(text(result, "expires_at")));
    }

    public SePayBankAccount getBankAccount(String xid) {
        requireXid(xid);
        JsonNode data = object(request(HttpMethod.GET, uri("bank-account", xid), null), "data");
        if (!xid.equals(text(data, "xid"))) {
            throw unavailable();
        }
        List<SePayVirtualAccount> virtualAccounts = new ArrayList<>();
        JsonNode accounts = data.path("va_list");
        if (!accounts.isArray() || accounts.size() > 1000) {
            throw unavailable();
        }
        for (JsonNode account : accounts) {
            virtualAccounts.add(new SePayVirtualAccount(text(account, "xid"), text(account, "sub_account"),
                    optionalText(account, "sub_holder_name"), flag(account, "active")));
        }
        return new SePayBankAccount(text(data, "xid"), text(data, "company_xid"), text(data, "brand_name"),
                optionalText(data, "bank_bin"), text(data, "bank_code"), text(data, "account_holder_name"),
                text(data, "account_number"), flag(data, "bank_api_connected"), flag(data, "active"), virtualAccounts);
    }

    /** Dates are inclusive; Bank Hub pages start at one. Each response is kept within a single bounded page. */
    public SePayTransactionPage listTransactions(String companyXid, String bankAccountXid, LocalDate from,
            LocalDate to, int page, int size) {
        requireXid(companyXid);
        requireXid(bankAccountXid);
        if (from == null || to == null || to.isBefore(from) || page < 1 || size < 1 || size > 100) {
            throw DonationException.invalidRequest();
        }
        URI target = UriComponentsBuilder.fromUri(uri("transaction"))
                .queryParam("company_xid", companyXid).queryParam("bank_account_xid", bankAccountXid)
                .queryParam("start_transaction_date", from).queryParam("end_transaction_date", to)
                .queryParam("page", page).queryParam("per_page", size).build().encode().toUri();
        JsonNode result = request(HttpMethod.GET, target, null);
        JsonNode data = result.path("data");
        if (!data.isArray() || data.size() > size) {
            throw unavailable();
        }
        List<SePayTransaction> transactions = new ArrayList<>();
        for (JsonNode item : data) {
            String account = text(item, "bank_account_xid");
            String company = text(item, "company_xid");
            String direction = text(item, "transfer_type");
            BigDecimal amount = transactionAmount(item.path("amount"));
            if (!account.equals(bankAccountXid) || !company.equals(companyXid)
                    || !Set.of("credit", "debit").contains(direction)) {
                throw unavailable();
            }
            transactions.add(new SePayTransaction(text(item, "transaction_id"), date(text(item, "transaction_date")),
                    account, company, text(item, "brand_name"), text(item, "account_number"), optionalText(item, "va"),
                    optionalText(item, "va_xid"), optionalText(item, "reference_number"), direction, amount,
                    Objects.requireNonNullElse(optionalText(item, "transaction_content"), ""), optionalText(item, "payment_code")));
        }
        JsonNode meta = object(result, "meta");
        int current = integer(meta, "current_page");
        int perPage = integer(meta, "per_page");
        int pageCount = integer(meta, "page_count");
        JsonNode total = meta.path("total");
        JsonNode more = meta.path("has_more");
        if (current != page || perPage != size || !more.isBoolean() || !total.isIntegralNumber()
                || !total.canConvertToLong() || total.longValue() < 0) {
            throw unavailable();
        }
        return new SePayTransactionPage(transactions, current, perPage, total.longValue(), more.booleanValue(), pageCount);
    }

    private BigDecimal transactionAmount(JsonNode value) {
        BigDecimal amount;
        if (value.isNumber()) {
            amount = value.decimalValue();
        } else if (value.isTextual() && value.textValue().matches("[0-9]{1,12}(?:\\.[0-9]{1,12})?")) {
            // Sandbox lists serialize DECIMAL amounts as strings, unlike the documented numeric example.
            amount = new BigDecimal(value.textValue());
        } else {
            throw unavailable();
        }
        if (amount.signum() < 0 || amount.compareTo(new BigDecimal("999999999999")) > 0
                || amount.stripTrailingZeros().scale() > 0) {
            throw unavailable();
        }
        return amount;
    }

    public String simulateSandboxCredit(String bankAccountXid, BigDecimal amount, String paymentCode) {
        if (!"SANDBOX".equals(properties.getEnvironment()) || paymentCode == null || !paymentCode.matches("VL[A-Z0-9]{16}")
                || amount == null || amount.signum() <= 0
                || amount.compareTo(new BigDecimal("999999999999")) > 0 || amount.stripTrailingZeros().scale() > 0) {
            throw unavailable();
        }
        requireXid(bankAccountXid);
        JsonNode result = object(request(HttpMethod.POST, uri("transaction", "create"),
                Map.of("bank_account_xid", bankAccountXid, "transfer_type", "credit", "amount", amount,
                        "transaction_content", paymentCode)), "data");
        if (!"credit".equals(text(result, "transfer_type"))
                || transactionAmount(result.path("amount")).compareTo(amount) != 0) {
            throw unavailable();
        }
        String id = text(result, "transaction_id");
        requireXid(id);
        return id;
    }

    public String simulateSandboxDebit(String bankAccountXid, BigDecimal amount, String refundCode) {
        if (!"SANDBOX".equals(properties.getEnvironment()) || !refundCode.matches("RF[A-Z0-9]{16}")) {
            throw unavailable();
        }
        requireXid(bankAccountXid);
        JsonNode result = object(request(HttpMethod.POST, uri("transaction", "create"),
                Map.of("bank_account_xid", bankAccountXid, "transfer_type", "debit", "amount", amount,
                        "transaction_content", refundCode)), "data");
        if (!"debit".equals(text(result, "transfer_type")) || transactionAmount(result.path("amount")).compareTo(amount) != 0) {
            throw unavailable();
        }
        return text(result, "transaction_id");
    }

    private JsonNode request(HttpMethod method, URI target, Object body) {
        requireEnabled();
        for (int attempt = 0; attempt < 2; attempt++) {
            AccessToken token = token();
            try {
                RestClient.RequestBodySpec request = http.method(method).uri(target)
                        .headers(headers -> headers.setBearerAuth(token.value())).accept(MediaType.APPLICATION_JSON);
                if (body != null) {
                    request.contentType(MediaType.APPLICATION_JSON).body(body);
                }
                return response(request.retrieve().body(JsonNode.class));
            } catch (RestClientResponseException ex) {
                if (ex.getStatusCode().value() == 401 && attempt == 0) {
                    invalidate(token);
                    continue;
                }
                throw unavailable();
            } catch (RestClientException | IllegalArgumentException ex) {
                throw unavailable();
            }
        }
        throw unavailable();
    }

    private synchronized AccessToken token() {
        Instant now = clock.instant();
        if (accessToken != null && now.isBefore(accessToken.refreshAt())) {
            return accessToken;
        }
        try {
            JsonNode result = response(http.post().uri(uri("token")).headers(headers ->
                    headers.setBasicAuth(properties.getClientId(), properties.getClientSecret()))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).retrieve().body(JsonNode.class));
            JsonNode ttl = result.path("ttl");
            if (!ttl.isIntegralNumber() || !ttl.canConvertToLong() || ttl.longValue() < 1 || ttl.longValue() > 86400) {
                throw unavailable();
            }
            long seconds = ttl.longValue();
            accessToken = new AccessToken(text(result, "access_token"), now.plusSeconds(seconds - Math.min(30, seconds / 10)));
            return accessToken;
        } catch (RestClientException | IllegalArgumentException ex) {
            throw unavailable();
        }
    }

    private synchronized void invalidate(AccessToken rejected) {
        if (accessToken == rejected) {
            accessToken = null;
        }
    }

    private void requireEnabled() {
        if (!properties.isEnabled() || properties.getClientId() == null || properties.getClientId().isBlank()
                || properties.getClientSecret() == null || properties.getClientSecret().isBlank()
                || properties.getClientId().contains(":")) {
            throw unavailable();
        }
    }

    private URI uri(String... segments) {
        return UriComponentsBuilder.fromUri(baseUri).pathSegment("v1").pathSegment(segments).build().encode().toUri();
    }

    private void requireXid(String value) {
        if (value == null || !value.matches("[A-Za-z0-9-]{1,128}")) {
            throw DonationException.invalidRequest();
        }
    }

    private JsonNode response(JsonNode value) {
        if (value == null || !value.isObject()) {
            throw unavailable();
        }
        return value;
    }

    private JsonNode object(JsonNode value, String field) {
        return response(value.path(field));
    }

    private String text(JsonNode value, String field) {
        String result = optionalText(value, field);
        if (result == null || result.isBlank()) {
            throw unavailable();
        }
        return result;
    }

    private String optionalText(JsonNode value, String field) {
        JsonNode node = value.path(field);
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (!node.isTextual() || node.textValue().length() > 4096
                || node.textValue().chars().anyMatch(Character::isISOControl)) {
            throw unavailable();
        }
        return node.textValue();
    }

    private boolean flag(JsonNode value, String field) {
        JsonNode node = value.path(field);
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if ((node.isTextual() || node.isIntegralNumber()) && Set.of("0", "1").contains(node.asText())) {
            return "1".equals(node.asText());
        }
        throw unavailable();
    }

    private int integer(JsonNode value, String field) {
        JsonNode node = value.path(field);
        if (!node.isIntegralNumber() || !node.canConvertToInt() || node.intValue() < 0) {
            throw unavailable();
        }
        return node.intValue();
    }

    private LocalDateTime date(String value) {
        try {
            return LocalDateTime.parse(value.replace(' ', 'T'));
        } catch (DateTimeParseException ex) {
            throw unavailable();
        }
    }

    private void validateHostedLink(String value) {
        try {
            URI uri = URI.create(value);
            String expectedHost = "bankhub-api-sandbox.sepay.vn".equals(baseUri.getHost())
                    ? "bankhub-sandbox.sepay.vn" : "bankhub.sepay.vn";
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getPort() != -1
                    || uri.getUserInfo() != null || !expectedHost.equals(uri.getHost())) {
                throw unavailable();
            }
        } catch (IllegalArgumentException ex) {
            throw unavailable();
        }
    }

    private DonationException unavailable() {
        return DonationException.sepayUnavailable();
    }

    private record AccessToken(String value, Instant refreshAt) {
        @Override
        public String toString() {
            return "AccessToken[redacted]";
        }
    }
}
