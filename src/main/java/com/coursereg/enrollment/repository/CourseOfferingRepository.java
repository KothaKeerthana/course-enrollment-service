package com.coursereg.enrollment.repository;

import com.coursereg.enrollment.domain.CourseOffering;
import java.util.Optional;

public interface CourseOfferingRepository {

    Optional<CourseOffering> findById(String id);

    void save(CourseOffering offering);
}
