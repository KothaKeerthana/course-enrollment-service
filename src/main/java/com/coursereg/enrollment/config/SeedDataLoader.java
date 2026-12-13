package com.coursereg.enrollment.config;

import com.coursereg.enrollment.domain.CourseOffering;
import com.coursereg.enrollment.domain.Learner;
import com.coursereg.enrollment.repository.CourseOfferingRepository;
import com.coursereg.enrollment.repository.LearnerRepository;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

/**
 * Loads the configured offering and learners into the repositories while the context starts,
 * before the web server accepts requests.
 */
@Component
public class SeedDataLoader implements SmartInitializingSingleton {

    private final EnrollmentProperties properties;
    private final CourseOfferingRepository offerings;
    private final LearnerRepository learners;

    public SeedDataLoader(EnrollmentProperties properties, CourseOfferingRepository offerings,
                          LearnerRepository learners) {
        this.properties = properties;
        this.offerings = offerings;
        this.learners = learners;
    }

    @Override
    public void afterSingletonsInstantiated() {
        EnrollmentProperties.Offering offering = properties.offering();
        offerings.save(new CourseOffering(offering.id(), offering.title(), offering.capacity(),
                offering.prerequisiteCourseId()));
        properties.learners().forEach(seed -> learners.save(new Learner(seed.id(), seed.completedCourseIds())));
    }
}
