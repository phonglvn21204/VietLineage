package com.company.project.module.notification.dto.response;

import java.util.List;

public record PersonalInboxResponse(List<PersonalNoticeResponse> content, int pageNumber, int pageSize,
        long totalElements, long unreadCount, int totalPages, boolean last) {}
