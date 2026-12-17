package com.company.hris.contracts.attendance;

/** Where a punch came from. BIOMETRIC is reserved for the fingerprint scanner integration. */
public enum PunchSource {
    MANUAL, CSV_IMPORT, BIOMETRIC
}
