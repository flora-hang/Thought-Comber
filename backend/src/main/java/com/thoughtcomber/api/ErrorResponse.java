package com.thoughtcomber.api;

/** Error body: a stable {@code code} for programs and a {@code message} for people. */
public record ErrorResponse(String code, String message) {}
