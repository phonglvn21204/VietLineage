package com.company.project.module.subscription.dto.response;

import com.company.project.module.subscription.dto.request.AdminPlanTerms;
import java.util.List;

public record AdminPlanResponse(Long id, String code, long version, AdminPlanTerms terms, List<String> validationErrors) {
}
