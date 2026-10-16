package com.company.project.module.familytree.model;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.support.MemberDuplicateMatcher;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;

public record DuplicateDetectionSnapshot(
        FamilyTree tree, Map<Long, FamilyMember> members,
        Map<Long, MemberDuplicateMatcher.Profile> profiles, Set<Pair> directlyRelated, byte[] digest) {
    public static final String METHOD = "EXACT_NORMALIZED_NAME_CONTEXT_V1";

    public DuplicateDetectionSnapshot {
        digest = digest.clone();
    }

    @Override
    public byte[] digest() {
        return digest.clone();
    }

    public record Pair(long low, long high) {
        public static Pair of(long a, long b) {
            return new Pair(Math.min(a, b), Math.max(a, b));
        }
    }

    public FamilyMember member(Long id) {
        var member = members.get(id);
        if (member == null) {
            throw new ResourceNotFoundException("FamilyMember", id);
        }
        return member;
    }

    public String key(long a, long b) {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            hash.update(digest);
            var pair = Pair.of(a, b);
            hash.update(ByteBuffer.allocate(16).putLong(pair.low()).putLong(pair.high()).array());
            return HexFormat.of().formatHex(hash.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Required digest unavailable");
        }
    }
}

