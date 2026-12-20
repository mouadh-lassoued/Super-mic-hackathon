package com.supermariohackathon.repository;

import com.supermariohackathon.entity.Phase;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PhaseRepository extends JpaRepository<Phase, String> {

    List<Phase> findAllByOrderBySortOrderAsc();
}
