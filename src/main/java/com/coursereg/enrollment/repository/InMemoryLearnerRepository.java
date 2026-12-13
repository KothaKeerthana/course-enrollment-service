package com.coursereg.enrollment.repository;

import com.coursereg.enrollment.domain.Learner;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;

@Repository
public class InMemoryLearnerRepository implements LearnerRepository {

    private final Map<String, Learner> learners = new ConcurrentHashMap<>();

    @Override
    public Optional<Learner> findById(String id) {
        return Optional.ofNullable(learners.get(id));
    }

    @Override
    public void save(Learner learner) {
        learners.put(learner.id(), learner);
    }
}
