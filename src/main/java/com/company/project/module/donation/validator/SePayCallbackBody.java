package com.company.project.module.donation.validator;

import com.company.project.module.donation.exception.DonationException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/** Read provider bodies only after authentication, with a byte bound before JSON allocation. */
@Component
public class SePayCallbackBody {
    private static final int MAX_BYTES = 16384;

    public String read(HttpServletRequest request) {
        String encoding = request.getHeader("Content-Encoding");
        if (request.getContentLengthLong() > MAX_BYTES || encoding != null && !"identity".equalsIgnoreCase(encoding)) {
            throw DonationException.invalidRequest();
        }
        try {
            byte[] bytes = request.getInputStream().readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                throw DonationException.invalidRequest();
            }
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            throw DonationException.invalidRequest();
        } catch (IOException ex) {
            throw DonationException.invalidRequest();
        }
    }
}
