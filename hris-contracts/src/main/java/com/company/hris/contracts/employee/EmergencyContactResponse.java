package com.company.hris.contracts.employee;

import java.util.UUID;

public record EmergencyContactResponse(UUID id, String name, String relationship, String phoneNumber,
                                       String alternatePhoneNumber, String address, boolean primary) {
}
