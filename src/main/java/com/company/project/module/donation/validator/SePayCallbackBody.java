package com.company.project.module.donation.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.integration.sepay.SePayCallbackReader;
import com.company.project.module.donation.exception.DonationException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

@Component
public class SePayCallbackBody {
    private final SePayCallbackReader reader = new SePayCallbackReader();

    public String read(HttpServletRequest request) {
        try {
            return reader.read(request);
        } catch (BadRequestException ex) {
            throw DonationException.invalidRequest();
        }
    }
}
