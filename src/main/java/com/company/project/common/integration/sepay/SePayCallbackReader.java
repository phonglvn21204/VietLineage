package com.company.project.common.integration.sepay;

import com.company.project.common.exception.BadRequestException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/** Read provider bodies only after authentication, with a byte bound before JSON allocation. */
@Component
public class SePayCallbackReader {
    private static final int MAX_BYTES = 16384;

    public String read(HttpServletRequest request) {
        String encoding = request.getHeader("Content-Encoding");
        if (request.getContentLengthLong() > MAX_BYTES || encoding != null && !"identity".equalsIgnoreCase(encoding)) {
            throw new BadRequestException("Invalid SePay callback body");
        }
        try {
            byte[] bytes = request.getInputStream().readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                throw new BadRequestException("Invalid SePay callback body");
            }
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            throw new BadRequestException("Invalid SePay callback body");
        } catch (IOException ex) {
            throw new BadRequestException("Invalid SePay callback body");
        }
    }
}
