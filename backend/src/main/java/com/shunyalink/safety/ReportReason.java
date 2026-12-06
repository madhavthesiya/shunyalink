package com.shunyalink.safety;

/** Why a visitor reported a link. Stored as text; V24 allows exactly these values. */
public enum ReportReason {
    PHISHING,
    MALWARE,
    SCAM,
    SPAM,
    OTHER
}
