package com.company.project.module.event.dto.response;

/** Account identity only; a genealogy profile id is not an assignable account. */
public record EventResponsibleResponse(Long userId, String fullName) {}
