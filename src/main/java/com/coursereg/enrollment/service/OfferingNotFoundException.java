package com.coursereg.enrollment.service;

public class OfferingNotFoundException extends RuntimeException {

    public OfferingNotFoundException(String offeringId) {
        super("Offering not found: " + offeringId);
    }
}
