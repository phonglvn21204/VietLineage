package com.company.project.module.restoration.support;

import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.model.RestorationProviderConfig;
import com.company.project.module.restoration.service.ImageRestorationProvider;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RestorationProviderSelectionTest {
    @Test
    void rejectsInvalidProviderConfigurationAndDuplicateCodes() {
        for (String[] config : new String[][]{{"bad", "model", "V1"},
                {"GEMINI", "model", "bad-revision"}, {"GEMINI", "x".repeat(129), "V1"}}) {
            assertThatThrownBy(() -> new RestorationProviders(List.of(), config[0], config[1], config[2]))
                    .isInstanceOf(IllegalStateException.class);
        }
        ImageRestorationProvider first = mock(ImageRestorationProvider.class);
        ImageRestorationProvider second = mock(ImageRestorationProvider.class);
        when(first.code()).thenReturn("GEMINI");
        when(second.code()).thenReturn("GEMINI");
        assertThatThrownBy(() -> new RestorationProviders(List.of(first, second), "GEMINI", "model", "V1"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Duplicate");
    }

    @Test
    void selectsOnlyReadyProviderForCurrentConfiguration() {
        ImageRestorationProvider provider = mock(ImageRestorationProvider.class);
        when(provider.code()).thenReturn("GEMINI");
        RestorationProviders registry = new RestorationProviders(List.of(provider), "GEMINI", "model", "V1");
        RestorationProviderConfig config = new RestorationProviderConfig("GEMINI", "model", "V1", "V1");
        assertThatThrownBy(registry::current).isInstanceOf(RestorationException.class);
        when(provider.ready(config)).thenReturn(true);
        assertThat(registry.current()).isEqualTo(config);
        assertThat(registry.provider(config)).isSameAs(provider);
        assertThatThrownBy(() -> registry.provider(new RestorationProviderConfig("OTHER", "model", "V1", "V1")))
                .isInstanceOf(RestorationException.class);
    }
}
