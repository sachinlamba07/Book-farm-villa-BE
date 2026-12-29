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
        validateCloudinaryImageUrls(urls, null);
    }

    /**
     * Only photos from our own Cloudinary account, uploaded through the
     * signed app flow. Another account's Cloudinary URL, a script/SVG/HTML
     * or data URL, or a URL with a query/fragment is rejected.
     */
    public static void validateCloudinaryImageUrls(List<String> urls, String cloudName) {
        if (urls == null) {
            return;
        }
        if (urls.size() > 40) {
            throw new BadRequestException("Too many photos");
        }
        for (String url : urls) {
            if (!isCloudinaryImageUrl(url, cloudName)) {
                throw new BadRequestException("Photos must be uploaded through the app");
            }
        }
    }

    static boolean isCloudinaryImageUrl(String value) {
        return isCloudinaryImageUrl(value, null);
    }

    static boolean isCloudinaryImageUrl(String value, String cloudName) {
        if (value == null || value.isBlank() || value.length() > 1024) {
            return false;
        }
        try {
            URI uri = URI.create(value.trim());
            String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
            boolean ownAccount = cloudName == null
                    || path.startsWith("/" + cloudName.trim().toLowerCase(Locale.ROOT)
                            + "/image/upload/");
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "res.cloudinary.com".equalsIgnoreCase(uri.getHost())
                    && uri.getUserInfo() == null
                    && uri.getPort() == -1
                    && uri.getRawQuery() == null
                    && uri.getRawFragment() == null
                    && ownAccount
                    && IMAGE_EXTENSIONS.stream().anyMatch(path::endsWith);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
