package com.company.project.module.restoration.support;

import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.model.RestorationProviderConfig;
import com.company.project.module.restoration.service.ImageRestorationProvider;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RestorationProviders {
    private final List<ImageRestorationProvider> providers;
    private final RestorationProviderConfig current;

    public RestorationProviders(List<ImageRestorationProvider> providers,
            @Value("${app.restoration.provider:GEMINI}") String provider,
            @Value("${app.restoration.model:${app.restoration.gemini.model:}}") String model,
            @Value("${app.restoration.config-revision:V1}") String revision) {
        this.providers = List.copyOf(providers);
        this.current = new RestorationProviderConfig(provider, model, "V1", revision);
        if (!provider.matches("[A-Z][A-Z0-9_]{1,31}") || !revision.matches("[A-Z0-9_]{1,64}")
                || model.length() > 128) {
            throw new IllegalStateException("Invalid restoration provider configuration");
        }
        if (providers.stream().map(ImageRestorationProvider::code).distinct().count() != providers.size()) {
            throw new IllegalStateException("Duplicate restoration provider");
        }
    }

    public RestorationProviderConfig current() {
        provider(current);
        return current;
    }

    public ImageRestorationProvider provider(RestorationProviderConfig config) {
        return providers.stream().filter(p -> p.code().equals(config.provider()) && p.ready(config))
                .findFirst().orElseThrow(RestorationException::unavailable);
    }
}
