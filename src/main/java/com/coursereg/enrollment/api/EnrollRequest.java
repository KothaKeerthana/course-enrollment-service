package com.coursereg.enrollment.api;

import jakarta.validation.constraints.NotBlank;

public record EnrollRequest(@NotBlank String learnerId) {
}
