package com.coursereg.enrollment.service;

@FunctionalInterface
public interface PrerequisiteChecker {

    boolean isEligible(String learnerId, String prerequisiteCourseId);
}
