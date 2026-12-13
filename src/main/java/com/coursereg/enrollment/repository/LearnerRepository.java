package com.coursereg.enrollment.repository;

import com.coursereg.enrollment.domain.Learner;
import java.util.Optional;

public interface LearnerRepository {

    Optional<Learner> findById(String id);

    void save(Learner learner);
}
