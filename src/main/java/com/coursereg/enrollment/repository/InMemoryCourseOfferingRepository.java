package com.coursereg.enrollment.repository;

import com.coursereg.enrollment.domain.CourseOffering;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;

@Repository
public class InMemoryCourseOfferingRepository implements CourseOfferingRepository {

    private final Map<String, CourseOffering> offerings = new ConcurrentHashMap<>();

    @Override
    public Optional<CourseOffering> findById(String id) {
        return Optional.ofNullable(offerings.get(id));
    }

    @Override
    public void save(CourseOffering offering) {
        offerings.put(offering.id(), offering);
    }
}
