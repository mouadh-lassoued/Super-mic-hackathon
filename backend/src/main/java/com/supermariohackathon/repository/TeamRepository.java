package com.supermariohackathon.repository;

import com.supermariohackathon.entity.Team;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TeamRepository extends JpaRepository<Team, UUID> {

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

    boolean existsByVerificationCodeHash(String verificationCodeHash);

    Optional<Team> findByVerificationCodeHash(String verificationCodeHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Team t where t.id = :id")
    Optional<Team> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Team t order by t.id")
    List<Team> findAllForUpdate();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Team t where t.id in :ids order by t.id")
    List<Team> findAllByIdInForUpdate(@Param("ids") Collection<UUID> ids);

    @Query(
            value = "select t from Team t order by lower(t.name), t.id",
            countQuery = "select count(t) from Team t")
    Page<Team> findAllOrdered(Pageable pageable);

    @Query(
            value = "select t from Team t where lower(t.name) like :pattern "
                    + "or exists (select 1 from TeamMember m where m.teamId = t.id "
                    + "and (lower(m.fullName) like :pattern or lower(m.email) like :pattern)) "
                    + "order by lower(t.name), t.id",
            countQuery = "select count(t) from Team t where lower(t.name) like :pattern "
                    + "or exists (select 1 from TeamMember m where m.teamId = t.id "
                    + "and (lower(m.fullName) like :pattern or lower(m.email) like :pattern))")
    Page<Team> search(@Param("pattern") String pattern, Pageable pageable);
}
