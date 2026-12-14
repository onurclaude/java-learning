package com.learning.jpalab.repository;

import com.learning.jpalab.entity.Member;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {

    @EntityGraph(attributePaths = "profile")
    @Query("select m from Member m where m.id = :id")
    Optional<Member> findWithProfile(@Param("id") Long id);

    @EntityGraph(attributePaths = "profile")
    @Query(value = "select m from Member m", countQuery = "select count(m) from Member m")
    Page<Member> findPageWithProfile(Pageable pageable);
}
