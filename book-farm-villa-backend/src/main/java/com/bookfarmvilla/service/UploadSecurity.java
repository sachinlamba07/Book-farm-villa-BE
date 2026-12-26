package com.bookfarmvilla.service;

import com.bookfarmvilla.exception.BadRequestException;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Upload safety shared by mobile property submissions: photos must be
 * Cloudinary-hosted images (uploaded through the signed flow), never an
 * arbitrary URL, script or SVG.
 */
public final class UploadSecurity {

    private static final Set<String> IMAGE_EXTENSIONS =
            Set.of(".jpg", ".jpeg", ".png", ".webp");

    private UploadSecurity() {
    }

    public static void validateCloudinaryImageUrls(List<String> urls) {
        if (urls == null) {
            return;
        }
        if (urls.size() > 40) {
            throw new BadRequestException("Too many photos");
        }
        for (String url : urls) {
            if (!isCloudinaryImageUrl(url)) {
                throw new BadRequestException("Photos must be uploaded through the app");
            }
        }
    }

    static boolean isCloudinaryImageUrl(String value) {
        if (value == null || value.isBlank() || value.length() > 1024) {
            return false;
        }
        try {
            URI uri = URI.create(value.trim());
            String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "res.cloudinary.com".equalsIgnoreCase(uri.getHost())
                    && IMAGE_EXTENSIONS.stream().anyMatch(path::endsWith);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
