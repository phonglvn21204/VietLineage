package com.company.project.module.donation.model;

import java.util.List;

public record SePayTransactionPage(List<SePayTransaction> transactions, int currentPage, int perPage,
        long total, boolean hasMore, int pageCount) {
    public SePayTransactionPage {
        transactions = List.copyOf(transactions);
    }
}
