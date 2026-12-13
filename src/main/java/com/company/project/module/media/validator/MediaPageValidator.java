package com.company.project.module.media.validator;

import com.company.project.module.media.exception.MediaException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public final class MediaPageValidator {
    private MediaPageValidator() {
    }

    public static Pageable page(int page, int size) {
        if (page < 0 || page > 10000 || size < 1 || size > 100) {
            throw MediaException.invalidRequest("Page must be 0..10000 and size 1..100");
        }
        return PageRequest.of(page, size, Sort.by("id").descending());
    }
}
