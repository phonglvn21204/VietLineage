package com.company.project.module.website;

import com.company.project.module.website.support.LocalSharingArtifacts;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalSharingArtifactsTest {
    @Test
    void ownedFlatInventoryIsRemovedAndDeadlineDoesNotExtend() throws Exception {
        Instant start = Instant.now();
        var artifacts = LocalSharingArtifacts.create(start);
        artifacts.write("synthetic.json", "Synthetic fixture".getBytes(StandardCharsets.UTF_8));
        assertThat(artifacts.deadline()).isEqualTo(start.plusSeconds(604800));
        artifacts.dispose(() -> true);
        assertThat(Files.exists(artifacts.root())).isFalse();
        assertThatThrownBy(() -> artifacts.write("late.json", new byte[0])).isInstanceOf(IOException.class);
    }

    @Test
    void activeHelpersAndUnregisteredFilesRefuseBeforeDeletingAnything() throws Exception {
        var artifacts = LocalSharingArtifacts.create(Instant.now());
        var own = artifacts.write("synthetic.json", new byte[1]);
        assertThatThrownBy(() -> artifacts.dispose(() -> false)).isInstanceOf(IOException.class);
        var unknown = Files.createFile(artifacts.root().resolve("unregistered.json"));
        assertThatThrownBy(() -> artifacts.dispose(() -> true)).isInstanceOf(IOException.class);
        assertThat(Files.exists(own)).isTrue();
        assertThat(Files.exists(unknown)).isTrue();
        Files.delete(unknown);
        artifacts.dispose(() -> true);
    }

    @Test
    void arbitraryPathsAndReplacingOwnershipMarkerAreRejected() throws Exception {
        var artifacts = LocalSharingArtifacts.create(Instant.now());
        assertThatThrownBy(() -> artifacts.write("../research/file.json", new byte[0])).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> artifacts.write("E:/SEP_490/file.json", new byte[0])).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> artifacts.write(".ownership", new byte[0])).isInstanceOf(IOException.class);
        artifacts.dispose(() -> true);
    }
}
