package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.EvidenceUploadRequest;
import com.company.project.module.familytree.dto.response.EvidenceFileResponse;
import com.company.project.module.familytree.dto.response.EvidenceResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.RelationshipEvidence;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.SourceEvidenceMapper;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.RelationshipEvidenceRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Tests service decisions. Commit/rollback semantics remain covered by Spring integration tests. */
class SourceEvidenceServiceBoundaryTest {
    private final FamilyTreeAuthorization auth = mock(FamilyTreeAuthorization.class);
    private final ClanAuthorization caller = mock(ClanAuthorization.class);
    private final SourceEvidenceRepository sources = mock(SourceEvidenceRepository.class);
    private final RelationshipEvidenceRepository links = mock(RelationshipEvidenceRepository.class);
    private final SourceEvidenceMapper mapper = mock(SourceEvidenceMapper.class);
    private final EvidenceFileStorage files = mock(EvidenceFileStorage.class);
    private final SourceEvidenceServiceImpl service = new SourceEvidenceServiceImpl(auth, caller,
            mock(FamilyMemberRepository.class), sources, mock(FamilyRelationshipRepository.class), links, mapper, files);
    private FamilyTree tree;
    private FamilyMember member;
    private SourceEvidence evidence;

    @BeforeEach
    void setup() {
        tree = FamilyTree.builder().id(2L).clan(Clan.builder().id(1L).build()).build();
        member = FamilyMember.builder().id(7L).familyTree(tree).visibility(GenealogyVisibility.MEMBERS_ONLY).build();
        evidence = SourceEvidence.builder().id(3L).familyMember(member).visibility(GenealogyVisibility.MEMBERS_ONLY).build();
        when(auth.readTree(2L)).thenReturn(tree);
        when(auth.lockTreeForWrite(2L)).thenReturn(tree);
        when(sources.findById(3L)).thenReturn(Optional.of(evidence));
        when(mapper.response(evidence)).thenReturn(new EvidenceResponse(3L, 0, 7L, "Synthetic source", null,
                "DOCUMENT", null, GenealogyVisibility.MEMBERS_ONLY, 4L, 5L, null, List.of()));
        when(links.findByEvidenceId(3L)).thenReturn(List.of());
    }

    private EvidenceUploadRequest upload() {
        var request = new EvidenceUploadRequest();
        request.setExpectedVersion(0L);
        request.setContentType("application/pdf");
        request.setFileSize(100L);
        return request;
    }

    @ParameterizedTest
    @ValueSource(strings = {"ARCHIVED", "MERGED", "VERIFIED", "LEGACY_FILE", "SIZE_CHANGED", "MIME_CHANGED", "STALE"})
    void rejectedUploadsNeverIssueACapabilityOrFlushMetadata(String scenario) {
        var request = upload();
        switch (scenario) {
            case "ARCHIVED" -> member.setArchived(true);
            case "MERGED" -> member.setMergedInto(FamilyMember.builder().id(8L).build());
            case "VERIFIED" -> evidence.setFileVerifiedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
            case "LEGACY_FILE" -> evidence.setFileUrl("https://synthetic.invalid/legacy.pdf");
            case "SIZE_CHANGED", "MIME_CHANGED" -> {
                evidence.setPrivateObjectKey("evidence-pending/3/00000000-0000-0000-0000-000000000001.pdf");
                evidence.setFileSize(scenario.equals("SIZE_CHANGED") ? 99L : 100L);
                evidence.setFileContentType(scenario.equals("MIME_CHANGED") ? "image/png" : "application/pdf");
            }
            case "STALE" -> request.setExpectedVersion(1L);
            default -> throw new IllegalArgumentException(scenario);
        }
        assertThatThrownBy(() -> service.upload(2L, 3L, request)).isInstanceOf(GenealogyException.class);
        verifyNoInteractions(files);
        verify(sources, never()).flush();
    }

    @Test
    void retryWithUnchangedMetadataReusesTheOriginalPendingKey() {
        String pending = "evidence-pending/3/00000000-0000-0000-0000-000000000001.pdf";
        evidence.setPrivateObjectKey(pending);
        evidence.setFileSize(100L);
        evidence.setFileContentType("application/pdf");
        when(files.upload(pending, "application/pdf", 100)).thenReturn(new EvidenceFileResponse(
                "https://synthetic.invalid/upload", "PUT", Instant.parse("2030-01-01T00:00:00Z"), Map.of(), null));
        var response = service.upload(2L, 3L, upload());
        assertThat(evidence.getPrivateObjectKey()).isEqualTo(pending);
        assertThat(response.httpMethod()).isEqualTo("PUT");
        verify(files).upload(pending, "application/pdf", 100);
        verify(sources).flush();
    }

