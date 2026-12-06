package com.shunyalink.safety;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A visitor's report. The note is optional, and kept as plain text for the operator. */
public record LinkReportRequest(
        @NotNull(message = "Choose a reason") ReportReason reason,
        @Size(max = 500, message = "Keep the note under 500 characters") String note) {

    /** The note without surrounding spaces; none if it was empty. */
    String cleanNote() {
        return note == null || note.isBlank() ? null : note.strip();
    }
}
