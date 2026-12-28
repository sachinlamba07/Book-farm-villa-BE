package com.bookfarmvilla.dto.response;

/** Id, title and slug of one property, for public-code duplicate checks. */
public record PropertyCodeRow(String id, String title, String slug) {
}
