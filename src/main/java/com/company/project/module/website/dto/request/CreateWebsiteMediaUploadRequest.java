package com.company.project.module.website.dto.request;

import com.company.project.module.storage.support.WebsiteMediaPolicy;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Locale;
import java.util.Set;

public record CreateWebsiteMediaUploadRequest(String fileName, String contentType, long fileSize) {
    public CreateWebsiteMediaUploadRequest {
        fileName = PostInput.fileName(fileName);
        if (contentType == null) {
            throw WebsiteException.invalid();
        }
        contentType = contentType.trim().toLowerCase(Locale.ROOT);
        try {
            WebsiteMediaPolicy.validate(contentType, fileSize);
        } catch (RuntimeException ex) {
            throw WebsiteException.invalid();
        }
    }

    public static CreateWebsiteMediaUploadRequest parse(String raw) {
        JsonNode body = WebsiteInput.parse(raw, Set.of("fileName", "contentType", "fileSize"));
        String fileName = WebsiteInput.text(body, "fileName", 255);
        String contentType = WebsiteInput.text(body, "contentType", 100);
        JsonNode sizeNode = body.get("fileSize");
        if (sizeNode == null || !sizeNode.isIntegralNumber() || !sizeNode.canConvertToLong()) {
            throw WebsiteException.invalid();
        }
        return new CreateWebsiteMediaUploadRequest(fileName, contentType, sizeNode.longValue());
    }
}
