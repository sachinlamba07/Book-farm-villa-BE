package com.bookfarmvilla.controller;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;

/**
 * Public download for the exact BookFarmVilla Police Verification request
 * letter PDF shown on the Listing Partner Sign Up screen.
 */
@RestController
@RequestMapping("/api/public/listing-partner")
public class PublicListingPartnerController {

    static final String PDF_RESOURCE_PATH = "documents/police-verification-letter.pdf";
    static final String PDF_FILENAME = "police-verification-letter.pdf";

    @GetMapping(value = "/police-verification-letter.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> downloadPoliceVerificationLetter() throws IOException {
        Resource resource = new ClassPathResource(PDF_RESOURCE_PATH);
        byte[] bytes;
        try (InputStream in = resource.getInputStream()) {
            bytes = in.readAllBytes();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + PDF_FILENAME + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.maxAge(Duration.ofHours(24)).cachePublic())
                .contentLength(bytes.length)
                .body(bytes);
    }
}
