package com.coursereg.enrollment.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.COLLECTION;

import com.coursereg.enrollment.repository.CourseOfferingRepository;
import com.coursereg.enrollment.repository.InMemoryCourseOfferingRepository;
import com.coursereg.enrollment.repository.InMemoryLearnerRepository;
import com.coursereg.enrollment.repository.LearnerRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class SeedDataLoaderTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SeedConfig.class);

    @Test
    void seedsOfferingAndLearnersOnStartup() {
        runner.withPropertyValues(
                "enrollment.offering.id=CS201",
                "enrollment.offering.title=Data Structures",
                "enrollment.offering.capacity=2",
                "enrollment.offering.prerequisite-course-id=CS101",
                "enrollment.learners[0].id=alice",
                "enrollment.learners[0].completed-course-ids=CS101",
                "enrollment.learners[1].id=erin").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(CourseOfferingRepository.class).findById("CS201")).isPresent();
                    LearnerRepository learners = context.getBean(LearnerRepository.class);
                    assertThat(learners.findById("alice")).get().extracting("completedCourseIds")
                            .asInstanceOf(COLLECTION)
                            .containsExactly("CS101");
                    assertThat(learners.findById("erin")).get().extracting("completedCourseIds")
                            .asInstanceOf(COLLECTION).isEmpty();
                });
    }

    @Test
    void missingOfferingFailsStartup() {
        runner.run(context -> assertThat(context).hasFailed().getFailure()
                .hasStackTraceContaining("enrollment").hasStackTraceContaining("offering"));
    }

    @Test
    void blankOfferingIdFailsStartup() {
        runner.withPropertyValues("enrollment.offering.id= ", "enrollment.offering.capacity=1")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasStackTraceContaining("enrollment.offering.id"));
    }

    @Test
    void negativeCapacityFailsStartup() {
        runner.withPropertyValues("enrollment.offering.id=CS201", "enrollment.offering.capacity=-1")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasStackTraceContaining("enrollment.offering.capacity"));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(EnrollmentProperties.class)
    @Import(SeedDataLoader.class)
    static class SeedConfig {

        @Bean
        CourseOfferingRepository offerings() {
            return new InMemoryCourseOfferingRepository();
        }

        @Bean
        LearnerRepository learners() {
            return new InMemoryLearnerRepository();
        }
    }
}
