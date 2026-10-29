package com.company.project.module.restoration.dto.request;
import com.company.project.module.restoration.enums.RestorationMode;
public record RestorationCreateRequest(long uploadId, long uploadVersion, RestorationMode mode) {
}
