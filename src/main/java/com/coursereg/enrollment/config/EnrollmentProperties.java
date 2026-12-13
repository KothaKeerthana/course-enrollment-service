package com.coursereg.enrollment.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Seed data bound from {@code enrollment.*}. Invalid values fail startup. */
@Validated
@ConfigurationProperties(prefix = "enrollment")
public record EnrollmentProperties(@NotNull @Valid Offering offering, List<LearnerSeed> learners) {

    public EnrollmentProperties {
        learners = learners == null ? List.of() : List.copyOf(learners);
    }

    public record Offering(@NotBlank String id, String title, @Min(0) int capacity, String prerequisiteCourseId) {
    }

    public record LearnerSeed(String id, Set<String> completedCourseIds) {
    }
}
