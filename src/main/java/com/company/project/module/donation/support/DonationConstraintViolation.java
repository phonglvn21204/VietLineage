package com.company.project.module.donation.support;

import org.hibernate.exception.ConstraintViolationException;
import java.util.Set;

public final class DonationConstraintViolation {
    private DonationConstraintViolation() {
    }

    public static boolean identityConflict(Throwable error) {
        return namedUnique(error, Set.of("uk_fund_account_identity"));
    }

    public static boolean financialConflict(Throwable error) {
        return namedUnique(error, Set.of("uk_donation_bank_transaction", "uk_donation_command",
                "uk_donation_journal_version", "uk_donation_consumed_proof", "uk_donation_receipt_consumption",
                "uk_donation_proof_upload", "uk_donation_pending_key", "uk_donation_sealed_key",
                "uk_refund_receipt_command", "uk_refund_receipt_previous"));
    }

    private static boolean namedUnique(Throwable error, Set<String> names) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraint
                    && "23505".equals(constraint.getSQLState())
                    && constraint.getConstraintName() != null
                    && names.stream().anyMatch(name -> name.equalsIgnoreCase(constraint.getConstraintName()))) {
                return true;
            }
        }
        return false;
    }
}