    @ParameterizedTest
    @ValueSource(strings = {"NO_UPLOAD", "ALREADY_VERIFIED", "ERASURE_PENDING", "IDENTIFIERS_REMOVED", "UNVERIFIED_DOWNLOAD"})
    void invalidFileStatesNeverCallTheStorageAdapter(String scenario) {
        boolean download = scenario.equals("ERASURE_PENDING") || scenario.equals("IDENTIFIERS_REMOVED") || scenario.equals("UNVERIFIED_DOWNLOAD");
        if (scenario.equals("ALREADY_VERIFIED")) {
            evidence.setPrivateObjectKey("evidence/3/00000000-0000-0000-0000-000000000001.pdf");
            evidence.setFileVerifiedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        }
        member.setErasurePending(scenario.equals("ERASURE_PENDING"));
        member.setDirectIdentifiersRemoved(scenario.equals("IDENTIFIERS_REMOVED"));
        assertThatThrownBy(() -> {
            if (download) {
                service.download(2L, 3L);
            } else {
                service.verify(2L, 3L, 0);
            }
        }).isInstanceOf(GenealogyException.class);
        verifyNoInteractions(files);
        verify(sources, never()).flush();
    }

    @Test
    void verificationStoresOnlyTheSealedKeyReturnedByTheAdapter() {
        String pending = "evidence-pending/3/00000000-0000-0000-0000-000000000001.pdf";
        String sealed = "evidence/3/00000000-0000-0000-0000-000000000002.pdf";
        evidence.setPrivateObjectKey(pending);
        evidence.setFileSize(100L);
        evidence.setFileContentType("application/pdf");
        when(files.verify(pending, "application/pdf", 100)).thenReturn(sealed);
        var response = service.verify(2L, 3L, 0);
        assertThat(evidence.getPrivateObjectKey()).isEqualTo(sealed);
        assertThat(evidence.getFileVerifiedAt()).isNotNull();
        assertThat(response.fileState()).isEqualTo("VERIFIED");
        verify(sources).flush();
        service.download(2L, 3L);
        verify(files).download(sealed);
    }

    @ParameterizedTest
    @ValueSource(strings = {"NONE", "LEGACY_UNVERIFIED", "UPLOAD_ISSUED", "VERIFIED"})
    void metadataShowsAFileStateWithoutDisclosingAnObjectKeyOrActorIds(String state) {
        if (!state.equals("NONE")) {
            evidence.setFileUrl("https://synthetic.invalid/legacy.pdf");
        }
        if (state.equals("UPLOAD_ISSUED") || state.equals("VERIFIED")) {
            evidence.setPrivateObjectKey("private-key-must-not-be-returned");
        }
        if (state.equals("VERIFIED")) {
            evidence.setFileVerifiedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        }
        var response = service.get(2L, 3L);
        assertThat(response.fileState()).isEqualTo(state);
        assertThat(response.providedById()).isNull();
        assertThat(response.checkedById()).isNull();
        assertThat(response.toString()).doesNotContain("private-key-must-not-be-returned", "legacy.pdf");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACCEPTED", "PENDING", "PRIVATE_EDGE", "PRIVATE_FROM", "PRIVATE_TO", "ARCHIVED_FROM", "ARCHIVED_TO"})
    void memberProjectionFiltersEachUnavailableRelationship(String scenario) {
        FamilyMember from = FamilyMember.builder().id(10L).visibility(GenealogyVisibility.MEMBERS_ONLY).build();
        FamilyMember to = FamilyMember.builder().id(11L).visibility(GenealogyVisibility.MEMBERS_ONLY).build();
        var edge = FamilyRelationship.builder().id(12L).fromMember(from).toMember(to)
                .status(RelationshipStatus.ACCEPTED).visibility(GenealogyVisibility.MEMBERS_ONLY).build();
        switch (scenario) {
            case "PENDING" -> edge.setStatus(RelationshipStatus.PROPOSED);
            case "PRIVATE_EDGE" -> edge.setVisibility(GenealogyVisibility.RESTRICTED);
            case "PRIVATE_FROM" -> from.setVisibility(GenealogyVisibility.RESTRICTED);
            case "PRIVATE_TO" -> to.setVisibility(GenealogyVisibility.RESTRICTED);
            case "ARCHIVED_FROM" -> from.setArchived(true);
            case "ARCHIVED_TO" -> to.setArchived(true);
            default -> { }
        }
        when(links.findByEvidenceId(3L)).thenReturn(List.of(RelationshipEvidence.builder().relationship(edge).evidence(evidence).build()));
        assertThat(service.get(2L, 3L).relationshipIds()).isEqualTo(scenario.equals("ACCEPTED") ? List.of(12L) : List.of());
        when(auth.isOwner(tree.getClan())).thenReturn(true);
        var ownerView = service.get(2L, 3L);
        assertThat(ownerView.relationshipIds()).containsExactly(12L);
        assertThat(ownerView.providedById()).isEqualTo(4L);
    }

    @Test
    void foreignTreeAndPrivateEvidenceRemainNotFoundToANonOwner() {
        evidence.setFamilyMember(FamilyMember.builder().familyTree(FamilyTree.builder().id(99L).build()).build());
        assertThatThrownBy(() -> service.get(2L, 3L)).isInstanceOf(ResourceNotFoundException.class);
        evidence.setFamilyMember(member);
        evidence.setVisibility(GenealogyVisibility.RESTRICTED);
        assertThatThrownBy(() -> service.get(2L, 3L)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(mapper, files);
    }
}
