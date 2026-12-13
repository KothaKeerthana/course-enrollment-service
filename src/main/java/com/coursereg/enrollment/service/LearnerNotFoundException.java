package com.coursereg.enrollment.service;

public class LearnerNotFoundException extends RuntimeException {

    public LearnerNotFoundException(String learnerId) {
        super("Learner not found: " + learnerId);
    }
}
