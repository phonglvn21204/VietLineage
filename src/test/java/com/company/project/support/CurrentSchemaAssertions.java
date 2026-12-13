package com.company.project.support;

import com.company.project.module.donation.DonationBackupVerification;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import static org.assertj.core.api.Assertions.assertThat;

/** GLK was retired on 2026-11-14: applied V17 history remains, new canonical fresh installs omit it. */
public final class CurrentSchemaAssertions {
    private CurrentSchemaAssertions() {}

    private static boolean retainedInvitation(String entry) {
        return entry.startsWith("genealogy_link_invitations:")
                || entry.startsWith("genealogy_link_invitations_id_seq:");
    }

    public static List<String> retainedInvitations(DataSource source) throws SQLException {
        return DonationBackupVerification.schemaFingerprint(source).stream()
                .filter(CurrentSchemaAssertions::retainedInvitation).toList();
    }

    public static void currentSchemaMatchesAndRetiredHistoryRemains(DataSource legacy, DataSource fresh,
            List<String> priorRetiredSchema) throws SQLException {
        assertThat(priorRetiredSchema).isNotEmpty();
        var legacySchema = DonationBackupVerification.schemaFingerprint(legacy);
        var freshSchema = DonationBackupVerification.schemaFingerprint(fresh);
        assertThat(legacySchema.stream().filter(CurrentSchemaAssertions::retainedInvitation).toList())
                .containsExactlyElementsOf(priorRetiredSchema);
        assertThat(freshSchema).noneMatch(CurrentSchemaAssertions::retainedInvitation);
        assertThat(freshSchema).containsExactlyElementsOf(legacySchema.stream()
                .filter(entry -> !retainedInvitation(entry)).toList());
    }
}
