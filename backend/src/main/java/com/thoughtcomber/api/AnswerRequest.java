package com.thoughtcomber.api;

/** Request body for submitting one answer. A missing or blank {@code text} is rejected by the service. */
public record AnswerRequest(String text) {}
