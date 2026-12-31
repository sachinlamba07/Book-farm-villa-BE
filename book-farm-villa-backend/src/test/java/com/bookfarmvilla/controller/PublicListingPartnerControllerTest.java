package com.bookfarmvilla.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PublicListingPartnerControllerTest {

    @Test
    void servesExactPoliceVerificationLetterPdf() throws Exception {
        PublicListingPartnerController controller = new PublicListingPartnerController();

        ResponseEntity<byte[]> response = controller.downloadPoliceVerificationLetter();

        assertEquals(200, response.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_PDF, response.getHeaders().getContentType());
        assertTrue(response.getHeaders().getFirst("Content-Disposition")
                .contains("police-verification-letter.pdf"));
        byte[] body = response.getBody();
        assertNotNull(body);
        assertTrue(body.length > 1000);
        assertTrue(new String(body, 0, 5, StandardCharsets.ISO_8859_1).equals("%PDF-"));

        String sha256 = HexFormat.of().withUpperCase()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        assertEquals("D2212CE780564CE36BEFB2F385C5E7C36B0080318711E9CDB906DD11EF8D10B2", sha256);
    }
}
